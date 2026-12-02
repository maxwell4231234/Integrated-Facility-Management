package com.company.pm.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 全局管理密码（单行，id 固定 1），与登录密码分离。
 */
@Data
@TableName("sys_manage_pwd")
public class SysManagePwd {

    @TableId(type = IdType.INPUT)
    private Long id;
    private String passwordHash;
    private Integer failCount;
    private LocalDateTime lockUntil;
    private LocalDateTime updatedAt;
}
