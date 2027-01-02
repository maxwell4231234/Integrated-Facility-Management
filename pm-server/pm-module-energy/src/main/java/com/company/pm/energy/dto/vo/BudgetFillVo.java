package com.company.pm.energy.dto.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/** 预算填充预览（未落库）：前端把 items 应用到矩阵后由用户确认保存 */
@Data
public class BudgetFillVo {

    private Integer year;
    private String mode;
    private List<FillCell> items;

    @Data
    public static class FillCell {
        private String energyType;
        private Integer month;
        private BigDecimal amount;
    }
}
