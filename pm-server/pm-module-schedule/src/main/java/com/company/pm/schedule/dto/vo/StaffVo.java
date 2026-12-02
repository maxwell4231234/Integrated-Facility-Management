package com.company.pm.schedule.dto.vo;

import lombok.Data;

@Data
public class StaffVo {

    private Long id;
    private String name;
    private Long postId;
    private String postName;
    private String phone;
    private String skills;
    private String availableTime;
    private String leaveDates;
    /** 请假天数 */
    private Integer leaveCount;
    private Integer sortNo;
    private Integer active;
    private String remark;
}
