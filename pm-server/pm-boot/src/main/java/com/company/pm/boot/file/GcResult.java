package com.company.pm.boot.file;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 一次文件回收的结果。
 */
@Data
public class GcResult {

    /** true = 只统计没真搬 */
    private boolean dryRun;
    /** 扫到的文件总数 */
    private int scanned;
    /** 有引用、保留的文件数 */
    private int kept;
    /** 判定为孤儿（已过保护期）的文件数 */
    private int orphan;
    /** 实际搬到 .gc 目录的文件数 */
    private int moved;
    /** 释放的字节数（moved 的合计） */
    private long bytes;
    /** 被保护期挡下的文件数：没引用但太新，下轮再看 */
    private int protectedNew;
    /** 命中单次上限后没处理的孤儿数 */
    private int skippedByLimit;
    /** 目录前缀（报告包）命中的文件数 */
    private int keptByBundle;
    private long costMs;
    /** 明细样例，最多 50 条 */
    private List<String> samples = new ArrayList<>();
}
