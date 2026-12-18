package com.company.pm.maintenance.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.maintenance.constant.MntConstants;
import com.company.pm.maintenance.config.ReportTplSeeder;
import com.company.pm.maintenance.dto.request.TplSaveRequest;
import com.company.pm.maintenance.dto.vo.ReportTplVo;
import com.company.pm.maintenance.service.MntReportTplService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 维保报告设备模板：在线增删改 + 恢复内置。
 * 模板改了只影响之后新建/换模板的报告，已保存报告保留自己的检查项快照。
 */
@RestController
@RequestMapping("/api/maintenance/report-templates")
public class ReportTplController {

    private final MntReportTplService tplService;
    private final ReportTplSeeder seeder;

    public ReportTplController(MntReportTplService tplService, ReportTplSeeder seeder) {
        this.tplService = tplService;
        this.seeder = seeder;
    }

    @GetMapping
    @RequirePermission(module = MntConstants.SUB_REPORT_TEMPLATES, action = "view")
    public R<List<ReportTplVo>> list() {
        return R.ok(tplService.list());
    }

    @GetMapping("/{id}")
    @RequirePermission(module = MntConstants.SUB_REPORT_TEMPLATES, action = "view")
    public R<ReportTplVo> get(@PathVariable Long id) {
        return R.ok(tplService.get(id));
    }

    @PostMapping
    @RequirePermission(module = MntConstants.SUB_REPORT_TEMPLATES, action = "template")
    @AuditLog(module = MntConstants.MODULE, action = "create", target = "mnt_report_tpl")
    public R<Long> create(@Valid @RequestBody TplSaveRequest req) {
        req.setId(null);
        return R.ok(tplService.save(req));
    }

    @PutMapping("/{id}")
    @RequirePermission(module = MntConstants.SUB_REPORT_TEMPLATES, action = "template")
    @AuditLog(module = MntConstants.MODULE, action = "update", target = "mnt_report_tpl")
    public R<Long> update(@PathVariable Long id, @Valid @RequestBody TplSaveRequest req) {
        req.setId(id);
        return R.ok(tplService.save(req));
    }

    @DeleteMapping("/{id}")
    @RequirePermission(module = MntConstants.SUB_REPORT_TEMPLATES, action = "template")
    @AuditLog(module = MntConstants.MODULE, action = "delete", target = "mnt_report_tpl")
    public R<Void> delete(@PathVariable Long id) {
        tplService.delete(id);
        return R.ok();
    }

    /** 恢复出厂模板：清空现有模板后重新灌入内置的 10 类（破坏性动作，需管理密码，审计独立记 reset_templates） */
    @PostMapping("/reset")
    @RequireManagePassword
    @RequirePermission(module = MntConstants.SUB_REPORT_TEMPLATES, action = "template")
    @AuditLog(module = MntConstants.MODULE, action = "reset_templates", target = "mnt_report_tpl")
    public R<Integer> reset() throws Exception {
        return R.ok(tplService.reset(seeder.loadSeeds()));
    }
}
