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
 * 月度能耗录入：一次提交某个月全部能源类型。
 * items 为「当月完整快照」：
 *   · consumption 与 unitPrice 都填 → 按值 upsert（费用由后端算）
 *   · consumption 与 unitPrice 都留空 → 清除该类型当月记录（至少有一类要填）
 */
@Data
public class MonthSaveRequest {

    @NotNull(message = "年份不能为空")
    @Min(value = 2000, message = "年份必须在 2000-2100 之间")
    @Max(value = 2100, message = "年份必须在 2000-2100 之间")
    private Integer year;

    @NotNull(message = "月份不能为空")
    @Min(value = 1, message = "月份必须在 1-12 之间")
    @Max(value = 12, message = "月份必须在 1-12 之间")
    private Integer month;

    @Valid
    @NotEmpty(message = "至少提交一类能源")
    private List<MonthItem> items;

    @Data
    public static class MonthItem {

        @NotBlank(message = "能源类型不能为空")
        private String energyType;

        @DecimalMin(value = "0", message = "用量不能为负数")
        private BigDecimal consumption;

        @DecimalMin(value = "0", message = "单价不能为负数")
        private BigDecimal unitPrice;

        @Size(max = 500, message = "备注不能超过 500 字")
        private String remark;
    }
}
