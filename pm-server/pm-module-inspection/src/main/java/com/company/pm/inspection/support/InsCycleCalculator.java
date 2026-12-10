package com.company.pm.inspection.support;

import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.entity.InsPlan;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * 周期判定与时间窗计算。纯函数，不碰库、不碰 Spring 上下文，边界全部由单测固定。
 *
 * <p>六个周期的口径（方案 §4.3 / D5）：
 * <ul>
 *   <li>{@code DAY} —— 每天都跑</li>
 *   <li>{@code WEEK} —— {@code cycle_value} 是周几的 csv，1=周一 … 7=周日</li>
 *   <li>{@code HALF_MONTH} —— 固定 1 号 / 16 号，不看 {@code cycle_value}</li>
 *   <li>{@code MONTH} —— {@code cycle_value} 是几号，**只允许 1-28**（保存时校验，见 InsPlanService）；
 *       配 29-31 时 2 月永远不触发，这里不做「月末兜底」，避免发明业务规则</li>
 *   <li>{@code QUARTER} —— {@code "1,4,7,10@10"}：{@code @} 前是月份 csv，{@code @} 后是日</li>
 *   <li>{@code CUSTOM_DAYS} —— {@code cycle_value} 是 N，从 {@code effective_from} 起每 N 天一次；
 *       N &lt;= 0 直接判 false（否则 {@code n % N} 会抛 {@code ArithmeticException}）</li>
 * </ul>
 *
 * <p><b>配置非法一律返回 false + warn，不抛异常。</b>这些方法在每日定时任务里被几百条计划循环调用，
 * 一条脏计划抛出去就等于整天不生成任务，比少生成一条严重得多。
 *
 * <p><b>{@code run_times} 只决定 slot 个数，不参与窗口计算。</b>一条计划的所有班次共用
 * {@code window_start} / {@code window_end}；要不同窗口就建两条计划（方案 §4.3 明确）。
 */
@Slf4j
@Component
public class InsCycleCalculator {

    private static final LocalTime DEFAULT_START = LocalTime.of(8, 0);
    private static final LocalTime DEFAULT_END = LocalTime.of(10, 0);

    /** 兼容 "08:00" 与手填的 "8:00"、带秒的 "08:00:00" */
    private static final DateTimeFormatter FLEX_HM = DateTimeFormatter.ofPattern("H:mm");
    private static final DateTimeFormatter FLEX_HMS = DateTimeFormatter.ofPattern("H:mm:ss");

    // ------------------------------------------------------------------ 周期判定

    /**
     * 这一天该不该生成任务。
     *
     * <p>不含 {@code skip_weekend} / {@code skip_holiday}：那是「生不生成」的第二层过滤，
     * 由 {@code InsTaskGenService} 在 due 之前判，职责分开才好单独测。
     */
    public boolean due(InsPlan p, LocalDate d) {
        if (p == null || d == null || !InsConstants.isCycleType(p.getCycleType())) {
            return false;
        }
        switch (p.getCycleType()) {
            case InsConstants.CYCLE_DAY:
                return true;

            case InsConstants.CYCLE_WEEK: {
                List<Integer> days = intCsv(p.getCycleValue());
                return days.contains(d.getDayOfWeek().getValue());
            }

            case InsConstants.CYCLE_HALF_MONTH:
                return d.getDayOfMonth() == 1 || d.getDayOfMonth() == 16;

            case InsConstants.CYCLE_MONTH: {
                Integer dom = intVal(p.getCycleValue());
                return dom != null && d.getDayOfMonth() == dom;
            }

            case InsConstants.CYCLE_QUARTER: {
                String v = p.getCycleValue();
                if (v == null) {
                    warnBad(p, "QUARTER 的 cycle_value 为空，应为 1,4,7,10@10");
                    return false;
                }
                int at = v.indexOf('@');
                if (at < 0) {
                    warnBad(p, "QUARTER 的 cycle_value 缺少 @，应为 1,4,7,10@10");
                    return false;
                }
                Integer dom = intVal(v.substring(at + 1));
                if (dom == null) {
                    warnBad(p, "QUARTER 的 @ 之后不是数字：" + v);
                    return false;
                }
                return intCsv(v.substring(0, at)).contains(d.getMonthValue())
                        && d.getDayOfMonth() == dom;
            }

            case InsConstants.CYCLE_CUSTOM_DAYS: {
                Integer n = intVal(p.getCycleValue());
                if (n == null || n <= 0) {
                    warnBad(p, "CUSTOM_DAYS 的 N 必须 > 0，当前：" + p.getCycleValue());
                    return false;
                }
                if (p.getEffectiveFrom() == null) {
                    warnBad(p, "CUSTOM_DAYS 缺 effective_from，无法算间隔");
                    return false;
                }
                long between = ChronoUnit.DAYS.between(p.getEffectiveFrom(), d);
                return between >= 0 && between % n == 0;
            }

            default:
                return false;
        }
    }

    // ------------------------------------------------------------------ 班次与窗口

    /**
     * {@code run_times} 拆开，返回值的**下标就是 slot**。
     * 空配置兜底成单个 {@code "08:00"}（DDL 默认值也是它），保证至少有一个 slot。
     */
    public List<String> runTimes(InsPlan p) {
        List<String> out = new ArrayList<>();
        String v = p == null ? null : p.getRunTimes();
        if (v != null) {
            for (String s : v.split(",")) {
                String t = s.trim();
                if (!t.isEmpty()) {
                    out.add(t);
                }
            }
        }
        if (out.isEmpty()) {
            out.add("08:00");
        }
        return out;
    }

    /**
     * 窗口开始：业务日 {@code d} 当天的 {@code window_start}。
     * 跨天班次的开始也落在 {@code d} 这一天，所以 {@link #bizDate} 恒等于 {@code d}。
     */
    public LocalDateTime windowStart(InsPlan p, LocalDate d) {
        return d.atTime(timeOr(p == null ? null : p.getWindowStart(), DEFAULT_START,
                "window_start", p));
    }

    /** 窗口结束：跨天则 {@code +1d}（如 22:00 → 次日 02:00）。 */
    public LocalDateTime windowEnd(InsPlan p, LocalDate d) {
        LocalDateTime end = d.atTime(timeOr(p == null ? null : p.getWindowEnd(), DEFAULT_END,
                "window_end", p));
        return crossDay(p) ? end.plusDays(1) : end;
    }

    /**
     * 窗口是否跨天。
     *
     * <p>判据是**时间本身**：{@code end <= start} 只能理解成跨天（方案 §4.3 的写法）。
     * {@code cross_day=1} 但 {@code end > start}（如 08:00→10:00 却标了跨天）属于配置矛盾，
     * 按不跨天处理并记 warn —— 否则会把 2 小时窗口撑成 26 小时，
     * 超时判定（{@code window_end_at + delay_days}）跟着全错。
     */
    public boolean crossDay(InsPlan p) {
        if (p == null) {
            return false;
        }
        LocalTime start = timeOr(p.getWindowStart(), DEFAULT_START, "window_start", p);
        LocalTime end = timeOr(p.getWindowEnd(), DEFAULT_END, "window_end", p);
        if (!end.isAfter(start)) {
            return true;
        }
        if (p.getCrossDay() != null && p.getCrossDay() == 1) {
            log.warn("点检计划 {} 配了 cross_day=1，但窗口 {} → {} 未跨天，按不跨天处理",
                    p.getId(), p.getWindowStart(), p.getWindowEnd());
        }
        return false;
    }

    /**
     * 业务日 = 窗口开始那天。跨天班（22:00 → 次日 02:00）的任务归属到开始日，
     * 这就是 {@code ins_task.biz_date} 与唯一键 {@code uk_ins_task_slot(plan_id,biz_date,slot)} 的口径。
     */
    public LocalDate bizDate(InsPlan p, LocalDate d) {
        return windowStart(p, d).toLocalDate();
    }

    /** 周末判定，供生成服务做 {@code skip_weekend} 过滤。 */
    public boolean isWeekend(LocalDate d) {
        return d.getDayOfWeek().getValue() >= 6;
    }

    // ------------------------------------------------------------------ 给人看的描述

    private static final String[] WEEK_NAMES = {"", "周一", "周二", "周三", "周四", "周五", "周六", "周日"};

    /**
     * 周期的中文描述，列表页和表单回显都用它。非法配置不抛异常，退化成原值（如 {@code "WEEK 1,x"}）。
     */
    public String describe(InsPlan p) {
        if (p == null || !InsConstants.isCycleType(p.getCycleType())) {
            return p == null ? "" : String.valueOf(p.getCycleType());
        }
        switch (p.getCycleType()) {
            case InsConstants.CYCLE_DAY:
                return "每天";
            case InsConstants.CYCLE_HALF_MONTH:
                return "每月 1、16 号";
            case InsConstants.CYCLE_WEEK: {
                List<Integer> days = intCsv(p.getCycleValue());
                StringBuilder sb = new StringBuilder("每周");
                for (int i = 0; i < days.size(); i++) {
                    Integer d = days.get(i);
                    sb.append(i > 0 ? "、" : "")
                            .append(d >= 1 && d <= 7 ? WEEK_NAMES[d] : String.valueOf(d));
                }
                return days.isEmpty() ? "每周（未指定周几）" : sb.toString();
            }
            case InsConstants.CYCLE_MONTH: {
                Integer dom = intVal(p.getCycleValue());
                return dom == null ? "每月（未指定日期）" : "每月 " + dom + " 号";
            }
            case InsConstants.CYCLE_QUARTER: {
                String v = p.getCycleValue();
                if (v == null || v.indexOf('@') < 0) {
                    return "每季度（配置不完整）";
                }
                int at = v.indexOf('@');
                Integer dom = intVal(v.substring(at + 1));
                List<Integer> months = intCsv(v.substring(0, at));
                if (dom == null || months.isEmpty()) {
                    return "每季度（配置不完整）";
                }
                StringBuilder sb = new StringBuilder("每季首月（");
                for (int i = 0; i < months.size(); i++) {
                    sb.append(i > 0 ? "/" : "").append(months.get(i));
                }
                return sb.append(" 月）").append(dom).append(" 号").toString();
            }
            case InsConstants.CYCLE_CUSTOM_DAYS: {
                Integer n = intVal(p.getCycleValue());
                return n == null || n <= 0 ? "每 N 天（配置不完整）" : "每 " + n + " 天";
            }
            default:
                return String.valueOf(p.getCycleType());
        }
    }

    // ------------------------------------------------------------------ 解析小工具

    /** "1,3,5" → [1,3,5]；非法项直接丢弃（一条脏配置不该让整条计划失效）。 */
    private static List<Integer> intCsv(String v) {
        List<Integer> out = new ArrayList<>();
        if (v == null) {
            return out;
        }
        for (String s : v.split(",")) {
            Integer i = intVal(s);
            if (i != null) {
                out.add(i);
            }
        }
        return out;
    }

    private static Integer intVal(String v) {
        if (v == null) {
            return null;
        }
        String t = v.trim();
        if (t.isEmpty()) {
            return null;
        }
        try {
            return Integer.valueOf(t);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 非法时间兜底成默认值并记 warn —— 见类注释「配置非法不抛异常」。 */
    private LocalTime timeOr(String v, LocalTime fallback, String field, InsPlan p) {
        LocalTime t = tryParseTime(v);
        if (t != null) {
            return t;
        }
        if (v != null && !v.trim().isEmpty()) {
            log.warn("点检计划 {} 的 {} 不是合法时间：{}，按 {} 处理",
                    p == null ? null : p.getId(), field, v, fallback);
        }
        return fallback;
    }

    /**
     * {@code "08:00"} / {@code "8:00"} / {@code "08:00:00"} 都能解析，失败返回 {@code null}。
     * 计划保存在这里校验格式，定时任务那边则兜底默认值 —— 同一套解析，两处行为一致。
     */
    public static LocalTime tryParseTime(String v) {
        if (v == null) {
            return null;
        }
        String t = v.trim();
        if (t.isEmpty()) {
            return null;
        }
        try {
            return LocalTime.parse(t, FLEX_HM);
        } catch (Exception ignore) {
            // 落到下面继续试带秒的写法
        }
        try {
            return LocalTime.parse(t, FLEX_HMS);
        } catch (Exception ignore) {
            return null;
        }
    }

    private void warnBad(InsPlan p, String msg) {
        log.warn("点检计划 {} 周期配置有问题：{}", p == null ? null : p.getId(), msg);
    }
}
