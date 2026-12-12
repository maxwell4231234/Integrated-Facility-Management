package com.company.pm.inspection.support;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

/**
 * 当天记录号已用到的最大序号（从 {@code ins_record} 反推）。
 *
 * <p>同 {@link InsTaskNoFloor}：以业务表为准、取号前对齐一次，避免「恢复库/补数后游标落后
 * → 第一次提交就撞 {@code uk_ins_record_no} → 现场这条记录提交不上去」。
 *
 * <p>按提交日过滤：记录号日期段取 {@code created_at} 的日期，用
 * {@code record_no LIKE 'JL-yyyyMMdd-%'} 直接匹配，不依赖 {@code created_at} 时区。
 */
@Component
public class InsRecordNoFloor implements InsRecordNoGenerator.Floor {

    private final JdbcTemplate jdbcTemplate;

    public InsRecordNoFloor(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public long of(LocalDate date) {
        String prefix = InsRecordNoGenerator.PREFIX + date.format(InsRecordNoGenerator.DAY) + "-";
        List<String> rows = jdbcTemplate.queryForList(
                "SELECT MAX(record_no) FROM ins_record WHERE record_no LIKE ?",
                String.class, prefix + "%");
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
