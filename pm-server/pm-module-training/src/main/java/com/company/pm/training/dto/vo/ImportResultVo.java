package com.company.pm.training.dto.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 导入结果：部分成功。有效行入库，失败行不入库，错误明细带回前端展示。
 */
@Data
public class ImportResultVo {

    private int created;
    private int updated;
    private int skipped;
    /** 总解析行数（不含空行） */
    private int total;
    private List<RowError> errors = new ArrayList<>();

    @Data
    public static class RowError {
        /** Excel 行号（含表头，从 1 开始） */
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
