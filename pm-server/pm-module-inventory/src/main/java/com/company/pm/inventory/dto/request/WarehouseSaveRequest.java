package com.company.pm.inventory.dto.request;

import lombok.Data;

/** 库房保存请求 */
@Data
public class WarehouseSaveRequest {
    private String code;
    private String name;
    private String manager;
    private String phone;
    private String address;
    private String remark;
    private Integer active;
}
