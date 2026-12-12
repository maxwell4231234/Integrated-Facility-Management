package com.company.pm.inspection.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.security.LoginUser;
import com.company.pm.common.security.UserContext;
import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.dto.request.InsRecordSubmitRequest;
import com.company.pm.inspection.dto.vo.InsPhotoVo;
import com.company.pm.inspection.dto.vo.InsRecordItemVo;
import com.company.pm.inspection.dto.vo.InsRecordVo;
import com.company.pm.inspection.entity.InsRecord;
import com.company.pm.inspection.entity.InsRecordItem;
import com.company.pm.inspection.entity.InsRecordPhoto;
import com.company.pm.inspection.entity.InsTask;
import com.company.pm.inspection.entity.InsTplItem;
import com.company.pm.inspection.mapper.InsRecordItemMapper;
import com.company.pm.inspection.mapper.InsRecordMapper;
import com.company.pm.inspection.mapper.InsRecordPhotoMapper;
import com.company.pm.inspection.mapper.InsTaskMapper;
import com.company.pm.inspection.mapper.InsTplItemMapper;
import com.company.pm.inspection.support.InsAssetGuard;
import com.company.pm.inspection.support.InsJudgeEngine;
import com.company.pm.inspection.support.InsRecordNoGenerator;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 点检记录提交（{@code ins_record} + {@code ins_record_item} + 照片绑定 + 任务收口）。
 *
 * <p><b>一次事务写完这四件事</b>，任何一步失败全部回滚，不会留下「任务 DONE 但记录没落库」
 * 或「记录在、明细少一条」的半截数据：
 * <ol>
 *   <li>{@code ins_record}：记录号、修订号、判定结果、照片数、时差标记</li>
 *   <li>{@code ins_record_item}：一行一个模板项目，{@code judge} 由服务端算（客户端传的不用）</li>
 *   <li>{@code ins_record_photo}：按明细绑定（{@code item_id}）再绑整单照片；归属在这里才查库</li>
 *   <li>{@code ins_task}：{@code PENDING/IN_PROGRESS → DONE}、{@code finished_at}、{@code late_flag}</li>
 * </ol>
 *
 * <p><b>幂等</b>：{@code client_record_id} 命中已有记录时<b>原样返回首次那条</b>，不报错也不新增
 * （离线队列重发、网络重试都会带同一个键）。同一个键指向别的任务才算参数错误 ——
 * 那是客户端串单了，静默返回别人的记录更危险。
 *
 * <p>状态门：DONE → {@code 13005}（别人已做完，别重复交）、VOID → {@code 13006}（单子已废，
 * 交了也不该算完成率）、TIMEOUT → {@code 13005}（超时单要走管理员补录，不占现场执行人的账）。
 *
 * <p>异常单与设备履历<b>本批只留调用口</b>（{@link #afterSubmit}），S6 接实现。
 */
@Service
public class InsRecordService {

    /** 客户端与服务器时差超过这个秒数就打 {@code time_skew_flag}（离线补传常见，先记着不拦） */
    private static final int TIME_SKEW_SECONDS = 300;

    private final InsTaskMapper taskMapper;
    private final InsRecordMapper recordMapper;
    private final InsRecordItemMapper recordItemMapper;
    private final InsRecordPhotoMapper photoMapper;
    private final InsTplItemMapper tplItemMapper;
    private final InsPhotoService photoService;
    private final InsTaskLogService logService;
    private final InsJudgeEngine judgeEngine;
    private final InsAssetGuard assetGuard;
    private final InsRecordNoGenerator recordNoGenerator;
    private final JdbcTemplate jdbcTemplate;

    public InsRecordService(InsTaskMapper taskMapper,
                            InsRecordMapper recordMapper,
                            InsRecordItemMapper recordItemMapper,
                            InsRecordPhotoMapper photoMapper,
                            InsTplItemMapper tplItemMapper,
                            InsPhotoService photoService,
                            InsTaskLogService logService,
                            InsJudgeEngine judgeEngine,
                            InsAssetGuard assetGuard,
                            InsRecordNoGenerator recordNoGenerator,
                            JdbcTemplate jdbcTemplate) {
        this.taskMapper = taskMapper;
        this.recordMapper = recordMapper;
        this.recordItemMapper = recordItemMapper;
        this.photoMapper = photoMapper;
        this.tplItemMapper = tplItemMapper;
        this.photoService = photoService;
        this.logService = logService;
        this.judgeEngine = judgeEngine;
        this.assetGuard = assetGuard;
        this.recordNoGenerator = recordNoGenerator;
        this.jdbcTemplate = jdbcTemplate;
    }

    // ---------------------------------------------------------------- 提交

    @Transactional
    public InsRecordVo submit(InsRecordSubmitRequest req) {
        LoginUser me = UserContext.require();
        LocalDateTime now = LocalDateTime.now();

        InsTask task = taskMapper.selectById(req.getTaskId());
        if (task == null) {
            throw new BizException(InsConstants.ERR_TASK_NOT_FOUND, "点检任务不存在：" + req.getTaskId());
        }

        // 幂等键先判：重试要拿到和第一次一模一样的记录，而不是一条 13005
        InsRecordVo replay = replayOf(req, task);
        if (replay != null) {
            return replay;
        }

        String fromStatus = task.getStatus();
        if (InsConstants.TASK_VOID.equals(fromStatus)) {
            throw new BizException(InsConstants.ERR_TASK_VOIDED, "任务已作废，不能提交记录");
        }
        if (InsConstants.TASK_DONE.equals(fromStatus)) {
            throw taken("任务已由 " + nz(task.getAssigneeName(), "他人") + " 完成，不能重复提交");
        }
        if (!InsConstants.TASK_SUBMITTABLE.contains(fromStatus)) {
            throw taken("任务当前状态：" + InsConstants.taskStatusLabel(fromStatus) + "，需由管理员补录");
        }
        // 二次校验设备状态：报废/停用/维修中的设备不接受点检记录（不靠每日 00:20 的巡检兜底）。
        // 放在幂等之后：已经交过的记录，设备事后报废也不该把重试打成 13003。
        if (InsConstants.TARGET_ASSET.equals(task.getTargetType())) {
            assetGuard.requireUsable(task.getTargetId(), "提交点检记录");
        }
        // 无主任务顺手认领（和「开始执行」一致），有主的只能本人交
        boolean autoClaim = task.getAssigneeId() == null;
        if (!autoClaim && !Objects.equals(task.getAssigneeId(), me.getId())) {
            throw taken("这单是 " + nz(task.getAssigneeName(), "他人") + " 的，需先转派再提交");
        }

        List<InsTplItem> tplItems = tplItemMapper.selectList(new LambdaQueryWrapper<InsTplItem>()
                .eq(InsTplItem::getVerId, task.getTplVerId())
                .orderByAsc(InsTplItem::getSortNo));
        if (tplItems.isEmpty()) {
            throw param("任务的模板版本没有点检项，无法提交");
        }
        // 判定 + 六条校验都在这里，抛 13014 时事务整体回滚，不留半条记录
        InsJudgeEngine.Outcome outcome = judgeEngine.evaluate(tplItems, req.getItems());

        LocalDateTime startedAt = firstNonNull(req.getStartedAt(), task.getStartedAt(), now);
        if (startedAt.isAfter(now)) {
            startedAt = now;
        }

        InsRecord record = new InsRecord();
        record.setRecordNo(recordNoGenerator.next(now.toLocalDate()));
        record.setTaskId(task.getId());
        record.setRevision(nextRevision(task.getId()));
        record.setTargetType(task.getTargetType());
        record.setTargetId(task.getTargetId());
        record.setTplVerId(task.getTplVerId());
        record.setExecutorId(me.getId());
        record.setExecutorName(me.getRealName());
        record.setStartedAt(startedAt);
        record.setSubmittedAt(now);
        record.setServerTime(now);
        record.setClientTime(req.getClientTime());
        record.setDurationSec((int) Math.max(0, Math.min(Integer.MAX_VALUE,
                Duration.between(startedAt, now).getSeconds())));
        record.setResult(outcome.result());
        record.setAbnormalCount(outcome.abnormalCount());
        record.setPhotoCount(outcome.photoCount());
        record.setOfflineFlag(0);
        record.setTimeSkewFlag(skewed(req.getClientTime(), now) ? 1 : 0);
        record.setClientRecordId(trim(req.getClientRecordId()));
        record.setLatitude(req.getLatitude());
        record.setLongitude(req.getLongitude());
        record.setAccuracy(req.getAccuracy());
        record.setDeviceInfo(trim(req.getDeviceInfo()));
        record.setRemark(trim(req.getRemark()));
        record.setSuperseded(0);
        recordMapper.insert(record);

        // 明细先落库拿到 id，照片才能按 item_id 绑到具体那条上
        for (InsRecordItem row : outcome.items()) {
            row.setRecordId(record.getId());
            row.setCreatedAt(now);
            recordItemMapper.insert(row);
            photoService.bindToRecord(record.getId(), row.getId(),
                    outcome.photosOf(row.getTplItemId()), me.getId());
        }
        if (req.getPhotoIds() != null && !req.getPhotoIds().isEmpty()) {
            photoService.bindToRecord(record.getId(), null, req.getPhotoIds(), me.getId());
        }
        int photoCount = photoCountOf(record.getId());
        if (photoCount != outcome.photoCount()) {
            record.setPhotoCount(photoCount);
            recordMapper.updateById(record);
        }

        if (autoClaim) {
            task.setAssigneeType(InsConstants.ASSIGN_USER);
            task.setAssigneeId(me.getId());
            task.setAssigneeName(me.getRealName());
        }
        task.setStatus(InsConstants.TASK_DONE);
        task.setFinishedAt(now);
        task.setLateFlag(task.getWindowEndAt() != null && now.isAfter(task.getWindowEndAt()) ? 1 : 0);
        taskMapper.updateById(task);

        logService.write(task.getId(), InsConstants.ACT_SUBMIT, fromStatus, InsConstants.TASK_DONE,
                "提交记录 " + record.getRecordNo() + "：明细 " + outcome.items().size() + " 项，不合格 "
                        + outcome.abnormalCount() + " 项，照片 " + photoCount + " 张");

        afterSubmit(record, outcome);

        return voOf(record);
    }

    /** 记录详情（提交返回复用这条路径；S4-07 的 GET 也走它） */
    public InsRecordVo detail(Long id) {
        InsRecord r = recordMapper.selectById(id);
        if (r == null) {
            throw BizException.notFound("点检记录不存在：" + id);
        }
        return voOf(r);
    }

    // ---------------------------------------------------------------- 内部

    /**
     * 幂等命中：同 {@code client_record_id} 已有记录则返回首次那条。
     * 键被别的任务占用 → 13014（客户端串单了，不能把别人的记录当自己的返回）。
     */
    private InsRecordVo replayOf(InsRecordSubmitRequest req, InsTask task) {
        String key = trim(req.getClientRecordId());
        if (key == null) {
            return null;
        }
        List<InsRecord> rows = recordMapper.selectList(new LambdaQueryWrapper<InsRecord>()
                .eq(InsRecord::getClientRecordId, key)
                .orderByAsc(InsRecord::getId)
                .last("LIMIT 1"));
        if (rows.isEmpty()) {
            return null;
        }
        InsRecord first = rows.get(0);
        if (!Objects.equals(first.getTaskId(), task.getId())) {
            throw param("幂等键已被其它任务的记录占用：" + key);
        }
        return voOf(first);
    }

    /** 同任务内修订号递增（首次提交是 1；纠错补单和 S4-07 的修订往后排） */
    private int nextRevision(Long taskId) {
        Integer max = jdbcTemplate.queryForObject(
                "SELECT COALESCE(MAX(revision), 0) FROM ins_record WHERE task_id = ?",
                Integer.class, taskId);
        return (max == null ? 0 : max) + 1;
    }

    private int photoCountOf(Long recordId) {
        long n = photoMapper.selectCount(new LambdaQueryWrapper<InsRecordPhoto>()
                .eq(InsRecordPhoto::getRecordId, recordId));
        return (int) n;
    }

    private InsRecordVo voOf(InsRecord r) {
        InsRecordVo v = InsRecordVo.of(r);

        InsTask t = taskMapper.selectById(r.getTaskId());
        if (t != null) {
            v.setTaskNo(t.getTaskNo());
            v.setTargetName(t.getTargetName());
        }

        List<InsRecordPhoto> photos = photoService.listOfRecord(r.getId());
        Map<Long, List<InsPhotoVo>> byItem = new HashMap<>();
        List<InsPhotoVo> recordLevel = new ArrayList<>();
        for (InsRecordPhoto p : photos) {
            InsPhotoVo pv = InsPhotoVo.of(p);
            if (pv.getItemId() == null) {
                recordLevel.add(pv);
            } else {
                byItem.computeIfAbsent(pv.getItemId(), k -> new ArrayList<>()).add(pv);
            }
        }

        List<InsRecordItem> rows = recordItemMapper.selectList(new LambdaQueryWrapper<InsRecordItem>()
                .eq(InsRecordItem::getRecordId, r.getId())
                .orderByAsc(InsRecordItem::getSortNo)
                .orderByAsc(InsRecordItem::getId));
        List<InsRecordItemVo> items = new ArrayList<>(rows.size());
        for (InsRecordItem row : rows) {
            InsRecordItemVo iv = InsRecordItemVo.of(row);
            iv.setPhotos(byItem.getOrDefault(row.getId(), List.of()));
            items.add(iv);
        }
        v.setItems(items);
        v.setPhotos(recordLevel);
        return v;
    }

    /**
     * 提交后的下游动作（异常单、设备履历）。
     *
     * <p>S6 在这里接：每个 NG 明细建一张 {@code ins_issue}（按 {@code (task_id, source_id)} 去重），
     * 并往设备履历写一条点检记录。本批留空实现 —— 不能因为它没写就把整个提交回滚，
     * 也不能在事务里做远程调用式的事，S6 接的时候按「事务内落库 + 失败只记日志」处理。
     */
    private void afterSubmit(InsRecord record, InsJudgeEngine.Outcome outcome) {
        // TODO S6-01/S6-04：NG 明细建异常单、写设备履历
    }

    private static boolean skewed(LocalDateTime clientTime, LocalDateTime serverTime) {
        if (clientTime == null) {
            return false;
        }
        return Math.abs(Duration.between(clientTime, serverTime).getSeconds()) > TIME_SKEW_SECONDS;
    }

    private static LocalDateTime firstNonNull(LocalDateTime... values) {
        for (LocalDateTime v : values) {
            if (v != null) {
                return v;
            }
        }
        return LocalDateTime.now();
    }

    private static String trim(String s) {
        if (!StringUtils.hasText(s)) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    private static String nz(String s, String fallback) {
        return StringUtils.hasText(s) ? s : fallback;
    }

    private static BizException taken(String msg) {
        return new BizException(InsConstants.ERR_TASK_TAKEN, msg);
    }

    private static BizException param(String msg) {
        return new BizException(InsConstants.ERR_PARAM_INVALID, msg);
    }
}
