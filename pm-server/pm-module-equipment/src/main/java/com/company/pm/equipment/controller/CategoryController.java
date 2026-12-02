package com.company.pm.equipment.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.equipment.constant.EqpConstants;
import com.company.pm.equipment.dto.request.CategorySaveRequest;
import com.company.pm.equipment.dto.vo.CategoryNodeVo;
import com.company.pm.equipment.service.EqpCategoryService;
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

/** 设备分类树 */
@RestController("eqpCategoryController")
@RequestMapping("/api/equipment/categories")
public class CategoryController {

    private final EqpCategoryService categoryService;

    public CategoryController(EqpCategoryService categoryService) {
        this.categoryService = categoryService;
    }

    @GetMapping("/tree")
    @RequirePermission(module = EqpConstants.MODULE, action = "view")
    public R<List<CategoryNodeVo>> tree(@RequestParam(required = false) Integer activeOnly) {
        return R.ok(categoryService.tree(activeOnly));
    }

    @PostMapping
    @RequireManagePassword
    @RequirePermission(module = EqpConstants.MODULE, action = "manage")
    @AuditLog(module = EqpConstants.MODULE, action = "create", target = "eqp_category")
    public R<Long> create(@Valid @RequestBody CategorySaveRequest req) {
        req.setId(null);
        return R.ok(categoryService.create(req));
    }

    @PutMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = EqpConstants.MODULE, action = "manage")
    @AuditLog(module = EqpConstants.MODULE, action = "update", target = "eqp_category")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody CategorySaveRequest req) {
        categoryService.update(id, req);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = EqpConstants.MODULE, action = "manage")
    @AuditLog(module = EqpConstants.MODULE, action = "delete", target = "eqp_category")
    public R<Void> delete(@PathVariable Long id) {
        categoryService.delete(id);
        return R.ok();
    }
}
