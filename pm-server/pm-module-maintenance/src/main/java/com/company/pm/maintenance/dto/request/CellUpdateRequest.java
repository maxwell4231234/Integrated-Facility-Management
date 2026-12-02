package com.company.pm.maintenance.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/** 年度矩阵点格改周期 */
@Data
public class CellUpdateRequest {

    @NotNull(message = "年度不能为空")
    private Integer year;

    @NotNull(message = "项目不能为空")
    private Long itemId;

    @NotNull(message = "月份不能为空")
    @Min(1)
    @Max(12)
    private Integer month;

    /** 目标周期代码；传空表示该月不排 */
    private String code;

    /**
     * 一格两次时的频次组合，如 ["HALF","QUARTER"] → 半月/季度。
     * 传了 codes 就按「上/下两次」各排一次，忽略 code。
     */
    private List<String> codes;

    /** 是否同步更新项目库里的周期（默认否，只改这一格） */
    private Boolean syncItemCycle;
}
