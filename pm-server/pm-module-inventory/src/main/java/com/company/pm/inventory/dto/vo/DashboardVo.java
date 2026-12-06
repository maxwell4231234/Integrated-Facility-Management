package com.company.pm.inventory.dto.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** 仓库概览 VO */
@Data
public class DashboardVo {
    private long materialCount;
    private long supplierCount;
    private long warehouseCount;
    private long lowStockCount;
    private long expiringCount;
    private BigDecimal stockValue;
    private List<MonthFlow> monthly = new ArrayList<>();
    /** 预警清单：低库存 + 临期失效，最多 50 条 */
    private List<AlertItem> alerts = new ArrayList<>();

    @Data
    public static class MonthFlow {
        private int month;
        private BigDecimal inQty;
        private BigDecimal outQty;

        public MonthFlow(int month, BigDecimal inQty, BigDecimal outQty) {
            this.month = month;
            this.inQty = inQty;
            this.outQty = outQty;
        }
    }

    /** 预警清单条目 */
    @Data
    public static class AlertItem {
        private Long materialId;
        private String code;
        private String name;
        private String spec;
        private String unit;
        private String kindLabel;
        private BigDecimal qty;
        private BigDecimal minStock;
        private Integer shelfLifeDays;
        /** LOW = 低库存，EXPIRE = 临期失效（可同时命中两档） */
        private String type;
        /** 临期时的预计失效日期（yyyy-MM-dd），低库存时为 null */
        private String expireDate;
    }
}
