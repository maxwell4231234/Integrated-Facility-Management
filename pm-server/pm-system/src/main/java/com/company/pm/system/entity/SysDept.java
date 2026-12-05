package com.company.pm.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_dept")
public class SysDept extends BaseEntity {

    /** 上级部门，0 表示根 */
    private Long parentId;
    private String code;
    private String name;
    /** 负责人（只存姓名，不关联账号，避免部门负责人离职导致部门删不掉） */
    private String leader;
    private Integer sortNo;
    /** 1 启用 0 停用 */
    private Integer status;
}
