package com.company.pm.inspection.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

/**
 * 手工任务（现场临时发起，比如领导巡场发现某台设备要马上看一眼）。
 * {@code plan_id} 为空、{@code source = MANUAL}，因此不受 {@code uk_ins_task_slot} 约束。
 */
@Data
public class InsManualTaskRequest {

    @NotNull(message = "请选择设备")
    private Long targetId;

    @NotNull(message = "请选择点检模板")
    private Long tplId;

    /** 业务日，留空为今天 */
    private LocalDate bizDate;

    /** 时间窗，留空 08:00–10:00；end <= start 视为跨天 */
    @Size(max = 8, message = "窗口开始时间格式应为 HH:mm")
    private String windowStart;

    @Size(max = 8, message = "窗口结束时间格式应为 HH:mm")
    private String windowEnd;

    /** 指定执行人；留空为当前用户 */
    private Long assigneeId;

    @Size(max = 500, message = "备注不能超过 500 字")
    private String note;
}
