package com.company.pm.inventory.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.api.R;
import com.company.pm.inventory.constant.InvConstants;
import com.company.pm.inventory.dto.query.MaterialQuery;
import com.company.pm.inventory.dto.request.MaterialSaveRequest;
import com.company.pm.inventory.dto.vo.MaterialImportResultVo;
import com.company.pm.inventory.dto.vo.MaterialVo;
import com.company.pm.inventory.service.InvImportService;
import com.company.pm.inventory.service.InvMaterialService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** 物料档案 CRUD + 导入导出 */
@RestController("invMaterialController")
@RequestMapping("/api/inventory/materials")
public class MaterialController {

    private final InvMaterialService materialService;
    private final InvImportService importService;

    public MaterialController(InvMaterialService materialService, InvImportService importService) {
        this.materialService = materialService;
        this.importService = importService;
    }

    @GetMapping
    @RequirePermission(module = InvConstants.SUB_MATERIALS, action = "view")
    public R<PageResult<MaterialVo>> page(MaterialQuery q) {
        return R.ok(materialService.page(q));
    }

    @GetMapping("/export")
    @RequirePermission(module = InvConstants.SUB_MATERIALS, action = "export")
    @AuditLog(module = InvConstants.MODULE, action = "export", target = "inv_material")
    public void export(MaterialQuery q, HttpServletResponse response) {
        materialService.export(q, response);
    }

    @GetMapping("/template")
    @RequirePermission(module = InvConstants.SUB_MATERIALS, action = "import")
    @AuditLog(module = InvConstants.MODULE, action = "download_template", target = "inv_material")
    public void template(HttpServletResponse response) {
        importService.template(response);
    }

    @PostMapping("/import")
    @RequireManagePassword
    @RequirePermission(module = InvConstants.SUB_MATERIALS, action = "import")
    @AuditLog(module = InvConstants.MODULE, action = "import", target = "inv_material")
    public R<MaterialImportResultVo> importMaterials(@RequestParam("file") MultipartFile file,
                                                     @RequestParam(defaultValue = "false") boolean overwrite) {
        return R.ok(importService.importMaterials(file, overwrite));
    }

    @GetMapping("/{id}")
    @RequirePermission(module = InvConstants.SUB_MATERIALS, action = "view")
    public R<MaterialVo> get(@PathVariable Long id) {
        return R.ok(materialService.get(id));
    }

    @PostMapping
    @RequirePermission(module = InvConstants.SUB_MATERIALS, action = "write")
    @AuditLog(module = InvConstants.MODULE, action = "create", target = "inv_material")
    public R<Long> create(@RequestBody MaterialSaveRequest req) {
        return R.ok(materialService.create(req));
    }

    @PutMapping("/{id}")
    @RequirePermission(module = InvConstants.SUB_MATERIALS, action = "write")
    @AuditLog(module = InvConstants.MODULE, action = "update", target = "inv_material")
    public R<Void> update(@PathVariable Long id, @RequestBody MaterialSaveRequest req) {
        materialService.update(id, req);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = InvConstants.SUB_MATERIALS, action = "delete")
    @AuditLog(module = InvConstants.MODULE, action = "delete", target = "inv_material")
    public R<Void> delete(@PathVariable Long id) {
        materialService.delete(id);
        return R.ok();
    }
}
