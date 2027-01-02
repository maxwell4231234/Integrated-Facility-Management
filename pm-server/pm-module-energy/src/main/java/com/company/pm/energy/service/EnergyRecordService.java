package com.company.pm.energy.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.audit.AuditContext;
import com.company.pm.common.base.RowGuard;
import com.company.pm.common.excel.ExcelHelper;
import com.company.pm.common.excel.IndexedRow;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.util.JsonUtils;
import com.company.pm.energy.constant.EnmConstants;
import com.company.pm.energy.dto.request.MonthSaveRequest;
import com.company.pm.energy.dto.vo.EnergyAnalysisVo;
import com.company.pm.energy.dto.vo.ImportResultVo;
import com.company.pm.energy.dto.vo.MonthDetailVo;
import com.company.pm.energy.dto.vo.MonthItemVo;
import com.company.pm.energy.dto.vo.MonthVo;
import com.company.pm.energy.dto.vo.RecordYearVo;
import com.company.pm.energy.entity.EnmRecord;
import com.company.pm.energy.excel.RecordExportRow;
import com.company.pm.energy.excel.RecordImportRow;
import com.company.pm.energy.mapper.EnmRecordMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 月度能耗：年度列表、某月回显、整月保存（upsert / 清除类型）、清空当月、导出、导入。
 *
 * <p>费用一律后端计算 {@code ROUND(用量 × 单价, 2)} 并落库，汇总只用落库的 amount；
 * 同月同类型重复保存走 upsert + 乐观锁，不产生重复行。
 */
@Service
public class EnergyRecordService {

    private static final Logger log = LoggerFactory.getLogger(EnergyRecordService.class);

    private static final String SAMPLE_REMARK = "示例行，导入前请删除";

    private final EnmRecordMapper recordMapper;
    private final EnergyAnalysisService analysisService;

    public EnergyRecordService(EnmRecordMapper recordMapper, EnergyAnalysisService analysisService) {
        this.recordMapper = recordMapper;
        this.analysisService = analysisService;
    }

    // ---------------------------------------------------------------- 查询

    /** 某年度 12 个月 × 4 类能源（列表页） */
    public RecordYearVo yearRecords(Integer yearParam) {
        int year = EnergyMath.resolveYear(yearParam);
        Map<String, EnmRecord> map = new HashMap<>();
        for (EnmRecord r : recordMapper.selectList(new LambdaQueryWrapper<EnmRecord>()
                .eq(EnmRecord::getYear, year))) {
            map.put(r.getEnergyType() + ":" + r.getMonth(), r);
        }
        RecordYearVo vo = new RecordYearVo();
        vo.setYear(year);
        List<MonthVo> months = new ArrayList<>(12);
        BigDecimal yearTotal = BigDecimal.ZERO;
        for (int m = 1; m <= 12; m++) {
            MonthVo mv = new MonthVo();
            mv.setMonth(m);
            List<MonthItemVo> items = new ArrayList<>(4);
            BigDecimal sum = BigDecimal.ZERO;
            boolean any = false;
            for (String t : EnmConstants.TYPES) {
                EnmRecord r = map.get(t + ":" + m);
                MonthItemVo iv = new MonthItemVo();
                iv.setEnergyType(t);
                iv.setLabel(EnmConstants.labelOf(t));
                iv.setUnit(EnmConstants.unitOf(t));
                iv.setSaved(r != null);
                if (r != null) {
                    any = true;
                    iv.setConsumption(r.getConsumption());
                    iv.setUnitPrice(r.getUnitPrice());
                    iv.setAmount(r.getAmount());
                    iv.setRemark(r.getRemark());
                    sum = sum.add(EnergyMath.nz(r.getAmount()));
                }
                items.add(iv);
            }
            mv.setSaved(any);
            mv.setTotalAmount(EnergyMath.s2(sum));
            mv.setItems(items);
            months.add(mv);
            yearTotal = yearTotal.add(sum);
        }
        vo.setMonths(months);
        vo.setTotalAmount(EnergyMath.s2(yearTotal));
        return vo;
    }

    /** 某月录入弹窗回显：未录入的类型带出上月单价（没有则为空） */
    public MonthDetailVo monthDetail(Integer yearParam, Integer monthParam) {
        int year = EnergyMath.resolveYear(yearParam);
        int month = EnergyMath.resolveMonth(monthParam);
        List<EnmRecord> current = recordMapper.selectList(new LambdaQueryWrapper<EnmRecord>()
                .eq(EnmRecord::getYear, year).eq(EnmRecord::getMonth, month));
        Map<String, EnmRecord> currentMap = new HashMap<>();
        for (EnmRecord r : current) {
            currentMap.put(r.getEnergyType(), r);
        }
        int py = month == 1 ? year - 1 : year;
        int pm = month == 1 ? 12 : month - 1;
        Map<String, EnmRecord> prevMap = new HashMap<>();
        for (EnmRecord r : recordMapper.selectList(new LambdaQueryWrapper<EnmRecord>()
                .eq(EnmRecord::getYear, py).eq(EnmRecord::getMonth, pm))) {
            prevMap.put(r.getEnergyType(), r);
        }
        String prevLabel = String.format("%d-%02d", py, pm);
        List<MonthItemVo> items = new ArrayList<>(4);
        for (String t : EnmConstants.TYPES) {
            EnmRecord r = currentMap.get(t);
            MonthItemVo iv = new MonthItemVo();
            iv.setEnergyType(t);
            iv.setLabel(EnmConstants.labelOf(t));
            iv.setUnit(EnmConstants.unitOf(t));
            iv.setSaved(r != null);
            if (r != null) {
                iv.setConsumption(r.getConsumption());
                iv.setUnitPrice(r.getUnitPrice());
                iv.setAmount(r.getAmount());
                iv.setRemark(r.getRemark());
            }
            EnmRecord prev = prevMap.get(t);
            if (prev != null) {
                iv.setPrevUnitPrice(prev.getUnitPrice());
                iv.setPrevYearMonth(prevLabel);
            }
            items.add(iv);
        }
        MonthDetailVo vo = new MonthDetailVo();
        vo.setYear(year);
        vo.setMonth(month);
        vo.setItems(items);
        return vo;
    }

    // ---------------------------------------------------------------- 保存

    /**
     * 保存某月能耗（事务内 upsert + 清除）。
     * items 里出现的类型：两个数值都有 → 写入/更新；两个都为空 → 清除该类型当月记录；
     * 只填一个 → 1001；未出现在 items 里的类型保持不动。
     */
    @Transactional
    public MonthDetailVo saveMonth(MonthSaveRequest req) {
        if (req == null) {
            throw BizException.param("请求体不能为空");
        }
        int year = EnergyMath.resolveYear(req.getYear());
        int month = EnergyMath.resolveMonth(req.getMonth());
        if (req.getItems() == null || req.getItems().isEmpty()) {
            throw BizException.param("至少提交一类能源");
        }

        // 规范化 + 重复校验，保持 水/电/燃气/燃油 顺序
        Map<String, MonthSaveRequest.MonthItem> byType = new LinkedHashMap<>();
        for (MonthSaveRequest.MonthItem it : req.getItems()) {
            if (it == null) {
                throw BizException.param("能源明细不能为空");
            }
            String t = EnmConstants.normalizeType(it.getEnergyType());
            if (t == null) {
                throw BizException.param("能源类型不合法：" + it.getEnergyType());
            }
            if (byType.put(t, it) != null) {
                throw BizException.param("能源类型重复：" + EnmConstants.labelOf(t));
            }
        }

        record Plan(boolean clear, String type, BigDecimal consumption, BigDecimal unitPrice,
                    BigDecimal amount, String remark) {
        }
        List<Plan> plans = new ArrayList<>();
        boolean anySave = false;
        for (String t : EnmConstants.TYPES) {
            MonthSaveRequest.MonthItem it = byType.get(t);
            if (it == null) {
                continue;
            }
            String label = EnmConstants.labelOf(t);
            boolean hasQ = it.getConsumption() != null;
            boolean hasP = it.getUnitPrice() != null;
            String remark = trimToNull(it.getRemark());
            if (remark != null && remark.length() > EnmConstants.MAX_REMARK_LEN) {
                throw BizException.param(label + "：备注不能超过 " + EnmConstants.MAX_REMARK_LEN + " 字");
            }
            if (!hasQ && !hasP) {
                if (remark != null) {
                    throw BizException.param(label + "：填写备注时请同时填写用量与单价");
                }
                plans.add(new Plan(true, t, null, null, null, null));
                continue;
            }
            if (!hasQ || !hasP) {
                throw BizException.param(label + "：用量与单价需同时填写");
            }
            BigDecimal q = it.getConsumption();
            if (q.signum() < 0) {
                throw BizException.param(label + "：用量不能为负数");
            }
            if (q.compareTo(EnmConstants.MAX_CONSUMPTION) > 0) {
                throw BizException.param(label + "：用量超出上限");
            }
            BigDecimal p = it.getUnitPrice();
            if (p.signum() < 0) {
                throw BizException.param(label + "：单价不能为负数");
            }
            if (p.compareTo(EnmConstants.MAX_PRICE) > 0) {
                throw BizException.param(label + "：单价超出上限");
            }
            q = EnergyMath.s3(q);
            p = EnergyMath.s4(p);
            BigDecimal amt = EnergyMath.amount(q, p);
            if (amt.compareTo(EnmConstants.MAX_AMOUNT) > 0) {
                throw BizException.param(label + "：费用金额超出上限");
            }
            plans.add(new Plan(false, t, q, p, amt, remark));
            anySave = true;
        }
        if (plans.isEmpty()) {
            throw BizException.param("至少提交一类能源");
        }
        if (!anySave) {
            throw BizException.param("未填写任何用量与单价，如需清空当月请使用「清空当月」");
        }

        List<EnmRecord> existingList = recordMapper.selectList(new LambdaQueryWrapper<EnmRecord>()
                .eq(EnmRecord::getYear, year).eq(EnmRecord::getMonth, month));
        Map<String, EnmRecord> existing = new HashMap<>();
        for (EnmRecord r : existingList) {
            existing.put(r.getEnergyType(), r);
        }
        String before = snapshot(existingList);
        Long targetId = existingList.isEmpty() ? null : existingList.get(0).getId();

        for (Plan plan : plans) {
            EnmRecord ex = existing.get(plan.type());
            String label = EnmConstants.labelOf(plan.type());
            if (plan.clear()) {
                if (ex != null) {
                    recordMapper.deleteById(ex.getId());
                }
                continue;
            }
            if (ex != null) {
                ex.setConsumption(plan.consumption());
                ex.setUnitPrice(plan.unitPrice());
                ex.setAmount(plan.amount());
                ex.setRemark(plan.remark());
                RowGuard.updated(recordMapper.updateById(ex),
                        label + " " + year + "-" + String.format("%02d", month) + " 记录已被他人修改，请刷新后重试");
                if (targetId == null) {
                    targetId = ex.getId();
                }
            } else {
                EnmRecord nr = new EnmRecord();
                nr.setYear(year);
                nr.setMonth(month);
                nr.setEnergyType(plan.type());
                nr.setConsumption(plan.consumption());
                nr.setUnitPrice(plan.unitPrice());
                nr.setAmount(plan.amount());
                nr.setRemark(plan.remark());
                recordMapper.insert(nr);
                if (targetId == null) {
                    targetId = nr.getId();
                }
            }
        }

        List<EnmRecord> afterList = recordMapper.selectList(new LambdaQueryWrapper<EnmRecord>()
                .eq(EnmRecord::getYear, year).eq(EnmRecord::getMonth, month));
        AuditContext.setBefore(before);
        if (targetId != null) {
            AuditContext.setTargetId(targetId);
        }
        AuditContext.setAfter(snapshot(afterList));
        return monthDetail(year, month);
    }

    /** 清空当月全部类型的能耗记录（逻辑删除，需 delete 权限 + 管理密码 + 审计） */
    @Transactional
    public void clearMonth(Integer yearParam, Integer monthParam) {
        int year = EnergyMath.resolveYear(yearParam);
        int month = EnergyMath.resolveMonth(monthParam);
        List<EnmRecord> list = recordMapper.selectList(new LambdaQueryWrapper<EnmRecord>()
                .eq(EnmRecord::getYear, year).eq(EnmRecord::getMonth, month));
        if (list.isEmpty()) {
            throw BizException.notFound(year + " 年 " + month + " 月暂无可清空的能耗记录");
        }
        AuditContext.setBefore(snapshot(list));
        AuditContext.setTargetId(list.get(0).getId());
        for (EnmRecord r : list) {
            recordMapper.deleteById(r.getId());
        }
        AuditContext.setAfter("[]");
    }

    // ---------------------------------------------------------------- 导出

    /** 月度台账导出：12 月 × 4 类能源（含预算、达成率、环比、同比） */
    public void exportRecords(Integer yearParam, HttpServletResponse response) {
        int year = EnergyMath.resolveYear(yearParam);
        EnergyAnalysisVo analysis = analysisService.analyze(year, LocalDate.now().getMonthValue(), null);
        Map<String, EnmRecord> recMap = new HashMap<>();
        for (EnmRecord r : recordMapper.selectList(new LambdaQueryWrapper<EnmRecord>()
                .eq(EnmRecord::getYear, year))) {
            recMap.put(r.getEnergyType() + ":" + r.getMonth(), r);
        }
        List<RecordExportRow> rows = new ArrayList<>(48);
        for (EnergyAnalysisVo.MonthPoint mp : analysis.getMonths()) {
            for (String t : EnmConstants.TYPES) {
                EnergyAnalysisVo.TypePoint tp = mp.getTypes().get(t);
                RecordExportRow row = new RecordExportRow();
                row.setYear(year);
                row.setMonth(mp.getMonth());
                row.setEnergyType(EnmConstants.labelOf(t));
                row.setUnit(EnmConstants.unitOf(t));
                row.setConsumption(tp.getConsumption());
                row.setUnitPrice(tp.getUnitPrice());
                row.setAmount(tp.getAmount());
                row.setBudget(tp.getBudget());
                row.setRate(tp.getRate());
                row.setConsumptionMom(tp.getConsumptionMom());
                row.setConsumptionYoy(tp.getConsumptionYoy());
                row.setAmountMom(tp.getAmountMom());
                row.setAmountYoy(tp.getAmountYoy());
                EnmRecord r = recMap.get(t + ":" + mp.getMonth());
                if (r != null) {
                    row.setRemark(r.getRemark());
                }
                rows.add(row);
            }
        }
        ExcelHelper.write(response, "能源月度台账_" + year + ".xlsx", "月度明细",
                RecordExportRow.class, rows);
    }

    // ---------------------------------------------------------------- 导入

    /** 导入模板：表头 + 一行示例（示例行导入时自动忽略） */
    public void template(HttpServletResponse response) {
        RecordImportRow sample = new RecordImportRow();
        sample.setYear("2027");
        sample.setMonth("1");
        sample.setEnergyType("水");
        sample.setConsumption("120.5");
        sample.setUnitPrice("3.2000");
        sample.setRemark(SAMPLE_REMARK);
        ExcelHelper.write(response, "能源月度能耗导入模板", "月度能耗",
                RecordImportRow.class, List.of(sample));
    }

    /**
     * 导入月度能耗：列 = 年份 / 月份 / 能源类型 / 用量 / 单价 / 备注。
     * 按（年、月、能源类型）判重：已存在时 overwrite=false 跳过、true 覆盖更新；行级容错，失败行不入库。
     */
    public ImportResultVo importRows(MultipartFile file, boolean overwrite) {
        List<IndexedRow<RecordImportRow>> rows = ExcelHelper.read(file, RecordImportRow.class);
        ImportResultVo result = new ImportResultVo();
        Set<String> seen = new HashSet<>();
        for (IndexedRow<RecordImportRow> ir : rows) {
            RecordImportRow r = ir.getData();
            if (r == null) {
                continue;
            }
            String yearRaw = trim(r.getYear());
            String monthRaw = trim(r.getMonth());
            String typeRaw = trim(r.getEnergyType());
            String qRaw = trim(r.getConsumption());
            String pRaw = trim(r.getUnitPrice());
            String remarkRaw = trim(r.getRemark());
            if (yearRaw.isEmpty() && monthRaw.isEmpty() && typeRaw.isEmpty()
                    && qRaw.isEmpty() && pRaw.isEmpty() && remarkRaw.isEmpty()) {
                continue;
            }
            if (SAMPLE_REMARK.equals(remarkRaw)) {
                continue;
            }
            result.setTotal(result.getTotal() + 1);
            int rowNo = ir.getRowNo();
            try {
                Integer year = parseInt(yearRaw);
                if (year == null || !EnmConstants.validYear(year)) {
                    result.addError(rowNo, "年份", "年份必须是 " + EnmConstants.MIN_YEAR + "-" + EnmConstants.MAX_YEAR + " 的整数");
                    continue;
                }
                Integer month = parseInt(monthRaw);
                if (month == null || !EnmConstants.validMonth(month)) {
                    result.addError(rowNo, "月份", "月份必须是 1-12 的整数");
                    continue;
                }
                String type = EnmConstants.normalizeType(typeRaw);
                if (type == null) {
                    result.addError(rowNo, "能源类型", "能源类型只能填 水/电/燃气/燃油（或 WATER/ELECTRIC/GAS/FUEL）");
                    continue;
                }
                if (qRaw.isEmpty()) {
                    result.addError(rowNo, "用量", "用量不能为空");
                    continue;
                }
                if (pRaw.isEmpty()) {
                    result.addError(rowNo, "单价", "单价不能为空");
                    continue;
                }
                BigDecimal q = parseDecimal(qRaw);
                if (q == null) {
                    result.addError(rowNo, "用量", "用量必须是数字");
                    continue;
                }
                if (q.signum() < 0) {
                    result.addError(rowNo, "用量", "用量不能为负数");
                    continue;
                }
                if (q.compareTo(EnmConstants.MAX_CONSUMPTION) > 0) {
                    result.addError(rowNo, "用量", "用量超出上限");
                    continue;
                }
                BigDecimal p = parseDecimal(pRaw);
                if (p == null) {
                    result.addError(rowNo, "单价", "单价必须是数字");
                    continue;
                }
                if (p.signum() < 0) {
                    result.addError(rowNo, "单价", "单价不能为负数");
                    continue;
                }
                if (p.compareTo(EnmConstants.MAX_PRICE) > 0) {
                    result.addError(rowNo, "单价", "单价超出上限");
                    continue;
                }
                if (remarkRaw.length() > EnmConstants.MAX_REMARK_LEN) {
                    result.addError(rowNo, "备注", "备注不能超过 " + EnmConstants.MAX_REMARK_LEN + " 字");
                    continue;
                }
                String key = year + "-" + month + "-" + type;
                if (!seen.add(key)) {
                    result.addError(rowNo, "整行", "文件内重复的（年份、月份、能源类型）："
                            + year + " 年 " + month + " 月 " + EnmConstants.labelOf(type));
                    continue;
                }
                BigDecimal cq = EnergyMath.s3(q);
                BigDecimal cp = EnergyMath.s4(p);
                BigDecimal amt = EnergyMath.amount(cq, cp);
                if (amt.compareTo(EnmConstants.MAX_AMOUNT) > 0) {
                    result.addError(rowNo, "整行", "费用金额超出上限");
                    continue;
                }
                String remark = remarkRaw.isEmpty() ? null : remarkRaw;

                EnmRecord exist = recordMapper.selectOne(new LambdaQueryWrapper<EnmRecord>()
                        .eq(EnmRecord::getYear, year)
                        .eq(EnmRecord::getMonth, month)
                        .eq(EnmRecord::getEnergyType, type)
                        .last("LIMIT 1"));
                if (exist != null) {
                    if (!overwrite) {
                        result.setSkipped(result.getSkipped() + 1);
                        continue;
                    }
                    exist.setConsumption(cq);
                    exist.setUnitPrice(cp);
                    exist.setAmount(amt);
                    exist.setRemark(remark);
                    RowGuard.updated(recordMapper.updateById(exist),
                            "第 " + rowNo + " 行对应记录已被他人修改，请刷新后重试");
                    result.setUpdated(result.getUpdated() + 1);
                } else {
                    EnmRecord nr = new EnmRecord();
                    nr.setYear(year);
                    nr.setMonth(month);
                    nr.setEnergyType(type);
                    nr.setConsumption(cq);
                    nr.setUnitPrice(cp);
                    nr.setAmount(amt);
                    nr.setRemark(remark);
                    recordMapper.insert(nr);
                    result.setCreated(result.getCreated() + 1);
                }
            } catch (BizException e) {
                result.addError(rowNo, "整行", e.getMessage());
            } catch (Exception e) {
                log.warn("导入能源记录第 {} 行失败: {}", rowNo, e.getMessage());
                result.addError(rowNo, "整行", e.getMessage() == null ? "导入失败" : e.getMessage());
            }
        }
        AuditContext.setAfter(JsonUtils.toJsonQuietly(result, 2000));
        return result;
    }

    // ---------------------------------------------------------------- 内部工具

    private static String snapshot(List<EnmRecord> list) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (EnmRecord r : list) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("year", r.getYear());
            m.put("month", r.getMonth());
            m.put("energyType", r.getEnergyType());
            m.put("consumption", r.getConsumption());
            m.put("unitPrice", r.getUnitPrice());
            m.put("amount", r.getAmount());
            m.put("remark", r.getRemark());
            out.add(m);
        }
        return JsonUtils.toJsonQuietly(out, 4000);
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    private static String trimToNull(String s) {
        if (s == null) {
            return null;
        }
        String v = s.trim();
        return v.isEmpty() ? null : v;
    }

    private static Integer parseInt(String s) {
        if (s == null || s.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(s.trim()).intValueExact();
        } catch (Exception e) {
            return null;
        }
    }

    private static BigDecimal parseDecimal(String s) {
        if (s == null || s.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(s.trim().replace(",", ""));
        } catch (Exception e) {
            return null;
        }
    }
}
