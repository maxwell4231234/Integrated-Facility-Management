package com.company.pm.doc.dto.vo;

import lombok.Data;

/**
 * 作业文件概览的 SQL 聚合结果（一次查询返回）。
 * 口径：total 含全部状态；missingFile 只算未作废且一版都没上传的文件（与默认列表「只看缺文件」一致）；
 * recentPublished 为近 30 天内发布且状态 ACTIVE 的份数。
 */
@Data
public class DocDashStat {

    private Long total;
    private Long active;
    private Long draft;
    private Long obsolete;
    private Long missingFile;
    private Long recentPublished;
}
