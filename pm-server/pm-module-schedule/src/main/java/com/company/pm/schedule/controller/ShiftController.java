package com.company.pm.schedule.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.request.ShiftSaveRequest;
import com.company.pm.schedule.dto.vo.ShiftVo;
import com.company.pm.schedule.service.SchShiftService;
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
 * 班次：白班/夜班之类的时间段定义，是排班表格子里填的东西。
 */
@RestController("schShiftController")
@RequestMapping("/api/schedule/shifts")
public class ShiftController {

    private final SchShiftService shiftService;

    public ShiftController(SchShiftService shiftService) {
        this.shiftService = shiftService;
    }

    @GetMapping
    @RequirePermission(module = SchConstants.MODULE, action = "view")
    public R<List<ShiftVo>> list() {
        return R.ok(shiftService.list());
    }

    @PostMapping
    @RequireManagePassword
    @RequirePermission(module = SchConstants.MODULE, action = "manage")
    @AuditLog(module = SchConstants.MODULE, action = "create", target = "sch_shift")
    public R<Long> create(@Valid @RequestBody ShiftSaveRequest req) {
        req.setId(null);
        return R.ok(shiftService.create(req));
    }

    @PutMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = SchConstants.MODULE, action = "manage")
    @AuditLog(module = SchConstants.MODULE, action = "update", target = "sch_shift")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody ShiftSaveRequest req) {
        shiftService.update(id, req);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = SchConstants.MODULE, action = "manage")
    @AuditLog(module = SchConstants.MODULE, action = "delete", target = "sch_shift")
    public R<Void> delete(@PathVariable Long id) {
        shiftService.delete(id);
        return R.ok();
    }
}
