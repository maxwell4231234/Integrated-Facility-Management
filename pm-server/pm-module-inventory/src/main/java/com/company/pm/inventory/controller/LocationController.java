package com.company.pm.inventory.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.inventory.constant.InvConstants;
import com.company.pm.inventory.dto.request.LocationSaveRequest;
import com.company.pm.inventory.entity.InvLocation;
import com.company.pm.inventory.service.InvLocationService;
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

/** 货位 CRUD */
@RestController("invLocationController")
@RequestMapping("/api/inventory/locations")
public class LocationController {

    private final InvLocationService locationService;

    public LocationController(InvLocationService locationService) {
        this.locationService = locationService;
    }

    @GetMapping
    @RequirePermission(module = InvConstants.SUB_LOCATIONS, action = "view")
    public R<List<InvLocation>> list(@RequestParam(required = false) Long warehouseId) {
        return R.ok(locationService.listByWarehouse(warehouseId));
    }

    @PostMapping
    @RequirePermission(module = InvConstants.SUB_LOCATIONS, action = "write")
    @AuditLog(module = InvConstants.MODULE, action = "create", target = "inv_location")
    public R<Long> create(@RequestBody LocationSaveRequest req) {
        return R.ok(locationService.create(req));
    }

    @PutMapping("/{id}")
    @RequirePermission(module = InvConstants.SUB_LOCATIONS, action = "write")
    @AuditLog(module = InvConstants.MODULE, action = "update", target = "inv_location")
    public R<Void> update(@PathVariable Long id, @RequestBody LocationSaveRequest req) {
        locationService.update(id, req);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = InvConstants.SUB_LOCATIONS, action = "delete")
    @AuditLog(module = InvConstants.MODULE, action = "delete", target = "inv_location")
    public R<Void> delete(@PathVariable Long id) {
        locationService.delete(id);
        return R.ok();
    }
}
