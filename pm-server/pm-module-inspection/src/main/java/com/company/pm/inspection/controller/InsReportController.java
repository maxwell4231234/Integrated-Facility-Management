package com.company.pm.inspection.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.dto.query.InsReportQuery;
import com.company.pm.inspection.dto.vo.InsReportVo;
import com.company.pm.inspection.service.InsReportService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 点检报表：5 张固定报表 + Excel 导出。
 *
 * <p>权限：{@code inspection.reports} 子模块 —— 查看 {@code view}，导出 {@code export}。
 * 报表类型：{@code completion / timeliness / abnormal / timeout / staff}，
 * 口径与字段见 {@link InsReportService}（未知类型返回 13014）。
 */
@RestController("insReportController")
@RequestMapping("/api/inspection/reports")
public class InsReportController {

    private final InsReportService reportService;

    public InsReportController(InsReportService reportService) {
        this.reportService = reportService;
    }

    /** 报表数据：列定义 + 行 + 汇总指标；{@code dateFrom/dateTo} 缺省最近 7 天 */
    @GetMapping("/{type}")
    @RequirePermission(module = InsConstants.SUB_REPORTS, action = "view")
    public R<InsReportVo> report(@PathVariable String type, InsReportQuery q) {
        return R.ok(reportService.report(type, q));
    }

    /** Excel 导出：字段与列表同源（同一份列定义） */
    @GetMapping("/{type}/export")
    @RequirePermission(module = InsConstants.SUB_REPORTS, action = "export")
    @AuditLog(module = InsConstants.MODULE, action = "export", target = "ins_report")
    public void export(@PathVariable String type, InsReportQuery q, HttpServletResponse response) {
        reportService.export(type, q, response);
    }
}
