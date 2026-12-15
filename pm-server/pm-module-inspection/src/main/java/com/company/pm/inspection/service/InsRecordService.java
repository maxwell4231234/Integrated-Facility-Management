package com.company.pm.inspection.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.security.LoginUser;
import com.company.pm.common.security.UserContext;
import com.company.pm.equipment.constant.EqpConstants;
import com.company.pm.equipment.entity.EqpLog;
import com.company.pm.equipment.mapper.EqpLogMapper;
import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.dto.query.InsRecordQuery;
import com.company.pm.inspection.dto.request.InsRecordReviseRequest;
import com.company.pm.inspection.dto.request.InsRecordSubmitRequest;
import com.company.pm.inspection.dto.request.InsRecordSubmitRequest.ItemAnswer;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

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
 * <p>提交后的下游动作（NG 明细建异常单、写设备履历 CHECK）在 {@link #afterSubmit} 里同事务落库，
 * 失败只记日志不拖垮记录提交。
 */
@Service
public class InsRecordService {

    private static final Logger log = LoggerFactory.getLogger(InsRecordService.class);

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
    private final InsIssueService issueService;
    private final EqpLogMapper eqpLogMapper;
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
                            InsIssueService issueService,
                            EqpLogMapper eqpLogMapper,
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
        this.issueService = issueService;
        this.eqpLogMapper = eqpLogMapper;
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

        afterSubmit(task, record, outcome);

        return voOf(record);
    }

    /** 记录详情（提交返回复用这条路径；修订返回的也是它） */
    public InsRecordVo detail(Long id) {
        InsRecord r = recordMapper.selectById(id);
        if (r == null) {
            throw BizException.notFound("点检记录不存在：" + id);
        }
        return voOf(r);
    }

    /**
     * 记录列表。
     *
     * <p>默认只返回 {@code superseded = 0} 的最新版本 —— 一次修订会让同一单出现两条，
     * 列表和报表都得看这个视图，否则同一台设备一天被算两次点检。
     * 要追溯被改过的旧版本，传 {@code includeHistory=1}。
     */
    public PageResult<InsRecordVo> page(InsRecordQuery q) {
        LambdaQueryWrapper<InsRecord> w = new LambdaQueryWrapper<>();
        w.eq(q.getTaskId() != null, InsRecord::getTaskId, q.getTaskId());
        w.eq(q.getTargetId() != null, InsRecord::getTargetId, q.getTargetId());
        w.eq(q.getExecutorId() != null, InsRecord::getExecutorId, q.getExecutorId());
        w.eq(StringUtils.hasText(q.getResult()), InsRecord::getResult, q.getResult());
        w.eq(!q.history(), InsRecord::getSuperseded, 0);
        if (q.getDateFrom() != null) {
            w.ge(InsRecord::getSubmittedAt, q.getDateFrom().atStartOfDay());
        }
        if (q.getDateTo() != null) {
            w.lt(InsRecord::getSubmittedAt, q.getDateTo().plusDays(1).atStartOfDay());
        }
        if (StringUtils.hasText(q.getKeyword())) {
            String kw = q.getKeyword().trim();
            w.and(x -> x.like(InsRecord::getRecordNo, kw).or().like(InsRecord::getExecutorName, kw));
        }
        w.orderByDesc(InsRecord::getSubmittedAt).orderByDesc(InsRecord::getId);

        Page<InsRecord> p = recordMapper.selectPage(q.toPage(), w);
        List<InsRecordVo> vos = p.getRecords().stream().map(InsRecordVo::of).collect(Collectors.toList());
        fillNames(p.getRecords(), vos);
        return PageResult.of(vos, p.getTotal(), p.getCurrent(), p.getSize());
    }

    // ---------------------------------------------------------------- 修订

    /**
     * 修订记录（管理态）：<b>不覆盖原记录</b>，新建 {@code revision + 1} 的一条，
     * 旧记录置 {@code superseded = 1}、{@code superseded_by} 指向新记录。
     *
     * <p>几处刻意的口径：
     * <ul>
     *   <li><b>只能修订最新一版</b>：对已经被替换掉的旧版本再改，会分叉出两条「最新」，
     *       报表就不知道该信谁（13008）</li>
     *   <li><b>明细重新判定</b>：改完的值同样过 {@link InsJudgeEngine}，不能靠改备注把 NG 洗成 OK</li>
     *   <li><b>照片继承</b>：旧记录同一项目的照片复制到新记录（{@code ins_record_photo} 行复制，
     *       文件按 md5 共用同一份磁盘），取证材料不因为改个数值就消失；继承的 photoId 会先回填进
     *       待判定明细，必拍照项才不会被 13014 拦下（见 {@link #inheritPhotoIds}）</li>
     *   <li><b>不查设备状态</b>：修订是补正历史数据，设备后来报废不该阻塞对已发生事实的更正</li>
     *   <li><b>提交时间沿用原记录</b>：修订不改变「什么时候做的」，报表及时率不受影响；
     *       改动痕迹看 {@code revision} 与任务日志的 {@code REVISE} 一条</li>
     * </ul>
     */
    @Transactional
    public InsRecordVo revise(Long id, InsRecordReviseRequest req) {
        LoginUser me = UserContext.require();
        LocalDateTime now = LocalDateTime.now();

        InsRecord old = recordMapper.selectById(id);
        if (old == null) {
            throw BizException.notFound("点检记录不存在：" + id);
        }
        if (old.getSuperseded() != null && old.getSuperseded() == 1) {
            throw new BizException(InsConstants.ERR_RECORD_LOCKED,
                    "该记录已被修订，请对最新一版操作：" + old.getRecordNo());
        }
        InsTask task = taskMapper.selectById(old.getTaskId());
        if (task == null) {
            throw BizException.notFound("记录对应的点检任务不存在：" + old.getTaskId());
        }

        List<InsTplItem> tplItems = tplItemMapper.selectList(new LambdaQueryWrapper<InsTplItem>()
                .eq(InsTplItem::getVerId, old.getTplVerId())
                .orderByAsc(InsTplItem::getSortNo));
        if (tplItems.isEmpty()) {
            throw param("记录对应的模板版本没有点检项，无法修订");
        }
        // 继承的照片要先回填进待判定的明细，否则「必拍照项」在修订时怎么改都是 13014
        Map<Long, List<InsRecordPhoto>> inherited = photosByTplItem(old.getId());
        inheritPhotoIds(req.getItems(), inherited);
        InsJudgeEngine.Outcome outcome = judgeEngine.evaluate(tplItems, req.getItems());

        InsRecord revised = new InsRecord();
        revised.setRecordNo(recordNoGenerator.next(now.toLocalDate()));
        revised.setTaskId(old.getTaskId());
        revised.setRevision((old.getRevision() == null ? 1 : old.getRevision()) + 1);
        revised.setTargetType(old.getTargetType());
        revised.setTargetId(old.getTargetId());
        revised.setTplVerId(old.getTplVerId());
        revised.setExecutorId(old.getExecutorId());
        revised.setExecutorName(old.getExecutorName());
        revised.setStartedAt(old.getStartedAt());
        revised.setSubmittedAt(old.getSubmittedAt());
        revised.setServerTime(old.getServerTime());
        revised.setClientTime(old.getClientTime());
        revised.setDurationSec(old.getDurationSec());
        revised.setResult(outcome.result());
        revised.setAbnormalCount(outcome.abnormalCount());
        revised.setPhotoCount(0);
        revised.setOfflineFlag(old.getOfflineFlag());
        revised.setTimeSkewFlag(old.getTimeSkewFlag());
        // 幂等键不继承：唯一键只属于首次提交，复制一份会直接撞 uk_ins_record_client
        revised.setClientRecordId(null);
        revised.setLatitude(old.getLatitude());
        revised.setLongitude(old.getLongitude());
        revised.setAccuracy(old.getAccuracy());
        revised.setDeviceInfo(old.getDeviceInfo());
        revised.setRemark(StringUtils.hasText(req.getRemark()) ? req.getRemark().trim() : old.getRemark());
        revised.setSuperseded(0);
        recordMapper.insert(revised);

        for (InsRecordItem row : outcome.items()) {
            row.setRecordId(revised.getId());
            row.setCreatedAt(now);
            recordItemMapper.insert(row);
            for (InsRecordPhoto src : inherited.getOrDefault(row.getTplItemId(), List.of())) {
                copyPhoto(src, revised.getId(), row.getId());
            }
            photoService.bindToRecord(revised.getId(), row.getId(),
                    stagedOnly(outcome.photosOf(row.getTplItemId()), old.getId()), me.getId());
        }
        // 整单级照片（item_id 为空）一并继承
        for (InsRecordPhoto src : inherited.getOrDefault(null, List.of())) {
            copyPhoto(src, revised.getId(), null);
        }
        int photoCount = photoCountOf(revised.getId());
        if (photoCount != revised.getPhotoCount()) {
            revised.setPhotoCount(photoCount);
            recordMapper.updateById(revised);
        }

        old.setSuperseded(1);
        old.setSupersededBy(revised.getId());
        recordMapper.updateById(old);

        logService.write(task.getId(), InsConstants.ACT_REVISE, task.getStatus(), task.getStatus(),
                "修订 " + old.getRecordNo() + " → " + revised.getRecordNo()
                        + "（第 " + revised.getRevision() + " 版）：" + req.getReason().trim());

        return voOf(revised);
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

    /** 列表里的设备名、任务号：记录表不冗余这两列，批量补一次，避免 N+1 */
    private void fillNames(List<InsRecord> rows, List<InsRecordVo> vos) {
        if (rows.isEmpty()) {
            return;
        }
        Set<Long> targetIds = rows.stream().map(InsRecord::getTargetId)
                .filter(Objects::nonNull).collect(Collectors.toCollection(LinkedHashSet::new));
        Map<Long, String> names = new HashMap<>();
        if (!targetIds.isEmpty()) {
            String in = targetIds.stream().map(x -> "?").collect(Collectors.joining(","));
            for (Map<String, Object> r : jdbcTemplate.queryForList(
                    "SELECT id, name FROM eqp_asset WHERE id IN (" + in + ")", targetIds.toArray())) {
                names.put(((Number) r.get("id")).longValue(), (String) r.get("name"));
            }
        }
        Set<Long> taskIds = rows.stream().map(InsRecord::getTaskId)
                .filter(Objects::nonNull).collect(Collectors.toCollection(LinkedHashSet::new));
        Map<Long, String> taskNos = new HashMap<>();
        if (!taskIds.isEmpty()) {
            String in = taskIds.stream().map(x -> "?").collect(Collectors.joining(","));
            for (Map<String, Object> r : jdbcTemplate.queryForList(
                    "SELECT id, task_no FROM ins_task WHERE id IN (" + in + ")", taskIds.toArray())) {
                taskNos.put(((Number) r.get("id")).longValue(), (String) r.get("task_no"));
            }
        }
        for (int i = 0; i < rows.size(); i++) {
            vos.get(i).setTargetName(names.get(rows.get(i).getTargetId()));
            vos.get(i).setTaskNo(taskNos.get(rows.get(i).getTaskId()));
        }
    }

    /**
     * 旧记录的照片按「模板项目 id」分组，{@code key = null} 是整单照片。
     * 修订时要靠它把照片挂回新记录里对应项目的明细行上。
     */
    private Map<Long, List<InsRecordPhoto>> photosByTplItem(Long recordId) {
        Map<Long, Long> itemToTpl = new HashMap<>();
        for (InsRecordItem i : recordItemMapper.selectList(new LambdaQueryWrapper<InsRecordItem>()
                .eq(InsRecordItem::getRecordId, recordId))) {
            itemToTpl.put(i.getId(), i.getTplItemId());
        }
        Map<Long, List<InsRecordPhoto>> out = new HashMap<>();
        for (InsRecordPhoto p : photoService.listOfRecord(recordId)) {
            Long tplItemId = p.getItemId() == null ? null : itemToTpl.get(p.getItemId());
            out.computeIfAbsent(tplItemId, k -> new ArrayList<>()).add(p);
        }
        return out;
    }

    /**
     * 把旧记录已有的照片 id 回填进待判定的明细，让「必拍照项」在修订时也能过校验。
     *
     * <p>判定引擎只看 {@code answer.photoIds} 判断某项有没有照片，而修订的照片是<b>继承</b>的
     * （{@link InsRecordReviseRequest} 的约定：不传 {@code photoIds} 就沿用原记录同一项的照片）。
     * 不回填的话，含必拍照项的记录怎么改都是 13014「要求拍照，未上传照片」——从管理后台点
     * 「修订」根本走不通，只有手工把旧 photoId 抄进请求才过。
     *
     * <p>回填的 id 在 {@code bindToRecord} 之前会被 {@link #stagedOnly} 跳过（已绑在旧记录上），
     * 不会重复绑；真正复制照片仍由 {@link #copyPhoto} 按「继承」做。
     */
    private void inheritPhotoIds(List<ItemAnswer> answers, Map<Long, List<InsRecordPhoto>> inherited) {
        for (ItemAnswer a : answers) {
            List<InsRecordPhoto> olds = inherited.get(a.getTplItemId());
            if (olds == null || olds.isEmpty()) {
                continue;
            }
            List<Long> ids = new ArrayList<>(olds.size() + 1);
            for (InsRecordPhoto p : olds) {
                ids.add(p.getId());
            }
            if (a.getPhotoIds() != null) {
                ids.addAll(a.getPhotoIds());
            }
            a.setPhotoIds(ids);
        }
    }

    /** 复制一行照片记录（文件按 md5 共用同一份磁盘，不复制文件本身） */
    private void copyPhoto(InsRecordPhoto src, Long recordId, Long itemId) {
        InsRecordPhoto p = new InsRecordPhoto();
        p.setRecordId(recordId);
        p.setItemId(itemId);
        p.setFilePath(src.getFilePath());
        p.setFileName(src.getFileName());
        p.setMd5(src.getMd5());
        p.setFileSize(src.getFileSize());
        p.setTakenAt(src.getTakenAt());
        p.setWatermarkJson(src.getWatermarkJson());
        p.setSortNo(src.getSortNo());
        p.setCreatedBy(src.getCreatedBy());
        p.setCreatedAt(LocalDateTime.now());
        photoMapper.insert(p);
    }

    /**
     * 修订时只有「暂存未绑定」的照片算新加：指向旧记录本身的由「继承」处理（跳过），
     * 指向其它记录的直接拒 —— 否则可以借修订把别人的证据挪过来。
     */
    private List<Long> stagedOnly(List<Long> ids, Long oldRecordId) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        List<Long> distinct = ids.stream().filter(Objects::nonNull).distinct().toList();
        List<InsRecordPhoto> photos = photoMapper.selectBatchIds(distinct);
        if (photos.size() != distinct.size()) {
            throw param("有照片不存在或已被清理，请重新拍照上传");
        }
        List<Long> out = new ArrayList<>();
        for (InsRecordPhoto p : photos) {
            if (p.getRecordId() == null) {
                out.add(p.getId());
            } else if (!Objects.equals(p.getRecordId(), oldRecordId)) {
                throw param("照片 " + p.getId() + " 已绑定到其它记录，不能用于本次修订");
            }
        }
        return out;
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
     * 提交后的下游动作（异常单、设备履历）——在同一个事务里落库，但<b>各自吞掉异常</b>：
     * 记录已经写完，不能因为「异常单没建出来 / 履历没写上」把现场填的整单回滚掉
     * （那样点检员要重填，现场照片也白拍了）。失败只记 error 日志，事后靠日志定位补建。
     */
    private void afterSubmit(InsTask task, InsRecord record, InsJudgeEngine.Outcome outcome) {
        try {
            int created = issueService.createFromRecord(record, outcome.items(), task);
            if (created > 0) {
                log.info("点检记录 {} 判 NG 明细建异常单 {} 张", record.getRecordNo(), created);
            }
        } catch (Exception e) {
            log.error("点检记录 {} 建异常单失败", record.getRecordNo(), e);
        }
        try {
            writeCheckLog(record);
        } catch (Exception e) {
            log.error("点检记录 {} 写设备履历失败", record.getRecordNo(), e);
        }
    }

    /**
     * 设备履历（eqp_log）写一条 {@code CHECK}：设备详情的时间轴要能看到「哪天被点检了、结果如何」。
     *
     * <p>{@code before_json / after_json} 留空 —— 点检不是改设备台账字段，没有前后值可对比；
     * {@code reason} 里带记录号，点开履历能直接对上原始记录。
     * 目标不是单台设备（如按分类的任务）时没有 asset 可挂，跳过。
     */
    private void writeCheckLog(InsRecord record) {
        if (!InsConstants.TARGET_ASSET.equals(record.getTargetType()) || record.getTargetId() == null) {
            return;
        }
        EqpLog row = new EqpLog();
        row.setAssetId(record.getTargetId());
        row.setType(EqpConstants.LOG_CHECK);
        row.setBeforeJson(null);
        row.setAfterJson(null);
        row.setReason("点检记录 #" + record.getRecordNo());
        row.setOperator(StringUtils.hasText(record.getExecutorName()) ? record.getExecutorName() : "系统");
        eqpLogMapper.insert(row);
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
