package com.company.pm.supplier.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.audit.AuditContext;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.util.JsonUtils;
import com.company.pm.supplier.constant.SupConstants;
import com.company.pm.supplier.dto.request.EvalSaveRequest;
import com.company.pm.supplier.dto.vo.EvalVo;
import com.company.pm.supplier.entity.SupEvaluation;
import com.company.pm.supplier.entity.SupSupplier;
import com.company.pm.supplier.mapper.SupEvaluationMapper;
import com.company.pm.supplier.mapper.SupSupplierMapper;
import com.company.pm.common.security.UserContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 供应商履约评价。一个供应商一个周期一条，录错了删掉重录（不留编辑入口，
 * 避免「评价被事后调分」这种说不清的事）。
 *
 * <p>总分与等级由后端算并落库，保存/删除后都把「最新周期」的等级回写主档 level，
 * 没有评价时清空 level——主档等级只是最近一期的快照，不是独立维护的字段。
 */
@Service
public class SupEvaluationService {

    /** 年度或半年度：2026 / 2026-H1 / 2026-H2 */
    private static final Pattern PERIOD = Pattern.compile("^\\d{4}(-H[12])?$");
    private static final BigDecimal MIN_SCORE = BigDecimal.ZERO;
    private static final BigDecimal MAX_SCORE = new BigDecimal("100");

    private final SupEvaluationMapper evalMapper;
    private final SupSupplierMapper supplierMapper;

    public SupEvaluationService(SupEvaluationMapper evalMapper, SupSupplierMapper supplierMapper) {
        this.evalMapper = evalMapper;
        this.supplierMapper = supplierMapper;
    }

    /** 某供应商全部评价，周期新的在前 */
    public List<EvalVo> listBySupplier(Long supplierId) {
        requireSupplier(supplierId);
        return evalMapper.selectList(new LambdaQueryWrapper<SupEvaluation>()
                        .eq(SupEvaluation::getSupplierId, supplierId)
                        .orderByDesc(SupEvaluation::getPeriod)
                        .orderByDesc(SupEvaluation::getId))
                .stream().map(EvalVo::of).collect(Collectors.toList());
    }

    @Transactional
    public Long create(EvalSaveRequest req) {
        if (req == null || req.getSupplierId() == null) {
            throw BizException.param("供应商 id 不能为空");
        }
        Long supplierId = req.getSupplierId();
        requireSupplier(supplierId);

        String period = req.getPeriod() == null ? null : req.getPeriod().trim();
        if (!StringUtils.hasText(period) || !PERIOD.matcher(period).matches()) {
            throw BizException.param("评价周期格式应为 2026 或 2026-H1 / 2026-H2");
        }
        requireScore("质量", req.getScoreQuality());
        requireScore("交付", req.getScoreDelivery());
        requireScore("服务", req.getScoreService());
        requireScore("价格", req.getScorePrice());

        boolean dup = evalMapper.selectCount(new LambdaQueryWrapper<SupEvaluation>()
                .eq(SupEvaluation::getSupplierId, supplierId)
                .eq(SupEvaluation::getPeriod, period)) > 0;
        if (dup) {
            throw new BizException(SupConstants.ERR_EVAL_DUP,
                    "该供应商 " + period + " 已有评价，如需调整请删除后重新录入");
        }

        SupEvaluation e = new SupEvaluation();
        e.setSupplierId(supplierId);
        e.setPeriod(period);
        e.setScoreQuality(req.getScoreQuality());
        e.setScoreDelivery(req.getScoreDelivery());
        e.setScoreService(req.getScoreService());
        e.setScorePrice(req.getScorePrice());
        // 总分与等级只信后端计算
        e.setTotalScore(SupConstants.totalScore(req.getScoreQuality(), req.getScoreDelivery(),
                req.getScoreService(), req.getScorePrice()));
        e.setGrade(SupConstants.grade(e.getTotalScore()));
        e.setEvalDate(req.getEvalDate() == null ? LocalDate.now() : req.getEvalDate());
        e.setEvaluatorId(UserContext.userId());
        e.setEvaluatorName(UserContext.realName());
        e.setRemark(StringUtils.hasText(req.getRemark()) ? req.getRemark().trim() : null);
        evalMapper.insert(e);
        AuditContext.setTargetId(e.getId());

        recalcLevel(supplierId);
        return e.getId();
    }

    @Transactional
    public void delete(Long id) {
        SupEvaluation e = evalMapper.selectById(id);
        if (e == null) {
            throw BizException.notFound("评价记录不存在或已删除");
        }
        AuditContext.setBefore(JsonUtils.toJsonQuietly(e, 4000));
        AuditContext.setTargetId(id);
        evalMapper.deleteById(id);
        // 删掉的可能正是最新一期，等级要跟着回落
        recalcLevel(e.getSupplierId());
    }

    /**
     * 主档 level = 最新周期评价的等级；一条都没有则清空。
     * 「最新」按 period 字符串排序取第一条：2027 &gt; 2026-H2 &gt; 2026-H1 &gt; 2026。
     */
    private void recalcLevel(Long supplierId) {
        SupEvaluation latest = evalMapper.selectOne(new LambdaQueryWrapper<SupEvaluation>()
                .eq(SupEvaluation::getSupplierId, supplierId)
                .orderByDesc(SupEvaluation::getPeriod)
                .orderByDesc(SupEvaluation::getId)
                .last("LIMIT 1"));
        String level = latest == null ? null : latest.getGrade();

        SupSupplier s = supplierMapper.selectById(supplierId);
        if (s != null) {
            s.setLevel(level);
            supplierMapper.updateById(s);
        }
    }

    private void requireSupplier(Long supplierId) {
        if (supplierId == null) {
            throw BizException.param("供应商 id 不能为空");
        }
        if (supplierMapper.selectById(supplierId) == null) {
            throw BizException.notFound("供应商不存在或已删除");
        }
    }

    private void requireScore(String label, BigDecimal score) {
        if (score == null) {
            throw BizException.param("「" + label + "」评分不能为空");
        }
        if (score.compareTo(MIN_SCORE) < 0 || score.compareTo(MAX_SCORE) > 0) {
            throw BizException.param("「" + label + "」评分必须在 0~100 之间");
        }
    }
}
