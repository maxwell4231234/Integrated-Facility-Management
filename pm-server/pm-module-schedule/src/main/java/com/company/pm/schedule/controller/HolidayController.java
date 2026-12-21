package com.company.pm.schedule.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.entity.SchHoliday;
import com.company.pm.schedule.service.SchHolidayService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController("schHolidayController")
@RequestMapping("/api/schedule/holidays")
public class HolidayController {

    private final SchHolidayService service;

    public HolidayController(SchHolidayService service) {
        this.service = service;
    }

    @GetMapping
    @RequirePermission(module = SchConstants.SUB_DEMANDS, action = "view")
    public R<List<SchHoliday>> list(@RequestParam(required = false) Integer year) {
        return R.ok(service.list(year));
    }

    @PostMapping
    @RequirePermission(module = SchConstants.SUB_DEMANDS, action = "write")
    @AuditLog(module = SchConstants.MODULE, action = "create", target = "sch_holiday")
    public R<Long> create(@RequestBody SchHoliday req) {
        req.setId(null);
        return R.ok(service.create(req));
    }

    @DeleteMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = SchConstants.SUB_DEMANDS, action = "delete")
    @AuditLog(module = SchConstants.MODULE, action = "delete", target = "sch_holiday")
    public R<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return R.ok();
    }
}
