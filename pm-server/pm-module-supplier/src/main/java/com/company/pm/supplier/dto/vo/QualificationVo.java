package com.company.pm.supplier.dto.vo;

import com.company.pm.supplier.constant.SupConstants;
import com.company.pm.supplier.entity.SupQualification;
import lombok.Data;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * 资质证照行。expireState 三档：LONG_TERM（无到期日）/ OK / WARN（30 天内）/ EXPIRED。
 * 到期只影响展示与预警，不改供应商准入状态。
 */
@Data
public class QualificationVo {

    private Long id;
    private Long supplierId;
    private String supplierCode;
    private String supplierName;
    private String qualType;
    private String qualTypeLabel;
    private String qualName;
    private String qualNo;
    private LocalDate issueDate;
    private LocalDate expireDate;
    private String remark;
    /** LONG_TERM / OK / WARN / EXPIRED */
    private String expireState;
    private String expireStateLabel;
    /** 距到期天数，已过期为负数；无到期日为 null */
    private Long expireDays;
    private Boolean hasFile;
    private String fileName;
    private String previewUrl;
    private String downloadUrl;

    public static QualificationVo of(SupQualification q) {
        QualificationVo v = new QualificationVo();
        v.id = q.getId();
        v.supplierId = q.getSupplierId();
        v.qualType = q.getQualType();
        v.qualTypeLabel = SupConstants.qualTypeLabel(q.getQualType());
        v.qualName = q.getQualName();
        v.qualNo = q.getQualNo();
        v.issueDate = q.getIssueDate();
        v.expireDate = q.getExpireDate();
        v.remark = q.getRemark();
        v.fileName = q.getFileName();
        v.hasFile = q.getFilePath() != null && !q.getFilePath().isBlank();
        if (v.hasFile) {
            v.previewUrl = "/api/supplier/qualifications/" + q.getId() + "/preview";
            v.downloadUrl = "/api/supplier/qualifications/" + q.getId() + "/download";
        }
        if (q.getExpireDate() == null) {
            v.expireState = "LONG_TERM";
            v.expireStateLabel = "长期有效";
        } else {
            long days = ChronoUnit.DAYS.between(LocalDate.now(), q.getExpireDate());
            v.expireDays = days;
            if (days < 0) {
                v.expireState = "EXPIRED";
                v.expireStateLabel = "已过期";
            } else if (days <= SupConstants.QUAL_EXPIRE_WARN_DAYS) {
                v.expireState = "WARN";
                v.expireStateLabel = "即将到期";
            } else {
                v.expireState = "OK";
                v.expireStateLabel = "有效";
            }
        }
        return v;
    }

    /**
     * 磁盘文件名就是内容 MD5（见 FileStorageService），预览转 PDF 的缓存键需要它。
     * sup_qualification 没有 md5 列，直接从相对路径的文件名反解，避免为一个缓存键加字段。
     */
    public static String md5Of(String relPath) {
        if (relPath == null || relPath.isBlank()) {
            return null;
        }
        String name = relPath.substring(relPath.lastIndexOf('/') + 1);
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    /** 从相对路径推断扩展名，用于 preview 的 Content-Type 分支 */
    public static String extOf(String relPath) {
        if (relPath == null || relPath.isBlank()) {
            return "";
        }
        String name = relPath.substring(relPath.lastIndexOf('/') + 1);
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(dot + 1).toLowerCase() : "";
    }
}
