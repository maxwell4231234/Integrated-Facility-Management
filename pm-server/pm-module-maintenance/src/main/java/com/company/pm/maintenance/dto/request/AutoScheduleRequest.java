package com.company.pm.maintenance.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/** 批量/单个项目重算年度排程 */
@Data
public class AutoScheduleRequest {

    @NotNull(message = "年度不能为空")
    private Integer year;

    /** 不传表示全部启用项目 */
    private List<Long> itemIds;

    /** 覆盖周期（仅单项目时有效） */
    private String cycle;

    @Min(1)
    @Max(12)
    private Integer startMonth;

    @Min(1)
    @Max(28)
    private Integer anchorDay;
}
