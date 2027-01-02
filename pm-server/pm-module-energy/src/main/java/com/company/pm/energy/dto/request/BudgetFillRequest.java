package com.company.pm.energy.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 预算填充（只返回预填矩阵，不落库；前端应用到矩阵后由用户点保存再调 PUT /api/energy/budgets）。
 *   · mode = copyLastYear：复制上一年 4×12 预算（items 忽略）
 *   · mode = spreadAnnual：按 items 里的年度总额均摊到 12 个月（每月 = ROUND(总额/12,2)，余数调至 12 月）
 */
@Data
public class BudgetFillRequest {

    @NotNull(message = "年份不能为空")
    @Min(value = 2000, message = "年份必须在 2000-2100 之间")
    @Max(value = 2100, message = "年份必须在 2000-2100 之间")
    private Integer year;

    @NotBlank(message = "填充方式不能为空")
    private String mode;

    @Valid
    private List<FillItem> items;

    @Data
    public static class FillItem {

        @NotBlank(message = "能源类型不能为空")
        private String energyType;

        @NotNull(message = "年度总额不能为空")
        @DecimalMin(value = "0", message = "年度总额不能为负数")
        private BigDecimal annualAmount;
    }
}
