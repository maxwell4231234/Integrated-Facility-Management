package com.company.pm.doc.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.doc.constant.DocConstants;
import com.company.pm.doc.dto.request.DocFolderMoveRequest;
import com.company.pm.doc.dto.request.DocFolderSaveRequest;
import com.company.pm.doc.dto.vo.DocFolderTreeVo;
import com.company.pm.doc.service.DocFolderService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 文件管理-文件夹树：查询树 / 新建 / 重命名 / 移动 / 删除（仅空文件夹）。
 * 权限沿用 doc.files（不新增权限码，见 docs/文件管理模块-优化方案.md D7）。
 */
@RestController("docFolderController")
@RequestMapping("/api/doc/folders")
public class DocFolderController {

    private final DocFolderService folderService;

    public DocFolderController(DocFolderService folderService) {
        this.folderService = folderService;
    }

    @GetMapping("/tree")
    @RequirePermission(module = DocConstants.SUB_FILES, action = "view")
    public R<DocFolderTreeVo> tree() {
        return R.ok(folderService.tree());
    }

    @PostMapping
    @RequirePermission(module = DocConstants.SUB_FILES, action = "write")
    @AuditLog(module = DocConstants.MODULE, action = "folder_create", target = "doc_folder")
    public R<Long> create(@Valid @RequestBody DocFolderSaveRequest req) {
        return R.ok(folderService.create(req));
    }

    @PutMapping("/{id}")
    @RequirePermission(module = DocConstants.SUB_FILES, action = "write")
    @AuditLog(module = DocConstants.MODULE, action = "folder_update", target = "doc_folder")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody DocFolderSaveRequest req) {
        folderService.update(id, req);
        return R.ok();
    }

    @PutMapping("/{id}/move")
    @RequirePermission(module = DocConstants.SUB_FILES, action = "write")
    @AuditLog(module = DocConstants.MODULE, action = "folder_move", target = "doc_folder")
    public R<Void> move(@PathVariable Long id, @RequestBody DocFolderMoveRequest req) {
        folderService.move(id, req == null ? null : req.getParentId());
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = DocConstants.SUB_FILES, action = "delete")
    @AuditLog(module = DocConstants.MODULE, action = "folder_delete", target = "doc_folder")
    public R<Void> delete(@PathVariable Long id) {
        folderService.delete(id);
        return R.ok();
    }
}
