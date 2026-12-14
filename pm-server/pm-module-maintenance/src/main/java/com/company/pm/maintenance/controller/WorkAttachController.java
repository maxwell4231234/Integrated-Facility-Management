package com.company.pm.maintenance.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.storage.FileStorageService;
import com.company.pm.maintenance.constant.MntConstants;
import com.company.pm.maintenance.entity.MntWorkAttach;
import com.company.pm.maintenance.service.MntWorkService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 作业附件下载 / 预览。图片直接内联，Office 走 LibreOffice 转 PDF 后内联。
 */
@RestController
@RequestMapping("/api/maintenance/work-attachments")
public class WorkAttachController {

    private final MntWorkService workService;
    private final FileStorageService storageService;

    public WorkAttachController(MntWorkService workService, FileStorageService storageService) {
        this.workService = workService;
        this.storageService = storageService;
    }

    @GetMapping("/{id}/download")
    @RequirePermission(module = MntConstants.SUB_WORK_ATTACHMENTS, action = "view")
    public void download(@PathVariable Long id, HttpServletResponse response) throws IOException {
        MntWorkAttach a = workService.getAttachment(id);
        Path path = storageService.resolve(a.getFilePath());
        if (!Files.exists(path)) {
            throw BizException.notFound("文件已不存在，可能被清理");
        }
        String encoded = URLEncoder.encode(a.getFileName(), StandardCharsets.UTF_8).replace("+", "%20");
        response.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
        response.setHeader("Content-Disposition", "attachment;filename*=UTF-8''" + encoded);
        response.setContentLengthLong(Files.size(path));
        try (OutputStream out = response.getOutputStream()) {
            Files.copy(path, out);
        }
    }

    @GetMapping("/{id}/preview")
    @RequirePermission(module = MntConstants.SUB_WORK_ATTACHMENTS, action = "view")
    public void preview(@PathVariable Long id, HttpServletResponse response) throws IOException {
        MntWorkAttach a = workService.getAttachment(id);
        String ext = a.getFileType() == null ? "" : a.getFileType().toLowerCase();
        Path path;
        if ("jpg".equals(ext) || "jpeg".equals(ext) || "png".equals(ext) || "webp".equals(ext) || "gif".equals(ext)) {
            path = storageService.resolve(a.getFilePath());
            response.setContentType(switch (ext) {
                case "png" -> MediaType.IMAGE_PNG_VALUE;
                case "gif" -> MediaType.IMAGE_GIF_VALUE;
                case "webp" -> "image/webp";
                default -> MediaType.IMAGE_JPEG_VALUE;
            });
        } else {
            path = storageService.previewPdf(a.getFilePath(), a.getMd5());
            if (path == null) {
                response.setStatus(HttpServletResponse.SC_NO_CONTENT);
                return;
            }
            response.setContentType(MediaType.APPLICATION_PDF_VALUE);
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

    @DeleteMapping("/{id}")
    @RequirePermission(module = MntConstants.SUB_WORK_ATTACHMENTS, action = "delete")
    @AuditLog(module = MntConstants.MODULE, action = "delete", target = "mnt_work_attach")
    public R<Void> delete(@PathVariable Long id) {
        workService.deleteAttachment(id);
        return R.ok();
    }
}
