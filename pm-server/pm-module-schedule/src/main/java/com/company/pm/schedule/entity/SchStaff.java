package com.company.pm.schedule.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 排班人员（sch_staff）。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sch_staff")
public class SchStaff extends BaseEntity {

    private String name;
    private Long postId;
    private String phone;
    /** 技能，逗号分隔 */
    private String skills;
    /** 可排时间说明，如 08:00-18:00 */
    private String availableTime;
    /** 请假日期，逗号分隔 yyyy-MM-dd */
    private String leaveDates;
    private Integer sortNo;
    private Integer active;
    private String remark;
}
