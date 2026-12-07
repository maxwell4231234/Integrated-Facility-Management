package com.company.pm.supplier.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/**
 * 供应商资质证照（sup_qualification）。
 * expire_date 为空视为长期有效；到期只做预警，不自动改供应商状态。
 *
 * <p>可清空字段标注 {@code updateStrategy = ALWAYS}：MyBatis-Plus 默认忽略 null，
 * 不标的话「把到期日删掉改成长期有效」这类操作在库里不会生效。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sup_qualification")
public class SupQualification extends BaseEntity {

    private Long supplierId;
    /** BUSINESS_LICENSE / QUAL_CERT / SAFETY_CERT / ISO / OTHER */
    private String qualType;
    private String qualName;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String qualNo;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDate issueDate;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDate expireDate;
    /** 扫描件相对路径（attachment-root 下） */
    private String filePath;
    private String fileName;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String remark;
}
