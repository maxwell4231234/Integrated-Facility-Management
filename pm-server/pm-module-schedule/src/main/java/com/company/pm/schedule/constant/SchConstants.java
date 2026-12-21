package com.company.pm.schedule.constant;

import com.company.pm.common.exception.BizException;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 排班模块 V2 常量、中文标签与时间工具。
 *
 * <p>口径：{@code sch_assignment} 一条 = 某人在某天上一个班次模板；同一天允许多条（如果规则允许
 * {@code maxShiftsPerDay>1}），重叠校验由规则引擎负责。
 */
public final class SchConstants {

    private SchConstants() {
    }

    public static final String MODULE = "schedule";

    /** 子模块权限码：与 PermissionCatalog 一一对应 */
    public static final String SUB_SCHEDULES = MODULE + ".schedules";
    public static final String SUB_PLANS = MODULE + ".plans";
    public static final String SUB_SHIFTS = MODULE + ".shifts";
    public static final String SUB_POSITIONS = MODULE + ".positions";
    public static final String SUB_PERSONS = MODULE + ".persons";
    public static final String SUB_TEAMS = MODULE + ".teams";
    public static final String SUB_QUALIFICATIONS = MODULE + ".qualifications";
    public static final String SUB_RULES = MODULE + ".rules";
    public static final String SUB_DEMANDS = MODULE + ".demands";
    public static final String SUB_LEAVES = MODULE + ".leaves";
    public static final String SUB_SWAPS = MODULE + ".swaps";
    public static final String SUB_CHANGES = MODULE + ".changes";
    public static final String SUB_NOTICES = MODULE + ".notices";
    public static final String SUB_SELF = MODULE + ".self";

    // ---------------------------------------------------------------- 枚举

    public static final Map<String, String> TEAM_TYPES = map(
            "MAINT", "维修班组", "RUN", "运行班组", "ELEVATOR", "电梯班组", "WEAK", "弱电班组", "OTHER", "其他");

    public static final Map<String, String> EMPLOYMENT_STATUS = map(
            "ACTIVE", "在职", "LEFT", "离职", "SECONDED", "借调", "DISABLED", "停用");

    public static final Map<String, String> RULE_SCOPES = map(
            "GLOBAL", "全局", "TEAM", "班组", "POSITION", "岗位", "PERSON", "人员");

    public static final Map<String, String> TEMPLATE_TYPES = map(
            "DAILY", "每日", "WEEKDAY", "工作日", "WEEKEND", "周末", "HOLIDAY", "节假日", "CUSTOM", "自定义星期");

    public static final Map<String, String> LEAVE_TYPES = map(
            "PERSONAL", "事假", "SICK", "病假", "ANNUAL", "年假", "COMP", "调休", "OFF", "公休", "OTHER", "其他");

    public static final Map<String, String> LEAVE_STATUS = map(
            "PENDING", "待审批", "APPROVED", "已批准", "REJECTED", "已驳回", "CANCELLED", "已取消");

    public static final Map<String, String> SWAP_TYPES = map(
            "SWAP", "互换", "COVER", "替班", "ADJUST", "单向调整");

    public static final Map<String, String> SWAP_STATUS = map(
            "PENDING", "待审批", "APPROVED", "已批准", "REJECTED", "已驳回", "CANCELLED", "已取消");

    public static final Map<String, String> PLAN_STATUS = map(
            "DRAFT", "草稿", "PENDING", "待审核", "PUBLISHED", "已发布", "ARCHIVED", "已归档");

    public static final Map<String, String> ASSIGN_STATUS = map(
            "NORMAL", "正常", "LOCKED", "已锁定", "SWAP", "调班", "LEAVE_CONFLICT", "请假冲突", "PENDING_CONFIRM", "待确认");

    public static final Map<String, String> SOURCES = map(
            "AUTO", "自动排班", "MANUAL", "手工调整", "SWAP", "调班", "RESCHEDULE", "重排");

    public static final Map<String, String> CHANGE_TYPES = map(
            "STAFF_ADD", "人员新增", "STAFF_LEFT", "人员离职", "STAFF_SECONDMENT", "人员借调",
            "STAFF_DISABLE", "人员停用", "QUAL_EXPIRE", "资质过期/失效", "LEAVE_CHANGE", "请假变更",
            "DEMAND_CHANGE", "岗位需求变更", "OTHER", "其他");

    public static final Map<String, String> CHANGE_STATUS = map(
            "OPEN", "待分析", "ANALYZED", "已分析", "RESOLVED", "已重排", "CLOSED", "已关闭");

    public static final Map<String, String> NOTICE_KINDS = map(
            "PUBLISH", "排班发布", "LEAVE", "请假审批", "SWAP", "调班审批", "CHANGE", "变更重排",
            "QUAL", "资质到期", "CONFIRM", "排班确认", "SYSTEM", "系统通知");

    public static final Map<String, String> HOLIDAY_TYPES = map("HOLIDAY", "节假日", "WORKDAY", "调休上班日");

    /** 规则约束项编码 → 中文（界面勾选硬/软约束） */
    public static final Map<String, String> RULE_ITEMS = map(
            "maxShiftsPerDay", "每日最多班次数",
            "maxWeeklyHours", "每周最大工时",
            "maxWeeklyDays", "每周最大工作天数",
            "maxContinuousDays", "最大连续工作天数",
            "minRestHours", "班次间最小休息",
            "nightRest", "夜班后强制休息",
            "maxNightStreak", "连续夜班上限",
            "holidayWork", "节假日/周末可排",
            "fixedRest", "固定休息日",
            "leaveBlock", "请假期间不可排");

    public static final Map<String, String> SOLVE_STATUS = map(
            "FEASIBLE", "可行解", "PARTIAL", "部分可行（超时/有缺口）", "INFEASIBLE", "不可行");

    public static final String DEFAULT_HARD_CODES =
            "maxShiftsPerDay,maxWeeklyHours,maxWeeklyDays,maxContinuousDays,minRestHours,nightRest,maxNightStreak,holidayWork,fixedRest,leaveBlock";

    // ---------------------------------------------------------------- 求解参数键

    public static final String CFG_SOFT_FAIRNESS = "soft.fairness";
    public static final String CFG_SOFT_PREFERENCE = "soft.preference";
    public static final String CFG_SOFT_CONTINUITY = "soft.continuity";
    public static final String CFG_SOFT_OVERTIME = "soft.overtime";
    public static final String CFG_SOFT_NIGHT_REST = "soft.nightRest";
    public static final String CFG_TIME_LIMIT = "solve.timeLimitSeconds";
    public static final String CFG_SEED = "solve.seed";

    public static final int DEFAULT_SOFT_FAIRNESS = 5;
    public static final int DEFAULT_SOFT_PREFERENCE = 3;
    public static final int DEFAULT_SOFT_CONTINUITY = 2;
    public static final int DEFAULT_SOFT_OVERTIME = 2;
    public static final int DEFAULT_SOFT_NIGHT_REST = 2;
    public static final int DEFAULT_TIME_LIMIT_SECONDS = 30;
    public static final long DEFAULT_SEED = 20260101L;

    public static final String[] COLORS = {"#409eff", "#67c23a", "#e6a23c", "#f56c6c", "#909399", "#8e6ee6"};

    public static final int MIN_YEAR = 1900;
    public static final int MAX_YEAR = 2999;

    // ---------------------------------------------------------------- 工具

    public static Map<String, String> map(String... kv) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            m.put(kv[i], kv[i + 1]);
        }
        return Collections.unmodifiableMap(m);
    }

    public static String label(Map<String, String> dict, String code) {
        if (code == null) {
            return "";
        }
        return dict.getOrDefault(code, code);
    }

    /** 把标签表转成前端下拉 [{value,label}] */
    public static List<Map<String, Object>> options(Map<String, String> dict) {
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map.Entry<String, String> e : dict.entrySet()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("value", e.getKey());
            item.put("label", e.getValue());
            list.add(item);
        }
        return list;
    }

    /** 解析 "6,7" → [6,7]，非法值忽略；1=周一…7=周日 */
    public static List<Integer> parseWeekdays(String text) {
        List<Integer> list = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return list;
        }
        for (String part : text.split("[,，\\s]+")) {
            if (part.isBlank()) {
                continue;
            }
            try {
                int v = Integer.parseInt(part.trim());
                if (v >= 1 && v <= 7 && !list.contains(v)) {
                    list.add(v);
                }
            } catch (NumberFormatException ignored) {
                // 忽略脏值
            }
        }
        Collections.sort(list);
        return list;
    }

    public static String weekdayCn(int weekday) {
        String[] names = {"", "周一", "周二", "周三", "周四", "周五", "周六", "周日"};
        return weekday >= 1 && weekday <= 7 ? names[weekday] : "";
    }

    public static int isoWeekday(LocalDate date) {
        return date.getDayOfWeek().getValue();
    }

    public static boolean isWeekend(LocalDate date) {
        int w = date.getDayOfWeek().getValue();
        return w == 6 || w == 7;
    }

    /** "08:30" → 510；非法返回 -1 */
    public static int parseMinutes(String hhmm) {
        if (hhmm == null) {
            return -1;
        }
        String s = hhmm.trim();
        int colon = s.indexOf(':');
        if (colon <= 0) {
            return -1;
        }
        try {
            int h = Integer.parseInt(s.substring(0, colon));
            int m = Integer.parseInt(s.substring(colon + 1));
            if (h < 0 || h > 30 || m < 0 || m > 59) {
                return -1;
            }
            return h * 60 + m;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    public static String formatMinutes(int minutes) {
        int m = Math.floorMod(minutes, 24 * 60);
        return String.format("%02d:%02d", m / 60, m % 60);
    }

    public static int requireYear(Integer year) {
        int y = year == null ? LocalDate.now().getYear() : year;
        if (y < MIN_YEAR || y > MAX_YEAR) {
            throw BizException.param("年份不合法：" + y + "（应在 " + MIN_YEAR + "-" + MAX_YEAR + " 之间）");
        }
        return y;
    }

    public static int requireMonth(Integer month) {
        int m = month == null ? LocalDate.now().getMonthValue() : month;
        if (m < 1 || m > 12) {
            throw BizException.param("月份不合法：" + m + "（应为 1-12）");
        }
        return m;
    }

    public static int daysInMonth(int year, int month) {
        if (year < MIN_YEAR || year > MAX_YEAR) {
            throw BizException.param("年份不合法：" + year);
        }
        if (month < 1 || month > 12) {
            throw BizException.param("月份不合法：" + month);
        }
        return java.time.YearMonth.of(year, month).lengthOfMonth();
    }
}
