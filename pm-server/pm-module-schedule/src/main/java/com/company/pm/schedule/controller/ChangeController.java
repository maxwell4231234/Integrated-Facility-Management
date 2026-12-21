package com.company.pm.schedule.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.request.ChangeSaveRequest;
import com.company.pm.schedule.dto.request.GenerateRequest;
import com.company.pm.schedule.dto.vo.SchVos;
import com.company.pm.schedule.service.SchChangeService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController("schChangeController")
@RequestMapping("/api/schedule/changes")
public class ChangeController {

    private final SchChangeService service;

    public ChangeController(SchChangeService service) {
        this.service = service;
    }

    @GetMapping
    @RequirePermission(module = SchConstants.SUB_CHANGES, action = "view")
    public R<List<SchVos.ChangeVo>> list(@RequestParam(required = false) String status,
                                         @RequestParam(required = false) String changeType) {
        return R.ok(service.list(status, changeType));
    }

    @GetMapping("/{id}")
    @RequirePermission(module = SchConstants.SUB_CHANGES, action = "view")
    public R<SchVos.ChangeVo> detail(@PathVariable Long id) {
        return R.ok(service.detail(id));
    }

    @PostMapping
    @RequirePermission(module = SchConstants.SUB_CHANGES, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "create", target = "sch_change_request")
    public R<Long> create(@RequestBody ChangeSaveRequest req) {
        return R.ok(service.create(req));
    }

    @PostMapping("/{id}/analyze")
    @RequirePermission(module = SchConstants.SUB_CHANGES, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "analyze", target = "sch_change_request")
    public R<SchVos.ChangeVo> analyze(@PathVariable Long id) {
        return R.ok(service.analyze(id));
    }

    @PostMapping("/{id}/reschedule")
    @RequirePermission(module = SchConstants.SUB_CHANGES, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "reschedule", target = "sch_change_request")
    public R<SchVos.SolveResponse> reschedule(@PathVariable Long id,
                                              @RequestBody(required = false) GenerateRequest req) {
        return R.ok(service.reschedule(id, req));
    }

    @PostMapping("/{id}/close")
    @RequirePermission(module = SchConstants.SUB_CHANGES, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "close", target = "sch_change_request")
    public R<SchVos.ChangeVo> close(@PathVariable Long id) {
        return R.ok(service.close(id));
    }

    @PostMapping("/detect")
    @RequirePermission(module = SchConstants.SUB_CHANGES, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "detect", target = "sch_change_request")
    public R<List<SchVos.ChangeVo>> detect() {
        return R.ok(service.detect());
    }

    @DeleteMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = SchConstants.SUB_CHANGES, action = "delete")
    @AuditLog(module = SchConstants.MODULE, action = "delete", target = "sch_change_request")
    public R<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return R.ok();
    }
}
