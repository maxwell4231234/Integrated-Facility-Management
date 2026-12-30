package com.company.pm.doc.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.api.R;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.storage.FileStorageService;
import com.company.pm.doc.constant.DocConstants;
import com.company.pm.doc.dto.query.DocQuery;
import com.company.pm.doc.dto.request.DocFileMoveRequest;
import com.company.pm.doc.dto.request.DocSaveRequest;
import com.company.pm.doc.dto.request.ObsoleteRequest;
import com.company.pm.doc.dto.request.PublishRequest;
import com.company.pm.doc.dto.vo.DocFileVo;
import com.company.pm.doc.dto.vo.DocVersionVo;
import com.company.pm.doc.entity.DocVersion;
import com.company.pm.doc.service.DocFileService;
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
 * 文件管理台账：CRUD、版本上传/下载/预览、发布（管理密码 + 归档）、作废、导出、批量移动。
 * Bean 名必须显式指定，避免与其它模块同名 Controller 冲突。
 */
@RestController("docFileController")
@RequestMapping("/api/doc/files")
public class DocFileController {

    private final DocFileService docService;
    private final FileStorageService storageService;

    public DocFileController(DocFileService docService, FileStorageService storageService) {
        this.docService = docService;
        this.storageService = storageService;
    }

    // ---------------------------------------------------------------- 台账

    @GetMapping
    @RequirePermission(module = DocConstants.SUB_FILES, action = "view")
    public R<PageResult<DocFileVo>> page(DocQuery query) {
        return R.ok(docService.page(query));
    }

    @GetMapping("/export")
    @RequirePermission(module = DocConstants.SUB_FILES, action = "export")
    @AuditLog(module = DocConstants.MODULE, action = "export", target = "doc_file")
    public void export(DocQuery query, HttpServletResponse response) {
        docService.export(query, response);
    }

    @GetMapping("/{id}")
    @RequirePermission(module = DocConstants.SUB_FILES, action = "view")
    public R<DocFileVo> get(@PathVariable Long id) {
        return R.ok(docService.get(id));
    }

    @PostMapping
    @RequirePermission(module = DocConstants.SUB_FILES, action = "write")
    @AuditLog(module = DocConstants.MODULE, action = "create", target = "doc_file")
    public R<Long> create(@Valid @RequestBody DocSaveRequest req) {
        return R.ok(docService.create(req));
    }

    @PutMapping("/{id}")
    @RequirePermission(module = DocConstants.SUB_FILES, action = "write")
    @AuditLog(module = DocConstants.MODULE, action = "update", target = "doc_file")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody DocSaveRequest req) {
        docService.update(id, req);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = DocConstants.SUB_FILES, action = "delete")
    @AuditLog(module = DocConstants.MODULE, action = "delete", target = "doc_file")
    public R<Void> delete(@PathVariable Long id) {
        docService.delete(id);
        return R.ok();
    }

    /** 批量移动文件到目标文件夹（folderId = 0 为根目录）；只改逻辑归属，磁盘路径不变 */
    @PostMapping("/move")
    @RequirePermission(module = DocConstants.SUB_FILES, action = "write")
    @AuditLog(module = DocConstants.MODULE, action = "move", target = "doc_file")
    public R<Map<String, Object>> move(@Valid @RequestBody DocFileMoveRequest req) {
        return R.ok(docService.move(req));
    }

    // ---------------------------------------------------------------- 版本

    @GetMapping("/{id}/versions")
    @RequirePermission(module = DocConstants.SUB_FILES, action = "view")
    public R<List<DocVersionVo>> versions(@PathVariable Long id) {
        return R.ok(docService.versions(id));
    }

    /** 上传新版本：版本号自动递增；已发布文件上传后会退回「待发布」，需重新发布 */
    @PostMapping("/{id}/versions")
    @RequirePermission(module = DocConstants.SUB_FILES, action = "write")
    @AuditLog(module = DocConstants.MODULE, action = "version_upload", target = "doc_version")
    public R<DocVersionVo> uploadVersion(@PathVariable Long id,
                                         @RequestParam(value = "changeNote", required = false) String changeNote,
                                         @RequestParam("file") MultipartFile file) {
        return R.ok(docService.uploadVersion(id, file, changeNote));
    }

    @GetMapping("/{id}/versions/{versionId}/file")
    @RequirePermission(module = DocConstants.SUB_FILES, action = "view")
    public void download(@PathVariable Long id, @PathVariable Long versionId,
                         HttpServletResponse response) throws IOException {
        DocVersion v = docService.getVersion(id, versionId);
        Path file = storageService.resolve(v.getFilePath());
        if (!Files.exists(file)) {
            throw BizException.notFound("文件已不存在，可能被清理");
        }
        String encoded = URLEncoder.encode(v.getFileName() == null ? "doc" : v.getFileName(),
                StandardCharsets.UTF_8).replace("+", "%20");
        response.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
        response.setHeader("Content-Disposition", "attachment;filename*=UTF-8''" + encoded);
        response.setContentLengthLong(Files.size(file));
        try (OutputStream out = response.getOutputStream()) {
            Files.copy(file, out);
        }
    }

    /** 在线预览：PDF / 图片内联，Office 走 soffice 转 PDF，其余 415 让前端提示下载 */
    @GetMapping("/{id}/versions/{versionId}/preview")
    @RequirePermission(module = DocConstants.SUB_FILES, action = "view")
    public void preview(@PathVariable Long id, @PathVariable Long versionId,
                        HttpServletResponse response) throws IOException {
        DocVersion v = docService.getVersion(id, versionId);
        String ext = DocConstants.extOf(v.getFileName() == null ? "" : v.getFileName());
        Path path;
        if (DocConstants.isImage(ext)) {
            path = storageService.resolve(v.getFilePath());
            response.setContentType(imageType(ext));
        } else if ("pdf".equals(ext)) {
            path = storageService.resolve(v.getFilePath());
            response.setContentType(MediaType.APPLICATION_PDF_VALUE);
        } else if (DocConstants.isOffice(ext)) {
            String cacheKey = v.getMd5();
            if (cacheKey == null || cacheKey.isBlank()) {
                cacheKey = org.springframework.util.DigestUtils.md5DigestAsHex(
                        v.getFilePath().getBytes(StandardCharsets.UTF_8));
            }
            path = storageService.previewPdf(v.getFilePath(), cacheKey);
            if (path == null) {
                // 转换不可用：交给前端提示「暂不支持预览，请下载查看」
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

    // ---------------------------------------------------------------- 发布 / 作废

    @PostMapping("/{id}/publish")
    @RequireManagePassword
    @RequirePermission(module = DocConstants.SUB_FILES, action = "write")
    @AuditLog(module = DocConstants.MODULE, action = "publish", target = "doc_file")
    public R<Map<String, Object>> publish(@PathVariable Long id,
                                          @RequestBody(required = false) PublishRequest req) {
        return R.ok(docService.publish(id, req));
    }

    @PostMapping("/{id}/obsolete")
    @RequireManagePassword
    @RequirePermission(module = DocConstants.SUB_FILES, action = "delete")
    @AuditLog(module = DocConstants.MODULE, action = "obsolete", target = "doc_file")
    public R<Map<String, Object>> obsolete(@PathVariable Long id, @Valid @RequestBody ObsoleteRequest req) {
        docService.obsolete(id, req.getReason());
        return R.ok(Map.of("id", id, "status", DocConstants.ST_OBSOLETE,
                "statusLabel", DocConstants.statusLabel(DocConstants.ST_OBSOLETE),
                "message", "文件已作废，默认列表不再展示"));
    }

    // ---------------------------------------------------------------- 内部

    private static String imageType(String ext) {
        return switch (ext) {
            case "png" -> MediaType.IMAGE_PNG_VALUE;
            case "gif" -> MediaType.IMAGE_GIF_VALUE;
            case "webp" -> "image/webp";
            case "bmp" -> "image/bmp";
            default -> MediaType.IMAGE_JPEG_VALUE;
        };
    }
}
