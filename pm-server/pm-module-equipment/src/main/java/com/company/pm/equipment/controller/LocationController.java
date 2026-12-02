package com.company.pm.equipment.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.equipment.constant.EqpConstants;
import com.company.pm.equipment.dto.request.LocationSaveRequest;
import com.company.pm.equipment.dto.vo.LocationNodeVo;
import com.company.pm.equipment.service.EqpLocationService;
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
import java.util.Map;

/** 位置树：园区 / 楼栋 / 楼层 / 机房 / 区域 */
@RestController("eqpLocationController")
@RequestMapping("/api/equipment/locations")
public class LocationController {

    private final EqpLocationService locationService;

    public LocationController(EqpLocationService locationService) {
        this.locationService = locationService;
    }

    @GetMapping("/tree")
    @RequirePermission(module = EqpConstants.MODULE, action = "view")
    public R<List<LocationNodeVo>> tree(@RequestParam(required = false) Integer activeOnly) {
        return R.ok(locationService.tree(activeOnly));
    }

    @GetMapping("/options")
    @RequirePermission(module = EqpConstants.MODULE, action = "view")
    public R<List<Map<String, Object>>> options() {
        return R.ok(locationService.options());
    }

    @PostMapping
    @RequireManagePassword
    @RequirePermission(module = EqpConstants.MODULE, action = "manage")
    @AuditLog(module = EqpConstants.MODULE, action = "create", target = "eqp_location")
    public R<Long> create(@Valid @RequestBody LocationSaveRequest req) {
        req.setId(null);
        return R.ok(locationService.create(req));
    }

    @PutMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = EqpConstants.MODULE, action = "manage")
    @AuditLog(module = EqpConstants.MODULE, action = "update", target = "eqp_location")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody LocationSaveRequest req) {
        locationService.update(id, req);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = EqpConstants.MODULE, action = "manage")
    @AuditLog(module = EqpConstants.MODULE, action = "delete", target = "eqp_location")
    public R<Void> delete(@PathVariable Long id) {
        locationService.delete(id);
        return R.ok();
    }
}
