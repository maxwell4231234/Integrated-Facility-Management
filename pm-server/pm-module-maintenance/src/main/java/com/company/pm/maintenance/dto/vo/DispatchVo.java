package com.company.pm.maintenance.dto.vo;

import lombok.Data;

import java.util.List;

/** 派工单整页：按系统分组展示，方便打印 */
@Data
public class DispatchVo {

    private Integer year;
    private Integer month;
    private String title;
    private Integer total;
    private Integer done;
    private Integer pending;
    private String rateLabel;
    private List<WorkVo> rows;
}
