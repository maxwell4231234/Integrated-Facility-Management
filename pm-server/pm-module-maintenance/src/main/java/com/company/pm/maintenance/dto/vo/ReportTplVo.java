package com.company.pm.maintenance.dto.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** 设备模板（含保养类别），前端下拉与编辑器都用它 */
@Data
public class ReportTplVo {

    private Long id;
    private String sysCode;
    private String sysName;
    private String shortName;
    private String mntSystem;
    private String docNo;
    private String docVersion;
    private String effDate;
    private Integer sortNo;
    private Integer active;

    private List<Cat> cats = new ArrayList<>();

    @Data
    public static class Cat {
        private Long id;
        private String catCode;
        private String catName;
        /** 一项一行 */
        private String items;
        private String materials;
        private Integer sortNo;
    }
}
