package com.company.pm.inspection.support;

import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.entity.InsPlan;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 周期计算器的边界全集。这里的每个用例都是线上真会碰到的：2 月、闰年、跨年、
 * 半月 1/16、季度 1,4,7,10@10、CUSTOM_DAYS 的 N=0、跨天班的 biz_date。
 *
 * <p>改这个类的口径前先改这里，改不动就别改 —— 周期算错一天，任务就是错一天。
 */
class InsCycleCalculatorTest {

    private final InsCycleCalculator calc = new InsCycleCalculator();

    /** 造一条最小可用的计划：只填周期相关字段 */
    private static InsPlan plan(String cycleType, String cycleValue) {
        InsPlan p = new InsPlan();
        p.setId(1L);
        p.setCycleType(cycleType);
        p.setCycleValue(cycleValue);
        p.setRunTimes("08:00");
        p.setWindowStart("08:00");
        p.setWindowEnd("10:00");
        p.setCrossDay(0);
        p.setEffectiveFrom(LocalDate.of(2026, 1, 1));
        return p;
    }

    private static LocalDate d(int y, int m, int day) {
        return LocalDate.of(y, m, day);
    }

    // ------------------------------------------------------------------ DAY

    @Test
    @DisplayName("DAY：365 天全跑，跨年也不停")
    void dayEveryDay() {
        InsPlan p = plan(InsConstants.CYCLE_DAY, null);
        assertTrue(calc.due(p, d(2026, 12, 31)));
        assertTrue(calc.due(p, d(2027, 1, 1)));
        assertTrue(calc.due(p, d(2024, 2, 29)));
    }

    // ------------------------------------------------------------------ WEEK

    @Test
    @DisplayName("WEEK：1,3,5 只跑周一/周三/周五（1=周一，不是周日）")
    void weekOnCsvDays() {
        InsPlan p = plan(InsConstants.CYCLE_WEEK, "1,3,5");
        // 2026-12-07 是周一
        assertTrue(calc.due(p, d(2026, 12, 7)), "周一");
        assertFalse(calc.due(p, d(2026, 12, 8)), "周二");
        assertTrue(calc.due(p, d(2026, 12, 9)), "周三");
        assertTrue(calc.due(p, d(2026, 12, 11)), "周五");
        assertFalse(calc.due(p, d(2026, 12, 13)), "周日");
    }

    @Test
    @DisplayName("WEEK：7 是周日，不是周一")
    void weekDay7IsSunday() {
        InsPlan p = plan(InsConstants.CYCLE_WEEK, "7");
        assertTrue(calc.due(p, d(2026, 12, 13)), "2026-12-13 周日");
        assertFalse(calc.due(p, d(2026, 12, 7)), "周一是 1");
    }

    @Test
    @DisplayName("WEEK：cycle_value 为空 → 不跑（不是每天都跑）")
    void weekEmptyValue() {
        assertFalse(calc.due(plan(InsConstants.CYCLE_WEEK, null), d(2026, 12, 7)));
        assertFalse(calc.due(plan(InsConstants.CYCLE_WEEK, ""), d(2026, 12, 7)));
    }

    // ------------------------------------------------------------------ HALF_MONTH

    @Test
    @DisplayName("HALF_MONTH：只有 1 号和 16 号，2 月也一样，不看 cycle_value")
    void halfMonthOnly1And16() {
        InsPlan p = plan(InsConstants.CYCLE_HALF_MONTH, "随便填也不影响");
        assertTrue(calc.due(p, d(2026, 12, 1)));
        assertTrue(calc.due(p, d(2026, 12, 16)));
        assertFalse(calc.due(p, d(2026, 12, 15)));
        assertFalse(calc.due(p, d(2026, 12, 17)));
        // 2 月：1 号与 16 号都存在，不需要月末兜底
        assertTrue(calc.due(p, d(2026, 2, 1)));
        assertTrue(calc.due(p, d(2026, 2, 16)));
    }

    // ------------------------------------------------------------------ MONTH

    @Test
    @DisplayName("MONTH：每月 15 号，闰年 2 月不误触发")
    void monthOn15th() {
        InsPlan p = plan(InsConstants.CYCLE_MONTH, "15");
        assertTrue(calc.due(p, d(2026, 1, 15)));
        assertTrue(calc.due(p, d(2026, 2, 15)));
        assertFalse(calc.due(p, d(2026, 2, 14)));
        assertFalse(calc.due(p, d(2024, 2, 29)), "闰日不是 15 号");
    }

    @Test
    @DisplayName("MONTH：配 28 号，闰年 2 月 29 号不触发，2 月 28 号照跑")
    void monthOn28thInLeapYear() {
        InsPlan p = plan(InsConstants.CYCLE_MONTH, "28");
        assertTrue(calc.due(p, d(2024, 2, 28)));
        assertFalse(calc.due(p, d(2024, 2, 29)));
        assertTrue(calc.due(p, d(2025, 2, 28)));
    }

    @Test
    @DisplayName("MONTH：配 31 号（保存时本应拦住），2 月不触发、1 月触发 —— 不做月末兜底")
    void monthOn31stNoFallback() {
        InsPlan p = plan(InsConstants.CYCLE_MONTH, "31");
        assertTrue(calc.due(p, d(2026, 1, 31)));
        assertFalse(calc.due(p, d(2026, 2, 28)), "2 月没有 31 号，静默不跑，靠保存校验兜住");
        assertFalse(calc.due(p, d(2026, 4, 30)));
    }

    // ------------------------------------------------------------------ QUARTER

    @Test
    @DisplayName("QUARTER：1,4,7,10@10 —— 每季首月 10 号")
    void quarterFirstMonthDay10() {
        InsPlan p = plan(InsConstants.CYCLE_QUARTER, "1,4,7,10@10");
        assertTrue(calc.due(p, d(2026, 1, 10)));
        assertTrue(calc.due(p, d(2026, 4, 10)));
        assertTrue(calc.due(p, d(2026, 7, 10)));
        assertTrue(calc.due(p, d(2026, 10, 10)));
        assertFalse(calc.due(p, d(2026, 1, 11)), "日不对");
        assertFalse(calc.due(p, d(2026, 2, 10)), "非首月");
        assertFalse(calc.due(p, d(2026, 12, 10)), "12 月不在 csv 里");
    }

    @Test
    @DisplayName("QUARTER：缺 @ 或 @ 后非数字 → 不跑，不抛异常")
    void quarterBadValue() {
        assertFalse(calc.due(plan(InsConstants.CYCLE_QUARTER, "1,4,7,10"), d(2026, 1, 10)));
        assertFalse(calc.due(plan(InsConstants.CYCLE_QUARTER, "1,4,7,10@x"), d(2026, 1, 10)));
        assertFalse(calc.due(plan(InsConstants.CYCLE_QUARTER, null), d(2026, 1, 10)));
    }

    // ------------------------------------------------------------------ CUSTOM_DAYS

    @Test
    @DisplayName("CUSTOM_DAYS：从生效日起每 3 天，跨年连续（12-30 → 01-02 → 01-05）")
    void customDaysCrossYear() {
        InsPlan p = plan(InsConstants.CYCLE_CUSTOM_DAYS, "3");
        p.setEffectiveFrom(d(2026, 12, 30));
        assertTrue(calc.due(p, d(2026, 12, 30)), "第 0 天");
        assertFalse(calc.due(p, d(2026, 12, 31)), "第 1 天");
        assertFalse(calc.due(p, d(2027, 1, 1)), "第 2 天，跨年了但不整除 3");
        assertTrue(calc.due(p, d(2027, 1, 2)), "第 3 天");
        assertTrue(calc.due(p, d(2027, 1, 5)), "第 6 天");
    }

    @Test
    @DisplayName("CUSTOM_DAYS：生效日之前不跑")
    void customDaysBeforeEffective() {
        InsPlan p = plan(InsConstants.CYCLE_CUSTOM_DAYS, "2");
        p.setEffectiveFrom(d(2026, 6, 1));
        assertFalse(calc.due(p, d(2026, 5, 31)));
        assertTrue(calc.due(p, d(2026, 6, 1)));
    }

    @Test
    @DisplayName("CUSTOM_DAYS：N=0 不除零、不抛异常，直接 false")
    void customDaysZeroDoesNotDivideByZero() {
        InsPlan p = plan(InsConstants.CYCLE_CUSTOM_DAYS, "0");
        assertFalse(calc.due(p, d(2026, 6, 1)));
        InsPlan neg = plan(InsConstants.CYCLE_CUSTOM_DAYS, "-3");
        assertFalse(calc.due(neg, d(2026, 6, 1)));
    }

    @Test
    @DisplayName("CUSTOM_DAYS：缺 effective_from → false")
    void customDaysNoEffectiveFrom() {
        InsPlan p = plan(InsConstants.CYCLE_CUSTOM_DAYS, "3");
        p.setEffectiveFrom(null);
        assertFalse(calc.due(p, d(2026, 6, 1)));
    }

    // ------------------------------------------------------------------ 杂项

    @Test
    @DisplayName("未知 cycle_type 一律 false，不抛异常")
    void unknownCycleType() {
        assertFalse(calc.due(plan("YEARLY", "1"), d(2026, 1, 1)));
        assertFalse(calc.due(plan(null, "1"), d(2026, 1, 1)));
        assertFalse(calc.due(null, d(2026, 1, 1)));
    }

    // ------------------------------------------------------------------ 时间窗

    @Test
    @DisplayName("窗口 08:00→10:00：不跨天，biz_date 就是当天")
    void normalWindow() {
        InsPlan p = plan(InsConstants.CYCLE_DAY, null);
        LocalDate day = d(2026, 12, 10);
        assertFalse(calc.crossDay(p));
        assertEquals(LocalDateTime.of(2026, 12, 10, 8, 0), calc.windowStart(p, day));
        assertEquals(LocalDateTime.of(2026, 12, 10, 10, 0), calc.windowEnd(p, day));
        assertEquals(day, calc.bizDate(p, day));
    }

    @Test
    @DisplayName("窗口 22:00→02:00：跨天，结束落到次日，biz_date 仍是开始日")
    void crossDayWindow() {
        InsPlan p = plan(InsConstants.CYCLE_DAY, null);
        p.setWindowStart("22:00");
        p.setWindowEnd("02:00");
        LocalDate day = d(2026, 12, 10);
        assertTrue(calc.crossDay(p));
        assertEquals(LocalDateTime.of(2026, 12, 10, 22, 0), calc.windowStart(p, day));
        assertEquals(LocalDateTime.of(2026, 12, 11, 2, 0), calc.windowEnd(p, day),
                "夜班窗口结束在次日 02:00");
        assertEquals(day, calc.bizDate(p, day), "夜班任务归属开始日 12-10，不是 12-11");
    }

    @Test
    @DisplayName("窗口起止相同（08:00→08:00）也视为跨天：24 小时窗口，不是零长度")
    void sameStartEndIsCrossDay() {
        InsPlan p = plan(InsConstants.CYCLE_DAY, null);
        p.setWindowStart("08:00");
        p.setWindowEnd("08:00");
        assertTrue(calc.crossDay(p));
        assertEquals(LocalDateTime.of(2026, 12, 11, 8, 0), calc.windowEnd(p, d(2026, 12, 10)));
    }

    @Test
    @DisplayName("cross_day=1 但 end>start：配置矛盾，按不跨天处理，不把窗口撑成 26 小时")
    void crossDayFlagButWindowNotCrossing() {
        InsPlan p = plan(InsConstants.CYCLE_DAY, null);
        p.setWindowStart("08:00");
        p.setWindowEnd("10:00");
        p.setCrossDay(1);
        assertFalse(calc.crossDay(p));
        assertEquals(LocalDateTime.of(2026, 12, 10, 10, 0), calc.windowEnd(p, d(2026, 12, 10)));
    }

    @Test
    @DisplayName("非法时间兜底成 08:00 / 10:00，不抛异常")
    void badTimeFallsBack() {
        InsPlan p = plan(InsConstants.CYCLE_DAY, null);
        p.setWindowStart("abc");
        p.setWindowEnd("25:99");
        assertEquals(LocalDateTime.of(2026, 12, 10, 8, 0), calc.windowStart(p, d(2026, 12, 10)));
        assertEquals(LocalDateTime.of(2026, 12, 10, 10, 0), calc.windowEnd(p, d(2026, 12, 10)));
    }

    @Test
    @DisplayName("手填的 8:00 也能解析（不要求补零）")
    void singleDigitHour() {
        InsPlan p = plan(InsConstants.CYCLE_DAY, null);
        p.setWindowStart("8:00");
        p.setWindowEnd("9:30");
        assertEquals(LocalDateTime.of(2026, 12, 10, 8, 0), calc.windowStart(p, d(2026, 12, 10)));
        assertEquals(LocalDateTime.of(2026, 12, 10, 9, 30), calc.windowEnd(p, d(2026, 12, 10)));
    }

    // ------------------------------------------------------------------ run_times / slot

    @Test
    @DisplayName("run_times 08:00,20:00 → 两个 slot，窗口共用同一对起止")
    void runTimesTwoSlots() {
        InsPlan p = plan(InsConstants.CYCLE_DAY, null);
        p.setRunTimes("08:00,20:00");
        List<String> times = calc.runTimes(p);
        assertEquals(2, times.size());
        assertEquals("08:00", times.get(0));
        assertEquals("20:00", times.get(1));
        // slot 1 的窗口与 slot 0 完全相同，只差 slot 号
        assertEquals(calc.windowStart(p, d(2026, 12, 10)), calc.windowStart(p, d(2026, 12, 10)));
    }

    @Test
    @DisplayName("run_times 空白项被丢掉，全是空则兜底一个 08:00（保证至少一个 slot）")
    void runTimesBlankFallback() {
        InsPlan p = plan(InsConstants.CYCLE_DAY, null);
        p.setRunTimes(" 08:00 , , 20:00 ");
        assertEquals(List.of("08:00", "20:00"), calc.runTimes(p));

        p.setRunTimes("  ");
        assertEquals(List.of("08:00"), calc.runTimes(p));

        p.setRunTimes(null);
        assertEquals(List.of("08:00"), calc.runTimes(p));
    }

    @Test
    @DisplayName("isWeekend：周六周日为真，周一到周五为假")
    void weekend() {
        assertFalse(calc.isWeekend(d(2026, 12, 7)), "周一");
        assertFalse(calc.isWeekend(d(2026, 12, 11)), "周五");
        assertTrue(calc.isWeekend(d(2026, 12, 12)), "周六");
        assertTrue(calc.isWeekend(d(2026, 12, 13)), "周日");
    }

    // ------------------------------------------------------------------ 中文描述

    @Test
    @DisplayName("describe：六种周期各给一句人话，前端列表与表单回显都靠它")
    void describeAllCycles() {
        assertEquals("每天", calc.describe(plan(InsConstants.CYCLE_DAY, null)));
        assertEquals("每月 1、16 号", calc.describe(plan(InsConstants.CYCLE_HALF_MONTH, null)));
        assertEquals("每周周一、周三、周五", calc.describe(plan(InsConstants.CYCLE_WEEK, "1,3,5")));
        assertEquals("每月 15 号", calc.describe(plan(InsConstants.CYCLE_MONTH, "15")));
        assertEquals("每季首月（1/4/7/10 月）10 号",
                calc.describe(plan(InsConstants.CYCLE_QUARTER, "1,4,7,10@10")));
        assertEquals("每 5 天", calc.describe(plan(InsConstants.CYCLE_CUSTOM_DAYS, "5")));
    }

    @Test
    @DisplayName("describe：配置不完整时给提示文案，不抛异常、不显示 null")
    void describeBadConfig() {
        assertEquals("每周（未指定周几）", calc.describe(plan(InsConstants.CYCLE_WEEK, "")));
        assertEquals("每月（未指定日期）", calc.describe(plan(InsConstants.CYCLE_MONTH, null)));
        assertEquals("每季度（配置不完整）", calc.describe(plan(InsConstants.CYCLE_QUARTER, "1,4,7,10")));
        assertEquals("每 N 天（配置不完整）", calc.describe(plan(InsConstants.CYCLE_CUSTOM_DAYS, "0")));
        assertEquals("", calc.describe(null));
    }
}
