package com.company.pm.maintenance.dto.query;

import lombok.Data;

/** 单格 / 单项目的作业计数聚合 */
@Data
public class CellStat {

    private Long itemId;
    private Integer month;
    private String cycleCode;
    private Integer total;
    private Integer doneN;
    private Integer delayN;
    private Integer overdueN;
}
