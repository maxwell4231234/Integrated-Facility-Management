package com.company.pm.inventory.dto.request;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** 出入库单保存请求（含明细行） */
@Data
public class OrderSaveRequest {
    /** IN / OUT */
    private String type;
    /** 业务类型，见 InvConstants */
    private String bizType;
    private Long warehouseId;
    private Long supplierId;
    private LocalDate occurDate;
    private String remark;
    private List<Item> items;

    @Data
    public static class Item {
        private Long materialId;
        private Long locationId;
        private BigDecimal qty;
        private BigDecimal refPrice;
        private String note;
    }
}
