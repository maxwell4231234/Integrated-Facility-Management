package com.company.pm.inspection.support;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

/**
 * 当天任务号已用到的最大序号（从 {@code ins_task} 反推）。
 *
 * <p>为什么不让 {@code sys_seq} 自己负责：序号表不知道业务表用到了哪，
 * 而从备份恢复/老库迁移/手工造数的库里，游标常常落后于实际数据。
 * 以任务表为准、每次取号前对齐一次，是最省事又不会撞唯一键的做法。
 *
 * <p>取 {@code MAX(task_no)} 靠字典序：同一天序号位数相同时字典序 = 数值序。
 * 一天超过 9999 条任务会出现 4 位与 5 位混排、字典序失真，
 * 那时退回最坏情况也只是撞号后由唯一键拦住（生成作业按天记录失败、下轮继续），不会写错数据。
 */
@Component
public class InsTaskNoFloor implements InsTaskNoGenerator.Floor {

    private final JdbcTemplate jdbcTemplate;

    public InsTaskNoFloor(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public long of(LocalDate date) {
        String prefix = InsTaskNoGenerator.PREFIX + date.format(InsTaskNoGenerator.DAY) + "-";
        List<String> rows = jdbcTemplate.queryForList(
                "SELECT MAX(task_no) FROM ins_task WHERE biz_date = ? AND task_no LIKE ?",
                String.class, date, prefix + "%");
        if (rows.isEmpty() || rows.get(0) == null) {
            return 0L;
        }
        String no = rows.get(0);
        int dash = no.lastIndexOf('-');
        if (dash < 0 || dash == no.length() - 1) {
            return 0L;
        }
        try {
            return Long.parseLong(no.substring(dash + 1));
        } catch (NumberFormatException e) {
            return 0L;
        }
    }
}
