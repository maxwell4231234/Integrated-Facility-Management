package com.company.pm.supplier.dto.request;

import lombok.Data;

import java.time.LocalDate;

/**
 * 资质证照新增/编辑入参。扫描件不在本请求里，走独立的文件接口。
 */
@Data
public class QualificationSaveRequest {

    /** BUSINESS_LICENSE / QUAL_CERT / SAFETY_CERT / ISO / OTHER */
    private String qualType;
    private String qualName;
    private String qualNo;
    private LocalDate issueDate;
    /** 为空表示长期有效 */
    private LocalDate expireDate;
    private String remark;
}
