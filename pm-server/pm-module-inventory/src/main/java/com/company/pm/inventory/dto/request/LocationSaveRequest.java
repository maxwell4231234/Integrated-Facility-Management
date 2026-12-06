package com.company.pm.inventory.dto.request;

import lombok.Data;

/** 货位保存请求 */
@Data
public class LocationSaveRequest {
    private Long warehouseId;
    private String code;
    private String name;
    private Integer sortNo;
    private Integer active;
}
