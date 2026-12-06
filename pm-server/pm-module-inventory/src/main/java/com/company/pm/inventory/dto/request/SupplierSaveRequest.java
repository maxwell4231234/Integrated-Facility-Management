package com.company.pm.inventory.dto.request;

import lombok.Data;

/** 供应商保存请求 */
@Data
public class SupplierSaveRequest {
    private String code;
    private String name;
    private String contact;
    private String phone;
    private String address;
    private String taxNo;
    private String remark;
    private Integer active;
}
