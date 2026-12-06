package com.company.pm.inventory.dto.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** 盘点单 VO（含明细） */
@Data
public class CheckVo {
    private Long id;
    private String checkNo;
    private Long warehouseId;
    private String warehouseName;
    private String scope;
    private String scopeLabel;
    private String status;
    private String statusLabel;
    private LocalDate checkDate;
    private Long checkerId;
    private String checkerName;
    private String remark;
    private int diffCount;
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
        private BigDecimal bookQty;
        private BigDecimal actualQty;
        private BigDecimal diffQty;
        private String reason;
    }
}
