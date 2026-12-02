package com.company.pm.equipment.dto.vo;

import lombok.Data;

@Data
public class LogVo {
    private Long id;
    private String type;
    private String typeLabel;
    private String beforeJson;
    private String afterJson;
    /** 给人看的一句话摘要，如「状态：在用 → 维修中」 */
    private String summary;
    private String reason;
    private String operator;
    private String createdAt;
}
