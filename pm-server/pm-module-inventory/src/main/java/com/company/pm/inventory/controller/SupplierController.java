package com.company.pm.inventory.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.api.R;
import com.company.pm.inventory.constant.InvConstants;
import com.company.pm.inventory.dto.query.BaseQuery;
import com.company.pm.inventory.dto.request.SupplierSaveRequest;
import com.company.pm.inventory.entity.InvSupplier;
import com.company.pm.inventory.service.InvSupplierService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 供应商 CRUD */
@RestController("invSupplierController")
@RequestMapping("/api/inventory/suppliers")
public class SupplierController {

    private final InvSupplierService supplierService;

    public SupplierController(InvSupplierService supplierService) {
        this.supplierService = supplierService;
    }

    @GetMapping
    @RequirePermission(module = InvConstants.MODULE, action = "view")
    public R<PageResult<InvSupplier>> page(BaseQuery q) {
        return R.ok(supplierService.page(q));
    }

    @GetMapping("/all")
    @RequirePermission(module = InvConstants.MODULE, action = "view")
    public R<List<InvSupplier>> all() {
        return R.ok(supplierService.listAll());
    }

    @PostMapping
    @RequirePermission(module = InvConstants.MODULE, action = "write")
    @AuditLog(module = InvConstants.MODULE, action = "create", target = "inv_supplier")
    public R<Long> create(@RequestBody SupplierSaveRequest req) {
        return R.ok(supplierService.create(req));
    }

    @PutMapping("/{id}")
    @RequirePermission(module = InvConstants.MODULE, action = "write")
    @AuditLog(module = InvConstants.MODULE, action = "update", target = "inv_supplier")
    public R<Void> update(@PathVariable Long id, @RequestBody SupplierSaveRequest req) {
        supplierService.update(id, req);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = InvConstants.MODULE, action = "delete")
    @AuditLog(module = InvConstants.MODULE, action = "delete", target = "inv_supplier")
    public R<Void> delete(@PathVariable Long id) {
        supplierService.delete(id);
        return R.ok();
    }
}
