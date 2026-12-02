package com.company.pm.doc.dto.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class DocDashboardVo {

    private long total;
    private long active;
    private long draft;
    private long obsolete;
    /** 台账已建但一版文件都没上传 */
    private long missingFile;
    /** 最近 30 天内发布的份数 */
    private long recentPublished;

    private List<CategoryStat> byCategory = new ArrayList<>();

    @Data
    public static class CategoryStat {
        private String code;
        private String label;
        private long count;

        public CategoryStat() {
        }

        public CategoryStat(String code, String label, long count) {
            this.code = code;
            this.label = label;
            this.count = count;
        }
    }
}
