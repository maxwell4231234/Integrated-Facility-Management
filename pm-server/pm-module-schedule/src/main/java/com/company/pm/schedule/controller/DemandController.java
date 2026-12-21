package com.company.pm.schedule.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.vo.ImportResultVo;
import com.company.pm.schedule.dto.vo.SchVos;
import com.company.pm.schedule.entity.SchCoverageDemand;
import com.company.pm.schedule.service.SchCoverageService;
import com.company.pm.schedule.service.SchImportService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController("schDemandController")
@RequestMapping("/api/schedule/demands")
public class DemandController {

    private final SchCoverageService service;
    private final SchImportService importService;

    public DemandController(SchCoverageService service, SchImportService importService) {
        this.service = service;
        this.importService = importService;
    }

    @GetMapping("/template")
    @RequirePermission(module = SchConstants.SUB_DEMANDS, action = "import")
    @AuditLog(module = SchConstants.MODULE, action = "download_template", target = "sch_coverage_demand")
    public void template(HttpServletResponse response) {
        importService.demandTemplate(response);
    }

    @PostMapping("/import")
    @RequireManagePassword
    @RequirePermission(module = SchConstants.SUB_DEMANDS, action = "import")
    @AuditLog(module = SchConstants.MODULE, action = "import", target = "sch_coverage_demand")
    public R<ImportResultVo> importDemands(@RequestParam("file") MultipartFile file,
                                           @RequestParam(defaultValue = "false") boolean overwrite) {
        return R.ok(importService.importDemands(file, overwrite));
    }

    @GetMapping
    @RequirePermission(module = SchConstants.SUB_DEMANDS, action = "view")
    public R<List<SchVos.DemandVo>> list(@RequestParam(required = false) Long positionId,
                                         @RequestParam(required = false) Long shiftTemplateId,
                                         @RequestParam(required = false) Boolean schedulableOnly,
                                         @RequestParam(required = false) Integer active) {
        return R.ok(service.list(positionId, shiftTemplateId, schedulableOnly, active));
    }

    @PostMapping
    @RequirePermission(module = SchConstants.SUB_DEMANDS, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "create", target = "sch_coverage_demand")
    public R<Long> create(@RequestBody SchCoverageDemand req) {
        req.setId(null);
        return R.ok(service.create(req));
    }

    @PutMapping("/{id}")
    @RequirePermission(module = SchConstants.SUB_DEMANDS, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "update", target = "sch_coverage_demand")
    public R<Void> update(@PathVariable Long id, @RequestBody SchCoverageDemand req) {
        service.update(id, req);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = SchConstants.SUB_DEMANDS, action = "delete")
    @AuditLog(module = SchConstants.MODULE, action = "delete", target = "sch_coverage_demand")
    public R<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return R.ok();
    }
}
