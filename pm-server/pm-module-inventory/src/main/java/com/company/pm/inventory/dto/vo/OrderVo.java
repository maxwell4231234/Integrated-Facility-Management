package com.company.pm.inventory.dto.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** 出入库单 VO（含明细） */
@Data
public class OrderVo {
    private Long id;
    private String orderNo;
    private String type;
    private String typeLabel;
    private String bizType;
    private String bizTypeLabel;
    private Long warehouseId;
    private String warehouseName;
    private Long relatedOrderId;
    private String relatedOrderNo;
    private Long supplierId;
    private String supplierName;
    private Long operatorId;
    private String operatorName;
    private LocalDate occurDate;
    private String status;
    private String statusLabel;
    private String remark;
    private BigDecimal totalAmount;
    private LocalDateTime createdAt;
    private List<Item> items;

    @Data
    public static class Item {
        private Long id;
        private Long materialId;
        private String materialCode;
        private String materialName;
        private String unit;
        private Long locationId;
        private String locationName;
        private BigDecimal qty;
        private BigDecimal refPrice;
        private BigDecimal amount;
        private String note;
    }
}
