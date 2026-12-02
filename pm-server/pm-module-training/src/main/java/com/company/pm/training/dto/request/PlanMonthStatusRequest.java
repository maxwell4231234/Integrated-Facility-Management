package com.company.pm.training.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 矩阵点格改状态。
 * status 传空字符串表示「恢复自动推导」（删掉人工记录）。
 */
@Data
public class PlanMonthStatusRequest {

    @NotNull(message = "月份不能为空")
    @Min(value = 1, message = "月份必须在 1-12 之间")
    @Max(value = 12, message = "月份必须在 1-12 之间")
    private Integer month;

    /** DONE 完成 / PENDING 待开始 / OVERDUE 逾期；空 = 恢复自动 */
    private String status;

    @Size(max = 200, message = "备注不能超过 200 字")
    private String remark;
}
