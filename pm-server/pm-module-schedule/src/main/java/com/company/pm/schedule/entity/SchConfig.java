package com.company.pm.schedule.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sch_config")
public class SchConfig extends BaseEntity {
    private String cfgKey;
    private String cfgValue;
    private String remark;
}
