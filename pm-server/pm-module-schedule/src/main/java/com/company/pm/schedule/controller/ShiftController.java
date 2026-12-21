package com.company.pm.schedule.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.vo.SchVos;
import com.company.pm.schedule.entity.SchShiftTemplate;
import com.company.pm.schedule.service.SchShiftTemplateService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController("schShiftController")
@RequestMapping("/api/schedule/shifts")
public class ShiftController {

    private final SchShiftTemplateService service;

    public ShiftController(SchShiftTemplateService service) {
        this.service = service;
    }

    @GetMapping
    @RequirePermission(module = SchConstants.SUB_SHIFTS, action = "view")
    public R<List<SchVos.ShiftVo>> list(@RequestParam(required = false) Boolean activeOnly) {
        return R.ok(service.list(activeOnly));
    }

    @PostMapping
    @RequirePermission(module = SchConstants.SUB_SHIFTS, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "create", target = "sch_shift_template")
    public R<Long> create(@RequestBody SchShiftTemplate req) {
        req.setId(null);
        return R.ok(service.create(req));
    }

    @PutMapping("/{id}")
    @RequirePermission(module = SchConstants.SUB_SHIFTS, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "update", target = "sch_shift_template")
    public R<Void> update(@PathVariable Long id, @RequestBody SchShiftTemplate req) {
        service.update(id, req);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = SchConstants.SUB_SHIFTS, action = "delete")
    @AuditLog(module = SchConstants.MODULE, action = "delete", target = "sch_shift_template")
    public R<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return R.ok();
    }
}
