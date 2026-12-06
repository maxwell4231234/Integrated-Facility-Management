package com.company.pm.inventory.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 物料分类（自关联树） */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("inv_category")
public class InvCategory extends BaseEntity {
    private Long parentId;
    private String code;
    private String name;
    private Integer sortNo;
}
