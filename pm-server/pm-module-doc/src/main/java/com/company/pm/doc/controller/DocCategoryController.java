package com.company.pm.doc.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.doc.constant.DocConstants;
import com.company.pm.doc.dto.request.DocCategorySaveRequest;
import com.company.pm.doc.dto.vo.DocCategoryVo;
import com.company.pm.doc.service.DocCategoryService;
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
 * 文件管理-文件类别（自定义）。
 * 权限沿用 doc.files（不新增权限码，见 docs/文件管理模块-优化方案.md D7）；
 * 删除被引用的类别由服务层拦（1009），删除接口需管理密码。
 */
@RestController("docCategoryController")
@RequestMapping("/api/doc/categories")
public class DocCategoryController {

    private final DocCategoryService categoryService;

    public DocCategoryController(DocCategoryService categoryService) {
        this.categoryService = categoryService;
    }

    /** all=true 含停用（类别管理弹窗用）；默认只返回启用（下拉用） */
    @GetMapping
    @RequirePermission(module = DocConstants.SUB_FILES, action = "view")
    public R<List<DocCategoryVo>> list(@RequestParam(required = false) Boolean all) {
        return R.ok(categoryService.list(Boolean.TRUE.equals(all)));
    }

    @PostMapping
    @RequirePermission(module = DocConstants.SUB_FILES, action = "write")
    @AuditLog(module = DocConstants.MODULE, action = "category_create", target = "doc_category")
    public R<Long> create(@Valid @RequestBody DocCategorySaveRequest req) {
        return R.ok(categoryService.create(req));
    }

    @PutMapping("/{id}")
    @RequirePermission(module = DocConstants.SUB_FILES, action = "write")
    @AuditLog(module = DocConstants.MODULE, action = "category_update", target = "doc_category")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody DocCategorySaveRequest req) {
        categoryService.update(id, req);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = DocConstants.SUB_FILES, action = "delete")
    @AuditLog(module = DocConstants.MODULE, action = "category_delete", target = "doc_category")
    public R<Void> delete(@PathVariable Long id) {
        categoryService.delete(id);
        return R.ok();
    }
}
