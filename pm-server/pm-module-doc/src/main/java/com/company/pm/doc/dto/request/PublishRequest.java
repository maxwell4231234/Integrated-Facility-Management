package com.company.pm.doc.dto.request;

import lombok.Data;

import java.time.LocalDate;

@Data
public class PublishRequest {

    /** 发布日期，留空取今天 */
    private LocalDate publishDate;

    /** 生效日期，留空等于发布日期 */
    private LocalDate effectiveDate;

    /** 发布说明，落审计 before/after 便于回看这次发布改了什么 */
    private String note;
}
