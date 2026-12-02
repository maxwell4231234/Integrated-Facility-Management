package com.company.pm.maintenance.dto.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** 年度维保计划的一行：项目 + 12 格 */
@Data
public class MatrixRowVo {

    private Long itemId;
    private String name;
    private String system;
    private String systemLabel;
    private String mode;
    private String modeLabel;
    private String cycle;
    private String cycleLabel;
    /** 频次短词：半月 / 月 / 季 / 半年 / 年 */
    private String cycleShort;
    private String content;
    private String owner;
    private String vendor;
    private String contractNo;
    private String remark;
    private Integer active;

    private Integer planTotal;
    private Integer doneTotal;
    private String rateLabel;

    private List<CellVo> cells = new ArrayList<>();
}
