package com.company.pm.inspection.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.security.LoginUser;
import com.company.pm.common.security.UserContext;
import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.dto.query.InsIssueQuery;
import com.company.pm.inspection.dto.request.InsIssueActionRequest;
import com.company.pm.inspection.dto.request.InsIssueCreateRequest;
import com.company.pm.inspection.dto.vo.InsIssueLogVo;
import com.company.pm.inspection.dto.vo.InsIssueVo;
import com.company.pm.inspection.entity.InsIssue;
import com.company.pm.inspection.entity.InsIssueLog;
import com.company.pm.inspection.entity.InsRecord;
import com.company.pm.inspection.entity.InsRecordItem;
import com.company.pm.inspection.entity.InsTask;
import com.company.pm.inspection.mapper.InsIssueLogMapper;
import com.company.pm.inspection.mapper.InsIssueMapper;
import com.company.pm.inspection.mapper.InsTaskMapper;
import com.company.pm.inspection.support.InsAssetGuard;
import com.company.pm.inspection.support.InsIssueNoGenerator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 点检异常单：自动建单 + 人工上报 + 状态机 + 超期升级。
 *
 * <p><b>状态机</b>（方案 §4.6，流转表在 {@link InsConstants#ISSUE_TRANSITIONS}，本类不另写 if-else）：
 * <pre>
 * OPEN ──ack──→ ACK ──start──→ PROCESSING ──resolve──→ RESOLVED ──close──→ CLOSED
 *  │                              ↑                        │
 *  └──────────cancel──────────────┴────────reject──────────┘
 * </pre>
 * 非法迁移统一 {@code 13011}；每次动作（含建单、升级）写一条 {@code ins_issue_log}，只增不改。
 *
 * <p><b>自动建单</b>：记录提交事务内，每个 {@code NG} 明细建一单，按
 * {@code (task_id, source, source_id)} 去重（{@code source_id} = 记录明细 id）——
 * 重复提交/修订不会把同一项重复建单。等级默认 {@code MEDIUM}；默认要求完成时间
 * 建单 + {@value #DEFAULT_DEADLINE_HOURS} 小时（ack 时可改），超期由 {@code InsIssueJob} 打标。
 *
 * <p><b>权限分档</b>（控制器注解）：列表/详情 {@code view}；人工上报与受理/开始/处理/驳回/取消
 * {@code write}；<b>关闭必须 {@code audit}</b>（验收断言 16：无 audit 调 close 返回 1006）——
 * 关闭是不可逆的收口动作，不能让处理人自己说「好了」就完了。
 *
 * <p><b>照片</b>：P0 异常单日志只留文字（{@code ins_issue_log.note}）；
 * 现场照片挂在点检记录上（{@code ins_record_photo}），异常单通过 {@code task_id → record} 回看。
 */
@Service
public class InsIssueService {

    /** 建单默认要求完成时间（小时）：超过后由升级作业打标，ack 时可覆盖 */
    public static final int DEFAULT_DEADLINE_HOURS = 24;

    /** 标题列宽 200，拼接后超出要截断，否则 MySQL 严格模式会报 Data too long */
    private static final int TITLE_MAX = 200;
    private static final int DESCRIPTION_MAX = 1000;
    private static final int NOTE_MAX = 1000;

    private final InsIssueMapper issueMapper;
    private final InsIssueLogMapper logMapper;
    private final InsTaskMapper taskMapper;
    private final InsIssueNoGenerator noGenerator;
    private final InsAssetGuard assetGuard;

    public InsIssueService(InsIssueMapper issueMapper,
                           InsIssueLogMapper logMapper,
                           InsTaskMapper taskMapper,
                           InsIssueNoGenerator noGenerator,
                           InsAssetGuard assetGuard) {
        this.issueMapper = issueMapper;
        this.logMapper = logMapper;
        this.taskMapper = taskMapper;
        this.noGenerator = noGenerator;
        this.assetGuard = assetGuard;
    }

    // ---------------------------------------------------------------- 自动建单（记录提交事务内）

    /**
     * 记录提交后，为每个 {@code NG} 明细建一张异常单。
     *
     * <p>调用方 {@link InsRecordService#submit} 在同一事务里先写记录、明细、照片、任务 DONE，
     * 再调这里：任何一步失败整单回滚，不会留下「记录在、异常单少一张」。
     * 去重按 {@code (task_id, source, source_id)}：同一明细重复触发只有一张。
     *
     * @return 新建的异常单数量（重复的不计）
     */
    @Transactional
    public int createFromRecord(InsRecord record, List<InsRecordItem> items, InsTask task) {
        if (items == null || items.isEmpty()) {
            return 0;
        }
        LoginUser me = UserContext.get();
        LocalDateTime now = LocalDateTime.now();
        int created = 0;
        for (InsRecordItem item : items) {
            if (!InsConstants.NG.equals(item.getJudge())) {
                continue;
            }
            Long existing = issueMapper.selectCount(new LambdaQueryWrapper<InsIssue>()
                    .eq(InsIssue::getTaskId, task.getId())
                    .eq(InsIssue::getSource, InsConstants.ISSUE_SRC_RECORD)
                    .eq(InsIssue::getSourceId, item.getId()));
            if (existing != null && existing > 0) {
                continue;
            }
            InsIssue issue = new InsIssue();
            issue.setIssueNo(noGenerator.next(now.toLocalDate()));
            issue.setSource(InsConstants.ISSUE_SRC_RECORD);
            issue.setSourceId(item.getId());
            issue.setTaskId(task.getId());
            issue.setTargetType(StringUtils.hasText(task.getTargetType())
                    ? task.getTargetType() : InsConstants.TARGET_ASSET);
            issue.setTargetId(task.getTargetId());
            issue.setTargetName(task.getTargetName());
            issue.setTitle(clip(StringUtils.hasText(item.getItemName())
                    ? item.getItemName() + " 不合格" : "点检项不合格", TITLE_MAX));
            issue.setDescription(clip(item.getRemark(), DESCRIPTION_MAX));
            issue.setLevel(InsConstants.LEVEL_MEDIUM);
            issue.setStatus(InsConstants.ISSUE_OPEN);
            issue.setDeadline(now.plusHours(DEFAULT_DEADLINE_HOURS));
            issueMapper.insert(issue);

            writeLog(issue.getId(), InsConstants.ISSUE_ACT_CREATE, null, InsConstants.ISSUE_OPEN,
                    clip("点检记录 " + record.getRecordNo() + " 判为不合格，自动建单", NOTE_MAX),
                    me == null ? null : me.getId(), me == null ? "系统" : nameOf(me));
            created++;
        }
        return created;
    }

    // ---------------------------------------------------------------- 人工上报

    /**
     * 人工上报（{@code source = MANUAL}）：现场发现的问题走这里，与点检记录无关。
     * 必须指定设备（台账里查得到），标题必填，等级缺省 MEDIUM。
     */
    @Transactional
    public InsIssueVo createManual(InsIssueCreateRequest req) {
        LoginUser me = UserContext.require();
        if (req == null || !StringUtils.hasText(req.getTitle())) {
            throw param("异常标题不能为空");
        }
        if (req.getTargetId() == null) {
            throw param("人工上报必须指定设备");
        }
        InsAssetGuard.Asset asset = assetGuard.of(req.getTargetId());
        if (asset == null) {
            throw new BizException(InsConstants.ERR_TARGET_INACTIVE, "设备不存在或已删除：" + req.getTargetId());
        }
        String level = StringUtils.hasText(req.getLevel()) ? req.getLevel().trim().toUpperCase() : InsConstants.LEVEL_MEDIUM;
        if (!InsConstants.isIssueLevel(level)) {
            throw param("异常等级不合法：" + req.getLevel());
        }
        String targetType = StringUtils.hasText(req.getTargetType())
                ? req.getTargetType().trim().toUpperCase() : InsConstants.TARGET_ASSET;

        LocalDateTime now = LocalDateTime.now();
        InsIssue issue = new InsIssue();
        issue.setIssueNo(noGenerator.next(now.toLocalDate()));
        issue.setSource(InsConstants.ISSUE_SRC_MANUAL);
        issue.setTargetType(targetType);
        issue.setTargetId(asset.id());
        issue.setTargetName(asset.name());
        issue.setTitle(clip(req.getTitle().trim(), TITLE_MAX));
        issue.setDescription(clip(trim(req.getDescription()), DESCRIPTION_MAX));
        issue.setLevel(level);
        issue.setStatus(InsConstants.ISSUE_OPEN);
        issue.setDeadline(now.plusHours(DEFAULT_DEADLINE_HOURS));
        issueMapper.insert(issue);

        writeLog(issue.getId(), InsConstants.ISSUE_ACT_CREATE, null, InsConstants.ISSUE_OPEN,
                "人工上报", me.getId(), nameOf(me));
        return InsIssueVo.of(issue);
    }

    // ---------------------------------------------------------------- 查询

    public PageResult<InsIssueVo> page(InsIssueQuery q) {
        LambdaQueryWrapper<InsIssue> w = new LambdaQueryWrapper<>();
        w.eq(StringUtils.hasText(q.getStatus()), InsIssue::getStatus, q.getStatus());
        w.eq(StringUtils.hasText(q.getLevel()), InsIssue::getLevel, q.getLevel());
        w.eq(StringUtils.hasText(q.getSource()), InsIssue::getSource, q.getSource());
        w.eq(q.getTargetId() != null, InsIssue::getTargetId, q.getTargetId());
        w.eq(q.getTaskId() != null, InsIssue::getTaskId, q.getTaskId());
        w.eq(q.getAssigneeId() != null, InsIssue::getAssigneeId, q.getAssigneeId());
        if (q.getDateFrom() != null) {
            w.ge(InsIssue::getCreatedAt, q.getDateFrom().atStartOfDay());
        }
        if (q.getDateTo() != null) {
            w.lt(InsIssue::getCreatedAt, q.getDateTo().plusDays(1).atStartOfDay());
        }
        if (StringUtils.hasText(q.getKeyword())) {
            String kw = q.getKeyword().trim();
            w.and(x -> x.like(InsIssue::getIssueNo, kw)
                    .or().like(InsIssue::getTitle, kw)
                    .or().like(InsIssue::getTargetName, kw)
                    .or().like(InsIssue::getAssigneeName, kw));
        }
        w.orderByDesc(InsIssue::getCreatedAt).orderByDesc(InsIssue::getId);

        Page<InsIssue> p = issueMapper.selectPage(q.toPage(), w);
        List<InsIssueVo> vos = p.getRecords().stream().map(InsIssueVo::of).collect(Collectors.toList());
        fillTaskNo(p.getRecords(), vos);
        return PageResult.of(vos, p.getTotal(), p.getCurrent(), p.getSize());
    }

    /** 详情：带处理时间轴（{@code ins_issue_log} 正序） */
    public InsIssueVo detail(Long id) {
        InsIssue issue = require(id);
        InsIssueVo vo = InsIssueVo.of(issue);
        fillTaskNo(List.of(issue), List.of(vo));
        vo.setLogs(logsOf(id));
        return vo;
    }

    /** 时间轴（按 id 正序；created_at 可能同秒，id 才是确定顺序） */
    public List<InsIssueLogVo> logsOf(Long issueId) {
        return logMapper.selectList(new LambdaQueryWrapper<InsIssueLog>()
                        .eq(InsIssueLog::getIssueId, issueId)
                        .orderByAsc(InsIssueLog::getId))
                .stream().map(InsIssueLogVo::of).collect(Collectors.toList());
    }

    // ---------------------------------------------------------------- 状态机

    /**
     * 执行一个状态动作。
     *
     * @param action ACK / START / RESOLVE / CLOSE / REJECT / CANCEL（大小写不敏感）
     * @throws BizException 13011 非法迁移；13014 必填缺失（处理结果 / 关闭意见 / 驳回原因）
     */
    @Transactional
    public InsIssueVo transit(Long id, String action, InsIssueActionRequest req) {
        LoginUser me = UserContext.require();
        InsIssue issue = require(id);
        String act = action == null ? "" : action.trim().toUpperCase();
        String from = issue.getStatus();
        String to = InsConstants.issueTargetStatus(act, from);
        if (to == null) {
            throw new BizException(InsConstants.ERR_ISSUE_STATE,
                    "异常单当前状态「" + InsConstants.issueStatusLabel(from) + "」不允许执行该操作");
        }

        LocalDateTime now = LocalDateTime.now();
        String note = req == null ? null : trim(req.getNote());
        if (note != null && note.length() > NOTE_MAX) {
            throw param("说明不能超过 " + NOTE_MAX + " 字");
        }

        switch (act) {
            case InsConstants.ISSUE_ACT_ACK: {
                if (req != null && req.getDeadline() != null) {
                    issue.setDeadline(req.getDeadline());
                }
                if (issue.getAssigneeId() == null) {
                    issue.setAssigneeId(me.getId());
                    issue.setAssigneeName(nameOf(me));
                }
                issue.setAckAt(now);
                break;
            }
            case InsConstants.ISSUE_ACT_START:
                // ACK → PROCESSING，本身不含业务字段变更（可补一句说明进日志）
                break;
            case InsConstants.ISSUE_ACT_RESOLVE: {
                if (!StringUtils.hasText(note)) {
                    throw param("处理完成必须填写处理结果");
                }
                issue.setResolvedAt(now);
                break;
            }
            case InsConstants.ISSUE_ACT_CLOSE: {
                if (!StringUtils.hasText(note)) {
                    throw param("关闭异常单必须填写确认意见");
                }
                issue.setClosedAt(now);
                issue.setCloseNote(clip(note, NOTE_MAX));
                break;
            }
            case InsConstants.ISSUE_ACT_REJECT: {
                if (!StringUtils.hasText(note)) {
                    throw param("驳回必须填写原因");
                }
                // RESOLVED → PROCESSING：退回重做，清掉上一轮的解决时间
                issue.setResolvedAt(null);
                break;
            }
            case InsConstants.ISSUE_ACT_CANCEL:
                break;
            default:
                throw new BizException(InsConstants.ERR_ISSUE_STATE, "不支持的异常动作：" + action);
        }

        issue.setStatus(to);
        issueMapper.updateById(issue);
        writeLog(issue.getId(), act, from, to, compact(note, act), me.getId(), nameOf(me));
        return detail(issue.getId());
    }

    // ---------------------------------------------------------------- 超期升级（作业）

    /**
     * 到期未关闭的异常单打 {@code escalated_at} 标（P0 只打标不发通知，P1 在此接站内信）。
     *
     * <p>口径：非终态（OPEN / ACK / PROCESSING / RESOLVED）、有要求完成时间、已过时限、尚未打标。
     * 幂等：打过标的不会再进结果集，作业重复触发/手工补跑不会重复写日志。
     *
     * @return 新打标的单数
     */
    @Transactional
    public int escalateOverdue() {
        LocalDateTime now = LocalDateTime.now();
        List<InsIssue> rows = issueMapper.selectList(new LambdaQueryWrapper<InsIssue>()
                .notIn(InsIssue::getStatus, InsConstants.ISSUE_CLOSED, InsConstants.ISSUE_CANCELLED)
                .isNotNull(InsIssue::getDeadline)
                .lt(InsIssue::getDeadline, now)
                .isNull(InsIssue::getEscalatedAt));
        int n = 0;
        for (InsIssue issue : rows) {
            issue.setEscalatedAt(now);
            issueMapper.updateById(issue);
            writeLog(issue.getId(), InsConstants.ISSUE_ACT_ESCALATE, issue.getStatus(), issue.getStatus(),
                    "超过要求完成时间 " + issue.getDeadline() + " 仍未关闭，打超期标", null, "系统");
            n++;
        }
        return n;
    }

    // ---------------------------------------------------------------- 内部

    private InsIssue require(Long id) {
        InsIssue issue = id == null ? null : issueMapper.selectById(id);
        if (issue == null) {
            throw BizException.notFound("异常单不存在：" + id);
        }
        return issue;
    }

    private void writeLog(Long issueId, String action, String from, String to, String note,
                          Long operatorId, String operatorName) {
        InsIssueLog l = new InsIssueLog();
        l.setIssueId(issueId);
        l.setAction(action);
        l.setFromStatus(from);
        l.setToStatus(to);
        l.setNote(note);
        l.setOperatorId(operatorId);
        l.setOperatorName(operatorName);
        l.setCreatedAt(LocalDateTime.now());
        logMapper.insert(l);
    }

    /** 让列表/详情带出任务号（避免前端逐条再查） */
    private void fillTaskNo(List<InsIssue> rows, List<InsIssueVo> vos) {
        List<Long> taskIds = rows.stream().map(InsIssue::getTaskId)
                .filter(Objects::nonNull).distinct().collect(Collectors.toList());
        if (taskIds.isEmpty()) {
            return;
        }
        Map<Long, String> noById = new HashMap<>();
        for (InsTask t : taskMapper.selectBatchIds(taskIds)) {
            noById.put(t.getId(), t.getTaskNo());
        }
        for (InsIssueVo v : vos) {
            if (v.getTaskId() != null) {
                v.setTaskNo(noById.get(v.getTaskId()));
            }
        }
    }

    private static String nameOf(LoginUser me) {
        return StringUtils.hasText(me.getRealName()) ? me.getRealName() : me.getUsername();
    }

    /**
     * 日志说明兜底：start / cancel 可以不写说明，但时间轴上不能留一行空白，
     * 统一补动作名 + 操作人可读的一句话。
     */
    private static String compact(String note, String act) {
        if (StringUtils.hasText(note)) {
            return clip(note, NOTE_MAX);
        }
        if (InsConstants.ISSUE_ACT_START.equals(act)) {
            return "开始处理";
        }
        if (InsConstants.ISSUE_ACT_CANCEL.equals(act)) {
            return "取消异常单";
        }
        return InsConstants.issueActionLabel(act);
    }

    private static String trim(String s) {
        if (!StringUtils.hasText(s)) {
            return null;
        }
        return s.trim();
    }

    private static String clip(String s, int max) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        if (t.isEmpty()) {
            return null;
        }
        return t.length() <= max ? t : t.substring(0, max);
    }

    private static BizException param(String msg) {
        return new BizException(InsConstants.ERR_PARAM_INVALID, msg);
    }
}
