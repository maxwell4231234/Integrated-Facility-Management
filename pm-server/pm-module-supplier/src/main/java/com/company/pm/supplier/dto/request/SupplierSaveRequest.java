package com.company.pm.supplier.dto.request;

import lombok.Data;

import java.time.LocalDate;

/**
 * 供应商新增/编辑入参。
 * 编码由后端生成，准入状态只能走 /status 接口，二者都不在本请求里。
 */
@Data
public class SupplierSaveRequest {

    private String name;
    private String shortName;
    private String creditCode;
    /** SERVICE / ENGINEERING / MATERIAL / LEASE / OTHER */
    private String supplierType;
    private String contact;
    private String phone;
    private String email;
    private String address;
    private String taxNo;
    private String bankName;
    private String bankAccount;
    private String categoryScope;
    private LocalDate cooperateStart;
    private Integer active;
    private String remark;
}
