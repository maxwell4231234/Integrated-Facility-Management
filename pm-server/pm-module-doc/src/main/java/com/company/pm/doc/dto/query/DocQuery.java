package com.company.pm.doc.dto.query;

import com.company.pm.common.api.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

@Data
@EqualsAndHashCode(callSuper = true)
public class DocQuery extends PageQuery {

    /** 编号 / 名称 / 适用岗位 / 编制人 模糊匹配 */
    private String keyword;

    /** GUIDE / RULE / EMERGENCY */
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
