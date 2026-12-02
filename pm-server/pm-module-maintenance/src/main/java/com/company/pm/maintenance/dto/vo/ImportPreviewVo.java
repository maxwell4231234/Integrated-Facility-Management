package com.company.pm.maintenance.dto.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Excel 导入预览：先看清要写什么，再点提交 */
@Data
public class ImportPreviewVo {

    /** 预览令牌，提交时带回，避免重复上传同一个文件 */
    private String token;
    private String fileName;
    private String sheetName;
    private Integer headerRow;
    private Integer year;

    private Integer itemCount;
    private Integer newCount;
    private Integer updateCount;
    private Integer workCount;
    private Integer conflictCount;
    private Integer skippedCount;
    /** 表里排了但源表没有月份标记的项目名 */
    private List<String> noSchedule = new ArrayList<>();
    private List<String> warnings = new ArrayList<>();
    private List<Conflict> conflicts = new ArrayList<>();
    private List<Row> items = new ArrayList<>();

    @Data
    public static class Conflict {
        private Integer row;
        private String name;
        private Integer month;
        private String code;
        private String codeLabel;
        private String cycle;
        private String cycleLabel;
        private String msg;
    }

    @Data
    public static class Row {
        private Integer row;
        private String name;
        private String system;
        private String systemLabel;
        private String mode;
        private String modeLabel;
        private String cycle;
        private String cycleLabel;
        private String content;
        private String owner;
        /** 月份 → 周期代码 */
        private Map<Integer, String> months = new LinkedHashMap<>();
        private Integer workCount;
        private Boolean exists;
        private Boolean hasConflict;
    }
}
