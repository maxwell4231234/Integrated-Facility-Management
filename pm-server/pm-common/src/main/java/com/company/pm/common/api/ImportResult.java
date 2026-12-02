package com.company.pm.common.api;

import java.util.ArrayList;
import java.util.List;

/**
 * 导入结果：{ successCount, failCount, failRows:[{row, field, reason}] }
 */
public class ImportResult {

    private int successCount;
    private int failCount;
    private List<FailRow> failRows = new ArrayList<>();

    public void addFail(int row, String field, String reason) {
        this.failRows.add(new FailRow(row, field, reason));
        this.failCount++;
    }

    public void success(int n) {
        this.successCount += n;
    }

    public int getSuccessCount() {
        return successCount;
    }

    public int getFailCount() {
        return failRows.size();
    }

    public List<FailRow> getFailRows() {
        return failRows;
    }

    public static class FailRow {
        private Integer row;
        private String field;
        private String reason;

        public FailRow() {
        }

        public FailRow(Integer row, String field, String reason) {
            this.row = row;
            this.field = field;
            this.reason = reason;
        }

        public Integer getRow() {
            return row;
        }

        public void setRow(Integer row) {
            this.row = row;
        }

        public String getField() {
            return field;
        }

        public void setField(String field) {
            this.field = field;
        }

        public String getReason() {
            return reason;
        }

        public void setReason(String reason) {
            this.reason = reason;
        }
    }
}
