package com.company.pm.project.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.api.R;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.storage.FileStorageService;
import com.company.pm.project.constant.PrjConstants;
import com.company.pm.project.dto.query.ProjectQuery;
import com.company.pm.project.dto.request.ProgressAdjustRequest;
import com.company.pm.project.dto.request.ProgressReportRequest;
import com.company.pm.project.dto.request.ProjectSaveRequest;
import com.company.pm.project.dto.vo.DocVo;
import com.company.pm.project.dto.vo.ProgressVo;
import com.company.pm.project.dto.vo.ProjectVo;
import com.company.pm.project.entity.PrjArchive;
import com.company.pm.project.service.PrjProjectService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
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

import java.io.IOException;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * 工程台账：CRUD、进度上报与回退、现场照片、施工资料、导出。
 * Bean 名必须显式指定，避免与其它模块同名 Controller 冲突。
 */
@RestController("prjProjectController")
@RequestMapping("/api/project/projects")
public class ProjectController {

    private final PrjProjectService projectService;
    private final FileStorageService storageService;

    public ProjectController(PrjProjectService projectService, FileStorageService storageService) {
        this.projectService = projectService;
        this.storageService = storageService;
    }

    // ---------------------------------------------------------------- 台账

    @GetMapping
    @RequirePermission(module = PrjConstants.SUB_PROJECTS, action = "view")
    public R<PageResult<ProjectVo>> page(ProjectQuery query) {
        return R.ok(projectService.page(query));
    }

    @GetMapping("/export")
    @RequirePermission(module = PrjConstants.SUB_PROJECTS, action = "export")
    @AuditLog(module = PrjConstants.MODULE, action = "export", target = "prj_project")
    public void export(ProjectQuery query, HttpServletResponse response) {
        projectService.export(query, response);
    }

    @GetMapping("/{id}")
    @RequirePermission(module = PrjConstants.SUB_PROJECTS, action = "view")
    public R<ProjectVo> get(@PathVariable Long id) {
        return R.ok(projectService.get(id));
    }

    @PostMapping
    @RequirePermission(module = PrjConstants.SUB_PROJECTS, action = "write")
    @AuditLog(module = PrjConstants.MODULE, action = "create", target = "prj_project")
    public R<Long> create(@Valid @RequestBody ProjectSaveRequest req) {
        return R.ok(projectService.create(req));
    }

    @PutMapping("/{id}")
    @RequirePermission(module = PrjConstants.SUB_PROJECTS, action = "write")
    @AuditLog(module = PrjConstants.MODULE, action = "update", target = "prj_project")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody ProjectSaveRequest req) {
        projectService.update(id, req);
        return R.ok();
    }

    /** 验收：已完工 → 已验收（终态）。单独出口，前端无需回传整张表单 */
    @PostMapping("/{id}/accept")
    @RequirePermission(module = PrjConstants.SUB_PROJECTS, action = "write")
    @AuditLog(module = PrjConstants.MODULE, action = "accept", target = "prj_project")
    public R<Void> accept(@PathVariable Long id) {
        projectService.accept(id);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = PrjConstants.SUB_PROJECTS, action = "delete")
    @AuditLog(module = PrjConstants.MODULE, action = "delete", target = "prj_project")
    public R<Void> delete(@PathVariable Long id) {
        projectService.delete(id);
        return R.ok();
    }

    // ---------------------------------------------------------------- 进度

    /** 进度上报：只能递增，日常操作不需要管理密码（与维保「完成登记」同强度） */
    @PostMapping("/{id}/progress")
    @RequirePermission(module = PrjConstants.SUB_PROJECTS, action = "write")
    @AuditLog(module = PrjConstants.MODULE, action = "progress", target = "prj_progress")
    public R<Map<String, Object>> reportProgress(@PathVariable Long id,
                                                @Valid @RequestBody ProgressReportRequest req) {
        return R.ok(projectService.reportProgress(id, req));
    }

    /** 进度回退 / 修正：需管理密码 + 原因必填，落库留痕 */
    @PostMapping("/{id}/progress/adjust")
    @RequireManagePassword
    @RequirePermission(module = PrjConstants.SUB_PROJECTS, action = "write")
    @AuditLog(module = PrjConstants.MODULE, action = "progress_adjust", target = "prj_progress")
    public R<Map<String, Object>> adjustProgress(@PathVariable Long id,
                                                @Valid @RequestBody ProgressAdjustRequest req) {
        return R.ok(projectService.adjustProgress(id, req));
    }

    @GetMapping("/{id}/progress")
    @RequirePermission(module = PrjConstants.SUB_PROJECTS, action = "view")
    public R<List<ProgressVo>> progresses(@PathVariable Long id) {
        return R.ok(projectService.progresses(id));
    }

    // ---------------------------------------------------------------- 现场照片

    @PostMapping("/{id}/photos")
    @RequirePermission(module = PrjConstants.SUB_PROJECTS, action = "write")
    public R<Map<String, Object>> uploadPhoto(@PathVariable Long id, @RequestParam("file") MultipartFile file) {
        return R.ok(projectService.uploadPhoto(id, file));
    }

    /** 照片预览（图片一律内联返回，走 proveOwner 防越权） */
    @GetMapping("/{id}/photos")
    @RequirePermission(module = PrjConstants.SUB_PROJECTS, action = "view")
    public void photo(@PathVariable Long id, @RequestParam("path") String path,
                      HttpServletResponse response) throws IOException {
        projectService.photoOwner(id, path);
        Path file = storageService.resolve(path);
        if (!Files.exists(file)) {
            throw BizException.notFound("照片已不存在，可能被清理");
        }
        response.setContentType(imageType(path));
        response.setHeader("Cache-Control", "private, max-age=600");
        try (OutputStream out = response.getOutputStream()) {
            Files.copy(file, out);
        }
    }

    // ---------------------------------------------------------------- 施工资料

    @GetMapping("/{id}/docs")
    @RequirePermission(module = PrjConstants.SUB_PROJECTS, action = "view")
    public R<List<DocVo>> docs(@PathVariable Long id) {
        return R.ok(projectService.docs(id));
    }

    /** 资料缺口：必备类别里还缺哪些（前端弹窗与列表「缺 N 项」同源） */
    @GetMapping("/{id}/docs/missing")
    @RequirePermission(module = PrjConstants.SUB_PROJECTS, action = "view")
    public R<Map<String, Object>> missingDocs(@PathVariable Long id) {
        List<String> codes = projectService.missingCategories(id);
        List<Map<String, Object>> items = codes.stream()
                .map(c -> Map.<String, Object>of("code", c, "label", PrjConstants.docCategoryLabel(c)))
                .toList();
        return R.ok(Map.of("count", codes.size(), "items", items));
    }

    @PostMapping("/{id}/docs")
    @RequirePermission(module = PrjConstants.SUB_PROJECTS, action = "write")
    @AuditLog(module = PrjConstants.MODULE, action = "doc_upload", target = "prj_archive")
    public R<DocVo> uploadDoc(@PathVariable Long id,
                              @RequestParam("category") String category,
                              @RequestParam(value = "remark", required = false) String remark,
                              @RequestParam("file") MultipartFile file) {
        return R.ok(projectService.uploadDoc(id, category, file, remark));
    }

    @GetMapping("/{id}/docs/{docId}/file")
    @RequirePermission(module = PrjConstants.SUB_PROJECTS, action = "view")
    public void downloadDoc(@PathVariable Long id, @PathVariable Long docId,
                            HttpServletResponse response) throws IOException {
        PrjArchive d = projectService.docEntity(id, docId);
        Path file = storageService.resolve(d.getFilePath());
        if (!Files.exists(file)) {
            throw BizException.notFound("资料文件已不存在，可能被清理");
        }
        String encoded = URLEncoder.encode(d.getFileName() == null ? "doc" : d.getFileName(),
                StandardCharsets.UTF_8).replace("+", "%20");
        response.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
        response.setHeader("Content-Disposition", "attachment;filename*=UTF-8''" + encoded);
        response.setContentLengthLong(Files.size(file));
        try (OutputStream out = response.getOutputStream()) {
            Files.copy(file, out);
        }
    }

    /** 资料预览：图片与 PDF 内联，Office 走 soffice 转 PDF，其余 415 */
    @GetMapping("/{id}/docs/{docId}/preview")
    @RequirePermission(module = PrjConstants.SUB_PROJECTS, action = "view")
    public void previewDoc(@PathVariable Long id, @PathVariable Long docId,
                           HttpServletResponse response) throws IOException {
        PrjArchive d = projectService.docEntity(id, docId);
        String ext = FileStorageService.extOf(d.getFileName() == null ? "" : d.getFileName()).toLowerCase();
        Path path;
        if (isImage(ext)) {
            path = storageService.resolve(d.getFilePath());
            response.setContentType(imageType(d.getFileName()));
        } else if ("pdf".equals(ext)) {
            path = storageService.resolve(d.getFilePath());
            response.setContentType(MediaType.APPLICATION_PDF_VALUE);
        } else if (isOffice(ext)) {
            // 资料表不存 md5，用相对路径的 md5 作缓存键（路径含 UUID，天然唯一）
            String cacheKey = org.springframework.util.DigestUtils.md5DigestAsHex(
                    d.getFilePath().getBytes(StandardCharsets.UTF_8));
            path = storageService.previewPdf(d.getFilePath(), cacheKey);
            if (path == null) {
                response.setStatus(HttpServletResponse.SC_NO_CONTENT);
                return;
            }
            response.setContentType(MediaType.APPLICATION_PDF_VALUE);
        } else {
            response.setStatus(HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE);
            return;
        }
        if (path == null || !Files.exists(path)) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        response.setHeader("Cache-Control", "private, max-age=600");
        try (OutputStream out = response.getOutputStream()) {
            Files.copy(path, out);
        }
    }

    @DeleteMapping("/{id}/docs/{docId}")
    @RequirePermission(module = PrjConstants.SUB_PROJECTS, action = "delete")
    @AuditLog(module = PrjConstants.MODULE, action = "doc_delete", target = "prj_archive")
    public R<Void> deleteDoc(@PathVariable Long id, @PathVariable Long docId) {
        projectService.deleteDoc(id, docId);
        return R.ok();
    }

    // ---------------------------------------------------------------- 内部

    private static boolean isImage(String ext) {
        return "png".equals(ext) || "jpg".equals(ext) || "jpeg".equals(ext)
                || "gif".equals(ext) || "webp".equals(ext) || "bmp".equals(ext);
    }

    private static boolean isOffice(String ext) {
        return "doc".equals(ext) || "docx".equals(ext) || "xls".equals(ext)
                || "xlsx".equals(ext) || "ppt".equals(ext) || "pptx".equals(ext)
                || "wps".equals(ext) || "et".equals(ext) || "dps".equals(ext);
    }

    private static String imageType(String name) {
        String ext = FileStorageService.extOf(name == null ? "" : name).toLowerCase();
        return switch (ext) {
            case "png" -> MediaType.IMAGE_PNG_VALUE;
            case "gif" -> MediaType.IMAGE_GIF_VALUE;
            case "webp" -> "image/webp";
            case "bmp" -> "image/bmp";
            default -> MediaType.IMAGE_JPEG_VALUE;
        };
    }
}
