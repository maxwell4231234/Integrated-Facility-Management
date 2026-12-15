package com.company.pm.inspection.dto.request;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 异常单状态流转的附加入参（{@code /issues/{id}/ack|start|resolve|close|reject|cancel}）。
 *
 * <ul>
 *   <li>{@code ack}：{@code deadline} = 预计完成时间（可空，空则沿用建单时的默认时限）</li>
 *   <li>{@code resolve}：{@code note} = 处理结果（必填）</li>
 *   <li>{@code close}：{@code note} = 关闭确认意见（必填）</li>
 *   <li>{@code reject}：{@code note} = 驳回原因（必填，退回 PROCESSING）</li>
 *   <li>{@code cancel}：{@code note} = 取消原因（可空）</li>
 * </ul>
 */
@Data
public class InsIssueActionRequest {

    /** 处理结果 / 确认意见 / 驳回原因 / 取消原因 */
    private String note;

    /** 预计完成时间（仅 ack 用），格式 {@code yyyy-MM-dd HH:mm:ss} */
    private LocalDateTime deadline;
}
