package com.company.pm.energy.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.excel.ExcelHelper;
import com.company.pm.common.exception.BizException;
import com.company.pm.energy.constant.EnmConstants;
import com.company.pm.energy.dto.vo.EnergyAnalysisVo;
import com.company.pm.energy.entity.EnmBudget;
import com.company.pm.energy.entity.EnmRecord;
import com.company.pm.energy.excel.SummaryExportRow;
import com.company.pm.energy.mapper.EnmBudgetMapper;
import com.company.pm.energy.mapper.EnmRecordMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 能源看板聚合与年度汇总导出。
 *
 * <p>口径（详见 docs/能源管理模块-需求方案.md 3.3）：
 * <ul>
 *   <li>YTD 月数 M：往年 = 12，当前年 = 当前月，未来年 = 0。</li>
 *   <li>年度预算执行率（YTD）= YTD 实际 ÷ YTD 预算；全年预算完成度 = YTD 实际 ÷ 全年预算。</li>
 *   <li>年同比 = 本年 YTD vs 上年同期 YTD。</li>
 *   <li>月度环比：1 月对上一年 12 月；同比：对上年同月。</li>
 *   <li>基期为 0 或缺数据 → null；用量不跨能源类型合计，只合计金额。</li>
 * </ul>
 */
@Service
public class EnergyAnalysisService {

    private final EnmRecordMapper recordMapper;
    private final EnmBudgetMapper budgetMapper;

    public EnergyAnalysisService(EnmRecordMapper recordMapper, EnmBudgetMapper budgetMapper) {
        this.recordMapper = recordMapper;
        this.budgetMapper = budgetMapper;
    }

    public EnergyAnalysisVo analyze(Integer yearParam, Integer monthParam, String energyTypeParam) {
        int year = EnergyMath.resolveYear(yearParam);
        int month = EnergyMath.resolveMonth(monthParam);
        String energyType = null;
        if (StringUtils.hasText(energyTypeParam)) {
            energyType = EnmConstants.normalizeType(energyTypeParam);
            if (energyType == null) {
                throw BizException.param("能源类型不合法：" + energyTypeParam);
            }
        }
        LocalDate today = LocalDate.now();
        int curYear = today.getYear();
        int curMonth = today.getMonthValue();
        int ytdMonths = year < curYear ? 12 : (year == curYear ? Math.min(curMonth, 12) : 0);

        // 记录取本年 + 上年（同比/跨年环比）；预算取本年 + 上年（1 月达成率环比要去年 12 月预算）
        List<EnmRecord> records = recordMapper.selectList(new LambdaQueryWrapper<EnmRecord>()
                .in(EnmRecord::getYear, List.of(year - 1, year)));
        List<EnmBudget> budgets = budgetMapper.selectList(new LambdaQueryWrapper<EnmBudget>()
                .in(EnmBudget::getYear, List.of(year - 1, year)));

        Map<String, EnmRecord> recMap = new HashMap<>();
        for (EnmRecord r : records) {
            recMap.put(recKey(r.getYear(), r.getEnergyType(), r.getMonth()), r);
        }
        Map<String, BigDecimal> budMap = new HashMap<>();
        for (EnmBudget b : budgets) {
            budMap.put(budKey(b.getYear(), b.getEnergyType(), b.getMonth()), EnergyMath.nz(b.getAmount()));
        }

        EnergyAnalysisVo vo = new EnergyAnalysisVo();
        vo.setYear(year);
        vo.setMonth(month);
        vo.setYtdMonths(ytdMonths);
        vo.setEnergyType(energyType);

        // ---------------- 12 个月序列 ----------------
        List<EnergyAnalysisVo.MonthPoint> monthPoints = new ArrayList<>(12);
        for (int m = 1; m <= 12; m++) {
            EnergyAnalysisVo.MonthPoint mp = new EnergyAnalysisVo.MonthPoint();
            mp.setMonth(m);
            BigDecimal actSum = BigDecimal.ZERO;
            BigDecimal budSum = BigDecimal.ZERO;
            boolean any = false;
            for (String t : EnmConstants.TYPES) {
                EnmRecord r = rec(recMap, year, t, m);
                BigDecimal budget = bud(budMap, year, t, m);
                EnergyAnalysisVo.TypePoint p = new EnergyAnalysisVo.TypePoint();
                p.setEnergyType(t);
                p.setSaved(r != null);
                p.setBudget(EnergyMath.s2(budget));
                if (r != null) {
                    any = true;
                    actSum = actSum.add(EnergyMath.nz(r.getAmount()));
                    p.setConsumption(r.getConsumption());
                    p.setUnitPrice(r.getUnitPrice());
                    p.setAmount(r.getAmount());
                    p.setRate(EnergyMath.pct(r.getAmount(), budget));
                    // 上月：1 月对上年 12 月
                    EnmRecord prev = m == 1 ? rec(recMap, year - 1, t, 12) : rec(recMap, year, t, m - 1);
                    if (prev != null) {
                        p.setConsumptionMom(EnergyMath.changePct(r.getConsumption(), prev.getConsumption()));
                        p.setAmountMom(EnergyMath.changePct(r.getAmount(), prev.getAmount()));
                    }
                    EnmRecord prevYear = rec(recMap, year - 1, t, m);
                    if (prevYear != null) {
                        p.setConsumptionYoy(EnergyMath.changePct(r.getConsumption(), prevYear.getConsumption()));
                        p.setAmountYoy(EnergyMath.changePct(r.getAmount(), prevYear.getAmount()));
                    }
                }
                budSum = budSum.add(budget);
                mp.getTypes().put(t, p);
            }
            mp.setSaved(any);
            mp.setBudgetAmount(EnergyMath.s2(budSum));
            if (any) {
                mp.setActualAmount(EnergyMath.s2(actSum));
                mp.setRate(EnergyMath.pct(actSum, budSum));
                int pm = m == 1 ? 12 : m - 1;
                int py = m == 1 ? year - 1 : year;
                BigDecimal prevAct = totalMonthAmount(recMap, py, pm);
                if (prevAct != null) {
                    mp.setAmountMom(EnergyMath.changePct(actSum, prevAct));
                }
                BigDecimal prevYearAct = totalMonthAmount(recMap, year - 1, m);
                if (prevYearAct != null) {
                    mp.setAmountYoy(EnergyMath.changePct(actSum, prevYearAct));
                }
            }
            monthPoints.add(mp);
        }
        vo.setMonths(monthPoints);

        // ---------------- 分能源类型汇总 ----------------
        List<EnergyAnalysisVo.TypeSummary> summaries = new ArrayList<>(4);
        BigDecimal totalYtdAmount = BigDecimal.ZERO;
        BigDecimal totalYtdBudget = BigDecimal.ZERO;
        BigDecimal totalAnnualBudget = BigDecimal.ZERO;
        for (String t : EnmConstants.TYPES) {
            EnergyAnalysisVo.TypeSummary ts = new EnergyAnalysisVo.TypeSummary();
            ts.setEnergyType(t);
            ts.setLabel(EnmConstants.labelOf(t));
            ts.setUnit(EnmConstants.unitOf(t));

            ts.setYtdConsumption(EnergyMath.s3(sumConsumption(recMap, year, t, 1, ytdMonths)));
            ts.setYtdAmount(EnergyMath.s2(sumAmount(recMap, year, t, 1, ytdMonths)));
            ts.setYtdBudget(EnergyMath.s2(sumBudget(budMap, year, t, 1, ytdMonths)));
            ts.setAnnualConsumption(EnergyMath.s3(sumConsumption(recMap, year, t, 1, 12)));
            ts.setAnnualAmount(EnergyMath.s2(sumAmount(recMap, year, t, 1, 12)));
            ts.setAnnualBudget(EnergyMath.s2(sumBudget(budMap, year, t, 1, 12)));

            ts.setAvgUnitPrice(EnergyMath.avg4(ts.getYtdAmount(), ts.getYtdConsumption()));
            if (ytdMonths > 0) {
                ts.setYtdRate(EnergyMath.pct(ts.getYtdAmount(), ts.getYtdBudget()));
                ts.setAnnualCompletionRate(EnergyMath.pct(ts.getYtdAmount(), ts.getAnnualBudget()));
                BigDecimal prevQ = sumConsumption(recMap, year - 1, t, 1, ytdMonths);
                BigDecimal prevA = sumAmount(recMap, year - 1, t, 1, ytdMonths);
                ts.setConsumptionYoy(EnergyMath.changePct(ts.getYtdConsumption(), prevQ));
                ts.setAmountYoy(EnergyMath.changePct(ts.getYtdAmount(), prevA));
            }

            EnergyAnalysisVo.TypePoint mp = monthPoints.get(month - 1).getTypes().get(t);
            ts.setMonth(month);
            ts.setMonthSaved(mp.getSaved());
            ts.setMonthConsumption(mp.getConsumption());
            ts.setMonthUnitPrice(mp.getUnitPrice());
            ts.setMonthAmount(mp.getAmount());
            ts.setMonthBudget(mp.getBudget());
            ts.setMonthRate(mp.getRate());
            ts.setMonthConsumptionMom(mp.getConsumptionMom());
            ts.setMonthConsumptionYoy(mp.getConsumptionYoy());
            ts.setMonthAmountMom(mp.getAmountMom());
            ts.setMonthAmountYoy(mp.getAmountYoy());

            summaries.add(ts);
            totalYtdAmount = totalYtdAmount.add(ts.getYtdAmount());
            totalYtdBudget = totalYtdBudget.add(ts.getYtdBudget());
            totalAnnualBudget = totalAnnualBudget.add(ts.getAnnualBudget());
        }
        vo.setTypes(summaries);

        // ---------------- KPI（全部能源） ----------------
        vo.setYtdAmount(EnergyMath.s2(totalYtdAmount));
        vo.setYtdBudget(EnergyMath.s2(totalYtdBudget));
        vo.setAnnualBudget(EnergyMath.s2(totalAnnualBudget));
        if (ytdMonths > 0) {
            vo.setYtdRate(EnergyMath.pct(totalYtdAmount, totalYtdBudget));
            vo.setAnnualCompletionRate(EnergyMath.pct(totalYtdAmount, totalAnnualBudget));
            BigDecimal prevYtd = sumAmountAll(recMap, year - 1, 1, ytdMonths);
            vo.setYtdAmountYoy(EnergyMath.changePct(totalYtdAmount, prevYtd));
        }

        EnergyAnalysisVo.MonthPoint sel = monthPoints.get(month - 1);
        vo.setMonthActualAmount(sel.getActualAmount());
        vo.setMonthBudgetAmount(sel.getBudgetAmount());
        vo.setMonthRate(sel.getRate());
        vo.setMonthAmountMom(sel.getAmountMom());
        vo.setMonthAmountYoy(sel.getAmountYoy());

        Double prevRate;
        if (month > 1) {
            prevRate = monthPoints.get(month - 2).getRate();
        } else {
            BigDecimal prevAct = totalMonthAmount(recMap, year - 1, 12);
            BigDecimal prevBud = sumBudgetAll(budMap, year - 1, 12);
            prevRate = prevAct == null ? null : EnergyMath.pct(prevAct, prevBud);
        }
        if (sel.getRate() != null && prevRate != null) {
            vo.setMonthRateDeltaPp(BigDecimal.valueOf(sel.getRate())
                    .subtract(BigDecimal.valueOf(prevRate))
                    .setScale(1, RoundingMode.HALF_UP).doubleValue());
        }

        // ---------------- 选中类型 + 选中月 ----------------
        EnergyAnalysisVo.Selected selected = new EnergyAnalysisVo.Selected();
        selected.setEnergyType(energyType);
        selected.setMonth(month);
        if (energyType == null) {
            selected.setSaved(sel.getSaved());
            selected.setAmount(sel.getActualAmount());
            selected.setBudget(sel.getBudgetAmount());
            selected.setRate(sel.getRate());
            selected.setAmountMom(sel.getAmountMom());
            selected.setAmountYoy(sel.getAmountYoy());
        } else {
            EnergyAnalysisVo.TypePoint tp = sel.getTypes().get(energyType);
            selected.setSaved(tp.getSaved());
            selected.setConsumption(tp.getConsumption());
            selected.setUnitPrice(tp.getUnitPrice());
            selected.setAmount(tp.getAmount());
            selected.setBudget(tp.getBudget());
            selected.setRate(tp.getRate());
            selected.setConsumptionMom(tp.getConsumptionMom());
            selected.setConsumptionYoy(tp.getConsumptionYoy());
            selected.setAmountMom(tp.getAmountMom());
            selected.setAmountYoy(tp.getAmountYoy());
        }
        vo.setSelected(selected);
        return vo;
    }

    /** 年度汇总导出：行 = 4 类能源 + 费用合计 */
    public void exportSummary(Integer yearParam, HttpServletResponse response) {
        int year = EnergyMath.resolveYear(yearParam);
        EnergyAnalysisVo vo = analyze(year, LocalDate.now().getMonthValue(), null);
        List<SummaryExportRow> rows = new ArrayList<>();
        for (EnergyAnalysisVo.TypeSummary ts : vo.getTypes()) {
            SummaryExportRow row = new SummaryExportRow();
            row.setEnergyType(ts.getLabel());
            row.setConsumption(ts.getYtdConsumption());
            row.setUnit(ts.getUnit());
            row.setAvgUnitPrice(ts.getAvgUnitPrice());
            row.setAmount(ts.getYtdAmount());
            row.setAnnualBudget(ts.getAnnualBudget());
            row.setYtdRate(ts.getYtdRate());
            row.setAnnualCompletionRate(ts.getAnnualCompletionRate());
            row.setAmountYoy(ts.getAmountYoy());
            row.setConsumptionYoy(ts.getConsumptionYoy());
            rows.add(row);
        }
        SummaryExportRow total = new SummaryExportRow();
        total.setEnergyType("费用合计");
        total.setUnit("—");
        total.setAmount(vo.getYtdAmount());
        total.setAnnualBudget(vo.getAnnualBudget());
        total.setYtdRate(vo.getYtdRate());
        total.setAnnualCompletionRate(vo.getAnnualCompletionRate());
        total.setAmountYoy(vo.getYtdAmountYoy());
        rows.add(total);
        ExcelHelper.write(response, "能源年度汇总_" + year + ".xlsx", "年度汇总",
                SummaryExportRow.class, rows);
    }

    // ---------------------------------------------------------------- 内部工具

    private static String recKey(int year, String type, int month) {
        return year + ":" + type + ":" + month;
    }

    private static String budKey(int year, String type, int month) {
        return year + ":" + type + ":" + month;
    }

    private static EnmRecord rec(Map<String, EnmRecord> map, int year, String type, int month) {
        return map.get(recKey(year, type, month));
    }

    private static BigDecimal bud(Map<String, BigDecimal> map, int year, String type, int month) {
        return map.getOrDefault(budKey(year, type, month), BigDecimal.ZERO);
    }

    /** 某类型指定月份区间的用量合计（缺记录按 0） */
    private static BigDecimal sumConsumption(Map<String, EnmRecord> map, int year, String type,
                                             int fromMonth, int toMonth) {
        BigDecimal sum = BigDecimal.ZERO;
        for (int m = fromMonth; m <= toMonth; m++) {
            EnmRecord r = rec(map, year, type, m);
            if (r != null) {
                sum = sum.add(EnergyMath.nz(r.getConsumption()));
            }
        }
        return sum;
    }

    /** 某类型指定月份区间的费用合计（缺记录按 0） */
    private static BigDecimal sumAmount(Map<String, EnmRecord> map, int year, String type,
                                        int fromMonth, int toMonth) {
        BigDecimal sum = BigDecimal.ZERO;
        for (int m = fromMonth; m <= toMonth; m++) {
            EnmRecord r = rec(map, year, type, m);
            if (r != null) {
                sum = sum.add(EnergyMath.nz(r.getAmount()));
            }
        }
        return sum;
    }

    /** 某类型指定月份区间的预算合计（缺记录按 0） */
    private static BigDecimal sumBudget(Map<String, BigDecimal> map, int year, String type,
                                        int fromMonth, int toMonth) {
        BigDecimal sum = BigDecimal.ZERO;
        for (int m = fromMonth; m <= toMonth; m++) {
            sum = sum.add(bud(map, year, type, m));
        }
        return sum;
    }

    /** 全部类型指定月份区间的费用合计 */
    private static BigDecimal sumAmountAll(Map<String, EnmRecord> map, int year,
                                           int fromMonth, int toMonth) {
        BigDecimal sum = BigDecimal.ZERO;
        for (String t : EnmConstants.TYPES) {
            sum = sum.add(sumAmount(map, year, t, fromMonth, toMonth));
        }
        return sum;
    }

    /** 全部类型某月预算合计 */
    private static BigDecimal sumBudgetAll(Map<String, BigDecimal> map, int year, int month) {
        BigDecimal sum = BigDecimal.ZERO;
        for (String t : EnmConstants.TYPES) {
            sum = sum.add(bud(map, year, t, month));
        }
        return sum;
    }

    /** 全部类型某月费用合计；当月无任何记录返回 null */
    private static BigDecimal totalMonthAmount(Map<String, EnmRecord> map, int year, int month) {
        BigDecimal sum = BigDecimal.ZERO;
        boolean any = false;
        for (String t : EnmConstants.TYPES) {
            EnmRecord r = rec(map, year, t, month);
            if (r != null) {
                any = true;
                sum = sum.add(EnergyMath.nz(r.getAmount()));
            }
        }
        return any ? sum : null;
    }
}
