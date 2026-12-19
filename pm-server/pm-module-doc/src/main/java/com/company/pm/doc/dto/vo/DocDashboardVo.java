package com.company.pm.doc.dto.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 作业文件概览（S6-05 口径）。
 * <ul>
 *   <li>total：全部台账（含已作废）；active/draft/obsolete 之和 = total。</li>
 *   <li>missingFile：未作废且一版文件都没上传（version_no 为空或 0），与默认列表
 *       （不传 status 时排除 OBSOLETE）加 missingFile=true 的 total 完全一致。</li>
 *   <li>recentPublished：状态 ACTIVE 且发布日期在近 30 天内。</li>
 *   <li>byCategory：按类别统计，含全部状态（含已作废），各项之和 = total。</li>
 * </ul>
 */
@Data
public class DocDashboardVo {

    private long total;
    private long active;
    private long draft;
    private long obsolete;
    /** 台账已建但一版文件都没上传（不含已作废） */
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
