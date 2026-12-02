package com.company.pm.schedule.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 替岗：某人（通常是请假的人）该上的班，改由另一个人顶。
 * 只改这一格，不动被替人的其他排班。
 */
@Data
public class SubstituteRequest {

    @NotNull
    private Integer year;

    @NotNull
    @Min(1)
    @Max(12)
    private Integer month;

    @NotNull
    @Min(1)
    @Max(31)
    private Integer day;

    /** 被替的人（当天请假/休息的人） */
    @NotNull
    private Long staffId;

    /** 来顶班的人 */
    @NotNull
    private Long substituteStaffId;

    /** 顶哪个班次；为空时取被替人当天已有的班次，再不行取该岗位默认班次 */
    private Long shiftId;
}
