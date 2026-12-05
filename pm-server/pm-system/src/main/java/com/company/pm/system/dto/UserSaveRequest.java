package com.company.pm.system.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.List;

@Data
public class UserSaveRequest {

    private Long id;

    @NotBlank(message = "请输入登录账号")
    private String username;

    @NotBlank(message = "请输入姓名")
    private String realName;

    private String post;
    private String phone;
    /** 所属部门 */
    private Long deptId;
    /** 新增时必填 */
    private String password;
    private Integer status = 1;
    private List<Long> roleIds;
}
