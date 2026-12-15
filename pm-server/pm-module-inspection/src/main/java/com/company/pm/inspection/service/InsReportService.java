package com.company.pm.inspection.service;

import com.company.pm.common.exception.BizException;
import com.company.pm.common.excel.ExcelHelper;
import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.dto.query.InsReportQuery;
import com.company.pm.inspection.dto.vo.InsReportVo;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 点检报表（5 张固定报表 + Excel 导出）。
 *
 * <p><b>口径全部写死在本类的 SQL 里</b>（台账：方案 §8 / 评审稿 D-12、D-E），不散落在判断里：
 * <ul>
 *   <li><b>有效任务（应检）</b> = {@code ins_task} 里业务日在区间内、且 {@code status <> VOID} 的任务；
 *       作废任务不进任何分母</li>
 *   <li><b>完成率</b> = 任务口径：{@code DONE / 有效任务}（与任务列表按状态筛出的数量一致 —— 断言 19）</li>
 *   <li><b>及时率</b> = {@code DONE 且 finished_at <= window_end_at / DONE}（按时间窗结束时刻判，不按提交日）</li>
 *   <li><b>漏检率</b> = {@code TIMEOUT / 有效任务}</li>
 *   <li><b>异常任务率 / 异常项率</b> = 按项：{@code NG 明细数 / 检查项总数}；异常任务数用 {@code ins_record.result='ABNORMAL'}</li>
 *   <li><b>统计一律 {@code ins_record.superseded = 0}</b>（修订只算最新一版，任务与记录 1:1 关联）</li>
 *   <li>日期区间按任务的<b>业务日</b>（{@code biz_date}，跨天班取开始日），不是提交时间；
 *       异常单汇总按建单日</li>
 * </ul>
 *
 * <p>列清单也由后端下发（{@link InsReportVo.Column}）：页面按列渲染、导出按同一份列写表头，
 * 保证「导出字段与列表一致」。
 *
 * <table><caption>5 张报表</caption>
 *   <tr><th>type</th><th>名称</th><th>行维度</th></tr>
 *   <tr><td>completion</td><td>点检完成率</td><td>按计划（含手工任务）</td></tr>
 *   <tr><td>timeliness</td><td>及时率</td><td>按设备</td></tr>
 *   <tr><td>abnormal</td><td>异常统计</td><td>按设备（另附异常单汇总体量）</td></tr>
 *   <tr><td>timeout</td><td>超时与漏检明细</td><td>任务级明细（TIMEOUT + 迟交 DONE）</td></tr>
 *   <tr><td>staff</td><td>人员工作量</td><td>按执行人</td></tr>
 * </table>
 */
@Service
public class InsReportService {

    public static final String T_COMPLETION = "completion";
    public static final String T_TIMELINESS = "timeliness";
    public static final String T_ABNORMAL = "abnormal";
    public static final String T_TIMEOUT = "timeout";
    public static final String T_STAFF = "staff";

    /** 报表类型 → 标题（顺序即前端 Tab 顺序） */
    public static final Map<String, String> TITLES = new LinkedHashMap<>();

    static {
        TITLES.put(T_COMPLETION, "点检完成率");
        TITLES.put(T_TIMELINESS, "及时率");
        TITLES.put(T_ABNORMAL, "异常统计");
        TITLES.put(T_TIMEOUT, "超时与漏检明细");
        TITLES.put(T_STAFF, "人员工作量");
    }

    private static final DateTimeFormatter DAY = DateTimeFormatter.BASIC_ISO_DATE;
    private static final DateTimeFormatter DT_MIN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final JdbcTemplate jdbcTemplate;

    public InsReportService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    // ---------------------------------------------------------------- 入口

    public InsReportVo report(String type, InsReportQuery q) {
        String t = normalized(type);
        LocalDate[] range = range(q);
        InsReportVo vo;
        switch (t) {
            case T_COMPLETION -> vo = completion(range[0], range[1]);
            case T_TIMELINESS -> vo = timeliness(range[0], range[1]);
            case T_ABNORMAL -> vo = abnormal(range[0], range[1]);
            case T_TIMEOUT -> vo = timeoutDetail(range[0], range[1]);
            default -> vo = staff(range[0], range[1]);
        }
        vo.setType(t);
        vo.setTitle(TITLES.get(t));
        vo.setDateFrom(range[0]);
        vo.setDateTo(range[1]);
        return vo;
    }

    /** 导出 Excel：列与列表同源（同一次 report 调用的 columns），字段名完全一致 */
    public void export(String type, InsReportQuery q, HttpServletResponse response) {
        InsReportVo vo = report(type, q);
        List<String> headers = new ArrayList<>(vo.getColumns().size());
        for (InsReportVo.Column c : vo.getColumns()) {
            headers.add(c.getLabel());
        }
        List<List<Object>> data = new ArrayList<>(vo.getRows().size());
        for (Map<String, Object> row : vo.getRows()) {
            List<Object> line = new ArrayList<>(headers.size());
            for (InsReportVo.Column c : vo.getColumns()) {
                Object v = row.get(c.getKey());
                line.add(v == null ? "" : v);
            }
            data.add(line);
        }
        String fileName = vo.getTitle() + "_"
                + vo.getDateFrom().format(DAY) + "-" + vo.getDateTo().format(DAY);
        ExcelHelper.writeDynamic(response, fileName, vo.getTitle(), headers, data);
    }

    // ---------------------------------------------------------------- 1. 点检完成率（按计划）

    private InsReportVo completion(LocalDate from, LocalDate to) {
        String sql = """
                SELECT COALESCE(p.name, '(手工任务)') AS plan_name,
                       COUNT(*) AS should_cnt,
                       SUM(CASE WHEN t.status = 'DONE' THEN 1 ELSE 0 END) AS done_cnt,
                       SUM(CASE WHEN t.status = 'TIMEOUT' THEN 1 ELSE 0 END) AS timeout_cnt,
                       SUM(CASE WHEN t.status IN ('PENDING', 'IN_PROGRESS') THEN 1 ELSE 0 END) AS pending_cnt
                FROM ins_task t
                LEFT JOIN ins_plan p ON p.id = t.plan_id
                WHERE t.deleted = 0 AND t.status <> 'VOID'
                  AND t.biz_date >= ? AND t.biz_date <= ?
                GROUP BY COALESCE(p.name, '(手工任务)')
                ORDER BY should_cnt DESC, plan_name
                """;
        List<Map<String, Object>> raw = jdbcTemplate.queryForList(sql, Date.valueOf(from), Date.valueOf(to));

        List<InsReportVo.Column> cols = List.of(
                InsReportVo.Column.of("planName", "计划"),
                InsReportVo.Column.of("should", "应检"),
                InsReportVo.Column.of("done", "实检"),
                InsReportVo.Column.of("doneRate", "完成率"),
                InsReportVo.Column.of("timeout", "超时"),
                InsReportVo.Column.of("pending", "未完成"));
        List<Map<String, Object>> rows = new ArrayList<>(raw.size());
        long totShould = 0, totDone = 0, totTimeout = 0, totPending = 0;
        for (Map<String, Object> r : raw) {
            long should = num(r, "should_cnt");
            long done = num(r, "done_cnt");
            long timeout = num(r, "timeout_cnt");
            long pending = num(r, "pending_cnt");
            totShould += should;
            totDone += done;
            totTimeout += timeout;
            totPending += pending;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("planName", r.get("plan_name"));
            row.put("should", should);
            row.put("done", done);
            row.put("doneRate", pct(done, should));
            row.put("timeout", timeout);
            row.put("pending", pending);
            rows.add(row);
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("应检任务", totShould);
        summary.put("实检任务", totDone);
        summary.put("完成率", pct(totDone, totShould));
        summary.put("超时未做", totTimeout);
        summary.put("未完成", totPending);
        return build(cols, rows, summary);
    }

    // ---------------------------------------------------------------- 2. 及时率（按设备）

    private InsReportVo timeliness(LocalDate from, LocalDate to) {
        String sql = """
                SELECT t.target_name AS target_name,
                       COUNT(*) AS should_cnt,
                       SUM(CASE WHEN t.status = 'DONE' THEN 1 ELSE 0 END) AS done_cnt,
                       SUM(CASE WHEN t.status = 'DONE'
                                 AND (t.window_end_at IS NULL OR t.finished_at <= t.window_end_at)
                                THEN 1 ELSE 0 END) AS ontime_cnt,
                       SUM(CASE WHEN t.status = 'DONE'
                                 AND t.window_end_at IS NOT NULL AND t.finished_at > t.window_end_at
                                THEN 1 ELSE 0 END) AS late_cnt,
                       SUM(CASE WHEN t.status = 'TIMEOUT' THEN 1 ELSE 0 END) AS timeout_cnt
                FROM ins_task t
                WHERE t.deleted = 0 AND t.status <> 'VOID'
                  AND t.biz_date >= ? AND t.biz_date <= ?
                GROUP BY t.target_name
                ORDER BY should_cnt DESC, target_name
                """;
        List<Map<String, Object>> raw = jdbcTemplate.queryForList(sql, Date.valueOf(from), Date.valueOf(to));

        List<InsReportVo.Column> cols = List.of(
                InsReportVo.Column.of("targetName", "设备"),
                InsReportVo.Column.of("should", "应检"),
                InsReportVo.Column.of("done", "实检"),
                InsReportVo.Column.of("ontime", "及时"),
                InsReportVo.Column.of("late", "超时完成"),
                InsReportVo.Column.of("timelinessRate", "及时率"),
                InsReportVo.Column.of("timeout", "超时未做"));
        List<Map<String, Object>> rows = new ArrayList<>(raw.size());
        long totShould = 0, totDone = 0, totOntime = 0, totLate = 0, totTimeout = 0;
        for (Map<String, Object> r : raw) {
            long should = num(r, "should_cnt");
            long done = num(r, "done_cnt");
            long ontime = num(r, "ontime_cnt");
            long late = num(r, "late_cnt");
            long timeout = num(r, "timeout_cnt");
            totShould += should;
            totDone += done;
            totOntime += ontime;
            totLate += late;
            totTimeout += timeout;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("targetName", r.get("target_name"));
            row.put("should", should);
            row.put("done", done);
            row.put("ontime", ontime);
            row.put("late", late);
            row.put("timelinessRate", pct(ontime, done));
            row.put("timeout", timeout);
            rows.add(row);
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("应检任务", totShould);
        summary.put("实检任务", totDone);
        summary.put("及时", totOntime);
        summary.put("及时率", pct(totOntime, totDone));
        summary.put("超时完成", totLate);
        summary.put("超时未做", totTimeout);
        summary.put("漏检率", pct(totTimeout, totShould));
        return build(cols, rows, summary);
    }

    // ---------------------------------------------------------------- 3. 异常统计（按设备 + 异常单汇总）

    private InsReportVo abnormal(LocalDate from, LocalDate to) {
        String sql = """
                SELECT t.target_name AS target_name,
                       COUNT(DISTINCT r.id) AS record_cnt,
                       COUNT(DISTINCT CASE WHEN r.result = 'ABNORMAL' THEN r.id END) AS abnormal_cnt,
                       COUNT(ri.id) AS item_cnt,
                       SUM(CASE WHEN ri.judge = 'NG' THEN 1 ELSE 0 END) AS ng_cnt
                FROM ins_task t
                JOIN ins_record r ON r.task_id = t.id AND r.superseded = 0
                LEFT JOIN ins_record_item ri ON ri.record_id = r.id
                WHERE t.deleted = 0
                  AND t.biz_date >= ? AND t.biz_date <= ?
                GROUP BY t.target_name
                ORDER BY abnormal_cnt DESC, ng_cnt DESC, target_name
                """;
        List<Map<String, Object>> raw = jdbcTemplate.queryForList(sql, Date.valueOf(from), Date.valueOf(to));

        List<InsReportVo.Column> cols = List.of(
                InsReportVo.Column.of("targetName", "设备"),
                InsReportVo.Column.of("records", "记录数"),
                InsReportVo.Column.of("abnormalRecords", "异常记录"),
                InsReportVo.Column.of("abnormalTaskRate", "异常任务率"),
                InsReportVo.Column.of("items", "检查项"),
                InsReportVo.Column.of("ngItems", "NG 项"),
                InsReportVo.Column.of("ngRate", "异常项率"));
        List<Map<String, Object>> rows = new ArrayList<>(raw.size());
        long totRec = 0, totAbn = 0, totItem = 0, totNg = 0;
        for (Map<String, Object> r : raw) {
            long rec = num(r, "record_cnt");
            long abn = num(r, "abnormal_cnt");
            long item = num(r, "item_cnt");
            long ng = num(r, "ng_cnt");
            totRec += rec;
            totAbn += abn;
            totItem += item;
            totNg += ng;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("targetName", r.get("target_name"));
            row.put("records", rec);
            row.put("abnormalRecords", abn);
            row.put("abnormalTaskRate", pct(abn, rec));
            row.put("items", item);
            row.put("ngItems", ng);
            row.put("ngRate", pct(ng, item));
            rows.add(row);
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("已检任务", totRec);
        summary.put("异常任务", totAbn);
        summary.put("异常任务率", pct(totAbn, totRec));
        summary.put("检查项总数", totItem);
        summary.put("NG 项数", totNg);
        summary.put("异常项率", pct(totNg, totItem));

        // 异常单汇总（按建单日）：未关闭 = 非 CLOSED / CANCELLED
        String issueSql = """
                SELECT COUNT(*) AS total,
                       SUM(CASE WHEN status NOT IN ('CLOSED', 'CANCELLED') THEN 1 ELSE 0 END) AS open_cnt,
                       SUM(CASE WHEN status = 'CLOSED' THEN 1 ELSE 0 END) AS closed_cnt
                FROM ins_issue
                WHERE deleted = 0 AND created_at >= ? AND created_at < ?
                """;
        List<Map<String, Object>> issueRaw = jdbcTemplate.queryForList(issueSql,
                Timestamp.valueOf(from.atStartOfDay()), Timestamp.valueOf(to.plusDays(1).atStartOfDay()));
        if (!issueRaw.isEmpty()) {
            Map<String, Object> ir = issueRaw.get(0);
            long total = num(ir, "total");
            long open = num(ir, "open_cnt");
            long closed = num(ir, "closed_cnt");
            summary.put("异常单总数", total);
            summary.put("未关闭", open);
            summary.put("已关闭", closed);
            summary.put("关闭率", pct(closed, total));
        }
        return build(cols, rows, summary);
    }

    // ---------------------------------------------------------------- 4. 超时与漏检明细（任务级）

    private InsReportVo timeoutDetail(LocalDate from, LocalDate to) {
        String sql = """
                SELECT t.task_no, t.biz_date, t.target_name, COALESCE(p.name, '(手工任务)') AS plan_name,
                       t.assignee_name, t.window_start_at, t.window_end_at, t.status, t.late_flag, t.finished_at
                FROM ins_task t
                LEFT JOIN ins_plan p ON p.id = t.plan_id
                WHERE t.deleted = 0 AND t.status <> 'VOID'
                  AND t.biz_date >= ? AND t.biz_date <= ?
                  AND (t.status = 'TIMEOUT' OR (t.status = 'DONE' AND t.late_flag = 1))
                ORDER BY t.biz_date DESC, t.id DESC
                """;
        List<Map<String, Object>> raw = jdbcTemplate.queryForList(sql, Date.valueOf(from), Date.valueOf(to));

        List<InsReportVo.Column> cols = List.of(
                InsReportVo.Column.of("taskNo", "任务号"),
                InsReportVo.Column.of("bizDate", "业务日"),
                InsReportVo.Column.of("targetName", "设备"),
                InsReportVo.Column.of("planName", "计划"),
                InsReportVo.Column.of("assigneeName", "执行人"),
                InsReportVo.Column.of("window", "时间窗"),
                InsReportVo.Column.of("kind", "情形"),
                InsReportVo.Column.of("finishedAt", "完成时间"));
        List<Map<String, Object>> rows = new ArrayList<>(raw.size());
        long timeout = 0, lateDone = 0;
        for (Map<String, Object> r : raw) {
            boolean isTimeout = InsConstants.TASK_TIMEOUT.equals(r.get("status"));
            if (isTimeout) {
                timeout++;
            } else {
                lateDone++;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("taskNo", r.get("task_no"));
            row.put("bizDate", dateStr(r.get("biz_date")));
            row.put("targetName", r.get("target_name"));
            row.put("planName", r.get("plan_name"));
            row.put("assigneeName", r.get("assignee_name") == null ? "—" : r.get("assignee_name"));
            row.put("window", windowText(r.get("window_start_at"), r.get("window_end_at")));
            row.put("kind", isTimeout ? "超时未做" : "超时完成");
            row.put("finishedAt", isTimeout ? "—" : dtStr(r.get("finished_at")));
            rows.add(row);
        }
        long valid = countValid(from, to);
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("有效任务", valid);
        summary.put("超时未做", timeout);
        summary.put("超时完成", lateDone);
        summary.put("漏检率", pct(timeout, valid));
        return build(cols, rows, summary);
    }

    // ---------------------------------------------------------------- 5. 人员工作量（按执行人）

    private InsReportVo staff(LocalDate from, LocalDate to) {
        String sql = """
                SELECT COALESCE(r.executor_name, t.assignee_name, '(未指派)') AS staff_name,
                       COUNT(DISTINCT t.id) AS task_cnt,
                       COUNT(DISTINCT CASE WHEN t.status = 'DONE' THEN t.id END) AS done_cnt,
                       COUNT(DISTINCT CASE WHEN t.status = 'DONE'
                                 AND (t.window_end_at IS NULL OR t.finished_at <= t.window_end_at)
                                THEN t.id END) AS ontime_cnt,
                       COUNT(DISTINCT CASE WHEN r.result = 'ABNORMAL' THEN r.id END) AS abnormal_cnt,
                       AVG(r.duration_sec) AS avg_duration
                FROM ins_task t
                LEFT JOIN ins_record r ON r.task_id = t.id AND r.superseded = 0
                WHERE t.deleted = 0 AND t.status <> 'VOID'
                  AND t.biz_date >= ? AND t.biz_date <= ?
                GROUP BY COALESCE(r.executor_name, t.assignee_name, '(未指派)')
                ORDER BY task_cnt DESC, staff_name
                """;
        List<Map<String, Object>> raw = jdbcTemplate.queryForList(sql, Date.valueOf(from), Date.valueOf(to));

        List<InsReportVo.Column> cols = List.of(
                InsReportVo.Column.of("staffName", "人员"),
                InsReportVo.Column.of("taskCnt", "任务数"),
                InsReportVo.Column.of("doneCnt", "实检"),
                InsReportVo.Column.of("ontimeCnt", "及时"),
                InsReportVo.Column.of("timelinessRate", "及时率"),
                InsReportVo.Column.of("abnormalCnt", "异常发现"),
                InsReportVo.Column.of("avgDuration", "平均耗时"));
        List<Map<String, Object>> rows = new ArrayList<>(raw.size());
        long totTask = 0, totDone = 0, totOntime = 0, totAbn = 0;
        double durSum = 0;
        int durN = 0;
        for (Map<String, Object> r : raw) {
            long taskCnt = num(r, "task_cnt");
            long done = num(r, "done_cnt");
            long ontime = num(r, "ontime_cnt");
            long abn = num(r, "abnormal_cnt");
            totTask += taskCnt;
            totDone += done;
            totOntime += ontime;
            totAbn += abn;
            Object avg = r.get("avg_duration");
            String avgText = "—";
            if (avg != null) {
                double sec = ((Number) avg).doubleValue();
                durSum += sec;
                durN++;
                avgText = durText(sec);
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("staffName", r.get("staff_name"));
            row.put("taskCnt", taskCnt);
            row.put("doneCnt", done);
            row.put("ontimeCnt", ontime);
            row.put("timelinessRate", pct(ontime, done));
            row.put("abnormalCnt", abn);
            row.put("avgDuration", avgText);
            rows.add(row);
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("任务数", totTask);
        summary.put("实检", totDone);
        summary.put("及时率", pct(totOntime, totDone));
        summary.put("异常发现", totAbn);
        summary.put("平均耗时", durN == 0 ? "—" : durText(durSum / durN));
        return build(cols, rows, summary);
    }

    // ---------------------------------------------------------------- 内部

    private long countValid(LocalDate from, LocalDate to) {
        Long n = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM ins_task WHERE deleted = 0 AND status <> 'VOID'"
                        + " AND biz_date >= ? AND biz_date <= ?",
                Long.class, Date.valueOf(from), Date.valueOf(to));
        return n == null ? 0 : n;
    }

    private static InsReportVo build(List<InsReportVo.Column> cols,
                                     List<Map<String, Object>> rows,
                                     Map<String, Object> summary) {
        InsReportVo vo = new InsReportVo();
        vo.setColumns(cols);
        vo.setRows(rows);
        vo.setSummary(summary);
        return vo;
    }

    /** 类型缺省 / 未知 → 13014，提示合法值 */
    private static String normalized(String type) {
        String t = type == null ? "" : type.trim().toLowerCase(Locale.ROOT);
        if (!TITLES.containsKey(t)) {
            throw new BizException(InsConstants.ERR_PARAM_INVALID,
                    "未知报表类型：" + type + "（可选：" + String.join(" / ", TITLES.keySet()) + "）");
        }
        return t;
    }

    /** 日期区间缺省最近 7 天（含今天）；反了直接 13014 */
    private static LocalDate[] range(InsReportQuery q) {
        LocalDate to = q == null || q.getDateTo() == null ? LocalDate.now() : q.getDateTo();
        LocalDate from = q == null || q.getDateFrom() == null ? to.minusDays(6) : q.getDateFrom();
        if (from.isAfter(to)) {
            throw new BizException(InsConstants.ERR_PARAM_INVALID, "开始日期不能晚于结束日期");
        }
        return new LocalDate[]{from, to};
    }

    private static long num(Map<String, Object> r, String key) {
        Object v = r.get(key);
        return v == null ? 0L : ((Number) v).longValue();
    }

    private static String pct(long num, long den) {
        if (den == 0) {
            return "—";
        }
        return String.format(Locale.ROOT, "%.1f%%", num * 100.0 / den);
    }

    private static String durText(double seconds) {
        long s = Math.round(seconds);
        if (s < 60) {
            return s + " 秒";
        }
        long m = s / 60;
        if (m < 60) {
            return m + " 分 " + (s % 60) + " 秒";
        }
        return (m / 60) + " 时 " + (m % 60) + " 分";
    }

    private static String dateStr(Object o) {
        if (o == null) {
            return "—";
        }
        if (o instanceof Date d) {
            return d.toLocalDate().toString();
        }
        if (o instanceof LocalDate d) {
            return d.toString();
        }
        if (o instanceof Timestamp ts) {
            return ts.toLocalDateTime().toLocalDate().toString();
        }
        return String.valueOf(o);
    }

    private static String dtStr(Object o) {
        if (o == null) {
            return "—";
        }
        if (o instanceof Timestamp ts) {
            return ts.toLocalDateTime().format(DT_MIN);
        }
        if (o instanceof LocalDateTime dt) {
            return dt.format(DT_MIN);
        }
        String s = String.valueOf(o).replace('T', ' ');
        return s.length() >= 16 ? s.substring(0, 16) : s;
    }

    private static String windowText(Object start, Object end) {
        if (start == null && end == null) {
            return "—";
        }
        String a = minText(start);
        String b = minText(end);
        return a + " ~ " + b;
    }

    private static String minText(Object o) {
        if (o == null) {
            return "—";
        }
        if (o instanceof Timestamp ts) {
            return ts.toLocalDateTime().format(DT_MIN);
        }
        if (o instanceof LocalDateTime dt) {
            return dt.format(DT_MIN);
        }
        String s = String.valueOf(o).replace('T', ' ');
        return s.length() >= 16 ? s.substring(0, 16) : s;
    }
}
