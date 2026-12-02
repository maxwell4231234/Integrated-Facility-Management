package com.company.pm.equipment.dto.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 反推结果。dryRun 时只返回 rows，不落库。
 * status：MATCH 已匹配 / CREATED 已新建 / LINKED 已挂接 / SKIPPED 跳过 / FAIL 解析失败
 */
@Data
public class DeriveResultVo {

    private boolean dryRun;
    private int total;
    private int created;
    private int linked;
    private int skipped;
    private int failed;
    private List<Row> rows = new ArrayList<>();

    @Data
    public static class Row {
        private Integer rowNo;
        private Long itemId;
        private String itemName;
        private String itemSystem;
        private String parsedName;
        private String parsedSystem;
        private String parsedLocation;
        private String parsedFloor;
        private String eqpNo;
        private Long assetId;
        private String status;
        private String statusLabel;
        private String message;

        public Row() {
        }

        public Row(Integer rowNo, Long itemId, String itemName, String itemSystem) {
            this.rowNo = rowNo;
            this.itemId = itemId;
            this.itemName = itemName;
            this.itemSystem = itemSystem;
        }
    }
}
