package com.company.pm.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_user")
public class SysUser extends BaseEntity {

    private String username;
    private String passwordHash;
    private String realName;
    /** 岗位，如 机电工程师 */
    private String post;
    private String phone;
    /** 1 启用 0 停用 */
    private Integer status;
    /** 首次登录强制改密 */
    private Integer mustChangePwd;
    private LocalDateTime lastLoginAt;
}
