package com.company.pm.supplier.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.storage.FileStorageService;
import com.company.pm.supplier.constant.SupConstants;
import com.company.pm.supplier.dto.request.QualificationSaveRequest;
import com.company.pm.supplier.dto.vo.QualificationVo;
import com.company.pm.supplier.entity.SupQualification;
import com.company.pm.supplier.service.SupQualificationService;
import jakarta.servlet.http.HttpServletResponse;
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

/**
 * 资质证照：CRUD + 扫描件上传/下载/预览。
 * 一证一件，文件字段直接落在 sup_qualification 上，不像培训模块那样单开附件表。
 */
@RestController("supQualificationController")
@RequestMapping("/api/supplier/qualifications")
public class QualificationController {

    private final SupQualificationService qualService;
    private final FileStorageService storageService;

    public QualificationController(SupQualificationService qualService,
                                   FileStorageService storageService) {
        this.qualService = qualService;
        this.storageService = storageService;
    }

    @GetMapping
    @RequirePermission(module = SupConstants.SUB_QUALIFICATIONS, action = "view")
    public R<List<QualificationVo>> list(@RequestParam Long supplierId) {
        return R.ok(qualService.listBySupplier(supplierId));
    }

    @GetMapping("/{id}")
    @RequirePermission(module = SupConstants.SUB_QUALIFICATIONS, action = "view")
    public R<QualificationVo> detail(@PathVariable Long id) {
        return R.ok(QualificationVo.of(qualService.getEntity(id)));
    }

    @PostMapping
    @RequirePermission(module = SupConstants.SUB_QUALIFICATIONS, action = "write")
    @AuditLog(module = SupConstants.MODULE, action = "create", target = "sup_qualification")
    public R<Long> create(@RequestParam Long supplierId,
                          @RequestBody QualificationSaveRequest req) {
        return R.ok(qualService.create(supplierId, req));
    }

    @PutMapping("/{id}")
    @RequirePermission(module = SupConstants.SUB_QUALIFICATIONS, action = "write")
    @AuditLog(module = SupConstants.MODULE, action = "update", target = "sup_qualification")
    public R<Void> update(@PathVariable Long id, @RequestBody QualificationSaveRequest req) {
        qualService.update(id, req);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequirePermission(module = SupConstants.SUB_QUALIFICATIONS, action = "delete")
    @AuditLog(module = SupConstants.MODULE, action = "delete", target = "sup_qualification")
    public R<Void> delete(@PathVariable Long id) {
        qualService.delete(id);
        return R.ok();
    }

    /** 上传/替换扫描件。前端上传完再刷新该供应商的证照列表。 */
    @PostMapping("/{id}/file")
    @RequirePermission(module = SupConstants.SUB_QUALIFICATIONS, action = "write")
    @AuditLog(module = SupConstants.MODULE, action = "upload", target = "sup_qualification")
    public R<QualificationVo> upload(@PathVariable Long id,
                                     @RequestParam("file") MultipartFile file) {
        return R.ok(qualService.uploadFile(id, file));
    }

    @GetMapping("/{id}/download")
    @RequirePermission(module = SupConstants.SUB_QUALIFICATIONS, action = "view")
    public void download(@PathVariable Long id, HttpServletResponse response) throws IOException {
        SupQualification q = qualService.getEntity(id);
        Path path = resolveExisting(q);
        String name = q.getFileName() == null ? id + "." + QualificationVo.extOf(q.getFilePath()) : q.getFileName();
        String encoded = URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20");
        response.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
        response.setHeader("Content-Disposition", "attachment;filename*=UTF-8''" + encoded);
        response.setContentLengthLong(Files.size(path));
        try (OutputStream out = response.getOutputStream()) {
            Files.copy(path, out);
        }
    }

    /** 图片/PDF 直接内联，Office 走 LibreOffice 转 PDF；不可预览返回 204 让前端提示下载 */
    @GetMapping("/{id}/preview")
    @RequirePermission(module = SupConstants.SUB_QUALIFICATIONS, action = "view")
    public void preview(@PathVariable Long id, HttpServletResponse response) throws IOException {
        SupQualification q = qualService.getEntity(id);
        String ext = QualificationVo.extOf(q.getFilePath());
        Path path;
        if (isImage(ext)) {
            path = renderablePath(q);
            response.setContentType(switch (ext) {
                case "png" -> MediaType.IMAGE_PNG_VALUE;
                case "gif" -> MediaType.IMAGE_GIF_VALUE;
                case "webp" -> "image/webp";
                case "bmp" -> "image/bmp";
                default -> MediaType.IMAGE_JPEG_VALUE;
            });
        } else if ("pdf".equals(ext)) {
            path = renderablePath(q);
            response.setContentType(MediaType.APPLICATION_PDF_VALUE);
        } else if (isOffice(ext)) {
            path = storageService.previewPdf(q.getFilePath(), QualificationVo.md5Of(q.getFilePath()));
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

    private Path resolveExisting(SupQualification q) {
        if (q.getFilePath() == null || q.getFilePath().isBlank()) {
            throw BizException.notFound("该证照还没有上传扫描件");
        }
        Path p = storageService.resolve(q.getFilePath());
        if (!Files.exists(p)) {
            throw BizException.notFound("文件已不存在，可能被清理");
        }
        return p;
    }

    private Path renderablePath(SupQualification q) {
        if (q.getFilePath() == null || q.getFilePath().isBlank()) {
            return null;
        }
        return storageService.resolve(q.getFilePath());
    }

    private static boolean isImage(String ext) {
        return switch (ext) {
            case "jpg", "jpeg", "png", "gif", "webp", "bmp" -> true;
            default -> false;
        };
    }

    private static boolean isOffice(String ext) {
        return switch (ext) {
            case "doc", "docx", "xls", "xlsx", "ppt", "pptx" -> true;
            default -> false;
        };
    }
}
