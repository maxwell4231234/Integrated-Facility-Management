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
}
