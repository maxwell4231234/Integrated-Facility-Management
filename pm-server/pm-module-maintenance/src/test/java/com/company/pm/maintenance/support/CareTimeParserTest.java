package com.company.pm.maintenance.support;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 保养时间解析。历史数据写法五花八门，这里把见过的形态和异常输入都固定下来。
 */
class CareTimeParserTest {

    private static LocalDateTime dt(int y, int m, int d) {
        return LocalDateTime.of(y, m, d, 0, 0);
    }

    @Test
    @DisplayName("日期范围：3.02-3.03，年份取报告年度")
    void rangeWithFallbackYear() {
        CareTimeParser.Range r = CareTimeParser.parse("3.02-3.03", 2026);
        assertNotNull(r);
        assertEquals(dt(2026, 3, 2), r.start());
        assertEquals(dt(2026, 3, 3), r.end());
    }

    @Test
    @DisplayName("单日：3.02，只有开始没有结束")
    void singleDay() {
        CareTimeParser.Range r = CareTimeParser.parse("3.02", 2026);
        assertNotNull(r);
        assertEquals(dt(2026, 3, 2), r.start());
        assertNull(r.end());
    }

    @Test
    @DisplayName("文本自带年份：2026.3.2-3.3，优先于报告年度")
    void yearInTextWins() {
        CareTimeParser.Range r = CareTimeParser.parse("2026.3.2-3.3", 2020);
        assertNotNull(r);
        assertEquals(dt(2026, 3, 2), r.start());
        assertEquals(dt(2026, 3, 3), r.end());
    }

    @Test
    @DisplayName("中文写法：2026年3月2日-3月3日")
    void chineseStyle() {
        CareTimeParser.Range r = CareTimeParser.parse("2026年3月2日-3月3日", null);
        assertNotNull(r);
        assertEquals(dt(2026, 3, 2), r.start());
        assertEquals(dt(2026, 3, 3), r.end());
    }

    @Test
    @DisplayName("斜杠写法：3/2-3/3")
    void slashStyle() {
        CareTimeParser.Range r = CareTimeParser.parse("3/2-3/3", 2026);
        assertNotNull(r);
        assertEquals(dt(2026, 3, 2), r.start());
        assertEquals(dt(2026, 3, 3), r.end());
    }

    @Test
    @DisplayName("跨年：12.31-1.02，结束推到下一年")
    void crossYear() {
        CareTimeParser.Range r = CareTimeParser.parse("12.31-1.02", 2026);
        assertNotNull(r);
        assertEquals(dt(2026, 12, 31), r.start());
        assertEquals(dt(2027, 1, 2), r.end());
    }

    @Test
    @DisplayName("带尾注：3.02-3.03（上午）")
    void withSuffix() {
        CareTimeParser.Range r = CareTimeParser.parse("3.02-3.03（上午）", 2026);
        assertNotNull(r);
        assertEquals(dt(2026, 3, 2), r.start());
        assertEquals(dt(2026, 3, 3), r.end());
    }

    @Test
    @DisplayName("两位月日：3.2-3.3 与 3.02-3.03 等价")
    void singleDigitDay() {
        CareTimeParser.Range r = CareTimeParser.parse("3.2-3.3", 2026);
        assertNotNull(r);
        assertEquals(dt(2026, 3, 2), r.start());
        assertEquals(dt(2026, 3, 3), r.end());
    }

    @Test
    @DisplayName("无法解析的文本返回 null，不抛异常")
    void unparseable() {
        assertNull(CareTimeParser.parse("无异常", 2026));
        assertNull(CareTimeParser.parse("已完成", 2026));
        assertNull(CareTimeParser.parse("", 2026));
        assertNull(CareTimeParser.parse("   ", 2026));
        assertNull(CareTimeParser.parse(null, 2026));
    }

    @Test
    @DisplayName("非法日期返回 null：2 月 30 日、13 月")
    void invalidDate() {
        assertNull(CareTimeParser.parse("2.30-3.01", 2026));
        assertNull(CareTimeParser.parse("13.01", 2026));
        assertNull(CareTimeParser.parse("0.05", 2026));
    }

    @Test
    @DisplayName("没传报告年度时用当前年份兜底，不返回 null")
    void fallbackToCurrentYear() {
        CareTimeParser.Range r = CareTimeParser.parse("3.02", null);
        assertNotNull(r);
        assertEquals(3, r.start().getMonthValue());
        assertEquals(2, r.start().getDayOfMonth());
    }
}
