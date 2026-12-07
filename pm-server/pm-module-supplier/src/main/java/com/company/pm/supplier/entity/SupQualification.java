package com.company.pm.supplier.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/**
 * 供应商资质证照（sup_qualification）。
 * expire_date 为空视为长期有效；到期只做预警，不自动改供应商状态。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sup_qualification")
public class SupQualification extends BaseEntity {

    private Long supplierId;
    /** BUSINESS_LICENSE / QUAL_CERT / SAFETY_CERT / ISO / OTHER */
    private String qualType;
    private String qualName;
    private String qualNo;
    private LocalDate issueDate;
    private LocalDate expireDate;
    /** 扫描件相对路径（attachment-root 下） */
    private String filePath;
    private String fileName;
    private String remark;
}
