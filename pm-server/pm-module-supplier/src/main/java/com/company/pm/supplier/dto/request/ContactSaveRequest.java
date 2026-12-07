package com.company.pm.supplier.dto.request;

import lombok.Data;

/** 联系人新增/编辑入参。isPrimary=1 时会把同供应商原主联系人自动降级。 */
@Data
public class ContactSaveRequest {

    private String name;
    private String position;
    private String phone;
    private String email;
    /** 1 = 主联系人 */
    private Integer isPrimary;
    private String remark;
}
