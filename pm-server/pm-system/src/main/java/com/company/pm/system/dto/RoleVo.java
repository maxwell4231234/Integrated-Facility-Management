package com.company.pm.system.dto;

import lombok.Data;

import java.util.List;

/** 角色列表项（角色与权限配置页左栏） */
@Data
public class RoleVo {

    private Long id;
    private String code;
    private String name;
    private String remark;
    /** 绑定该角色的用户数，用于「删角色」前的拦截提示 */
    private Long userCount;
    /** 内置角色（ADMIN/ENGINEER/OPERATOR）：可改名，但 ADMIN 的权限固定为 *:* */
    private Boolean builtin;
    /** 是否通配授权（*:*），是则矩阵整表只读 */
    private Boolean wildcard;
    /** 数据范围 ALL / DEPT / SELF */
    private String dataScope;
}
