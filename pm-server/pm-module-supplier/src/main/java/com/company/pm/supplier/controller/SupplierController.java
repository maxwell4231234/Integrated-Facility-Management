package com.company.pm.supplier.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.api.R;
import com.company.pm.supplier.constant.SupConstants;
import com.company.pm.supplier.dto.query.SupplierQuery;
import com.company.pm.supplier.dto.request.StatusChangeRequest;
import com.company.pm.supplier.dto.request.SupplierSaveRequest;
import com.company.pm.supplier.dto.vo.StatusLogVo;
import com.company.pm.supplier.dto.vo.SupOption;
import com.company.pm.supplier.dto.vo.SupplierVo;
import com.company.pm.supplier.service.SupSupplierService;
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

/**
 * 供应商主档：查询 + CRUD。准入状态流转在 S4 单独提供。
 * Bean 名显式指定，避免与其它模块的 SupplierController 冲突。
 */
@RestController("supSupplierController")
@RequestMapping("/api/supplier/suppliers")
public class SupplierController {

    private final SupSupplierService supplierService;

    public SupplierController(SupSupplierService supplierService) {
        this.supplierService = supplierService;
    }

    @GetMapping
    @RequirePermission(module = SupConstants.SUB_SUPPLIERS, action = "view")
    public R<PageResult<SupplierVo>> page(SupplierQuery q) {
        return R.ok(supplierService.page(q));
    }

    @GetMapping("/all")
    @RequirePermission(module = SupConstants.SUB_SUPPLIERS, action = "view")
    public R<List<SupOption>> all(@RequestParam(defaultValue = "false") boolean includeAll) {
        return R.ok(supplierService.listOptions(includeAll));
    }

    /** 录入前查重：creditDup 为硬错误，nameDup 仅提示 */
    @GetMapping("/check")
    @RequirePermission(module = SupConstants.SUB_SUPPLIERS, action = "view")
    public R<Map<String, Object>> check(@RequestParam(required = false) String name,
                                        @RequestParam(required = false) String creditCode,
                                        @RequestParam(required = false) Long excludeId) {
        return R.ok(supplierService.check(name, creditCode, excludeId));
    }

    @GetMapping("/{id}")
    @RequirePermission(module = SupConstants.SUB_SUPPLIERS, action = "view")
    public R<SupplierVo> detail(@PathVariable Long id) {
        return R.ok(supplierService.detail(id));
    }

    @PostMapping
    @RequirePermission(module = SupConstants.SUB_SUPPLIERS, action = "write")
    @AuditLog(module = SupConstants.MODULE, action = "create", target = "sup_supplier")
    public R<Long> create(@RequestBody SupplierSaveRequest req) {
        return R.ok(supplierService.create(req));
    }

    @PutMapping("/{id}")
    @RequirePermission(module = SupConstants.SUB_SUPPLIERS, action = "write")
    @AuditLog(module = SupConstants.MODULE, action = "update", target = "sup_supplier")
    public R<Void> update(@PathVariable Long id, @RequestBody SupplierSaveRequest req) {
        supplierService.update(id, req);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = SupConstants.SUB_SUPPLIERS, action = "delete")
    @AuditLog(module = SupConstants.MODULE, action = "delete", target = "sup_supplier")
    public R<Void> delete(@PathVariable Long id) {
        supplierService.delete(id);
        return R.ok();
    }

    /**
     * 准入状态流转。用 audit 而不是 write：准入是主数据审批，
     * 合同经办能录供应商但不能批自己录的，维护与审批分开。
     */
    @PostMapping("/{id}/status")
    @RequirePermission(module = SupConstants.SUB_SUPPLIERS, action = "audit")
    @AuditLog(module = SupConstants.MODULE, action = "status", target = "sup_supplier")
    public R<Void> changeStatus(@PathVariable Long id, @RequestBody StatusChangeRequest req) {
        supplierService.changeStatus(id, req);
        return R.ok();
    }

    /** 流转历史，新的在前 */
    @GetMapping("/{id}/status-logs")
    @RequirePermission(module = SupConstants.SUB_SUPPLIERS, action = "view")
    public R<List<StatusLogVo>> statusLogs(@PathVariable Long id) {
        return R.ok(supplierService.listStatusLogs(id));
    }
}
