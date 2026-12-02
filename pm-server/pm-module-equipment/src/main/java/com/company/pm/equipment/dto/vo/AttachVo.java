package com.company.pm.equipment.dto.vo;

import lombok.Data;

@Data
public class AttachVo {
    private Long id;
    private Long assetId;
    private String kind;
    private String kindLabel;
    private String fileName;
    private Long fileSize;
    private String sizeLabel;
    private String contentType;
    private String remark;
    private String createdAt;
}
