package com.company.pm.inventory.dto.request;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/** 盘点单新建请求 */
@Data
public class CheckCreateRequest {
    private Long warehouseId;
    /** ALL / PARTIAL */
    private String scope;
    private LocalDate checkDate;
    /** 抽盘时指定的物料 id 列表；全盘可空 */
    private java.util.List<Long> materialIds;
    private String remark;
}
