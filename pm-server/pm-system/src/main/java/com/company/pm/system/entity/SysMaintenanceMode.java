package com.company.pm.system.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("sys_maintenance_mode")
public class SysMaintenanceMode {

    @TableId(type = IdType.INPUT)
    private Long id;
    private Integer enabled;
    private String reason;
    private LocalDateTime startedAt;
}
