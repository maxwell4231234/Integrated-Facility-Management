package com.company.pm.training.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.base.RowGuard;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.excel.ExcelHelper;
import com.company.pm.common.excel.IndexedRow;
import com.company.pm.training.constant.TrnConstants;
import com.company.pm.training.dto.vo.ImportResultVo;
import com.company.pm.training.entity.TrnPlan;
import com.company.pm.training.excel.PlanImportRow;
import com.company.pm.training.mapper.TrnPlanMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 年度培训计划导入：一次上传直接落库，部分成功。
 *
 * 匹配口径：同一「年度 + 培训主题」视为同一条计划。
 * 已存在时，overwrite=true 仅覆盖草稿（DRAFT）业务字段（保留编号与发布状态），
 * 已发布/已关闭计划拒绝覆盖；文件内重复主题只处理第一行，后续行记行级错误跳过。
 * Excel 解析在事务外，逐行校验后每行独立事务，单行失败不影响其余合法行。
 */
@Service
public class TrnImportService {

    private static final Logger log = LoggerFactory.getLogger(TrnImportService.class);
    /** 独立数字，前后不挨着别的数字，避免把年份 2026 拆成 20 */
    private static final Pattern STANDALONE_NUM = Pattern.compile("(?<!\\d)(\\d{1,2})(?!\\d)");

    private final TrnPlanMapper planMapper;
    private final TrnPlanService planService;
    private final TransactionTemplate txTemplate;

    public TrnImportService(TrnPlanMapper planMapper, TrnPlanService planService,
                            PlatformTransactionManager txManager) {
        this.planMapper = planMapper;
        this.planService = planService;
        this.txTemplate = new TransactionTemplate(txManager);
    }

    public ImportResultVo importPlans(MultipartFile file, Integer year, boolean overwrite) {
        int y = TrnConstants.requireYear(year);
        // 解析移出事务：读取失败只抛参数错误，不占用/污染 DB 事务
        var rows = ExcelHelper.read(file, PlanImportRow.class);
        ImportResultVo result = new ImportResultVo();
        result.setTotal(rows.size());

        // 批量预查本年度已存在计划（按主题索引），避免逐行 selectOne 的 N+1
        Map<String, TrnPlan> existingByTopic = new HashMap<>();
        for (TrnPlan p : planMapper.selectList(new LambdaQueryWrapper<TrnPlan>().eq(TrnPlan::getYear, y))) {
            if (StringUtils.hasText(p.getTopic())) {
                existingByTopic.putIfAbsent(p.getTopic().trim(), p);
            }
        }
        // 文件内已处理过的主题 → 首次出现的行号，用于重复主题定位
        Map<String, Integer> seenTopics = new HashMap<>();

        for (IndexedRow<PlanImportRow> ir : rows) {
            PlanImportRow row = ir.getData();
            int rowNo = ir.getRowNo();
            String topic = row.getTopic() == null ? "" : row.getTopic().trim();
            if (!StringUtils.hasText(topic)) {
                // 整行空白（Excel 末尾空行）不算失败，直接忽略
                if (row.getMonth() == null && row.getContent() == null && row.getTrainer() == null
                        && row.getTarget() == null && row.getForm() == null && row.getRemark() == null) {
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
            if (seenTopics.containsKey(topic)) {
                result.addError(rowNo, "培训主题",
                        "文件内主题重复（第 " + seenTopics.get(topic) + " 行已处理），已跳过");
                result.setSkipped(result.getSkipped() + 1);
                continue;
            }

            String rawMonth = row.getMonth() == null ? "" : row.getMonth().trim();
            List<Integer> months = parseMonths(rawMonth);
            if (months.isEmpty()) {
                String msg = StringUtils.hasText(rawMonth)
                        ? "月份无法识别或超出 1-12：" + rawMonth + "，已跳过"
                        : "月份为空，已跳过";
                result.addError(rowNo, "月份", msg);
                result.setSkipped(result.getSkipped() + 1);
                continue;
            }
            seenTopics.put(topic, rowNo);

            final String fTopic = topic;
            final List<Integer> fMonths = months;
            final String fForm = TrnConstants.normalizeForm(row.getForm());
            final String fTarget = row.getTarget();
            final String fTrainer = row.getTrainer();
            final String fContent = row.getContent();
            final String fRemark = row.getRemark();
            try {
                TrnPlan[] saved = new TrnPlan[1];
                boolean created = Boolean.TRUE.equals(txTemplate.execute(status -> {
                    TrnPlan exists = existingByTopic.get(fTopic);
                    if (exists != null && !overwrite) {
                        throw BizException.conflict("同年度已存在同名计划，已跳过（可选覆盖导入）");
                    }
                    // 只有草稿计划可被覆盖导入；已发布/已关闭的状态与排期锁定（S3-11）
                    if (exists != null && !TrnConstants.STATUS_DRAFT.equals(exists.getStatus())) {
                        String st = TrnConstants.STATUS_CLOSED.equals(exists.getStatus()) ? "已关闭" : "已发布";
                        throw BizException.conflict("同名计划" + st + "，不能覆盖导入，已跳过");
                    }
                    TrnPlan plan = exists != null ? exists : new TrnPlan();
                    plan.setYear(y);
                    plan.setTopic(fTopic);
                    plan.setMonths(TrnConstants.joinMonths(fMonths));
                    plan.setPlanMonth(fMonths.get(0));
                    plan.setForm(fForm);
                    plan.setTarget(fTarget);
                    plan.setTrainer(fTrainer);
                    plan.setContent(fContent);
                    plan.setRemark(fRemark);
                    if (exists == null) {
                        plan.setPlanNo(planService.nextPlanNo(y));
                        plan.setStatus(TrnConstants.STATUS_DRAFT);
                        planMapper.insert(plan);
                    } else {
                        RowGuard.updated(planMapper.updateById(plan), "培训计划已被他人修改，请刷新后重试");
                    }
                    saved[0] = plan;
                    return exists == null;
                }));
                if (saved[0] != null) {
                    existingByTopic.put(fTopic, saved[0]);
                }
                if (created) {
                    result.setCreated(result.getCreated() + 1);
                } else {
                    result.setUpdated(result.getUpdated() + 1);
                }
            } catch (BizException e) {
                rowSkip(result, rowNo, "培训主题", e.getMessage());
            } catch (DuplicateKeyException e) {
                rowSkip(result, rowNo, "培训主题", "同年度已存在同名计划，请刷新后重试");
            } catch (Exception e) {
                log.warn("培训计划导入第 {} 行保存失败：{}", rowNo, e.getMessage());
                rowSkip(result, rowNo, "保存", "保存失败：" + e.getMessage());
            }
        }
        log.info("培训计划导入：年度 {}，总 {} 行，新增 {}，覆盖 {}，跳过 {}，失败明细 {} 条",
                y, result.getTotal(), result.getCreated(), result.getUpdated(),
                result.getSkipped(), result.getErrors().size());
        return result;
    }

    private static void rowSkip(ImportResultVo result, int rowNo, String field, String message) {
        result.addError(rowNo, field, message);
        result.setSkipped(result.getSkipped() + 1);
    }

    /**
     * 月份列支持多个月：「3月」「三月」「3、9 月」「3,9」「3月、9月」都认。
     *
     * <p>严格解析：文本中出现的独立数字必须全部在 1-12 之间，出现 0、13 或无法识别时返回空列表，
     * 由调用方记为行级错误（不再静默兜底到 1 月）；空文本同样返回空列表。
     */
    private List<Integer> parseMonths(String text) {
        List<Integer> out = new ArrayList<>();
        if (!StringUtils.hasText(text)) {
            return out;
        }
        Matcher m = STANDALONE_NUM.matcher(text);
        boolean bad = false;
        while (m.find()) {
            int v = Integer.parseInt(m.group(1));
            if (v >= 1 && v <= 12) {
                if (!out.contains(v)) {
                    out.add(v);
                }
            } else {
                bad = true;
            }
        }
        if (bad) {
            return new ArrayList<>();
        }
        if (out.isEmpty()) {
            int cn = TrnConstants.chineseMonth(text);
            if (cn >= 1 && cn <= 12) {
                out.add(cn);
            }
        }
        if (out.isEmpty()) {
            return out;
        }
        Collections.sort(out);
        return out;
    }
}
