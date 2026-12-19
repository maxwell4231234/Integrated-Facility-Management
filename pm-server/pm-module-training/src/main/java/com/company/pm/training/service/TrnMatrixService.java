package com.company.pm.training.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.base.RowGuard;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.security.LoginUser;
import com.company.pm.common.security.UserContext;
import com.company.pm.training.constant.TrnConstants;
import com.company.pm.training.dto.request.PlanMonthStatusRequest;
import com.company.pm.training.dto.vo.PlanMatrixVo;
import com.company.pm.training.dto.vo.PlanVo;
import com.company.pm.training.entity.TrnPlan;
import com.company.pm.training.entity.TrnPlanStatus;
import com.company.pm.training.mapper.TrnPlanMapper;
import com.company.pm.training.mapper.TrnPlanStatusMapper;
import com.company.pm.training.mapper.TrnRecordMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * 年度培训计划矩阵（主题 × 12 月）。
 *
 * <p>「哪几个月有培训」= 周期推出来的月份 ∪ 人工手工加排的月份。
 * 也就是说，同一个培训课程既可以被周期铺到多个月（季度 3/6/9/12），
 * 也可以在矩阵里点某个空格子单独加排一个月，两者叠加。
 *
 * <p>格子状态的口径，三条规则按顺序判定：
 * <ol>
 *   <li>该计划该月<b>人工设置过</b>状态 → 以人工为准（矩阵里点格改的就是这个）；</li>
 *   <li>该月已有实施记录（trn_record.actual_date 落在该月）→ 完成；</li>
 *   <li>否则按时间推：月份已过 → 逾期；未到 → 待开始。</li>
 * </ol>
 * 这样历史数据不用补录状态，矩阵一打开就是合理的；人工只用来纠正个别格子。
 */
@Service
public class TrnMatrixService {

    private final TrnPlanMapper planMapper;
    private final TrnRecordMapper recordMapper;
    private final TrnPlanStatusMapper statusMapper;
    private final TrnPlanService planService;

    public TrnMatrixService(TrnPlanMapper planMapper, TrnRecordMapper recordMapper,
                            TrnPlanStatusMapper statusMapper, TrnPlanService planService) {
        this.planMapper = planMapper;
        this.recordMapper = recordMapper;
        this.statusMapper = statusMapper;
        this.planService = planService;
    }

    // ---------------------------------------------------------------- 查询

    public PlanMatrixVo matrix(Integer year, String keyword) {
        int y = year == null ? LocalDate.now().getYear() : year;
        List<TrnPlan> plans = listPlans(y, keyword);

        // 一次查全：实施次数、(计划×月) 人工状态，避免每格一次 SQL
        Map<Long, Map<Integer, Integer>> recordCounts = loadRecordCounts(y);
        Map<Long, Map<Integer, String>> manual = loadManual(y);
        // 台账那几列（实施次数 / 最近实施 / 课件数 / 参训人次）复用既有计算，不重复写 SQL
        Map<Long, PlanVo> ledger = new HashMap<>();
        for (PlanVo v : planService.toVos(plans, y)) {
            ledger.put(v.getId(), v);
        }

        PlanMatrixVo vo = new PlanMatrixVo();
        vo.setYear(y);
        for (int m = 1; m <= 12; m++) {
            PlanMatrixVo.MonthVo mv = new PlanMatrixVo.MonthVo();
            mv.setMonth(m);
            mv.setTotal(0);
            mv.setDone(0);
            mv.setPending(0);
            mv.setOverdue(0);
            vo.getMonths().add(mv);
        }

        int total = 0;
        int done = 0;
        int pending = 0;
        int overdue = 0;

        for (TrnPlan p : plans) {
            String cycle = TrnConstants.cycleOrDefault(p.getCycle());
            // 排期以 plan.months 为准（可多个月，如 3、9 月），老数据回退到周期+起始月
            List<Integer> baseMonths = TrnConstants.planMonths(p.getMonths(), p.getCycle(), p.getPlanMonth());
            Map<Integer, Integer> recOfPlan = recordCounts.getOrDefault(p.getId(), Map.of());
            Map<Integer, String> manualOfPlan = manual.getOrDefault(p.getId(), Map.of());
            // 再并上历史上手工改过状态的月份（含改动前遗留的数据）
            Set<Integer> scheduled = new TreeSet<>(baseMonths);
            scheduled.addAll(manualOfPlan.keySet());

            PlanMatrixVo.RowVo row = new PlanMatrixVo.RowVo();
            row.setId(p.getId());
            row.setPlanNo(p.getPlanNo());
            row.setTopic(p.getTopic());
            row.setContent(p.getContent());
            row.setTarget(p.getTarget());
            row.setTrainer(p.getTrainer());
            row.setPlanMonth(p.getPlanMonth());
            row.setMonths(new ArrayList<>(baseMonths));
            row.setMonthsLabel(TrnConstants.monthsLabel(baseMonths));
            row.setHours(p.getHours());
            row.setCycle(cycle);
            row.setCycleLabel(TrnConstants.cycleLabel(cycle));
            row.setForm(p.getForm());
            row.setFormLabel(TrnConstants.formLabel(p.getForm()));
            row.setStatus(p.getStatus());
            row.setStatusLabel(TrnConstants.statusLabel(p.getStatus()));
            row.setStartLabel(p.getPlanMonth() == null ? "" : p.getPlanMonth() + " 月起");
            PlanVo led = ledger.get(p.getId());
            if (led != null) {
                row.setRecordCount(led.getRecordCount());
                row.setImplemented(led.getImplemented());
                row.setLastDate(led.getLastDate());
                row.setAttendeeTotal(led.getAttendeeTotal());
                row.setAttachCount(led.getAttachCount());
            }

            int rowDone = 0;
            for (int m = 1; m <= 12; m++) {
                PlanMatrixVo.CellVo cell = new PlanMatrixVo.CellVo();
                cell.setMonth(m);
                boolean hit = scheduled.contains(m);
                cell.setHit(hit);
                if (!hit) {
                    cell.setAdded(false);
                    cell.setStatus("");
                    cell.setStatusLabel("");
                    cell.setManual(false);
                    cell.setRecordCount(0);
                    row.getCells().add(cell);
                    continue;
                }
                int cnt = recOfPlan.getOrDefault(m, 0);
                String manualStatus = manualOfPlan.get(m);
                boolean isManual = manualStatus != null;
                String status = isManual ? manualStatus : derive(y, m, cnt);

                cell.setAdded(isManual && !baseMonths.contains(m));
                cell.setStatus(status);
                cell.setStatusLabel(TrnConstants.trackLabel(status));
                cell.setManual(isManual);
                cell.setRecordCount(cnt);
                row.getCells().add(cell);

                PlanMatrixVo.MonthVo mv = vo.getMonths().get(m - 1);
                mv.setTotal(mv.getTotal() + 1);
                total++;
                switch (status) {
                    case TrnConstants.TRACK_DONE -> {
                        rowDone++;
                        done++;
                        mv.setDone(mv.getDone() + 1);
                    }
                    case TrnConstants.TRACK_OVERDUE -> {
                        overdue++;
                        mv.setOverdue(mv.getOverdue() + 1);
                    }
                    default -> {
                        pending++;
                        mv.setPending(mv.getPending() + 1);
                    }
                }
            }
            row.setDoneCount(rowDone);
            row.setTotalCount(scheduled.size());
            row.setRateLabel(rate(rowDone, scheduled.size()));
            vo.getRows().add(row);
        }

        vo.setTotal(total);
        vo.setDone(done);
        vo.setPending(pending);
        vo.setOverdue(overdue);
        vo.setRateLabel(rate(done, total));
        return vo;
    }

    /**
     * 自动推导格子状态：有实施记录=完成；计划月份已过=逾期；否则待开始。
     * 年度计划看整年：去年的计划全部视为「已过」。
     */
    /** 月份入参严格校验 1-12：不再静默 clamp，非法值直接 1001 且不产生任何写入 */
    private static int requireMonth(Integer month) {
        if (month == null || month < 1 || month > 12) {
            throw BizException.param("月份不合法：" + month + "（应为 1-12）");
        }
        return month;
    }

    private String derive(int year, int month, int recordCount) {
        if (recordCount > 0) {
            return TrnConstants.TRACK_DONE;
        }
        LocalDate today = LocalDate.now();
        boolean passed = year < today.getYear()
                || (year == today.getYear() && month < today.getMonthValue());
        return passed ? TrnConstants.TRACK_OVERDUE : TrnConstants.TRACK_PENDING;
    }

    private String rate(int done, int total) {
        if (total <= 0) {
            return "-";
        }
        BigDecimal v = BigDecimal.valueOf(done).multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(total), 1, RoundingMode.HALF_UP);
        return v.toPlainString() + "%";
    }

    private List<TrnPlan> listPlans(int year, String keyword) {
        LambdaQueryWrapper<TrnPlan> w = new LambdaQueryWrapper<>();
        w.eq(TrnPlan::getYear, year);
        if (StringUtils.hasText(keyword)) {
            String kw = keyword.trim();
            w.and(x -> x.like(TrnPlan::getTopic, kw)
                    .or().like(TrnPlan::getTrainer, kw)
                    .or().like(TrnPlan::getTarget, kw)
                    .or().like(TrnPlan::getPlanNo, kw));
        }
        w.orderByAsc(TrnPlan::getPlanMonth).orderByAsc(TrnPlan::getId);
        return planMapper.selectList(w);
    }

    private Map<Long, Map<Integer, Integer>> loadRecordCounts(int year) {
        Map<Long, Map<Integer, Integer>> map = new HashMap<>();
        for (TrnRecordMapper.PlanMonthCount c : recordMapper.selectMonthCounts(year)) {
            if (c.getPlanId() == null || c.getMonth() == null) {
                continue;
            }
            map.computeIfAbsent(c.getPlanId(), k -> new HashMap<>())
                    .merge(c.getMonth(), c.getCnt() == null ? 0 : c.getCnt(), Integer::sum);
        }
        return map;
    }

    private Map<Long, Map<Integer, String>> loadManual(int year) {
        Map<Long, Map<Integer, String>> map = new HashMap<>();
        for (TrnPlanStatus s : statusMapper.listByYear(year)) {
            map.computeIfAbsent(s.getPlanId(), k -> new HashMap<>())
                    .put(s.getMonth(), s.getStatus());
        }
        return map;
    }

    // ---------------------------------------------------------------- 写状态

    /** 控制器入口：按 id 取计划再落状态，返回给前端的回执（plan.months 与状态表同事务） */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> updateMonthStatus(Long planId, PlanMonthStatusRequest req) {
        TrnPlan plan = planMapper.selectById(planId);
        if (plan == null) {
            throw BizException.notFound("培训计划不存在或已删除");
        }
        if (TrnConstants.STATUS_CLOSED.equals(plan.getStatus())) {
            throw BizException.conflict("计划已关闭，不能调整月度状态");
        }
        int m = requireMonth(req.getMonth());
        String applied = setMonthStatus(plan, m, req.getStatus(), req.getRemark());
        Map<String, Object> data = new HashMap<>();
        data.put("planId", planId);
        data.put("month", m);
        data.put("status", applied == null ? "" : applied);
        data.put("statusLabel", applied == null ? "自动" : TrnConstants.trackLabel(applied));
        data.put("manual", applied != null);
        return data;
    }

    /**
     * 设置某计划某月的状态。
     *
     * <p>状态非空时，<b>这个月就被排上了</b>——若该月还不在计划的培训月份里，会顺手写进
     * {@code trn_plan.months}，所以矩阵里点空格子选「待开始」就是往计划里加排一个月，
     * 同一课程可以排多个月。
     * status 传空表示「恢复自动」：只删人工状态，排期本身不变。
     *
     * @return 设置后的状态（恢复自动时返回 null）
     */
    @Transactional(rollbackFor = Exception.class)
    public String setMonthStatus(TrnPlan plan, Integer month, String status, String remark) {
        int m = requireMonth(month);
        TrnPlanStatus exist = statusMapper.findOneRaw(plan.getId(), m);
        boolean clear = !StringUtils.hasText(status);
        if (clear) {
            // 物理删：逻辑删的行会一直占着 (plan_id, month) 唯一键，之后同月再设置就撞键
            statusMapper.hardDelete(plan.getId(), m);
            return null;
        }
        if (!TrnConstants.isTrack(status)) {
            throw BizException.param("状态只能是 DONE / PENDING / OVERDUE");
        }
        if (TrnConstants.STATUS_CLOSED.equals(plan.getStatus())) {
            throw com.company.pm.common.exception.BizException.conflict("计划已关闭，不能调整月度状态");
        }
        if (TrnConstants.STATUS_PUBLISHED.equals(plan.getStatus())
                && !TrnConstants.planMonths(plan.getMonths(), plan.getCycle(), plan.getPlanMonth()).contains(m)) {
            throw com.company.pm.common.exception.BizException.conflict("计划已发布，不能再加排培训月份；请先撤回为草稿");
        }
        // 该月还没排上 -> 写进计划的培训月份（同一课程可以有多个月）
        List<Integer> months = new ArrayList<>(
                TrnConstants.planMonths(plan.getMonths(), plan.getCycle(), plan.getPlanMonth()));
        if (!months.contains(m)) {
            months.add(m);
            months = TrnConstants.normMonths(months);
            plan.setMonths(TrnConstants.joinMonths(months));
            plan.setPlanMonth(months.get(0));
            RowGuard.updated(planMapper.updateById(plan), "培训计划已被他人修改，请刷新后重试");
        }
        if (exist == null) {
            TrnPlanStatus row = new TrnPlanStatus();
            row.setPlanId(plan.getId());
            row.setMonth(m);
            row.setStatus(status);
            row.setRemark(remark);
            statusMapper.insert(row);
        } else {
            // 已存在（含历史软删残留）→ 改值并把 deleted 归零
            LoginUser user = UserContext.get();
            statusMapper.reviveAndUpdate(plan.getId(), m, status, remark,
                    user == null ? null : user.getId());
        }
        return status;
    }

    /**
     * 把某个月从计划的培训月份里摘掉（矩阵里「取消该月」）。
     * 至少保留一个月，否则这条计划就彻底没有排期了。
     */
    @Transactional(rollbackFor = Exception.class)
    public void removeMonth(Long planId, Integer month) {
        TrnPlan plan = planMapper.selectById(planId);
        if (plan == null) {
            throw BizException.notFound("培训计划不存在或已删除");
        }
        if (TrnConstants.STATUS_CLOSED.equals(plan.getStatus())) {
            throw BizException.conflict("计划已关闭，不能取消培训月份");
        }
        if (TrnConstants.STATUS_PUBLISHED.equals(plan.getStatus())) {
            throw BizException.conflict("计划已发布，不能取消培训月份；请先撤回为草稿");
        }
        int m = requireMonth(month);
        List<Integer> months = new ArrayList<>(
                TrnConstants.planMonths(plan.getMonths(), plan.getCycle(), plan.getPlanMonth()));
        if (!months.contains(m)) {
            return;
        }
        if (months.size() <= 1) {
            throw BizException.param("至少要保留一个培训月份，想整条停掉请关闭计划");
        }
        months.remove(Integer.valueOf(m));
        plan.setMonths(TrnConstants.joinMonths(months));
        plan.setPlanMonth(months.get(0));
        RowGuard.updated(planMapper.updateById(plan), "培训计划已被他人修改，请刷新后重试");
        statusMapper.hardDelete(planId, m);
    }
}
