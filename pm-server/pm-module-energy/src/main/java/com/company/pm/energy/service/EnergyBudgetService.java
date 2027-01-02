package com.company.pm.energy.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.audit.AuditContext;
import com.company.pm.common.base.RowGuard;
import com.company.pm.common.excel.ExcelHelper;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.util.JsonUtils;
import com.company.pm.energy.constant.EnmConstants;
import com.company.pm.energy.dto.request.BudgetFillRequest;
import com.company.pm.energy.dto.request.BudgetSaveRequest;
import com.company.pm.energy.dto.vo.BudgetFillVo;
import com.company.pm.energy.dto.vo.BudgetMatrixVo;
import com.company.pm.energy.entity.EnmBudget;
import com.company.pm.energy.excel.BudgetExportRow;
import com.company.pm.energy.mapper.EnmBudgetMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 年度费用预算：4×12 矩阵查询、整年批量保存、复制上年 / 按年总额均摊（预填不落库）、清空本年、导出。
 * 年预算 = 1..12 月之和；amount = 0 或没有记录 = 未编。
 */
@Service
public class EnergyBudgetService {

    private final EnmBudgetMapper budgetMapper;

    public EnergyBudgetService(EnmBudgetMapper budgetMapper) {
        this.budgetMapper = budgetMapper;
    }

    // ---------------------------------------------------------------- 查询

    public BudgetMatrixVo matrix(Integer yearParam) {
        int year = EnergyMath.resolveYear(yearParam);
        Map<String, BigDecimal> map = new HashMap<>();
        for (EnmBudget b : budgetMapper.selectList(new LambdaQueryWrapper<EnmBudget>()
                .eq(EnmBudget::getYear, year))) {
            map.put(b.getEnergyType() + ":" + b.getMonth(), EnergyMath.nz(b.getAmount()));
        }
        BigDecimal[] monthTotals = new BigDecimal[12];
        for (int i = 0; i < 12; i++) {
            monthTotals[i] = BigDecimal.ZERO;
        }
        BigDecimal grandTotal = BigDecimal.ZERO;
        List<BudgetMatrixVo.TypeRow> rows = new ArrayList<>(4);
        for (String t : EnmConstants.TYPES) {
            BudgetMatrixVo.TypeRow row = new BudgetMatrixVo.TypeRow();
            row.setEnergyType(t);
            row.setLabel(EnmConstants.labelOf(t));
            row.setUnit(EnmConstants.unitOf(t));
            List<BigDecimal> months = new ArrayList<>(12);
            BigDecimal total = BigDecimal.ZERO;
            for (int m = 1; m <= 12; m++) {
                BigDecimal amt = EnergyMath.s2(map.getOrDefault(t + ":" + m, BigDecimal.ZERO));
                months.add(amt);
                total = total.add(amt);
                monthTotals[m - 1] = monthTotals[m - 1].add(amt);
            }
            row.setMonths(months);
            row.setTotal(EnergyMath.s2(total));
            rows.add(row);
            grandTotal = grandTotal.add(total);
        }
        BudgetMatrixVo vo = new BudgetMatrixVo();
        vo.setYear(year);
        vo.setTypes(rows);
        List<BigDecimal> mt = new ArrayList<>(12);
        for (BigDecimal v : monthTotals) {
            mt.add(EnergyMath.s2(v));
        }
        vo.setMonthTotals(mt);
        vo.setGrandTotal(EnergyMath.s2(grandTotal));
        return vo;
    }

    // ---------------------------------------------------------------- 保存

    /** 整年批量保存：按格子 upsert；amount=0 清除该格（未编）；未提交的格子保持不动 */
    @Transactional
    public BudgetMatrixVo save(BudgetSaveRequest req) {
        if (req == null) {
            throw BizException.param("请求体不能为空");
        }
        int year = EnergyMath.resolveYear(req.getYear());
        if (req.getItems() == null || req.getItems().isEmpty()) {
            throw BizException.param("至少提交一个预算格子");
        }
        Map<String, BudgetSaveRequest.BudgetItem> items = new LinkedHashMap<>();
        for (BudgetSaveRequest.BudgetItem it : req.getItems()) {
            if (it == null) {
                throw BizException.param("预算明细不能为空");
            }
            String t = EnmConstants.normalizeType(it.getEnergyType());
            if (t == null) {
                throw BizException.param("能源类型不合法：" + it.getEnergyType());
            }
            int month = EnergyMath.resolveMonth(it.getMonth());
            String label = EnmConstants.labelOf(t);
            BigDecimal amt = it.getAmount();
            if (amt == null) {
                throw BizException.param(label + " " + month + " 月：预算金额不能为空");
            }
            if (amt.signum() < 0) {
                throw BizException.param(label + " " + month + " 月：预算金额不能为负数");
            }
            if (amt.compareTo(EnmConstants.MAX_BUDGET) > 0) {
                throw BizException.param(label + " " + month + " 月：预算金额超出上限");
            }
            if (it.getRemark() != null && it.getRemark().trim().length() > EnmConstants.MAX_REMARK_LEN) {
                throw BizException.param(label + " " + month + " 月：备注不能超过 " + EnmConstants.MAX_REMARK_LEN + " 字");
            }
            if (items.put(t + ":" + month, it) != null) {
                throw BizException.param("存在重复的能源类型与月份：" + label + " " + month + " 月");
            }
        }

        List<EnmBudget> existingList = budgetMapper.selectList(new LambdaQueryWrapper<EnmBudget>()
                .eq(EnmBudget::getYear, year));
        Map<String, EnmBudget> existing = new HashMap<>();
        for (EnmBudget b : existingList) {
            existing.put(b.getEnergyType() + ":" + b.getMonth(), b);
        }
        String before = snapshot(existingList);
        Long targetId = existingList.isEmpty() ? null : existingList.get(0).getId();

        for (Map.Entry<String, BudgetSaveRequest.BudgetItem> e : items.entrySet()) {
            BudgetSaveRequest.BudgetItem it = e.getValue();
            String t = EnmConstants.normalizeType(it.getEnergyType());
            int month = it.getMonth();
            BigDecimal amt = EnergyMath.s2(it.getAmount());
            String remark = trimToNull(it.getRemark());
            EnmBudget ex = existing.get(e.getKey());
            if (amt.signum() == 0) {
                // 0 = 未编：有记录就清掉，避免留一堆 0 行
                if (ex != null) {
                    budgetMapper.deleteById(ex.getId());
                }
                continue;
            }
            if (ex != null) {
                ex.setAmount(amt);
                if (it.getRemark() != null) {
                    ex.setRemark(remark);
                }
                RowGuard.updated(budgetMapper.updateById(ex),
                        EnmConstants.labelOf(t) + " " + year + " 年 " + month + " 月预算已被他人修改，请刷新后重试");
                if (targetId == null) {
                    targetId = ex.getId();
                }
            } else {
                EnmBudget nb = new EnmBudget();
                nb.setYear(year);
                nb.setMonth(month);
                nb.setEnergyType(t);
                nb.setAmount(amt);
                nb.setRemark(remark);
                budgetMapper.insert(nb);
                if (targetId == null) {
                    targetId = nb.getId();
                }
            }
        }

        AuditContext.setBefore(before);
        if (targetId != null) {
            AuditContext.setTargetId(targetId);
        }
        AuditContext.setAfter(snapshot(budgetMapper.selectList(new LambdaQueryWrapper<EnmBudget>()
                .eq(EnmBudget::getYear, year))));
        return matrix(year);
    }

    // ---------------------------------------------------------------- 填充（预填，不落库）

    public BudgetFillVo fill(BudgetFillRequest req) {
        if (req == null) {
            throw BizException.param("请求体不能为空");
        }
        int year = EnergyMath.resolveYear(req.getYear());
        String mode = req.getMode() == null ? "" : req.getMode().trim();
        BudgetFillVo vo = new BudgetFillVo();
        vo.setYear(year);
        vo.setMode(mode);
        List<BudgetFillVo.FillCell> cells = new ArrayList<>();

        if (EnmConstants.MODE_COPY_LAST_YEAR.equals(mode)) {
            List<EnmBudget> prevList = budgetMapper.selectList(new LambdaQueryWrapper<EnmBudget>()
                    .eq(EnmBudget::getYear, year - 1));
            if (prevList.isEmpty()) {
                throw BizException.param("上一年（" + (year - 1) + "）没有预算数据，无法复制");
            }
            Map<String, BigDecimal> prevMap = new HashMap<>();
            for (EnmBudget b : prevList) {
                prevMap.put(b.getEnergyType() + ":" + b.getMonth(), EnergyMath.nz(b.getAmount()));
            }
            boolean anyPositive = false;
            for (String t : EnmConstants.TYPES) {
                for (int m = 1; m <= 12; m++) {
                    BigDecimal amt = EnergyMath.s2(prevMap.getOrDefault(t + ":" + m, BigDecimal.ZERO));
                    if (amt.signum() > 0) {
                        anyPositive = true;
                    }
                    cells.add(cell(t, m, amt));
                }
            }
            if (!anyPositive) {
                throw BizException.param("上一年（" + (year - 1) + "）预算均为 0，无法复制");
            }
        } else if (EnmConstants.MODE_SPREAD_ANNUAL.equals(mode)) {
            if (req.getItems() == null || req.getItems().isEmpty()) {
                throw BizException.param("请填写需要均摊的能源类型与年度总额");
            }
            Set<String> seenTypes = new HashSet<>();
            for (BudgetFillRequest.FillItem it : req.getItems()) {
                if (it == null) {
                    throw BizException.param("均摊明细不能为空");
                }
                String t = EnmConstants.normalizeType(it.getEnergyType());
                if (t == null) {
                    throw BizException.param("能源类型不合法：" + it.getEnergyType());
                }
                if (!seenTypes.add(t)) {
                    throw BizException.param("能源类型重复：" + EnmConstants.labelOf(t));
                }
                BigDecimal annual = it.getAnnualAmount();
                if (annual == null) {
                    throw BizException.param(EnmConstants.labelOf(t) + "：年度总额不能为空");
                }
                if (annual.signum() < 0) {
                    throw BizException.param(EnmConstants.labelOf(t) + "：年度总额不能为负数");
                }
                if (annual.compareTo(EnmConstants.MAX_BUDGET) > 0) {
                    throw BizException.param(EnmConstants.labelOf(t) + "：年度总额超出上限");
                }
                annual = EnergyMath.s2(annual);
                BigDecimal monthly = annual.divide(BigDecimal.valueOf(12), 2, RoundingMode.HALF_UP);
                BigDecimal dec = annual.subtract(monthly.multiply(BigDecimal.valueOf(11)))
                        .setScale(2, RoundingMode.HALF_UP);
                for (int m = 1; m <= 12; m++) {
                    cells.add(cell(t, m, m == 12 ? dec : monthly));
                }
            }
        } else {
            throw BizException.param("不支持的填充方式：" + mode);
        }
        vo.setItems(cells);
        return vo;
    }

    // ---------------------------------------------------------------- 清空

    @Transactional
    public void clear(Integer yearParam) {
        int year = EnergyMath.resolveYear(yearParam);
        List<EnmBudget> list = budgetMapper.selectList(new LambdaQueryWrapper<EnmBudget>()
                .eq(EnmBudget::getYear, year));
        if (list.isEmpty()) {
            throw BizException.notFound(year + " 年暂无可清空的预算");
        }
        AuditContext.setBefore(snapshot(list));
        AuditContext.setTargetId(list.get(0).getId());
        for (EnmBudget b : list) {
            budgetMapper.deleteById(b.getId());
        }
        AuditContext.setAfter("[]");
    }

    // ---------------------------------------------------------------- 导出

    public void export(Integer yearParam, HttpServletResponse response) {
        int year = EnergyMath.resolveYear(yearParam);
        BudgetMatrixVo m = matrix(year);
        List<BudgetExportRow> rows = new ArrayList<>(5);
        for (BudgetMatrixVo.TypeRow tr : m.getTypes()) {
            BudgetExportRow row = new BudgetExportRow();
            row.setEnergyType(tr.getLabel());
            List<BigDecimal> ms = tr.getMonths();
            row.setM1(ms.get(0));
            row.setM2(ms.get(1));
            row.setM3(ms.get(2));
            row.setM4(ms.get(3));
            row.setM5(ms.get(4));
            row.setM6(ms.get(5));
            row.setM7(ms.get(6));
            row.setM8(ms.get(7));
            row.setM9(ms.get(8));
            row.setM10(ms.get(9));
            row.setM11(ms.get(10));
            row.setM12(ms.get(11));
            row.setTotal(tr.getTotal());
            rows.add(row);
        }
        BudgetExportRow total = new BudgetExportRow();
        total.setEnergyType("合计");
        List<BigDecimal> mt = m.getMonthTotals();
        total.setM1(mt.get(0));
        total.setM2(mt.get(1));
        total.setM3(mt.get(2));
        total.setM4(mt.get(3));
        total.setM5(mt.get(4));
        total.setM6(mt.get(5));
        total.setM7(mt.get(6));
        total.setM8(mt.get(7));
        total.setM9(mt.get(8));
        total.setM10(mt.get(9));
        total.setM11(mt.get(10));
        total.setM12(mt.get(11));
        total.setTotal(m.getGrandTotal());
        rows.add(total);
        ExcelHelper.write(response, "能源预算_" + year + ".xlsx", "能源预算", BudgetExportRow.class, rows);
    }

    // ---------------------------------------------------------------- 内部工具

    private static BudgetFillVo.FillCell cell(String type, int month, BigDecimal amount) {
        BudgetFillVo.FillCell c = new BudgetFillVo.FillCell();
        c.setEnergyType(type);
        c.setMonth(month);
        c.setAmount(amount);
        return c;
    }

    private static String snapshot(List<EnmBudget> list) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (EnmBudget b : list) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("year", b.getYear());
            m.put("month", b.getMonth());
            m.put("energyType", b.getEnergyType());
            m.put("amount", b.getAmount());
            m.put("remark", b.getRemark());
            out.add(m);
        }
        return JsonUtils.toJsonQuietly(out, 4000);
    }

    private static String trimToNull(String s) {
        if (!StringUtils.hasText(s)) {
            return null;
        }
        return s.trim();
    }
}
