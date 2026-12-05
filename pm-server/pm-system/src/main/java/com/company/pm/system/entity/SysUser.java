package com.company.pm.system.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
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
    /**
     * 所属部门，null 表示未分配。
     *
     * <p>updateStrategy = ALWAYS 是必须的：MyBatis-Plus 默认跳过 null 字段，
     * 那样「把部门清空」就永远存不进去，界面上点了保存、库里的旧部门还在。
     */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long deptId;
    /** 1 启用 0 停用 */
    private Integer status;
    /** 首次登录强制改密 */
    private Integer mustChangePwd;
    private LocalDateTime lastLoginAt;
}
