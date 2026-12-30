package com.company.pm.doc.dto.query;

import com.company.pm.common.api.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

@Data
@EqualsAndHashCode(callSuper = true)
public class DocQuery extends PageQuery {

    /** 编号 / 名称 / 原始文件名 / 适用岗位 / 编制人 模糊匹配 */
    private String keyword;

    /**
     * 文件夹筛选：不传 = 不限文件夹（全库）；0 = 根目录（未分类）；>0 = 指定文件夹。
     * 搜索框有值时前端不传本参数（= 全库搜索），清空后恢复当前文件夹。
     */
    private Long folderId;

    /** 配合 folderId>0：true（默认）含所有子文件夹，false 仅当前文件夹直系 */
    private Boolean includeSub;

    /** 类别编码（doc_category.code） */
    private String category;

    /** DRAFT / ACTIVE / OBSOLETE；不传时默认不展示作废文件 */
    private String status;

    /** 适用岗位模糊匹配 */
    private String applyPost;

    /** true 只看「台账已建但没上传文件」 */
    private Boolean missingFile;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate effectiveFrom;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate effectiveTo;
}
