package com.company.pm.maintenance.support;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 保养时间解析：把历史自由文本（如 {@code "3.02-3.03"}）解析成结构化时间范围。
 *
 * <p>只用于迁移与「用户没填日期但填了文本」的兜底。解析失败一律返回 {@code null}，
 * <b>绝不抛异常</b> —— 历史数据五花八门，解析不了就保留原文，不能让迁移中断。
 *
 * <p>支持的写法：
 * <pre>
 *   3.02-3.03          → 2026-03-02 ~ 2026-03-03（年份取报告年度）
 *   3.02               → 2026-03-02 ~ null
 *   2026.3.2-3.3       → 2026-03-02 ~ 2026-03-03（文本自带年份，优先于报告年度）
 *   2026年3月2日-3月3日  → 同上
 *   3/2-3/3            → 同上（斜杠分隔）
 *   12.31-1.02         → 2026-12-31 ~ 2027-01-02（结束早于开始视为跨年）
 *   无异常              → null
 * </pre>
 */
public final class CareTimeParser {

    /** 文本头部可能自带的年份：2026. / 2026年 */
    private static final Pattern P_YEAR = Pattern.compile("^\\s*(\\d{4})\\s*[.年]");
    /** 月日对：3.02 / 3月2日 / 3/2 */
    private static final Pattern P_MD = Pattern.compile("(\\d{1,2})\\s*[.月/]\\s*(\\d{1,2})\\s*日?");

    private CareTimeParser() {
    }

    /** 解析结果：start 必有，end 可能为空（只写了单日） */
    public record Range(LocalDateTime start, LocalDateTime end) {
    }

    /**
     * @param text         原始文本
     * @param fallbackYear 文本没写年份时用的年份（通常取 report_year）
     * @return 解析结果；无法解析返回 null
     */
    public static Range parse(String text, Integer fallbackYear) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String s = text.trim();

        Integer year = null;
        Matcher my = P_YEAR.matcher(s);
        if (my.find()) {
            year = parseInt(my.group(1));
            if (year == null) {
                return null;
            }
            s = s.substring(my.end());
        }
        if (year == null) {
            year = fallbackYear;
        }
        if (year == null) {
            year = LocalDate.now().getYear();
        }

        List<int[]> pairs = new ArrayList<>(2);
        Matcher mm = P_MD.matcher(s);
        while (mm.find() && pairs.size() < 2) {
            Integer mo = parseInt(mm.group(1));
            Integer da = parseInt(mm.group(2));
            if (mo == null || da == null) {
                return null;
            }
            pairs.add(new int[]{mo, da});
        }
        if (pairs.isEmpty()) {
            return null;
        }

        LocalDateTime start = atStartOfDay(year, pairs.get(0)[0], pairs.get(0)[1]);
        if (start == null) {
            return null;
        }
        LocalDateTime end = null;
        if (pairs.size() > 1) {
            end = atStartOfDay(year, pairs.get(1)[0], pairs.get(1)[1]);
            if (end == null) {
                return null;
            }
            // 12.31-1.02 这种跨年写法：结束早于开始就往后推一年
            if (end.isBefore(start)) {
                end = end.plusYears(1);
            }
        }
        return new Range(start, end);
    }

    private static LocalDateTime atStartOfDay(int year, int month, int day) {
        try {
            return LocalDate.of(year, month, day).atStartOfDay();
        } catch (DateTimeException e) {
            // 2 月 30 日、13 月之类
            return null;
        }
    }

    private static Integer parseInt(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
