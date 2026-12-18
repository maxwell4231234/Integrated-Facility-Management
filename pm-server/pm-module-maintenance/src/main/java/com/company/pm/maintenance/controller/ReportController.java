package com.company.pm.maintenance.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.api.R;
import com.company.pm.maintenance.constant.MntConstants;
import com.company.pm.maintenance.dto.query.ReportQuery;
import com.company.pm.maintenance.dto.request.ReportSaveRequest;
import com.company.pm.maintenance.dto.vo.ReportVo;
import com.company.pm.maintenance.service.MntReportService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 维保报告：列表 / 详情 / 保存 / 删除 / 状态 / 复制 / 从作业预填。
 */
@RestController
@RequestMapping("/api/maintenance/reports")
public class ReportController {

    private final MntReportService reportService;

    public ReportController(MntReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping
    @RequirePermission(module = MntConstants.SUB_REPORTS, action = "view")
    public R<PageResult<ReportVo>> page(ReportQuery query) {
        return R.ok(reportService.page(query));
    }

    @GetMapping("/options")
    @RequirePermission(module = MntConstants.SUB_REPORTS, action = "view")
    public R<Map<String, Object>> options() {
        return R.ok(reportService.options());
    }

    @GetMapping("/{id}")
    @RequirePermission(module = MntConstants.SUB_REPORTS, action = "view")
    public R<ReportVo> get(@PathVariable Long id) {
        return R.ok(reportService.get(id));
    }

    @PostMapping
    @RequirePermission(module = MntConstants.SUB_REPORTS, action = "write")
    @AuditLog(module = MntConstants.MODULE, action = "create", target = "mnt_report")
    public R<Long> create(@Valid @RequestBody ReportSaveRequest req) {
        return R.ok(reportService.create(req));
    }

    @PutMapping("/{id}")
    @RequirePermission(module = MntConstants.SUB_REPORTS, action = "write")
    @AuditLog(module = MntConstants.MODULE, action = "update", target = "mnt_report")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody ReportSaveRequest req) {
        reportService.update(id, req);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = MntConstants.SUB_REPORTS, action = "delete")
    @AuditLog(module = MntConstants.MODULE, action = "delete", target = "mnt_report")
    public R<Void> delete(@PathVariable Long id) {
        reportService.delete(id);
        return R.ok();
    }

    /**
     * 定稿：草稿 → 已定稿（审计 action=finalize）。定稿后行级保存返回 1001，须先 reopen。
     */
    @PostMapping("/{id}/finalize")
    @RequirePermission(module = MntConstants.SUB_REPORTS, action = "write")
    @AuditLog(module = MntConstants.MODULE, action = "finalize", target = "mnt_report")
    public R<Void> finalizeReport(@PathVariable Long id) {
        reportService.finalizeReport(id);
        return R.ok();
    }

    /** 撤回：已定稿 → 草稿（审计 action=reopen） */
    @PostMapping("/{id}/reopen")
    @RequirePermission(module = MntConstants.SUB_REPORTS, action = "write")
    @AuditLog(module = MntConstants.MODULE, action = "reopen", target = "mnt_report")
    public R<Void> reopenReport(@PathVariable Long id) {
        reportService.reopenReport(id);
        return R.ok();
    }

    /**
     * 旧状态接口：保留兼容老页面，新前端改用 /finalize 与 /reopen。
     */
    @Deprecated
    @PostMapping("/{id}/status")
    @RequirePermission(module = MntConstants.SUB_REPORTS, action = "write")
    @AuditLog(module = MntConstants.MODULE, action = "update", target = "mnt_report")
    public R<Void> changeStatus(@PathVariable Long id, @RequestParam String status) {
        reportService.changeStatus(id, status);
        return R.ok();
    }

    /**
     * 复制报告为新草稿。
     * 注意：列表页的「复制」按钮已于 1.1.1 下线（改为「查看」打开归档 PDF），
     * 本接口作为通用能力保留，如需重新开放入口直接调用即可。
     */
    @PostMapping("/{id}/duplicate")
    @RequirePermission(module = MntConstants.SUB_REPORTS, action = "write")
    @AuditLog(module = MntConstants.MODULE, action = "create", target = "mnt_report")
    public R<Long> duplicate(@PathVariable Long id) {
        return R.ok(reportService.duplicate(id));
    }

    /** 从维保作业生成报告初始值（模板按项目所属系统自动匹配） */
    @GetMapping("/prefill/work/{workId}")
    @RequirePermission(module = MntConstants.SUB_REPORTS, action = "view")
    public R<Map<String, Object>> prefillByWork(@PathVariable Long workId) {
        return R.ok(reportService.prefillByWork(workId));
    }
}
