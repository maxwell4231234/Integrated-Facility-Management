package com.company.pm.training.service;

import com.alibaba.excel.EasyExcel;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.archive.ArchiveCommand;
import com.company.pm.common.archive.ArchiveService;
import com.company.pm.common.audit.AuditContext;
import com.company.pm.common.base.ModuleCode;
import com.company.pm.common.base.RowGuard;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.excel.ExcelHelper;
import com.company.pm.common.security.UserContext;
import com.company.pm.common.seq.SeqService;
import com.company.pm.common.util.JsonUtils;
import com.company.pm.training.constant.TrnConstants;
import com.company.pm.training.dto.query.PlanQuery;
import com.company.pm.training.dto.query.PlanStat;
import com.company.pm.training.dto.request.PlanSaveRequest;
import com.company.pm.training.dto.vo.DashboardVo;
import com.company.pm.training.dto.vo.PlanVo;
import com.company.pm.training.entity.TrnPlan;
import com.company.pm.training.entity.TrnRecord;
import com.company.pm.training.excel.PlanExportRow;
import com.company.pm.training.mapper.TrnAttachMapper;
import com.company.pm.training.mapper.TrnPlanMapper;
import com.company.pm.training.mapper.TrnRecordMapper;
import com.company.pm.system.service.JobLogService;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 年度培训计划。
 *
 * 状态机：DRAFT 草稿 → PUBLISHED 已发布 → CLOSED 已关闭。
 * 「是否已实施」不看 status，看有没有实施记录（trn_record）。
 * 发布动作会触发版本归档（培训管理_<年度>年度培训计划_YYYYMMDD_01.xlsx）。
 */
@Service
public class TrnPlanService {

    private static final Logger log = LoggerFactory.getLogger(TrnPlanService.class);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final TrnPlanMapper planMapper;
    private final TrnRecordMapper recordMapper;
    private final TrnAttachMapper attachMapper;
    private final SeqService seqService;
    private final ArchiveService archiveService;
    private final JobLogService jobLogService;

    public TrnPlanService(TrnPlanMapper planMapper, TrnRecordMapper recordMapper,
                          TrnAttachMapper attachMapper, SeqService seqService,
                          ArchiveService archiveService, JobLogService jobLogService) {
        this.planMapper = planMapper;
        this.recordMapper = recordMapper;
        this.attachMapper = attachMapper;
        this.seqService = seqService;
        this.archiveService = archiveService;
        this.jobLogService = jobLogService;
    }

    // ---------------------------------------------------------------- 查询

    public PageResult<PlanVo> page(PlanQuery q) {
        int year = q.getYear() == null ? LocalDate.now().getYear() : q.getYear();
        Page<TrnPlan> p = planMapper.selectPage(q.toPage(), wrapper(q, year));
        return PageResult.of(toVos(p.getRecords(), year), p.getTotal(), p.getCurrent(), p.getSize());
    }

    /**
     * 导出用：不分页，上限 2000 条（保留既有上限，超出时在 export 响应头给出 X-Export-Truncated/X-Export-Total 提示）。
     */
    public List<TrnPlan> listAll(PlanQuery q, int year) {
        return planMapper.selectList(wrapper(q, year).last("LIMIT 2000"));
    }

    private LambdaQueryWrapper<TrnPlan> wrapper(PlanQuery q, int year) {
        LambdaQueryWrapper<TrnPlan> w = new LambdaQueryWrapper<>();
        w.eq(TrnPlan::getYear, year)
                .eq(q.getMonth() != null, TrnPlan::getPlanMonth, q.getMonth())
                .eq(StringUtils.hasText(q.getStatus()), TrnPlan::getStatus, q.getStatus())
                .eq(StringUtils.hasText(q.getForm()), TrnPlan::getForm, q.getForm());
        // 「已实施」的判定依据是子表有没有记录。这里用子查询而不是先把 id 全查出来再 IN，
        // 避免年度计划几百条时拼出超长 IN 列表；分页 total 也随之正确。
        if (q.getImplemented() != null) {
            String implementedIds = "SELECT plan_id FROM trn_record WHERE deleted = 0";
            if (q.getImplemented()) {
                w.inSql(TrnPlan::getId, implementedIds);
            } else {
                w.notInSql(TrnPlan::getId, implementedIds);
            }
        }
        if (StringUtils.hasText(q.getKeyword())) {
            String kw = q.getKeyword().trim();
            w.and(x -> x.like(TrnPlan::getTopic, kw)
                    .or().like(TrnPlan::getContent, kw)
                    .or().like(TrnPlan::getTrainer, kw)
                    .or().like(TrnPlan::getTarget, kw)
                    .or().like(TrnPlan::getPlanNo, kw));
        }
        w.orderByAsc(TrnPlan::getPlanMonth).orderByAsc(TrnPlan::getId);
        return w;
    }

    public TrnPlan getEntity(Long id) {
        TrnPlan p = planMapper.selectById(id);
        if (p == null) {
            throw BizException.notFound("培训计划不存在或已删除");
        }
        return p;
    }

    public PlanVo get(Long id) {
        TrnPlan p = getEntity(id);
        return toVos(List.of(p), p.getYear() == null ? LocalDate.now().getYear() : p.getYear()).get(0);
    }

    // ---------------------------------------------------------------- 写操作

    @Transactional
    public Long create(PlanSaveRequest req) {
        int year = req.getYear() == null ? LocalDate.now().getYear() : req.getYear();
        validate(req);
        TrnPlan plan = new TrnPlan();
        apply(plan, req, year, true);
        plan.setPlanNo(nextPlanNo(year));
        plan.setStatus(TrnConstants.STATUS_DRAFT);
        planMapper.insert(plan);
        AuditContext.setTargetId(plan.getId());
        return plan.getId();
    }

    @Transactional
    public void update(Long id, PlanSaveRequest req) {
        TrnPlan plan = getEntity(id);
        assertPlanEditable(plan);
        validate(req);
        AuditContext.setBefore(JsonUtils.toJsonQuietly(toVos(List.of(plan), plan.getYear()).get(0), 4000));
        AuditContext.setTargetId(id);
        int year = req.getYear() == null ? plan.getYear() : req.getYear();
        apply(plan, req, year, false);
        RowGuard.updated(planMapper.updateById(plan), "培训计划已被他人修改，请刷新后重试");
    }

    @Transactional
    public void delete(Long id) {
        TrnPlan plan = getEntity(id);
        if (TrnConstants.STATUS_CLOSED.equals(plan.getStatus())) {
            throw BizException.conflict("计划已关闭，不能删除");
        }
        if (TrnConstants.STATUS_PUBLISHED.equals(plan.getStatus())) {
            throw BizException.conflict("计划已发布，不能删除；请先撤回为草稿");
        }
        // 全量统计（不受当前用户数据范围影响）：受限用户也不能绕过「有记录不能删」
        long records = recordMapper.countByPlanAll(id);
        if (records > 0) {
            throw BizException.conflict("该计划已有 " + records + " 条实施记录，不能删除；请先删除实施记录");
        }
        AuditContext.setBefore(JsonUtils.toJsonQuietly(toVos(List.of(plan), plan.getYear()).get(0), 4000));
        AuditContext.setTargetId(id);
        // 计划级课件一并逻辑删除，避免孤儿附件
        attachMapper.delete(new LambdaQueryWrapper<com.company.pm.training.entity.TrnAttach>()
                .eq(com.company.pm.training.entity.TrnAttach::getPlanId, id));
        planMapper.deleteById(id);
    }

    /** 计划字段编辑门禁：只有草稿可改；已发布/已关闭状态只读 */
    private void assertPlanEditable(TrnPlan plan) {
        if (TrnConstants.STATUS_CLOSED.equals(plan.getStatus())) {
            throw BizException.conflict("计划已关闭，不能修改");
        }
        if (TrnConstants.STATUS_PUBLISHED.equals(plan.getStatus())) {
            throw BizException.conflict("计划已发布，不能修改；请先撤回为草稿");
        }
    }

    /**
     * 发布：状态置已发布，并归档当年全部计划为 xlsx。
     * 归档失败只记日志，不回滚发布（否则现场会因为磁盘问题发不出去）。
     */
    @Transactional
    public Map<String, Object> publish(Long id) {
        TrnPlan plan = getEntity(id);
        if (TrnConstants.STATUS_CLOSED.equals(plan.getStatus())) {
            throw BizException.conflict("计划已关闭，不能发布");
        }
        AuditContext.setBefore(JsonUtils.toJsonQuietly(toVos(List.of(plan), plan.getYear()).get(0), 4000));
        AuditContext.setTargetId(id);

        plan.setStatus(TrnConstants.STATUS_PUBLISHED);
        plan.setPublishedAt(LocalDateTime.now());
        plan.setPublishedBy(UserContext.userId());
        RowGuard.updated(planMapper.updateById(plan), "培训计划已被他人修改，请刷新后重试");

        String archived = archiveYear(plan.getYear(), "publish");
        Map<String, Object> ret = new HashMap<>();
        ret.put("status", plan.getStatus());
        ret.put("statusLabel", TrnConstants.statusLabel(plan.getStatus()));
        ret.put("archived", archived);
        return ret;
    }

    @Transactional
    public void close(Long id) {
        TrnPlan plan = getEntity(id);
        if (TrnConstants.STATUS_CLOSED.equals(plan.getStatus())) {
            throw BizException.conflict("计划已关闭");
        }
        if (!TrnConstants.STATUS_PUBLISHED.equals(plan.getStatus())) {
            throw BizException.conflict("只有已发布的计划才能关闭");
        }
        AuditContext.setBefore(JsonUtils.toJsonQuietly(toVos(List.of(plan), plan.getYear()).get(0), 4000));
        AuditContext.setTargetId(id);
        plan.setStatus(TrnConstants.STATUS_CLOSED);
        RowGuard.updated(planMapper.updateById(plan), "培训计划已被他人修改，请刷新后重试");
    }

    /** 撤回为草稿：已有实施记录的不允许撤回，否则历史记录会挂在草稿计划下 */
    @Transactional
    public void unpublish(Long id) {
        TrnPlan plan = getEntity(id);
        if (TrnConstants.STATUS_CLOSED.equals(plan.getStatus())) {
            throw BizException.conflict("计划已关闭，不能撤回为草稿");
        }
        if (!TrnConstants.STATUS_PUBLISHED.equals(plan.getStatus())) {
            throw BizException.conflict("只有已发布的计划才能撤回为草稿");
        }
        long records = recordMapper.countByPlanAll(id);
        if (records > 0) {
            throw BizException.conflict("该计划已有实施记录，不能撤回草稿");
        }
        AuditContext.setTargetId(id);
        plan.setStatus(TrnConstants.STATUS_DRAFT);
        plan.setPublishedAt(null);
        plan.setPublishedBy(null);
        // publishedAt/publishedBy 字段策略为 ALWAYS，updateById 会把 NULL 显式写回库
        RowGuard.updated(planMapper.updateById(plan), "培训计划已被他人修改，请刷新后重试");
    }

    // ---------------------------------------------------------------- 概览

    public DashboardVo dashboard(Integer year) {
        int y = TrnConstants.requireYear(year);
        List<TrnPlan> plans = planMapper.selectList(new LambdaQueryWrapper<TrnPlan>().eq(TrnPlan::getYear, y));
        Map<Long, PlanStat> stats = statMap(y);

        DashboardVo vo = new DashboardVo();
        vo.setYear(y);
        // 计划总数 = 该年度全部可见计划（含草稿/已发布/已关闭），与分页列表 total 同口径
        vo.setTotal(plans.size());

        int implemented = 0;
        int published = 0;
        int draft = 0;
        int closed = 0;
        int rateBase = 0;
        int rateDone = 0;
        double hours = 0;
        int attendee = 0;
        int[] monthTotal = new int[13];
        int[] monthDone = new int[13];

        for (TrnPlan p : plans) {
            String status = p.getStatus() == null ? "" : p.getStatus();
            switch (status) {
                case TrnConstants.STATUS_PUBLISHED -> published++;
                case TrnConstants.STATUS_DRAFT -> draft++;
                case TrnConstants.STATUS_CLOSED -> closed++;
                default -> {
                }
            }
            PlanStat st = stats.get(p.getId());
            boolean done = st != null && st.getCnt() != null && st.getCnt() > 0;
            if (done) {
                implemented++;
            }
            // 完成率只统计已发布计划：分母 = 已发布计划数（草稿/已关闭不计入），
            // 分子 = 其中已有实施记录的已发布计划数；参训人次同样只累计这批可见计划
            if (TrnConstants.STATUS_PUBLISHED.equals(status)) {
                rateBase++;
                if (done) {
                    rateDone++;
                }
            }
            if (st != null && st.getAttendeeTotal() != null) {
                attendee += st.getAttendeeTotal();
            }
            if (p.getHours() != null) {
                hours += p.getHours().doubleValue();
            }
            for (Integer m : TrnConstants.planMonths(p.getMonths(), p.getCycle(), p.getPlanMonth())) {
                if (m >= 1 && m <= 12) {
                    monthTotal[m]++;
                    if (done) {
                        monthDone[m]++;
                    }
                }
            }
        }

        vo.setPublished(published);
        vo.setDraft(draft);
        vo.setClosed(closed);
        vo.setImplemented(implemented);
        vo.setPending(plans.size() - implemented);
        vo.setTotalHours(Math.round(hours * 10) / 10.0);
        vo.setAttendeeTotal(attendee);
        vo.setRateDone(rateDone);
        vo.setRateBase(rateBase);
        vo.setRateLabel(rateBase == 0 ? "-" : Math.round(rateDone * 100.0 / rateBase) + "%");

        for (int m = 1; m <= 12; m++) {
            vo.getMonthly().add(new DashboardVo.MonthCount(m, monthTotal[m], monthDone[m]));
        }

        // 本月应培训：仅当查询年度 = 当前年度时有意义；条件 = 已发布 + 计划含当前月 + 尚无实施记录
        int curYear = LocalDate.now().getYear();
        int thisMonth = LocalDate.now().getMonthValue();
        List<TrnPlan> due = new ArrayList<>();
        if (y == curYear) {
            due = plans.stream()
                    .filter(p -> TrnConstants.STATUS_PUBLISHED.equals(p.getStatus()))
                    .filter(p -> TrnConstants.planMonths(p.getMonths(), p.getCycle(), p.getPlanMonth())
                            .contains(thisMonth))
                    .filter(p -> {
                        PlanStat st = stats.get(p.getId());
                        return st == null || st.getCnt() == null || st.getCnt() == 0;
                    })
                    .collect(Collectors.toList());
        }
        vo.setMonthDue(toVos(due, y));
        return vo;
    }

    // ---------------------------------------------------------------- 导出 / 模板

    /**
     * 导出：上限 2000 条（历史约定保留，不静默截断而不告知）。
     * 当命中总数超过 2000 时，响应头返回 {@code X-Export-Truncated: true} 与
     * {@code X-Export-Total: <实际总数>}，调用方可提示缩小年度/筛选范围后重导。
     */
    public void export(PlanQuery q, HttpServletResponse response) {
        int year = q.getYear() == null ? LocalDate.now().getYear() : q.getYear();
        List<TrnPlan> list = listAll(q, year);
        long total = planMapper.selectCount(wrapper(q, year));
        if (total > list.size()) {
            response.setHeader("X-Export-Truncated", "true");
            response.setHeader("X-Export-Total", String.valueOf(total));
            response.setHeader("Access-Control-Expose-Headers",
                    "Content-Disposition, X-Export-Truncated, X-Export-Total");
        }
        List<PlanExportRow> rows = buildRows(list, year);
        ExcelHelper.write(response, year + "年度培训计划", "年度培训计划", PlanExportRow.class, rows);
        try {
            archive(year, rows, "export");
        } catch (Exception e) {
            log.warn("培训计划导出归档失败 year={}：{}", year, e.getMessage());
        }
    }

    public void template(HttpServletResponse response) {
        PlanExportRow r = new PlanExportRow();
        r.setNo(1);
        r.setPlanNo("（留空自动生成）");
        r.setMonth("3、9 月");
        r.setTopic("消防器材使用与初期火灾处置（示例行，导入前请删除）");
        r.setForm("现场实操");
        r.setTarget("全体工程人员");
        r.setTrainer("安保部 李工");
        r.setContent("灭火器分类与适用场景、消火栓操作、疏散引导要点");
        r.setImplStatus("未实施");
        r.setRecordCount(0);
        r.setAttendeeTotal(0);
        r.setLastDate("-");
        r.setStatus("草稿");
        r.setRemark("/");
        ExcelHelper.write(response, "年度培训计划导入模板", "年度培训计划", PlanExportRow.class, List.of(r));
    }

    public List<PlanExportRow> buildRows(List<TrnPlan> plans, int year) {
        Map<Long, PlanStat> stats = statMap(year);
        List<PlanExportRow> rows = new ArrayList<>();
        int no = 0;
        for (TrnPlan p : plans) {
            PlanStat st = stats.get(p.getId());
            int cnt = st == null || st.getCnt() == null ? 0 : st.getCnt();
            PlanExportRow r = new PlanExportRow();
            r.setNo(++no);
            r.setPlanNo(p.getPlanNo());
            r.setMonth(TrnConstants.monthsLabel(
                    TrnConstants.planMonths(p.getMonths(), p.getCycle(), p.getPlanMonth())));
            r.setTopic(p.getTopic());
            r.setForm(TrnConstants.formLabel(p.getForm()));
            r.setTarget(p.getTarget());
            r.setTrainer(p.getTrainer());
            r.setContent(p.getContent());
            r.setImplStatus(cnt > 0 ? "已实施" : "未实施");
            r.setRecordCount(cnt);
            r.setAttendeeTotal(st == null || st.getAttendeeTotal() == null ? 0 : st.getAttendeeTotal());
            r.setLastDate(st == null || st.getLastDate() == null ? "-" : st.getLastDate().format(DAY));
            r.setStatus(TrnConstants.statusLabel(p.getStatus()));
            r.setRemark(StringUtils.hasText(p.getRemark()) ? p.getRemark() : "/");
            rows.add(r);
        }
        return rows;
    }

    private String archiveYear(Integer year, String trigger) {
        try {
            int y = year == null ? LocalDate.now().getYear() : year;
            List<PlanExportRow> rows = buildRows(
                    planMapper.selectList(new LambdaQueryWrapper<TrnPlan>()
                            .eq(TrnPlan::getYear, y).orderByAsc(TrnPlan::getPlanMonth)), y);
            return archive(y, rows, trigger);
        } catch (Exception e) {
            log.warn("培训计划归档失败 year={}：{}", year, e.getMessage());
            try {
                jobLogService.recordFailure("training-archive", trigger,
                        "module=training objectType=trn_plan objectId=" + year
                                + " trigger=" + trigger + " error=" + e.getMessage());
            } catch (Exception logErr) {
                log.warn("写归档失败任务日志失败：{}", logErr.getMessage());
            }
            return null;
        }
    }

    private String archive(int year, List<PlanExportRow> rows, String trigger) {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        EasyExcel.write(bos, PlanExportRow.class).sheet("年度培训计划").doWrite(rows);
        var result = archiveService.archive(new ArchiveCommand()
                .setModuleCode(ModuleCode.TRAINING.getCode())
                .setObjectType("trn_plan")
                .setObjectId((long) year)
                .setVersionNo(1)
                .setFileName(year + "年度培训计划")
                .setExt("xlsx")
                .setContent(bos.toByteArray())
                .setTriggerType(trigger));
        return result == null ? null : result.getFileName();
    }

    // ---------------------------------------------------------------- 内部

    private void validate(PlanSaveRequest req) {
        if (!StringUtils.hasText(req.getTopic())) {
            throw BizException.param("培训主题不能为空");
        }
        if (req.getPlanMonth() != null && (req.getPlanMonth() < 1 || req.getPlanMonth() > 12)) {
            throw BizException.param("计划月份必须在 1-12 之间");
        }
        if (req.getHours() != null && req.getHours().compareTo(BigDecimal.ZERO) < 0) {
            throw BizException.param("计划课时不能为负数");
        }
        if (StringUtils.hasText(req.getForm()) && !TrnConstants.isForm(req.getForm())) {
            throw BizException.param("培训形式不合法");
        }
    }

    /**
     * 入参落库。创建时缺失字段套默认值（课时 1、形式集中授课、月份按 planMonth/cycle 推导）；
     * 更新时 req 为 null 的字段保留库里原值，不再被默认值悄悄覆盖。
     */
    private void apply(TrnPlan plan, PlanSaveRequest req, int year, boolean creating) {
        plan.setYear(year);
        plan.setTopic(req.getTopic().trim());
        if (creating || req.getContent() != null) {
            plan.setContent(req.getContent());
        }
        if (creating || req.getTrainer() != null) {
            plan.setTrainer(req.getTrainer());
        }
        if (creating || req.getTarget() != null) {
            plan.setTarget(req.getTarget());
        }
        if (creating || req.getRemark() != null) {
            plan.setRemark(req.getRemark());
        }
        // 培训月份：显式传了多选就用多选；更新时完全没传（null）保留原排期；
        // 创建时没传退回 planMonth；再没有则尝试按周期+起始月推导，推不出来报 1001（不再默认落 1 月）
        List<Integer> months;
        if (!creating && req.getMonths() == null && req.getPlanMonth() == null) {
            months = new ArrayList<>(TrnConstants.planMonths(plan.getMonths(), plan.getCycle(), plan.getPlanMonth()));
        } else {
            months = TrnConstants.normMonths(req.getMonths());
            if (months.isEmpty() && req.getPlanMonth() != null) {
                months = List.of(TrnConstants.clampMonth(req.getPlanMonth()));
            }
            if (months.isEmpty()) {
                String cycle = StringUtils.hasText(req.getCycle()) ? req.getCycle() : plan.getCycle();
                if (StringUtils.hasText(cycle) && TrnConstants.isCycle(cycle)) {
                    Integer anchor = req.getPlanMonth() != null ? req.getPlanMonth() : plan.getPlanMonth();
                    months = new ArrayList<>(TrnConstants.monthsOf(cycle, anchor));
                }
            }
            if (months.isEmpty()) {
                throw BizException.param("请至少选择一个培训月份");
            }
        }
        plan.setMonths(TrnConstants.joinMonths(months));
        plan.setPlanMonth(months.get(0));
        if (StringUtils.hasText(req.getCycle())) {
            plan.setCycle(TrnConstants.cycleOrDefault(req.getCycle()));
        } else if (creating) {
            plan.setCycle(TrnConstants.cycleOrDefault(plan.getCycle()));
        }
        if (creating) {
            plan.setHours(req.getHours() == null ? BigDecimal.ONE : req.getHours());
        } else if (req.getHours() != null) {
            plan.setHours(req.getHours());
        }
        if (StringUtils.hasText(req.getForm())) {
            plan.setForm(TrnConstants.isForm(req.getForm()) ? req.getForm() : TrnConstants.FORM_CENTER);
        } else if (creating || !StringUtils.hasText(plan.getForm())) {
            plan.setForm(TrnConstants.FORM_CENTER);
        }
    }

    /** 编号：TRN-2026-001。key 带年份且固定取 1 月 1 日，保证按年递增不跨日重置 */
    public String nextPlanNo(int year) {
        long seq = seqService.next("trn_plan_no:" + year, LocalDate.of(year, 1, 1));
        return String.format("TRN-%d-%03d", year, seq);
    }

    private Map<Long, PlanStat> statMap(int year) {
        Map<Long, PlanStat> map = new HashMap<>();
        for (PlanStat s : recordMapper.selectPlanStats(year)) {
            map.put(s.getPlanId(), s);
        }
        return map;
    }

    public List<PlanVo> toVos(List<TrnPlan> plans, int year) {
        if (plans.isEmpty()) {
            return List.of();
        }
        Map<Long, PlanStat> stats = statMap(year);
        Map<Long, Integer> attachCounts = new HashMap<>();
        for (PlanStat s : attachMapper.selectPlanAttachCounts(year)) {
            attachCounts.put(s.getPlanId(), s.getCnt() == null ? 0 : s.getCnt());
        }
        List<PlanVo> vos = new ArrayList<>();
        for (TrnPlan p : plans) {
            PlanStat st = stats.get(p.getId());
            int cnt = st == null || st.getCnt() == null ? 0 : st.getCnt();
            PlanVo vo = new PlanVo();
            vo.setId(p.getId());
            vo.setPlanNo(p.getPlanNo());
            vo.setYear(p.getYear());
            vo.setTopic(p.getTopic());
            vo.setContent(p.getContent());
            vo.setTrainer(p.getTrainer());
            vo.setTarget(p.getTarget());
            vo.setPlanMonth(p.getPlanMonth());
            vo.setPlanMonthLabel(TrnConstants.monthLabel(p.getPlanMonth()));
            List<Integer> months = TrnConstants.planMonths(p.getMonths(), p.getCycle(), p.getPlanMonth());
            vo.setMonths(months);
            vo.setMonthsLabel(TrnConstants.monthsLabel(months));
            vo.setCycle(TrnConstants.cycleOrDefault(p.getCycle()));
            vo.setCycleLabel(TrnConstants.cycleLabel(vo.getCycle()));
            vo.setHours(p.getHours());
            vo.setForm(p.getForm());
            vo.setFormLabel(TrnConstants.formLabel(p.getForm()));
            vo.setStatus(p.getStatus());
            vo.setStatusLabel(TrnConstants.statusLabel(p.getStatus()));
            vo.setPublishedAt(p.getPublishedAt());
            vo.setRemark(p.getRemark());
            vo.setCreatedAt(p.getCreatedAt());
            vo.setRecordCount(cnt);
            vo.setImplemented(cnt > 0);
            vo.setLastDate(st == null ? null : st.getLastDate());
            vo.setAttendeeTotal(st == null || st.getAttendeeTotal() == null ? 0 : st.getAttendeeTotal());
            vo.setAttachCount(attachCounts.getOrDefault(p.getId(), 0));
            vos.add(vo);
        }
        return vos;
    }

    /** 计划主题变更时同步记录里的冗余展示字段用不到，这里只提供一致性检查 */
    public boolean sameYear(Long planId, int year) {
        TrnPlan p = planMapper.selectById(planId);
        return p != null && Objects.equals(p.getYear(), year);
    }
}
