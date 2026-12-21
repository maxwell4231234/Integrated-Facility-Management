package com.company.pm.schedule.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sch_qualification")
public class SchQualification extends BaseEntity {
    private String code;
    private String name;
    private Integer validMonths;
    private String remark;
    private Integer active;
}
