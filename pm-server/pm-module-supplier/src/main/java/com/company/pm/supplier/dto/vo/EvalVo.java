package com.company.pm.supplier.dto.vo;

import com.company.pm.supplier.entity.SupEvaluation;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 履约评价行，详情页评价 Tab 用 */
@Data
public class EvalVo {

    private Long id;
    private Long supplierId;
    private String period;
    private BigDecimal scoreQuality;
    private BigDecimal scoreDelivery;
    private BigDecimal scoreService;
    private BigDecimal scorePrice;
    private BigDecimal totalScore;
    private String grade;
    private LocalDate evalDate;
    private Long evaluatorId;
    /** 评价人姓名快照 */
    private String evaluatorName;
    private String remark;
    private LocalDateTime createdAt;

    public static EvalVo of(SupEvaluation e) {
        EvalVo v = new EvalVo();
        v.id = e.getId();
        v.supplierId = e.getSupplierId();
        v.period = e.getPeriod();
        v.scoreQuality = e.getScoreQuality();
        v.scoreDelivery = e.getScoreDelivery();
        v.scoreService = e.getScoreService();
        v.scorePrice = e.getScorePrice();
        v.totalScore = e.getTotalScore();
        v.grade = e.getGrade();
        v.evalDate = e.getEvalDate();
        v.evaluatorId = e.getEvaluatorId();
        v.evaluatorName = e.getEvaluatorName();
        v.remark = e.getRemark();
        v.createdAt = e.getCreatedAt();
        return v;
    }
}
