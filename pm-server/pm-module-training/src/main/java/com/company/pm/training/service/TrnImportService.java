package com.company.pm.training.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.base.RowGuard;
import com.company.pm.common.excel.ExcelHelper;
import com.company.pm.common.excel.IndexedRow;
import com.company.pm.training.constant.TrnConstants;
import com.company.pm.training.dto.vo.ImportResultVo;
import com.company.pm.training.entity.TrnPlan;
import com.company.pm.training.excel.PlanImportRow;
import com.company.pm.training.mapper.TrnPlanMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 年度培训计划导入：一次上传直接落库，部分成功。
 *
 * 匹配口径：同一「年度 + 培训主题」视为同一条计划。
 * 已存在时，overwrite=true 覆盖业务字段（保留编号与发布状态），否则跳过并记为失败明细。
 */
@Service
public class TrnImportService {

    private static final Logger log = LoggerFactory.getLogger(TrnImportService.class);
    /** 独立数字，前后不挨着别的数字，避免把年份 2026 拆成 20 */
    private static final Pattern STANDALONE_NUM = Pattern.compile("(?<!\\d)(\\d{1,2})(?!\\d)");

    private final TrnPlanMapper planMapper;
    private final TrnPlanService planService;

    public TrnImportService(TrnPlanMapper planMapper, TrnPlanService planService) {
        this.planMapper = planMapper;
        this.planService = planService;
    }

    @Transactional
    public ImportResultVo importPlans(MultipartFile file, Integer year, boolean overwrite) {
        int y = year == null ? LocalDate.now().getYear() : year;
        var rows = ExcelHelper.read(file, PlanImportRow.class);
        ImportResultVo result = new ImportResultVo();
        result.setTotal(rows.size());

        for (IndexedRow<PlanImportRow> ir : rows) {
            PlanImportRow row = ir.getData();
            int rowNo = ir.getRowNo();
            String topic = row.getTopic() == null ? "" : row.getTopic().trim();
            if (!StringUtils.hasText(topic)) {
                // 整行空白（Excel 末尾空行）不算失败，直接忽略
                if (row.getMonth() == null && row.getContent() == null && row.getTrainer() == null) {
                    continue;
                }
                result.addError(rowNo, "培训主题", "主题为空，已跳过");
                result.setSkipped(result.getSkipped() + 1);
                continue;
            }
            // 模板自带的那行示例（提示「导入前请删除」）直接跳过，别真建成计划
            if (topic.contains("示例行")) {
                result.setSkipped(result.getSkipped() + 1);
                continue;
            }

            TrnPlan exists = planMapper.selectOne(new LambdaQueryWrapper<TrnPlan>()
                    .eq(TrnPlan::getYear, y)
                    .eq(TrnPlan::getTopic, topic)
                    .last("LIMIT 1"));

            if (exists != null && !overwrite) {
                result.addError(rowNo, "培训主题", "同年度已存在同名计划，已跳过（可选覆盖导入）");
                result.setSkipped(result.getSkipped() + 1);
                continue;
            }
            // 只有草稿计划可被覆盖导入；已发布/已关闭的状态与排期锁定
            if (exists != null && overwrite && !TrnConstants.STATUS_DRAFT.equals(exists.getStatus())) {
                String st = TrnConstants.STATUS_CLOSED.equals(exists.getStatus()) ? "已关闭" : "已发布";
                result.addError(rowNo, "培训主题", "同名计划" + st + "，不能覆盖导入，已跳过");
                result.setSkipped(result.getSkipped() + 1);
                continue;
            }

            TrnPlan plan = exists != null ? exists : new TrnPlan();
            plan.setYear(y);
            plan.setTopic(topic);
            List<Integer> months = parseMonths(row.getMonth());
            plan.setMonths(TrnConstants.joinMonths(months));
            plan.setPlanMonth(months.get(0));
            plan.setForm(TrnConstants.normalizeForm(row.getForm()));
            plan.setTarget(row.getTarget());
            plan.setTrainer(row.getTrainer());
            plan.setContent(row.getContent());
            plan.setRemark(row.getRemark());

            if (exists == null) {
                plan.setPlanNo(planService.nextPlanNo(y));
                plan.setStatus(TrnConstants.STATUS_DRAFT);
                planMapper.insert(plan);
                result.setCreated(result.getCreated() + 1);
            } else {
                RowGuard.updated(planMapper.updateById(plan), "培训计划已被他人修改，请刷新后重试");
                result.setUpdated(result.getUpdated() + 1);
            }
        }
        log.info("培训计划导入：年度 {}，总 {} 行，新增 {}，覆盖 {}，跳过 {}，失败明细 {} 条",
                y, result.getTotal(), result.getCreated(), result.getUpdated(),
                result.getSkipped(), result.getErrors().size());
        return result;
    }

    /**
     * 月份列支持多个月：「3月」「三月」「3、9 月」「3,9」「3月、9月」都认。
     *
     * <p>做法是把文本里 1-12 的数字全捞出来（4 位年份自然被排除），
     * 没有再退回中文数字；一个都认不到就当 1 月。
     */
    private List<Integer> parseMonths(String text) {
        List<Integer> out = new ArrayList<>();
        if (StringUtils.hasText(text)) {
            Matcher m = STANDALONE_NUM.matcher(text);
            while (m.find()) {
                int v = Integer.parseInt(m.group(1));
                if (v >= 1 && v <= 12 && !out.contains(v)) {
                    out.add(v);
                }
            }
        }
        if (out.isEmpty()) {
            int cn = TrnConstants.chineseMonth(text);
            out.add(cn > 0 ? TrnConstants.clampMonth(cn) : 1);
        }
        Collections.sort(out);
        return out;
    }
}
