package com.company.pm.inspection.support;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

/**
 * 当天异常单号已用到的最大序号（从 {@code ins_issue} 反推）。
 *
 * <p>同 {@link InsRecordNoFloor}：以业务表为准、取号前对齐一次，避免「恢复库/补数后游标落后
 * → 第一次建单就撞 {@code uk_ins_issue_no}」。
 */
@Component
public class InsIssueNoFloor implements InsIssueNoGenerator.Floor {

    private final JdbcTemplate jdbcTemplate;

    public InsIssueNoFloor(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public long of(LocalDate date) {
        String prefix = InsIssueNoGenerator.PREFIX + date.format(InsIssueNoGenerator.DAY) + "-";
        List<String> rows = jdbcTemplate.queryForList(
                "SELECT MAX(issue_no) FROM ins_issue WHERE issue_no LIKE ?",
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
