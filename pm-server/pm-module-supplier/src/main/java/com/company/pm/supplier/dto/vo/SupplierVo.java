package com.company.pm.supplier.dto.vo;

import com.company.pm.supplier.constant.SupConstants;
import com.company.pm.supplier.entity.SupSupplier;
import lombok.Data;

import java.time.LocalDate;

/** 供应商列表行 */
@Data
public class SupplierVo {

    private Long id;
    private String code;
    private String name;
    private String shortName;
    private String creditCode;
    private String supplierType;
    private String supplierTypeLabel;
    private String status;
    private String statusLabel;
    private String level;
    private String contact;
    private String phone;
    private String email;
    private String address;
    private String taxNo;
    private String bankName;
    private String bankAccount;
    private String categoryScope;
    private LocalDate cooperateStart;
    private LocalDate enterDate;
    private Integer active;
    private String remark;
    /** 资质到期数（30 天内），详情与列表红点用 */
    private Integer expiringQualCount;

    public static SupplierVo of(SupSupplier s) {
        SupplierVo v = new SupplierVo();
        v.id = s.getId();
        v.code = s.getCode();
        v.name = s.getName();
        v.shortName = s.getShortName();
        v.creditCode = s.getCreditCode();
        v.supplierType = s.getSupplierType();
        v.supplierTypeLabel = SupConstants.typeLabel(s.getSupplierType());
        v.status = s.getStatus();
        v.statusLabel = SupConstants.statusLabel(s.getStatus());
        v.level = s.getLevel();
        v.contact = s.getContact();
        v.phone = s.getPhone();
        v.email = s.getEmail();
        v.address = s.getAddress();
        v.taxNo = s.getTaxNo();
        v.bankName = s.getBankName();
        v.bankAccount = s.getBankAccount();
        v.categoryScope = s.getCategoryScope();
        v.cooperateStart = s.getCooperateStart();
        v.enterDate = s.getEnterDate();
        v.active = s.getActive();
        v.remark = s.getRemark();
        return v;
    }
}
