package com.company.pm.system.dto;

import lombok.Data;

import java.util.List;

@Data
public class UserVo {

    private Long id;
    private String username;
    private String realName;
    private String post;
    private String phone;
    private Long deptId;
    private String deptName;
    private Integer status;
    private List<Long> roleIds;
    private String roleNames;
}
