package com.company.pm.schedule.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.request.StaffSaveRequest;
import com.company.pm.schedule.dto.vo.StaffVo;
import com.company.pm.schedule.service.SchStaffService;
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

import java.util.List;

/**
 * 排班人员：姓名 + 所属岗位 + 请假日期。请假日期参与自动排班避让。
 */
@RestController("schStaffController")
@RequestMapping("/api/schedule/staffs")
public class StaffController {

    private final SchStaffService staffService;

    public StaffController(SchStaffService staffService) {
        this.staffService = staffService;
    }

    @GetMapping
    @RequirePermission(module = SchConstants.MODULE, action = "view")
    public R<List<StaffVo>> list(@RequestParam(required = false) Long postId,
                                 @RequestParam(required = false) String keyword,
                                 @RequestParam(required = false) Integer active) {
        return R.ok(staffService.list(postId, keyword, active));
    }

    @PostMapping
    @RequireManagePassword
    @RequirePermission(module = SchConstants.MODULE, action = "manage")
    @AuditLog(module = SchConstants.MODULE, action = "create", target = "sch_staff")
    public R<Long> create(@Valid @RequestBody StaffSaveRequest req) {
        req.setId(null);
        return R.ok(staffService.create(req));
    }

    @PutMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = SchConstants.MODULE, action = "manage")
    @AuditLog(module = SchConstants.MODULE, action = "update", target = "sch_staff")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody StaffSaveRequest req) {
        staffService.update(id, req);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = SchConstants.MODULE, action = "manage")
    @AuditLog(module = SchConstants.MODULE, action = "delete", target = "sch_staff")
    public R<Void> delete(@PathVariable Long id) {
        staffService.delete(id);
        return R.ok();
    }
}
