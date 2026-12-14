package com.company.pm.inventory.controller;

import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.inventory.constant.InvConstants;
import com.company.pm.supplier.dto.vo.SupOption;
import com.company.pm.supplier.service.SupLookupService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 供应商下拉（只读）。
 *
 * <p>供应商已归口到主数据模块（sup_supplier），仓库不再有自己的供应商表：
 * 原来这里的增删改会写入 inv_supplier，与主档形成两套数据，已下线。
 * 维护入口统一在「合同管理 → 供应商管理」，本接口只保留给仍需要填供应商的单据表单。
 *
 * <p>只返回 {@code QUALIFIED} 且启用的供应商 —— 待准入/暂停/黑名单不该出现在新单据里。
 * 历史单据的名称展示走 SupLookupService 的名称映射，不受本接口过滤影响。
 */
@RestController("invSupplierController")
@RequestMapping("/api/inventory/suppliers")
public class SupplierController {

    private final SupLookupService supLookupService;

    public SupplierController(SupLookupService supLookupService) {
        this.supLookupService = supLookupService;
    }

    @GetMapping("/all")
    @RequirePermission(module = InvConstants.SUB_SUPPLIERS, action = "view")
    public R<List<SupOption>> all() {
        return R.ok(supLookupService.qualifiedOptions());
    }
}
