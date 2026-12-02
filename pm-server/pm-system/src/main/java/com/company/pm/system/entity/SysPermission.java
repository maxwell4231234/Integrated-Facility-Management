package com.company.pm.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("sys_permission")
public class SysPermission {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long roleId;
    /** 模块编码，* 表示全部 */
    private String moduleCode;
    /** view / manage / import / export / audit，* 表示全部 */
    private String action;
}
