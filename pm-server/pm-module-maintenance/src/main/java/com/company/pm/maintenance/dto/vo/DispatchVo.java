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
    /** 已取消条数（不计入 total/pending） */
    private Integer cancel;
    private String rateLabel;
    private List<WorkVo> rows;
}
