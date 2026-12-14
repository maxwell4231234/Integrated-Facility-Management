package com.company.pm.inventory.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.api.R;
import com.company.pm.inventory.constant.InvConstants;
import com.company.pm.inventory.dto.query.BaseQuery;
import com.company.pm.inventory.dto.request.WarehouseSaveRequest;
import com.company.pm.inventory.entity.InvWarehouse;
import com.company.pm.inventory.service.InvWarehouseService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 库房 CRUD */
@RestController("invWarehouseController")
@RequestMapping("/api/inventory/warehouses")
public class WarehouseController {

    private final InvWarehouseService warehouseService;

    public WarehouseController(InvWarehouseService warehouseService) {
        this.warehouseService = warehouseService;
    }

    @GetMapping
    @RequirePermission(module = InvConstants.SUB_WAREHOUSES, action = "view")
    public R<PageResult<InvWarehouse>> page(BaseQuery q) {
        return R.ok(warehouseService.page(q));
    }

    @GetMapping("/all")
    @RequirePermission(module = InvConstants.SUB_WAREHOUSES, action = "view")
    public R<List<InvWarehouse>> all() {
        return R.ok(warehouseService.listAll());
    }

    @PostMapping
    @RequirePermission(module = InvConstants.SUB_WAREHOUSES, action = "write")
    @AuditLog(module = InvConstants.MODULE, action = "create", target = "inv_warehouse")
    public R<Long> create(@RequestBody WarehouseSaveRequest req) {
        return R.ok(warehouseService.create(req));
    }

    @PutMapping("/{id}")
    @RequirePermission(module = InvConstants.SUB_WAREHOUSES, action = "write")
    @AuditLog(module = InvConstants.MODULE, action = "update", target = "inv_warehouse")
    public R<Void> update(@PathVariable Long id, @RequestBody WarehouseSaveRequest req) {
        warehouseService.update(id, req);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = InvConstants.SUB_WAREHOUSES, action = "delete")
    @AuditLog(module = InvConstants.MODULE, action = "delete", target = "inv_warehouse")
    public R<Void> delete(@PathVariable Long id) {
        warehouseService.delete(id);
        return R.ok();
    }
}
