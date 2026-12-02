package com.company.pm.schedule.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 班次（sch_shift）：每班需求人数挂在班次上，生成排班按它对人数。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sch_shift")
public class SchShift extends BaseEntity {

    private String name;
    /** 格内简写，如 白 / 夜 */
    private String shortName;
    /** HH:mm */
    private String startTime;
    /** HH:mm */
    private String endTime;
    /** 是否跨天（如 20:00-08:00） */
    private Integer crossDay;
    private String color;
    /** 每班需求人数 */
    private Integer requiredCount;
    private Integer sortNo;
    private Integer active;
    private String remark;
}
