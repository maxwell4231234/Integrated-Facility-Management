package com.company.pm.boot.file;

import lombok.Data;

/**
 * 一次预览缓存轮转的结果。
 */
@Data
public class CleanResult {

    /** 保留天数 */
    private int keepDays;
    /** 扫到的候选文件数（pdf + tmp 目录） */
    private int scanned;
    private int deleted;
    private long bytes;
    private long costMs;
}
