package com.company.pm.inventory.dto.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** 物料导入结果：部分成功，失败行不入库，明细带回前端 */
@Data
public class MaterialImportResultVo {

    private int created;
    private int updated;
    private int skipped;
    private int total;
    private List<RowError> errors = new ArrayList<>();

    @Data
    public static class RowError {
        private int row;
        private String field;
        private String message;

        public RowError() {
        }

        public RowError(int row, String field, String message) {
            this.row = row;
            this.field = field;
            this.message = message;
        }
    }

    public void addError(int row, String field, String message) {
        if (errors.size() < 200) {
            errors.add(new RowError(row, field, message));
        }
    }
}
