package com.company.pm.schedule.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sch_team")
public class SchTeam extends BaseEntity {
    private String name;
    private String teamType;
    private Long leaderStaffId;
    private Integer sortNo;
    private Integer active;
    private String remark;
}
