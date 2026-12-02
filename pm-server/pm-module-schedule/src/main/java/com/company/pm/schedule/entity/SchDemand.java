package com.company.pm.schedule.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 排班需求（sch_demand）：某岗位某班次在星期几需要几个人。排班的人数口径只认这张表。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sch_demand")
public class SchDemand extends BaseEntity {

    private Long postId;
    private Long shiftId;
    /** 1=周一 … 7=周日 */
    private Integer weekday;
    private Integer requiredCount;
}
