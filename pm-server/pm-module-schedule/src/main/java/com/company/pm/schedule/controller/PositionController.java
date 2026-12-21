package com.company.pm.schedule.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.vo.SchVos;
import com.company.pm.schedule.entity.SchPosition;
import com.company.pm.schedule.service.SchPositionService;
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

@RestController("schPositionController")
@RequestMapping("/api/schedule/positions")
public class PositionController {

    private final SchPositionService service;

    public PositionController(SchPositionService service) {
        this.service = service;
    }

    @GetMapping
    @RequirePermission(module = SchConstants.SUB_POSITIONS, action = "view")
    public R<List<SchVos.PositionVo>> list(@RequestParam(required = false) Boolean schedulableOnly,
                                           @RequestParam(required = false) Long teamId,
                                           @RequestParam(required = false) Integer active) {
        return R.ok(service.list(schedulableOnly, teamId, active));
    }

    @PostMapping
    @RequirePermission(module = SchConstants.SUB_POSITIONS, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "create", target = "sch_position")
    public R<Long> create(@RequestBody SchPosition req) {
        req.setId(null);
        return R.ok(service.create(req));
    }

    @PutMapping("/{id}")
    @RequirePermission(module = SchConstants.SUB_POSITIONS, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "update", target = "sch_position")
    public R<Void> update(@PathVariable Long id, @RequestBody SchPosition req) {
        service.update(id, req);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = SchConstants.SUB_POSITIONS, action = "delete")
    @AuditLog(module = SchConstants.MODULE, action = "delete", target = "sch_position")
    public R<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return R.ok();
    }
}
