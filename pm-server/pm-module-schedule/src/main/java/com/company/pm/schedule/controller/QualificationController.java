package com.company.pm.schedule.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.vo.SchVos;
import com.company.pm.schedule.entity.SchQualification;
import com.company.pm.schedule.service.SchQualificationService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController("schQualificationController")
@RequestMapping("/api/schedule/qualifications")
public class QualificationController {

    private final SchQualificationService service;

    public QualificationController(SchQualificationService service) {
        this.service = service;
    }

    @GetMapping
    @RequirePermission(module = SchConstants.SUB_QUALIFICATIONS, action = "view")
    public R<List<SchVos.QualificationVo>> list() {
        return R.ok(service.list());
    }

    @PostMapping
    @RequirePermission(module = SchConstants.SUB_QUALIFICATIONS, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "create", target = "sch_qualification")
    public R<Long> create(@RequestBody SchQualification req) {
        req.setId(null);
        return R.ok(service.create(req));
    }

    @PutMapping("/{id}")
    @RequirePermission(module = SchConstants.SUB_QUALIFICATIONS, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "update", target = "sch_qualification")
    public R<Void> update(@PathVariable Long id, @RequestBody SchQualification req) {
        service.update(id, req);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = SchConstants.SUB_QUALIFICATIONS, action = "delete")
    @AuditLog(module = SchConstants.MODULE, action = "delete", target = "sch_qualification")
    public R<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return R.ok();
    }
}
