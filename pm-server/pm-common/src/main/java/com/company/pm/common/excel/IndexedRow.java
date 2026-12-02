package com.company.pm.common.excel;

/**
 * 带原始行号的导入行，用于「行号 + 字段 + 原因」的失败明细。
 */
public class IndexedRow<T> {

    private final int rowNo;
    private final T data;

    public IndexedRow(int rowNo, T data) {
        this.rowNo = rowNo;
        this.data = data;
    }

    public int getRowNo() {
        return rowNo;
    }

    public T getData() {
        return data;
    }
}
