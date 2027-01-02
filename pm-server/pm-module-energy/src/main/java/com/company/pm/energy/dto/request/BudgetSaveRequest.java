package com.company.pm.energy.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 年度预算整年批量保存：items 为要写入（或清除）的格子。
 * amount = 0 → 清除该（能源类型, 月）预算（视为未编）；未出现在 items 里的格子保持不动。
 */
@Data
public class BudgetSaveRequest {

    @NotNull(message = "年份不能为空")
    @Min(value = 2000, message = "年份必须在 2000-2100 之间")
    @Max(value = 2100, message = "年份必须在 2000-2100 之间")
    private Integer year;

    @Valid
    @NotEmpty(message = "至少提交一个预算格子")
    private List<BudgetItem> items;

    @Data
    public static class BudgetItem {

        @NotBlank(message = "能源类型不能为空")
        private String energyType;

        @NotNull(message = "月份不能为空")
        @Min(value = 1, message = "月份必须在 1-12 之间")
        @Max(value = 12, message = "月份必须在 1-12 之间")
        private Integer month;

        @NotNull(message = "预算金额不能为空")
        @DecimalMin(value = "0", message = "预算金额不能为负数")
        private BigDecimal amount;

        @Size(max = 500, message = "备注不能超过 500 字")
        private String remark;
    }
}
