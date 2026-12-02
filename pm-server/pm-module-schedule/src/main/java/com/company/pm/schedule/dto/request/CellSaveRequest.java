package com.company.pm.schedule.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** 手工调整单元格：换班次；shiftId 传空表示置休（删掉这天的班）。 */
@Data
public class CellSaveRequest {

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

    @NotNull
    private Long staffId;

    /** 为空 = 置休 */
    private Long shiftId;
}
