package com.company.pm.inspection.dto.vo;

import lombok.Data;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 点检报表统一出参：列 + 行 + 汇总指标。
 *
 * <p>为什么列清单也由后端下发：页面表格按 {@link Column} 渲染，导出按同一份列写表头，
 * 「导出字段与列表一致」就不是靠两边各自记得同步，而是同源。行是 {@code key → 值} 的有序 map。
 */
@Data
public class InsReportVo {

    /** completion / timeliness / abnormal / timeout / staff */
    private String type;
    private String title;
    private LocalDate dateFrom;
    private LocalDate dateTo;
    /** 列定义（顺序即显示/导出顺序） */
    private List<Column> columns;
    /** 明细行（按列顺序的 key-value） */
    private List<Map<String, Object>> rows;
    /** 汇总指标（名称 → 值，按插入顺序展示） */
    private Map<String, Object> summary;

    @Data
    public static class Column {
        private String key;
        private String label;

        public static Column of(String key, String label) {
            Column c = new Column();
            c.key = key;
            c.label = label;
            return c;
        }
    }
}
