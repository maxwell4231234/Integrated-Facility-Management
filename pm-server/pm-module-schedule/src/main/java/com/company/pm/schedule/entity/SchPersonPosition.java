package com.company.pm.schedule.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sch_person_position")
public class SchPersonPosition extends BaseEntity {
    private Long personId;
    private Long positionId;
    private Integer primaryFlag;
}
