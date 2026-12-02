package com.company.pm.equipment.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.storage.FileStorageService;
import com.company.pm.equipment.constant.EqpConstants;
import com.company.pm.equipment.dto.vo.AttachVo;
import com.company.pm.equipment.entity.EqpAttach;
import com.company.pm.equipment.service.EqpAttachService;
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
 * 设备附件：铭牌照、合格证、说明书、验收单。图片内联预览，Office 转 PDF 后预览。
 */
@RestController("eqpAttachController")
@RequestMapping("/api/equipment/attachments")
public class AttachController {

    private final EqpAttachService attachService;
    private final FileStorageService storageService;

    public AttachController(EqpAttachService attachService, FileStorageService storageService) {
        this.attachService = attachService;
        this.storageService = storageService;
    }

    @GetMapping
    @RequirePermission(module = EqpConstants.MODULE, action = "view")
    public R<List<AttachVo>> list(@RequestParam Long assetId,
                                  @RequestParam(required = false) String kind) {
        return R.ok(attachService.listByAsset(assetId, kind));
    }

    @PostMapping
    @RequirePermission(module = EqpConstants.MODULE, action = "manage")
    @AuditLog(module = EqpConstants.MODULE, action = "upload", target = "eqp_attach")
    public R<List<AttachVo>> upload(@RequestParam("files") MultipartFile[] files,
                                    @RequestParam Long assetId,
                                    @RequestParam(required = false) String kind) {
        return R.ok(attachService.upload(assetId, files, kind));
    }

    @DeleteMapping("/{id}")
    @RequirePermission(module = EqpConstants.MODULE, action = "manage")
    @AuditLog(module = EqpConstants.MODULE, action = "delete_attach", target = "eqp_attach")
    public R<Void> delete(@PathVariable Long id) {
        attachService.delete(id);
        return R.ok();
    }

    @GetMapping("/{id}/download")
    @RequirePermission(module = EqpConstants.MODULE, action = "view")
    public void download(@PathVariable Long id, HttpServletResponse response) throws IOException {
        EqpAttach a = attachService.getEntity(id);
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
    @RequirePermission(module = EqpConstants.MODULE, action = "view")
    public void preview(@PathVariable Long id, HttpServletResponse response) throws IOException {
        EqpAttach a = attachService.getEntity(id);
        String name = a.getFileName() == null ? "" : a.getFileName();
        String ext = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1).toLowerCase() : "";
        Path path;
        if (List.of("png", "jpg", "jpeg", "gif", "webp", "bmp").contains(ext)) {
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
        } else if (List.of("doc", "docx", "xls", "xlsx", "ppt", "pptx").contains(ext)) {
            path = storageService.previewPdf(a.getFilePath(), md5Of(a));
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

    /** 附件表没单独存 md5，预览缓存用文件路径的哈希当 key 即可 */
    private String md5Of(EqpAttach a) {
        return Integer.toHexString((a.getFilePath() == null ? "" : a.getFilePath()).hashCode());
    }
}
