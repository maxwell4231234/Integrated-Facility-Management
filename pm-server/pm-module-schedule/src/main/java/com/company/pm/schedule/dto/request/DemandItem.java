package com.company.pm.schedule.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** 需求人数的一格：某班次某星期需要几人。 */
@Data
public class DemandItem {

    @NotNull
    private Long shiftId;

    /** 1=周一 … 7=周日 */
    @NotNull
    @Min(1)
    @Max(7)
    private Integer weekday;

    @NotNull
    @Min(0)
    @Max(99)
    private Integer requiredCount;
}
