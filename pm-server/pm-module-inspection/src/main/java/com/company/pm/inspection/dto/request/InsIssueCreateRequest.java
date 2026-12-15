package com.company.pm.inspection.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 人工上报异常单（{@code POST /api/inspection/issues}）。
 *
 * <p>现场发现台账之外的问题（如「设备异响但点检项都合格」）走这里；
 * {@code source} 固定 {@code MANUAL}，客户端不能传。
 */
@Data
public class InsIssueCreateRequest {

    /** 目标类型：默认 ASSET（设备） */
    private String targetType;

    /** 设备 id；给了就回填设备名与台账上的位置信息（不存在返回 13003） */
    private Long targetId;

    @NotBlank(message = "异常标题不能为空")
    @Size(max = 200, message = "标题不能超过 200 字")
    private String title;

    @Size(max = 1000, message = "描述不能超过 1000 字")
    private String description;

    /** LOW / MEDIUM / HIGH / URGENT；缺省 MEDIUM */
    private String level;
}
