package com.company.pm.system.dto;

import lombok.Data;

import java.util.Set;

@Data
public class LoginResponse {

    private String token;
    private Long userId;
    private String username;
    private String realName;
    private String post;
    private Integer mustChangePwd;
    private Set<String> roles;
    private Set<String> perms;
    private boolean superAdmin;

    /** 数据范围：ALL / DEPT / SELF */
    private String dataScope;
    private String dataScopeLabel;
    /** 所属部门 */
    private Long deptId;
    private String deptName;
}
