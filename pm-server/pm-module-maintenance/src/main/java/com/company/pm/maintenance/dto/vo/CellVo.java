package com.company.pm.maintenance.dto.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** 年度维保计划的一格 */
@Data
public class CellVo {

    private Integer month;
    /** 周期代码，空表示该月不排 */
    private String code;
    private String codeLabel;
    private Integer total;
    private Integer done;
    /** done 全部完成 / part 部分 / delay 有延期 / overdue 已逾期 / open 待执行 / none 无排程 */
    private String cls;
    /** 格内文字：半月 / 月 / 季 / 半年 / 年（空表示该月不排） */
    private String mark;
    /** 半月格，前端显示「2 次」 */
    private Boolean half;
    /** 该月每次作业的周期代码（一格两次且不同频次时长度 > 1） */
    private List<String> codes = new ArrayList<>();

    public static CellVo of(int month) {
        CellVo c = new CellVo();
        c.setMonth(month);
        c.setCode(null);
        c.setCodeLabel("");
        c.setTotal(0);
        c.setDone(0);
        c.setCls("none");
        c.setMark("");
        c.setHalf(false);
        return c;
    }
}
