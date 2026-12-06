package com.company.pm.inventory.dto.request;

import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/** 盘点实盘录入请求 */
@Data
public class CheckItemUpdateRequest {
    private List<Item> items;

    @Data
    public static class Item {
        private Long materialId;
        private Long locationId;
        private BigDecimal actualQty;
        private String reason;
    }
}
