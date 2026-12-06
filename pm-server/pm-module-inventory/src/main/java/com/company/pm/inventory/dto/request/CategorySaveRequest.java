package com.company.pm.inventory.dto.request;

import lombok.Data;

/** 物料分类保存请求 */
@Data
public class CategorySaveRequest {
    private Long parentId;
    private String code;
    private String name;
    private Integer sortNo;
}
