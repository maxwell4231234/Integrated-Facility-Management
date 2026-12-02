package com.company.pm.common.seq;

import java.time.LocalDate;

/**
 * 业务流水号服务（归档流水、任务号、计划号等）。
 * 实现位于 system 模块，基于 sys_seq 表 + 行锁保证并发安全，跨日重置。
 */
public interface SeqService {

    /**
     * 取下一个序号。
     *
     * @param key  序列业务键，如 "archive:维保管理" / "task_no"
     * @param date 归零日期（同一天内递增，跨日重置）
     * @return 从 1 开始的序号
     */
    long next(String key, LocalDate date);
}
