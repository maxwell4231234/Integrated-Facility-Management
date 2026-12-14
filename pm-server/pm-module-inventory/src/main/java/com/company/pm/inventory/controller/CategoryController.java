package com.company.pm.inventory.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.inventory.constant.InvConstants;
import com.company.pm.inventory.dto.request.CategorySaveRequest;
import com.company.pm.inventory.entity.InvCategory;
import com.company.pm.inventory.service.InvCategoryService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 物料分类 CRUD */
@RestController("invCategoryController")
@RequestMapping("/api/inventory/categories")
public class CategoryController {

    private final InvCategoryService categoryService;

    public CategoryController(InvCategoryService categoryService) {
        this.categoryService = categoryService;
    }

    @GetMapping
    @RequirePermission(module = InvConstants.SUB_CATEGORIES, action = "view")
    public R<List<InvCategory>> tree() {
        return R.ok(categoryService.tree());
    }

    @PostMapping
    @RequirePermission(module = InvConstants.SUB_CATEGORIES, action = "write")
    @AuditLog(module = InvConstants.MODULE, action = "create", target = "inv_category")
    public R<Long> create(@RequestBody CategorySaveRequest req) {
        return R.ok(categoryService.create(req));
    }

    @PutMapping("/{id}")
    @RequirePermission(module = InvConstants.SUB_CATEGORIES, action = "write")
    @AuditLog(module = InvConstants.MODULE, action = "update", target = "inv_category")
    public R<Void> update(@PathVariable Long id, @RequestBody CategorySaveRequest req) {
        categoryService.update(id, req);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = InvConstants.SUB_CATEGORIES, action = "delete")
    @AuditLog(module = InvConstants.MODULE, action = "delete", target = "inv_category")
    public R<Void> delete(@PathVariable Long id) {
        categoryService.delete(id);
        return R.ok();
    }
}
