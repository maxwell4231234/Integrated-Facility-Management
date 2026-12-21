package com.company.pm.schedule.dto.request;

import lombok.Data;

import java.time.LocalDate;

/** 手工调整排班格：换班 / 置休 / 锁定。shiftId 为空表示清掉该人当天该班。 */
@Data
public class CellSaveRequest {
    private Long planId;
    private Integer year;
    private Integer month;
    private Long personId;
    private LocalDate date;
    private Integer day;
    private Long shiftId;
    /** 不传 = 沿用/按主岗匹配；可显式指定岗位 */
    private Long positionId;
    /** 可选：同时设置锁定状态 */
    private Boolean locked;
    private String remark;
}
