package com.company.pm.task.service;

import com.alibaba.excel.EasyExcel;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.archive.ArchiveCommand;
import com.company.pm.common.archive.ArchiveService;
import com.company.pm.common.audit.AuditContext;
import com.company.pm.common.base.ModuleCode;
import com.company.pm.common.base.RowGuard;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.excel.ExcelHelper;
import com.company.pm.common.excel.IndexedRow;
import com.company.pm.common.security.UserContext;
import com.company.pm.common.seq.SeqService;
import com.company.pm.common.util.JsonUtils;
import com.company.pm.task.constant.TskConstants;
import com.company.pm.system.service.JobLogService;
import com.company.pm.task.dto.query.TaskQuery;
import com.company.pm.task.dto.request.ProgressRequest;
import com.company.pm.task.dto.request.ProgressRollbackRequest;
import com.company.pm.task.dto.request.TaskSaveRequest;
import com.company.pm.task.dto.vo.DashboardVo;
import com.company.pm.task.dto.vo.DeliverableVo;
import com.company.pm.task.dto.vo.ProgressVo;
import com.company.pm.task.dto.vo.TaskDashStat;
import com.company.pm.task.dto.vo.TaskImportResultVo;
import com.company.pm.task.dto.vo.TaskVo;
import com.company.pm.task.entity.TskDeliverable;
import com.company.pm.task.entity.TskProgress;
import com.company.pm.task.entity.TskTask;
import com.company.pm.task.excel.TaskExportRow;
import com.company.pm.task.excel.TaskImportRow;
import com.company.pm.task.mapper.TskDeliverableMapper;
import com.company.pm.task.mapper.TskProgressMapper;
import com.company.pm.task.mapper.TskTaskMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 工程运维任务。
 *
 * 状态机：TODO 未开始 → DOING 进行中 → DONE 已完成；任意非终态 → CANCELLED 已取消。
 * 逾期是实时派生状态（plan_end 已过且非终态），不落库。
 * 进度只能递增，到 100% 自动完成；回退需管理密码并落 rollback_flag。
 * 归档触发点：新建 / 变更 / 完成 / 每次进度上报 / 回退 / 导出。
 */
@Service
public class TskTaskService {

    private static final Logger log = LoggerFactory.getLogger(TskTaskService.class);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final TskTaskMapper taskMapper;
    private final TskDeliverableMapper deliverableMapper;
    private final TskProgressMapper progressMapper;
    private final SeqService seqService;
    private final ArchiveService archiveService;
    private final TskDeliverableService deliverableService;
    private final JobLogService jobLogService;
    /** 导入按行独立事务：单行失败只回滚本行，不拖垮整批（Excel 解析在事务外） */
    private final TransactionTemplate txTemplate;

    public TskTaskService(TskTaskMapper taskMapper, TskDeliverableMapper deliverableMapper,
                          TskProgressMapper progressMapper, SeqService seqService,
                          ArchiveService archiveService, TskDeliverableService deliverableService,
                          JobLogService jobLogService, PlatformTransactionManager txManager) {
        this.taskMapper = taskMapper;
        this.deliverableMapper = deliverableMapper;
        this.progressMapper = progressMapper;
        this.seqService = seqService;
        this.archiveService = archiveService;
        this.deliverableService = deliverableService;
        this.jobLogService = jobLogService;
        this.txTemplate = new TransactionTemplate(txManager);
    }

    // ---------------------------------------------------------------- 查询

    public PageResult<TaskVo> page(TaskQuery q) {
        Page<TskTask> p = taskMapper.selectPage(q.toPage(), wrapper(q));
        return PageResult.of(toVos(p.getRecords(), false), p.getTotal(), p.getCurrent(), p.getSize());
    }

    public TaskVo get(Long id) {
        TskTask t = getEntity(id);
        List<TskDeliverable> dels = listDeliverables(id);
        List<ProgressVo> progress = toProgressVos(progressMapper.selectList(
                new LambdaQueryWrapper<TskProgress>().eq(TskProgress::getTaskId, id)
                        .orderByDesc(TskProgress::getId)));
        return toVo(t, dels, progress, deliverableService.toVos(dels));
    }

    /**
     * 预警清单（S6-04）：排除终态（DONE/CANCELLED），含历史逾期；
     * 排序：已逾期在前（计划结束日升序 = 逾期最久在前），再近 N 天到期（计划结束日升序）。
     */
    public List<TaskVo> expiring(Integer days) {
        int d = days == null ? 7 : days;
        if (d < 0 || d > 3650) {
            throw BizException.param("提醒天数应在 0-3650 之间");
        }
        LocalDate today = LocalDate.now();
        return toVos(taskMapper.selectExpiring(today, today.plusDays(d)), false);
    }

    private LambdaQueryWrapper<TskTask> wrapper(TaskQuery q) {
        LambdaQueryWrapper<TskTask> w = new LambdaQueryWrapper<>();
        w.eq(StringUtils.hasText(q.getTaskType()), TskTask::getTaskType, q.getTaskType())
                .eq(StringUtils.hasText(q.getPriority()), TskTask::getPriority, q.getPriority())
                .eq(q.getOwnerUserId() != null, TskTask::getOwnerUserId, q.getOwnerUserId())
                .ge(q.getPlanStartFrom() != null, TskTask::getPlanStart, q.getPlanStartFrom())
                .le(q.getPlanStartTo() != null, TskTask::getPlanStart, q.getPlanStartTo());
        LocalDate today = LocalDate.now();
        // 语义（S6-04）：status=OVERDUE 等价于「只看逾期」；具体 status 与 overdueOnly 为「叠加」关系
        // （同时满足），如 status=DOING + overdueOnly=true 表示「进行中且已逾期」；
        // 想要不限状态只看逾期请传 status=OVERDUE 或清空 status。
        if (TskConstants.STATUS_OVERDUE.equals(q.getStatus())) {
            w.lt(TskTask::getPlanEnd, today)
                    .notIn(TskTask::getStatus, List.of(TskConstants.STATUS_DONE, TskConstants.STATUS_CANCELLED));
        } else if (StringUtils.hasText(q.getStatus())) {
            w.eq(TskTask::getStatus, q.getStatus());
        }
        if (Boolean.TRUE.equals(q.getOverdueOnly())) {
            w.lt(TskTask::getPlanEnd, today)
                    .notIn(TskTask::getStatus, List.of(TskConstants.STATUS_DONE, TskConstants.STATUS_CANCELLED));
        }
        if (Boolean.TRUE.equals(q.getMissingDeliverableOnly())) {
            w.inSql(TskTask::getId, "SELECT task_id FROM tsk_deliverable WHERE deleted = 0 AND required_flag = 1 AND status <> 'ACCEPTED'");
        }
        if (StringUtils.hasText(q.getKeyword())) {
            String kw = q.getKeyword().trim();
            w.and(x -> x.like(TskTask::getName, kw).or().like(TskTask::getTaskNo, kw)
                    .or().like(TskTask::getOwnerName, kw).or().like(TskTask::getDescription, kw));
        }
        w.orderByDesc(TskTask::getId);
        return w;
    }

    // ---------------------------------------------------------------- 写操作

    @Transactional
    public Long create(TaskSaveRequest req) {
        validate(req);
        TskTask t = new TskTask();
        apply(t, req);
        if (StringUtils.hasText(req.getTaskNo())) {
            String no = req.getTaskNo().trim();
            // D-H：查重含已逻辑删除行，编号不可复用
            if (taskMapper.countByNo(no, -1L) > 0) {
                throw BizException.conflict("任务编号 " + no + " 已存在（含已删除任务，编号不可复用）");
            }
            t.setTaskNo(no);
        } else {
            t.setTaskNo(nextTaskNo(LocalDate.now().getYear()));
        }
        t.setStatus(TskConstants.STATUS_TODO);
        t.setProgress(0);
        taskMapper.insert(t);
        saveDeliverables(t.getId(), req.getDeliverables());
        AuditContext.setTargetId(t.getId());
        AuditContext.setAfter(auditSnapshot(t));
        archiveTask(t, "create");
        return t.getId();
    }

    @Transactional
    public void update(Long id, TaskSaveRequest req) {
        TskTask t = getEntity(id);
        if (TskConstants.isTerminal(t.getStatus())) {
            throw BizException.conflict("已" + TskConstants.statusLabel(t.getStatus()) + "的任务不能编辑");
        }
        validate(req);
        AuditContext.setBefore(JsonUtils.toJsonQuietly(toVo(t, listDeliverables(id), null, null), 4000));
        AuditContext.setTargetId(id);
        apply(t, req);
        if (StringUtils.hasText(req.getTaskNo()) && !req.getTaskNo().trim().equals(t.getTaskNo())) {
            String no = req.getTaskNo().trim();
            // D-H：查重含已逻辑删除行，编号不可复用
            if (taskMapper.countByNo(no, id) > 0) {
                throw BizException.conflict("任务编号 " + no + " 已存在（含已删除任务，编号不可复用）");
            }
            t.setTaskNo(no);
        }
        RowGuard.updated(taskMapper.updateById(t), "任务已被他人修改，请刷新后重试");
        AuditContext.setAfter(auditSnapshot(t));
        archiveTask(t, "update");
    }

    @Transactional
    public void delete(Long id) {
        TskTask t = getEntity(id);
        AuditContext.setBefore(JsonUtils.toJsonQuietly(toVo(t, listDeliverables(id), null, null), 4000));
        AuditContext.setTargetId(id);
        // 交付物、进度一并逻辑删除，避免孤儿
        deliverableMapper.delete(new LambdaQueryWrapper<TskDeliverable>().eq(TskDeliverable::getTaskId, id));
        progressMapper.delete(new LambdaQueryWrapper<TskProgress>().eq(TskProgress::getTaskId, id));
        taskMapper.deleteById(id);
    }

    @Transactional
    public TaskVo start(Long id) {
        TskTask t = getEntity(id);
        if (TskConstants.STATUS_DOING.equals(t.getStatus())) {
            return get(id);
        }
        if (TskConstants.isTerminal(t.getStatus())) {
            throw BizException.conflict("已" + TskConstants.statusLabel(t.getStatus()) + "的任务不能开始");
        }
        AuditContext.setTargetId(id);
        t.setStatus(TskConstants.STATUS_DOING);
        if (t.getActualStart() == null) {
            t.setActualStart(LocalDateTime.now());
        }
        RowGuard.updated(taskMapper.updateById(t), "任务已被他人修改，请刷新后重试");
        AuditContext.setAfter(auditSnapshot(t));
        archiveTask(t, "start");
        return get(id);
    }

    @Transactional
    public TaskVo reportProgress(Long id, ProgressRequest req) {
        TskTask t = getEntity(id);
        if (TskConstants.isTerminal(t.getStatus())) {
            throw BizException.conflict("已" + TskConstants.statusLabel(t.getStatus()) + "的任务不能上报进度");
        }
        int p = req.getProgress() == null ? 0 : req.getProgress();
        if (p < 0 || p > 100) {
            throw BizException.param("进度必须在 0-100 之间");
        }
        int cur = t.getProgress() == null ? 0 : t.getProgress();
        if (p < cur) {
            throw BizException.param("进度只能递增，如需下调请走「进度调整」");
        }
        // 100% 视为完成：先校验必备交付物全部验收，校验不过不写进度记录、不改状态
        if (p >= 100) {
            assertRequiredDeliverablesAccepted(id);
        }
        AuditContext.setTargetId(id);

        TskProgress pr = new TskProgress();
        pr.setTaskId(id);
        pr.setProgress(p);
        pr.setReportDate(req.getReportDate() == null ? LocalDate.now() : req.getReportDate());
        pr.setNote(req.getNote());
        pr.setPhotoPaths(req.getPhotoPaths());
        pr.setSubmittedBy(UserContext.realName());
        pr.setRollbackFlag(0);
        progressMapper.insert(pr);

        t.setProgress(p);
        // 0% 上报不推进状态（未开始仍是未开始）；有实际进度才进入进行中
        if (TskConstants.STATUS_TODO.equals(t.getStatus()) && p > 0) {
            t.setStatus(TskConstants.STATUS_DOING);
            if (t.getActualStart() == null) {
                t.setActualStart(LocalDateTime.now());
            }
        }
        if (p >= 100) {
            t.setStatus(TskConstants.STATUS_DONE);
            if (t.getActualEnd() == null) {
                t.setActualEnd(LocalDateTime.now());
            }
            if (t.getActualStart() == null) {
                t.setActualStart(t.getActualEnd());
            }
        }
        RowGuard.updated(taskMapper.updateById(t), "任务已被他人修改，请刷新后重试");
        AuditContext.setAfter(auditSnapshot(t));
        archiveTask(t, "progress");
        return get(id);
    }

    @Transactional
    public TaskVo rollbackProgress(Long id, ProgressRollbackRequest req) {
        TskTask t = getEntity(id);
        if (TskConstants.STATUS_CANCELLED.equals(t.getStatus())) {
            throw BizException.conflict("已取消的任务不能调整进度");
        }
        int p = req.getProgress() == null ? 0 : req.getProgress();
        if (p < 0 || p > 100) {
            throw BizException.param("进度必须在 0-100 之间");
        }
        // 100% 等于完成任务，回退通道只负责回调；要走完成请用「完成任务」或正常上报
        if (p >= 100) {
            throw BizException.param("进度回退目标不能是 100%，如需完成任务请使用「完成任务」或上报到 100%");
        }
        if (!StringUtils.hasText(req.getReason())) {
            throw BizException.param("回退原因不能为空");
        }
        AuditContext.setTargetId(id);

        TskProgress pr = new TskProgress();
        pr.setTaskId(id);
        pr.setProgress(p);
        pr.setReportDate(LocalDate.now());
        pr.setNote("进度回退：" + req.getReason());
        pr.setSubmittedBy(UserContext.realName());
        pr.setRollbackFlag(1);
        pr.setRollbackReason(req.getReason());
        progressMapper.insert(pr);

        String oldStatus = t.getStatus();
        boolean clearActualEnd = false;
        boolean setActualStart = false;
        String newStatus = oldStatus;
        if (TskConstants.STATUS_DONE.equals(oldStatus)) {
            newStatus = TskConstants.STATUS_DOING;
            clearActualEnd = true;
        } else if (TskConstants.STATUS_TODO.equals(oldStatus) && p > 0) {
            newStatus = TskConstants.STATUS_DOING;
            setActualStart = true;
        }

        t.setProgress(p);
        t.setStatus(newStatus);
        if (clearActualEnd) {
            t.setActualEnd(null);
        }
        LocalDateTime startAt = t.getActualStart();
        if (setActualStart && startAt == null) {
            startAt = LocalDateTime.now();
        }
        // updateById 默认忽略 null 字段，清空 actual_end 必须显式 set null；
        // 这里走 UpdateWrapper，乐观锁条件与版本号自增手写（绕开了 updateById 的自动版本处理）
        int curVersion = t.getVersion() == null ? 0 : t.getVersion();
        LambdaUpdateWrapper<TskTask> up = new LambdaUpdateWrapper<TskTask>()
                .eq(TskTask::getId, id)
                .eq(TskTask::getVersion, curVersion)
                .set(TskTask::getProgress, p)
                .set(TskTask::getStatus, newStatus)
                .set(TskTask::getVersion, curVersion + 1)
                .set(TskTask::getUpdatedAt, LocalDateTime.now())
                .set(TskTask::getUpdatedBy, UserContext.userId() == null ? 0L : UserContext.userId());
        if (clearActualEnd) {
            up.set(TskTask::getActualEnd, null);
        }
        if (setActualStart && startAt != null) {
            up.set(TskTask::getActualStart, startAt);
            t.setActualStart(startAt);
        }
        t.setVersion(curVersion + 1);
        RowGuard.updated(taskMapper.update(null, up), "任务已被他人修改，请刷新后重试");
        AuditContext.setAfter(auditSnapshot(t));
        archiveTask(t, "rollback");
        return get(id);
    }

    @Transactional
    public TaskVo complete(Long id) {
        TskTask t = getEntity(id);
        if (TskConstants.STATUS_DONE.equals(t.getStatus())) {
            return get(id);
        }
        if (TskConstants.STATUS_CANCELLED.equals(t.getStatus())) {
            throw BizException.conflict("已取消的任务不能完成");
        }
        assertRequiredDeliverablesAccepted(id);
        AuditContext.setTargetId(id);

        t.setProgress(100);
        t.setStatus(TskConstants.STATUS_DONE);
        if (t.getActualEnd() == null) {
            t.setActualEnd(LocalDateTime.now());
        }
        if (t.getActualStart() == null) {
            t.setActualStart(t.getActualEnd());
        }
        RowGuard.updated(taskMapper.updateById(t), "任务已被他人修改，请刷新后重试");

        TskProgress pr = new TskProgress();
        pr.setTaskId(id);
        pr.setProgress(100);
        pr.setReportDate(LocalDate.now());
        pr.setNote("完成任务");
        pr.setSubmittedBy(UserContext.realName());
        pr.setRollbackFlag(0);
        progressMapper.insert(pr);

        AuditContext.setAfter(auditSnapshot(t));
        archiveTask(t, "complete");
        return get(id);
    }

    @Transactional
    public void cancel(Long id, String reason) {
        TskTask t = getEntity(id);
        if (TskConstants.isTerminal(t.getStatus())) {
            throw BizException.conflict("已" + TskConstants.statusLabel(t.getStatus()) + "的任务不能取消");
        }
        if (!StringUtils.hasText(reason)) {
            throw BizException.param("取消原因不能为空");
        }
        AuditContext.setTargetId(id);
        t.setStatus(TskConstants.STATUS_CANCELLED);
        t.setRemark((StringUtils.hasText(t.getRemark()) ? t.getRemark() + " " : "") + "取消原因：" + reason.trim());
        RowGuard.updated(taskMapper.updateById(t), "任务已被他人修改，请刷新后重试");
        AuditContext.setAfter(auditSnapshot(t));
        archiveTask(t, "cancel");
    }

    // ---------------------------------------------------------------- 概览

    /**
     * 概览（S6-04）：SQL 聚合（概要 1 + 月度 1 + 预警 Top20 1 + 批量交付物 1），不加载全表、无 N+1。
     * 口径：total 含全部状态；doneRate 分母 = total - cancelled；monthly 按 plan_start 月份统计
     * （含全部状态，done 为已完成数，与 total/done 同一批任务）；expiringList 为未终止且 plan_end <= today+7，
     * 已逾期在前（最久逾期在前）再近 7 天到期，最多 20 条。
     */
    public DashboardVo dashboard() {
        LocalDate today = LocalDate.now();
        LocalDate end = today.plusDays(7);
        TaskDashStat s = taskMapper.selectDashStat(today, end);
        if (s == null) {
            s = new TaskDashStat();
        }
        long total = nvl(s.getTotal());
        long done = nvl(s.getDone());
        long cancelled = nvl(s.getCancelled());
        DashboardVo vo = new DashboardVo();
        vo.setTotal((int) total);
        vo.setDoing((int) nvl(s.getDoing()));
        vo.setDone((int) done);
        vo.setOverdue((int) nvl(s.getOverdue()));
        vo.setExpiring7((int) nvl(s.getExpiring7()));
        long rateBase = total - cancelled;
        vo.setDoneRateLabel(rateBase <= 0 ? "-" : Math.round(done * 100.0 / rateBase) + "%");

        Map<Integer, DashboardVo.MonthCount> byMonth = new HashMap<>();
        for (DashboardVo.MonthCount mc : taskMapper.selectMonthly()) {
            if (mc.getMonth() >= 1 && mc.getMonth() <= 12) {
                byMonth.put(mc.getMonth(), mc);
            }
        }
        for (int m = 1; m <= 12; m++) {
            DashboardVo.MonthCount mc = byMonth.get(m);
            vo.getMonthly().add(new DashboardVo.MonthCount(m,
                    mc == null ? 0 : mc.getTotal(), mc == null ? 0 : mc.getDone()));
        }
        vo.setExpiringList(toVos(taskMapper.selectExpiringTop(today, end), false));
        return vo;
    }

    private static long nvl(Long v) {
        return v == null ? 0L : v;
    }

    // ---------------------------------------------------------------- 导出 / 模板 / 导入

    public void export(TaskQuery q, HttpServletResponse response) {
        List<TskTask> list = taskMapper.selectList(wrapper(q).last("LIMIT 2000"));
        List<TaskExportRow> rows = buildRows(list);
        ExcelHelper.write(response, "任务管理台账", "任务管理", TaskExportRow.class, rows);
        try {
            archive(rows, "export");
        } catch (Exception e) {
            log.warn("任务导出归档失败：{}", e.getMessage());
        }
    }

    public void template(HttpServletResponse response) {
        TaskImportRow r = new TaskImportRow();
        r.setTaskNo(null);
        r.setName("示例任务（导入前请删除）");
        r.setTaskType("专项整改");
        r.setPriority("P2");
        r.setOwnerName("张三");
        r.setPlanStart("2026-01-01");
        r.setPlanEnd("2026-01-31");
        r.setDescription("任务描述示例");
        r.setRemark("/");
        ExcelHelper.write(response, "任务管理导入模板", "任务管理", TaskImportRow.class, List.of(r));
    }

    /**
     * 任务导入：Excel 解析在事务外；逐行校验、每行独立事务，单行失败只记行级错误，不整批回滚。
     * 编号匹配优先按「任务编号」（含软删查重，编号不可复用），未填编号按「任务名称 + 责任人」精确匹配；
     * 终态任务（DONE/CANCELLED）不允许覆盖；覆盖/新建成功后补归档。
     */
    public TaskImportResultVo importTasks(MultipartFile file, boolean overwrite) {
        List<IndexedRow<TaskImportRow>> rows = ExcelHelper.read(file, TaskImportRow.class);
        TaskImportResultVo result = new TaskImportResultVo();
        result.setTotal(rows.size());
        int year = LocalDate.now().getYear();

        for (IndexedRow<TaskImportRow> ir : rows) {
            TaskImportRow row = ir.getData();
            int rowNo = ir.getRowNo();
            String taskNo = trimToNull(row.getTaskNo());
            String name = trimToNull(row.getName());
            String ownerName = trimToNull(row.getOwnerName());
            String rawStart = trimToNull(row.getPlanStart());
            String rawEnd = trimToNull(row.getPlanEnd());
            String desc = trimToNull(row.getDescription());
            String remark = trimToNull(row.getRemark());
            String typeText = trimToNull(row.getTaskType());
            String priorityText = trimToNull(row.getPriority());
            if (taskNo == null && name == null && ownerName == null && rawStart == null && rawEnd == null
                    && desc == null && remark == null && typeText == null && priorityText == null) {
                continue; // 空白行忽略
            }
            if (name == null) {
                rowSkip(result, rowNo, "任务名称", "任务名称为空，已跳过");
                continue;
            }
            if (name.contains("示例")) {
                result.setSkipped(result.getSkipped() + 1);
                continue;
            }
            if (ownerName == null) {
                rowSkip(result, rowNo, "责任人", "责任人不能为空，已跳过");
                continue;
            }
            LocalDate planStart = null;
            if (rawStart != null) {
                planStart = parseDate(rawStart);
                if (planStart == null) {
                    rowSkip(result, rowNo, "计划开始", "日期格式无法识别：" + rawStart + "，已跳过");
                    continue;
                }
            }
            if (rawEnd == null) {
                rowSkip(result, rowNo, "计划结束", "计划结束日期不能为空，已跳过");
                continue;
            }
            LocalDate planEnd = parseDate(rawEnd);
            if (planEnd == null) {
                rowSkip(result, rowNo, "计划结束", "日期格式无法识别：" + rawEnd + "，已跳过");
                continue;
            }
            if (planStart != null && planEnd.isBefore(planStart)) {
                rowSkip(result, rowNo, "计划结束", "计划结束日期不能早于计划开始日期，已跳过");
                continue;
            }

            final String fTaskNo = taskNo;
            final String fName = name;
            final String fOwner = ownerName;
            final String fType = normalizeType(typeText);
            final String fPriority = normalizePriority(priorityText);
            final String fDesc = desc;
            final String fRemark = remark;
            final LocalDate fStart = planStart;
            final LocalDate fEnd = planEnd;
            final String errField = taskNo != null ? "任务编号" : "任务名称";
            try {
                TskTask[] saved = new TskTask[1];
                boolean created = Boolean.TRUE.equals(txTemplate.execute(status -> {
                    TskTask exists = null;
                    if (fTaskNo != null) {
                        List<TskTask> byNo = taskMapper.selectList(new LambdaQueryWrapper<TskTask>()
                                .eq(TskTask::getTaskNo, fTaskNo));
                        if (byNo.size() > 1) {
                            throw BizException.conflict("任务编号 " + fTaskNo + " 存在多条任务，无法确定覆盖对象");
                        }
                        if (byNo.size() == 1) {
                            exists = byNo.get(0);
                        } else if (taskMapper.countByNo(fTaskNo, -1L) > 0) {
                            // 只剩软删行：编号不可复用（D-H）
                            throw BizException.conflict("任务编号 " + fTaskNo + " 已存在（含已删除任务，编号不可复用）");
                        }
                    } else {
                        // 未填编号：按「任务名称 + 责任人」精确匹配；责任人为空已在前面拒绝，不再按名称单独匹配
                        List<TskTask> byName = taskMapper.selectList(new LambdaQueryWrapper<TskTask>()
                                .eq(TskTask::getName, fName).eq(TskTask::getOwnerName, fOwner));
                        if (byName.size() > 1) {
                            throw BizException.conflict("存在 " + byName.size() + " 条同名同责任人的任务，无法确定覆盖对象");
                        }
                        if (byName.size() == 1) {
                            exists = byName.get(0);
                        }
                    }
                    if (exists != null && TskConstants.isTerminal(exists.getStatus())) {
                        throw BizException.conflict("任务已" + TskConstants.statusLabel(exists.getStatus())
                                + "，不能覆盖，已跳过");
                    }
                    if (exists != null && !overwrite) {
                        throw BizException.conflict("已存在同名同任务，已跳过（可选覆盖导入）");
                    }
                    TskTask t = exists != null ? exists : new TskTask();
                    t.setName(fName);
                    t.setDescription(fDesc);
                    t.setTaskType(fType);
                    t.setPriority(fPriority);
                    t.setOwnerName(fOwner);
                    t.setPlanStart(fStart);
                    t.setPlanEnd(fEnd);
                    t.setRemark(fRemark);
                    if (exists == null) {
                        if (fTaskNo != null) {
                            if (taskMapper.countByNo(fTaskNo, -1L) > 0) {
                                throw BizException.conflict("任务编号 " + fTaskNo + " 已存在（含已删除任务，编号不可复用）");
                            }
                            t.setTaskNo(fTaskNo);
                        } else {
                            t.setTaskNo(nextTaskNo(year));
                        }
                        t.setStatus(TskConstants.STATUS_TODO);
                        t.setProgress(0);
                        taskMapper.insert(t);
                    } else {
                        RowGuard.updated(taskMapper.updateById(t), "任务已被他人修改，请刷新后重试");
                    }
                    saved[0] = t;
                    return exists == null;
                }));
                if (created) {
                    result.setCreated(result.getCreated() + 1);
                } else {
                    result.setUpdated(result.getUpdated() + 1);
                }
                // 覆盖成功补归档（新建一并归档，与单条新建/变更口径一致）；归档失败内部记 job_log 不阻断导入
                if (saved[0] != null) {
                    archiveTask(saved[0], "import");
                }
            } catch (BizException e) {
                rowSkip(result, rowNo, errField, e.getMessage());
            } catch (DuplicateKeyException e) {
                rowSkip(result, rowNo, "任务编号", "任务编号已存在（含已删除任务，编号不可复用）");
            } catch (Exception e) {
                log.warn("任务导入第 {} 行保存失败：{}", rowNo, e.getMessage());
                rowSkip(result, rowNo, "保存", "保存失败：" + e.getMessage());
            }
        }
        log.info("任务导入：总 {} 行，新增 {}，覆盖 {}，跳过 {}，失败明细 {} 条",
                result.getTotal(), result.getCreated(), result.getUpdated(),
                result.getSkipped(), result.getErrors().size());
        return result;
    }

    private static void rowSkip(TaskImportResultVo result, int rowNo, String field, String message) {
        result.addError(rowNo, field, message);
        result.setSkipped(result.getSkipped() + 1);
    }

    private static String trimToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    /** 任务完成门禁：必备交付物全部「已验收」才允许到 100% / 完成；上报与完成共用 */
    private void assertRequiredDeliverablesAccepted(Long taskId) {
        List<TskDeliverable> dels = listDeliverables(taskId);
        long missing = dels.stream()
                .filter(d -> d.getRequiredFlag() != null && d.getRequiredFlag() == 1
                        && !TskConstants.DEL_ACCEPTED.equals(d.getStatus()))
                .count();
        if (missing > 0) {
            throw BizException.conflict("还有 " + missing + " 项必备交付物未验收，不能完成任务");
        }
    }

    // ---------------------------------------------------------------- 归档

    private String archiveTask(TskTask t, String trigger) {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            EasyExcel.write(bos, TaskExportRow.class).sheet("任务管理").doWrite(buildRows(List.of(t)));
            String moduleCode = ModuleCode.TASK.getCode();
            int versionNo = archiveService.nextVersionNo(moduleCode, "tsk_task", t.getId());
            var result = archiveService.archive(new ArchiveCommand()
                    .setModuleCode(moduleCode)
                    .setObjectType("tsk_task")
                    .setObjectId(t.getId())
                    .setVersionNo(versionNo)
                    .setFileName(t.getTaskNo() + "_" + t.getName())
                    .setExt("xlsx")
                    .setContent(bos.toByteArray())
                    .setTriggerType(trigger));
            return result == null ? null : result.getFileName();
        } catch (Exception e) {
            log.warn("任务归档失败 id={} trigger={}：{}", t.getId(), trigger, e.getMessage());
            recordArchiveFailure(trigger, t.getId(), e);
            return null;
        }
    }

    private String archive(List<TaskExportRow> rows, String trigger) {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            EasyExcel.write(bos, TaskExportRow.class).sheet("任务管理").doWrite(rows);
            String moduleCode = ModuleCode.TASK.getCode();
            int versionNo = archiveService.nextVersionNo(moduleCode, "tsk_task_export", 0L);
            var result = archiveService.archive(new ArchiveCommand()
                    .setModuleCode(moduleCode)
                    .setObjectType("tsk_task_export")
                    .setObjectId(0L)
                    .setVersionNo(versionNo)
                    .setFileName("任务管理台账导出")
                    .setExt("xlsx")
                    .setContent(bos.toByteArray())
                    .setTriggerType(trigger));
            return result == null ? null : result.getFileName();
        } catch (Exception e) {
            log.warn("任务导出归档失败：{}", e.getMessage());
            recordArchiveFailure(trigger, 0L, e);
            return null;
        }
    }

    private void recordArchiveFailure(String trigger, Long taskId, Exception e) {
        try {
            jobLogService.recordFailure("task-archive", trigger,
                    "module=task objectType=tsk_task objectId=" + taskId
                            + " trigger=" + trigger + " error=" + e.getMessage());
        } catch (Exception logErr) {
            log.warn("写归档失败任务日志失败：{}", logErr.getMessage());
        }
    }

    private String auditSnapshot(TskTask t) {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("id", t.getId());
        m.put("taskNo", t.getTaskNo());
        m.put("name", t.getName());
        m.put("status", t.getStatus());
        m.put("progress", t.getProgress());
        m.put("ownerName", t.getOwnerName());
        m.put("planEnd", t.getPlanEnd() == null ? null : t.getPlanEnd().toString());
        m.put("actualEnd", t.getActualEnd() == null ? null : t.getActualEnd().toString());
        return JsonUtils.toJsonQuietly(m, 4000);
    }

    // ---------------------------------------------------------------- 编号

    public String nextTaskNo(int year) {
        long seq = seqService.next("tsk_task_no:" + year, LocalDate.of(year, 1, 1));
        return String.format("RW-%d-%03d", year, seq);
    }

    // ---------------------------------------------------------------- 转换与内部

    public TskTask getEntity(Long id) {
        TskTask t = taskMapper.selectById(id);
        if (t == null) {
            throw BizException.notFound("任务不存在或已删除");
        }
        return t;
    }

    private List<TskDeliverable> listDeliverables(Long taskId) {
        return deliverableMapper.selectList(new LambdaQueryWrapper<TskDeliverable>()
                .eq(TskDeliverable::getTaskId, taskId).orderByAsc(TskDeliverable::getId));
    }

    private List<TaskVo> toVos(List<TskTask> tasks, boolean withDetail) {
        if (tasks.isEmpty()) {
            return List.of();
        }
        List<Long> ids = tasks.stream().map(TskTask::getId).collect(Collectors.toList());
        Map<Long, List<TskDeliverable>> delMap = deliverableMapper.selectList(
                        new LambdaQueryWrapper<TskDeliverable>().in(TskDeliverable::getTaskId, ids))
                .stream().collect(Collectors.groupingBy(TskDeliverable::getTaskId));
        List<TaskVo> vos = new ArrayList<>();
        for (TskTask t : tasks) {
            List<TskDeliverable> dels = delMap.getOrDefault(t.getId(), List.of());
            List<ProgressVo> progress = withDetail ? toProgressVos(progressMapper.selectList(
                    new LambdaQueryWrapper<TskProgress>().eq(TskProgress::getTaskId, t.getId())
                            .orderByDesc(TskProgress::getId))) : null;
            vos.add(toVo(t, dels, progress, withDetail ? deliverableService.toVos(dels) : null));
        }
        return vos;
    }

    private TaskVo toVo(TskTask t, List<TskDeliverable> dels, List<ProgressVo> progress,
                        List<DeliverableVo> deliverableVos) {
        TaskVo vo = new TaskVo();
        vo.setId(t.getId());
        vo.setTaskNo(t.getTaskNo());
        vo.setName(t.getName());
        vo.setDescription(t.getDescription());
        vo.setTaskType(t.getTaskType());
        vo.setTaskTypeLabel(TskConstants.typeLabel(t.getTaskType()));
        vo.setPriority(t.getPriority());
        vo.setPriorityLabel(TskConstants.priorityLabel(t.getPriority()));
        vo.setOwnerUserId(t.getOwnerUserId());
        vo.setOwnerName(t.getOwnerName());
        vo.setCollaborators(t.getCollaborators());
        vo.setPlanStart(t.getPlanStart());
        vo.setPlanEnd(t.getPlanEnd());
        vo.setActualStart(t.getActualStart());
        vo.setActualEnd(t.getActualEnd());
        vo.setProgress(t.getProgress());
        vo.setStatus(t.getStatus());
        vo.setStatusLabel(TskConstants.statusLabel(t.getStatus()));
        vo.setOverdue(isOverdue(t));
        vo.setOverdueDays(overdueDays(t));
        vo.setProjectId(t.getProjectId());
        vo.setProjectName(t.getProjectName());
        vo.setEqpId(t.getEqpId());
        vo.setEqpName(t.getEqpName());
        vo.setItemId(t.getItemId());
        vo.setItemName(t.getItemName());
        vo.setResultSummary(t.getResultSummary());
        vo.setRemark(t.getRemark());
        vo.setCreatedAt(t.getCreatedAt());
        vo.setUpdatedAt(t.getUpdatedAt());
        long missing = dels.stream()
                .filter(d -> d.getRequiredFlag() != null && d.getRequiredFlag() == 1
                        && !TskConstants.DEL_ACCEPTED.equals(d.getStatus()))
                .count();
        vo.setDeliverableCount(dels.size());
        vo.setMissingCount((int) missing);
        vo.setProgressList(progress);
        vo.setDeliverables(deliverableVos);
        return vo;
    }

    private List<ProgressVo> toProgressVos(List<TskProgress> list) {
        List<ProgressVo> vos = new ArrayList<>();
        for (TskProgress p : list) {
            ProgressVo vo = new ProgressVo();
            vo.setId(p.getId());
            vo.setTaskId(p.getTaskId());
            vo.setProgress(p.getProgress());
            vo.setReportDate(p.getReportDate());
            vo.setNote(p.getNote());
            vo.setPhotoPaths(p.getPhotoPaths());
            vo.setSubmittedBy(p.getSubmittedBy());
            vo.setRollbackFlag(p.getRollbackFlag());
            vo.setRollbackReason(p.getRollbackReason());
            vo.setCreatedAt(p.getCreatedAt());
            vos.add(vo);
        }
        return vos;
    }

    private boolean isOverdue(TskTask t) {
        return t.getPlanEnd() != null && t.getPlanEnd().isBefore(LocalDate.now())
                && !TskConstants.isTerminal(t.getStatus());
    }

    private Long overdueDays(TskTask t) {
        if (t.getPlanEnd() == null || t.getPlanEnd().isBefore(LocalDate.now())) {
            if (t.getPlanEnd() == null) {
                return null;
            }
        }
        return ChronoUnit.DAYS.between(t.getPlanEnd(), LocalDate.now());
    }

    private void validate(TaskSaveRequest req) {
        if (!StringUtils.hasText(req.getName())) {
            throw BizException.param("任务名称不能为空");
        }
        if (!StringUtils.hasText(req.getOwnerName())) {
            throw BizException.param("责任人不能为空");
        }
        if (req.getPlanEnd() == null) {
            throw BizException.param("计划结束日期不能为空");
        }
        if (req.getPlanStart() != null && req.getPlanEnd().isBefore(req.getPlanStart())) {
            throw BizException.param("计划结束日期不能早于计划开始日期");
        }
    }

    private void apply(TskTask t, TaskSaveRequest req) {
        t.setName(req.getName().trim());
        t.setDescription(req.getDescription());
        t.setTaskType(TskConstants.typeOrDefault(req.getTaskType()));
        t.setPriority(TskConstants.priorityOrDefault(req.getPriority()));
        t.setOwnerUserId(req.getOwnerUserId());
        t.setOwnerName(req.getOwnerName() == null ? null : req.getOwnerName().trim());
        t.setCollaborators(req.getCollaborators());
        t.setPlanStart(req.getPlanStart());
        t.setPlanEnd(req.getPlanEnd());
        t.setProjectId(req.getProjectId());
        t.setProjectName(req.getProjectName());
        t.setEqpId(req.getEqpId());
        t.setEqpName(req.getEqpName());
        t.setItemId(req.getItemId());
        t.setItemName(req.getItemName());
        t.setResultSummary(req.getResultSummary());
        t.setRemark(req.getRemark());
    }

    private void saveDeliverables(Long taskId, List<TaskSaveRequest.DeliverableItem> items) {
        if (items == null || items.isEmpty()) {
            return;
        }
        for (TaskSaveRequest.DeliverableItem item : items) {
            if (item == null || !StringUtils.hasText(item.getName())) {
                continue;
            }
            TskDeliverable d = new TskDeliverable();
            d.setTaskId(taskId);
            d.setName(item.getName().trim());
            d.setDeliverableType(TskConstants.deliverableTypeOrDefault(item.getDeliverableType()));
            d.setRequiredFlag(item.getRequiredFlag() == null ? 0 : item.getRequiredFlag());
            d.setStatus(TskConstants.DEL_PENDING);
            d.setRemark(item.getRemark());
            deliverableMapper.insert(d);
        }
    }

    private List<TaskExportRow> buildRows(List<TskTask> tasks) {
        List<TaskExportRow> rows = new ArrayList<>();
        int no = 0;
        for (TskTask t : tasks) {
            TaskExportRow r = new TaskExportRow();
            r.setNo(++no);
            r.setTaskNo(t.getTaskNo());
            r.setName(t.getName());
            r.setTaskType(TskConstants.typeLabel(t.getTaskType()));
            r.setPriority(TskConstants.priorityLabel(t.getPriority()));
            r.setOwnerName(t.getOwnerName());
            r.setPlanStart(t.getPlanStart() == null ? "" : t.getPlanStart().format(DAY));
            r.setPlanEnd(t.getPlanEnd() == null ? "" : t.getPlanEnd().format(DAY));
            r.setProgress(t.getProgress());
            r.setStatus(TskConstants.statusLabel(t.getStatus()));
            r.setDescription(t.getDescription());
            r.setRemark(t.getRemark());
            rows.add(r);
        }
        return rows;
    }

    private LocalDate parseDate(String s) {
        if (!StringUtils.hasText(s)) {
            return null;
        }
        String v = s.trim().replace("/", "-").replace(".", "-")
                .replace("年", "-").replace("月", "-").replace("日", "");
        if (v.length() > 10 && v.charAt(10) == ' ') {
            v = v.substring(0, 10);
        }
        try {
            return LocalDate.parse(v);
        } catch (Exception e) {
            return null;
        }
    }

    private String normalizeType(String text) {
        if (!StringUtils.hasText(text)) {
            return TskConstants.TYPE_OTHER;
        }
        String s = text.trim();
        if (TskConstants.isType(s)) {
            return s;
        }
        for (Map.Entry<String, String> e : TskConstants.TASK_TYPES.entrySet()) {
            if (e.getValue().equals(s)) {
                return e.getKey();
            }
        }
        return TskConstants.TYPE_OTHER;
    }

    private String normalizePriority(String text) {
        if (!StringUtils.hasText(text)) {
            return TskConstants.PRIORITY_P2;
        }
        String s = text.trim();
        if (TskConstants.PRIORITIES.containsKey(s)) {
            return s;
        }
        String up = s.toUpperCase();
        if (up.contains("紧急") || up.contains("P0")) {
            return TskConstants.PRIORITY_P0;
        }
        if (up.contains("高") || up.contains("P1")) {
            return TskConstants.PRIORITY_P1;
        }
        if (up.contains("低") || up.contains("P3")) {
            return TskConstants.PRIORITY_P3;
        }
        return TskConstants.PRIORITY_P2;
    }
}
