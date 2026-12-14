package com.company.pm.training.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.storage.FileStorageService;
import com.company.pm.training.constant.TrnConstants;
import com.company.pm.training.dto.vo.AttachVo;
import com.company.pm.training.entity.TrnAttach;
import com.company.pm.training.service.TrnAttachService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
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
 * 培训材料：上传、下载、预览。图片直接内联，Office 走 LibreOffice 转 PDF 后内联。
 */
@RestController("trnAttachController")
@RequestMapping("/api/training/attachments")
public class AttachController {

    private final TrnAttachService attachService;
    private final FileStorageService storageService;

    public AttachController(TrnAttachService attachService, FileStorageService storageService) {
        this.attachService = attachService;
        this.storageService = storageService;
    }

    /** 某计划下全部材料（含各实施记录的签到表与照片） */
    @GetMapping
    @RequirePermission(module = TrnConstants.SUB_ATTACHMENTS, action = "view")
    public R<List<AttachVo>> list(@RequestParam Long planId,
                                  @RequestParam(required = false) String kind) {
        return R.ok(attachService.listByPlan(planId, kind));
    }

    /**
     * 上传。ownerType=PLAN 传计划 id，ownerType=RECORD 传记录 id。
     */
    @PostMapping
    @RequirePermission(module = TrnConstants.SUB_ATTACHMENTS, action = "write")
    @AuditLog(module = TrnConstants.MODULE, action = "upload", target = "trn_attach")
    public R<List<AttachVo>> upload(@RequestParam("files") MultipartFile[] files,
                                    @RequestParam(defaultValue = "PLAN") String ownerType,
                                    @RequestParam Long ownerId,
                                    @RequestParam(required = false) String kind) {
        return R.ok(attachService.upload(ownerType, ownerId, files, kind));
    }

    @GetMapping("/{id}/download")
    @RequirePermission(module = TrnConstants.SUB_ATTACHMENTS, action = "view")
    public void download(@PathVariable Long id, HttpServletResponse response) throws IOException {
        TrnAttach a = attachService.getEntity(id);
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
    @RequirePermission(module = TrnConstants.SUB_ATTACHMENTS, action = "view")
    public void preview(@PathVariable Long id, HttpServletResponse response) throws IOException {
        TrnAttach a = attachService.getEntity(id);
        String ext = a.getFileType() == null ? "" : a.getFileType().toLowerCase();
        Path path;
        if (AttachVo.isImage(ext)) {
            path = storageService.resolve(a.getFilePath());
            response.setContentType(switch (ext) {
                case "png" -> MediaType.IMAGE_PNG_VALUE;
                case "gif" -> MediaType.IMAGE_GIF_VALUE;
                case "webp" -> "image/webp";
                case "bmp" -> "image/bmp";
                default -> MediaType.IMAGE_JPEG_VALUE;
            });
        } else if ("pdf".equals(ext)) {
            path = storageService.resolve(a.getFilePath());
            response.setContentType(MediaType.APPLICATION_PDF_VALUE);
        } else if (AttachVo.isOffice(ext)) {
            path = storageService.previewPdf(a.getFilePath(), a.getMd5());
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

    @DeleteMapping("/{id}")
    @RequirePermission(module = TrnConstants.SUB_ATTACHMENTS, action = "delete")
    @AuditLog(module = TrnConstants.MODULE, action = "delete", target = "trn_attach")
    public R<Void> delete(@PathVariable Long id) {
        attachService.delete(id);
        return R.ok();
    }
}
