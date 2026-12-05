package com.company.pm.system.dto;

import lombok.Data;

import java.util.List;

/** 某个角色的权限快照，用于渲染右侧矩阵的初始勾选状态 */
@Data
public class RolePermVo {

    private Long roleId;
    private String code;
    private String name;
    /** true 表示该角色是 *:*（系统管理员），矩阵整表只读 */
    private Boolean wildcard;
    /** 形如 maintenance:view；wildcard 时为空，由前端按「全勾」渲染 */
    private List<String> perms;
    /** 数据范围 ALL / DEPT / SELF */
    private String dataScope;
}
