package com.company.pm.task.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.storage.FileStorageService;
import com.company.pm.task.constant.TskConstants;
import com.company.pm.task.dto.request.DeliverableSaveRequest;
import com.company.pm.task.dto.vo.DeliverableVo;
import com.company.pm.task.entity.TskDeliverable;
import com.company.pm.task.service.TskDeliverableService;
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

/**
 * 交付物：增删改、上传提交、验收/驳回、下载、预览。
 */
@RestController("tskDeliverableController")
@RequestMapping("/api/task")
public class DeliverableController {

    private final TskDeliverableService deliverableService;
    private final FileStorageService storageService;

    public DeliverableController(TskDeliverableService deliverableService, FileStorageService storageService) {
        this.deliverableService = deliverableService;
        this.storageService = storageService;
    }

    @GetMapping("/tasks/{taskId}/deliverables")
    @RequirePermission(module = TskConstants.SUB_DELIVERABLES, action = "view")
    public R<List<DeliverableVo>> list(@PathVariable Long taskId) {
        return R.ok(deliverableService.listByTask(taskId));
    }

    @PostMapping("/tasks/{taskId}/deliverables")
    @RequirePermission(module = TskConstants.SUB_DELIVERABLES, action = "write")
    @AuditLog(module = TskConstants.MODULE, action = "create_deliverable", target = "tsk_deliverable")
    public R<Long> create(@PathVariable Long taskId, @Valid @RequestBody DeliverableSaveRequest req) {
        return R.ok(deliverableService.create(taskId, req));
    }

    @PutMapping("/deliverables/{id}")
    @RequirePermission(module = TskConstants.SUB_DELIVERABLES, action = "write")
    @AuditLog(module = TskConstants.MODULE, action = "update_deliverable", target = "tsk_deliverable")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody DeliverableSaveRequest req) {
        deliverableService.update(id, req);
        return R.ok();
    }

    @DeleteMapping("/deliverables/{id}")
    @RequireManagePassword
    @RequirePermission(module = TskConstants.SUB_DELIVERABLES, action = "write")
    @AuditLog(module = TskConstants.MODULE, action = "delete_deliverable", target = "tsk_deliverable")
    public R<Void> delete(@PathVariable Long id) {
        deliverableService.delete(id);
        return R.ok();
    }

    /** 上传附件并提交（PENDING → SUBMITTED） */
    @PostMapping("/deliverables/{id}/submit")
    @RequirePermission(module = TskConstants.SUB_DELIVERABLES, action = "write")
    @AuditLog(module = TskConstants.MODULE, action = "submit_deliverable", target = "tsk_deliverable")
    public R<DeliverableVo> submit(@PathVariable Long id, @RequestParam("file") MultipartFile file) {
        return R.ok(deliverableService.submit(id, file));
    }

    @PostMapping("/deliverables/{id}/accept")
    @RequirePermission(module = TskConstants.SUB_DELIVERABLES, action = "write")
    @AuditLog(module = TskConstants.MODULE, action = "accept_deliverable", target = "tsk_deliverable")
    public R<DeliverableVo> accept(@PathVariable Long id) {
        return R.ok(deliverableService.accept(id));
    }

    @PostMapping("/deliverables/{id}/reject")
    @RequirePermission(module = TskConstants.SUB_DELIVERABLES, action = "write")
    @AuditLog(module = TskConstants.MODULE, action = "reject_deliverable", target = "tsk_deliverable")
    public R<DeliverableVo> reject(@PathVariable Long id) {
        return R.ok(deliverableService.reject(id));
    }

    @GetMapping("/deliverables/{id}/download")
    @RequirePermission(module = TskConstants.SUB_DELIVERABLES, action = "view")
    public void download(@PathVariable Long id, HttpServletResponse response) throws IOException {
        TskDeliverable d = deliverableService.getEntity(id);
        if (d.getFilePath() == null) {
            throw BizException.notFound("该交付物尚未上传文件");
        }
        Path path = storageService.resolve(d.getFilePath());
        if (!Files.exists(path)) {
            throw BizException.notFound("文件已不存在，可能被清理");
        }
        String encoded = URLEncoder.encode(d.getFileName() == null ? "deliverable" : d.getFileName(),
                StandardCharsets.UTF_8).replace("+", "%20");
        response.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
        response.setHeader("Content-Disposition", "attachment;filename*=UTF-8''" + encoded);
        response.setContentLengthLong(Files.size(path));
        try (OutputStream out = response.getOutputStream()) {
            Files.copy(path, out);
        }
    }

    @GetMapping("/deliverables/{id}/preview")
    @RequirePermission(module = TskConstants.SUB_DELIVERABLES, action = "view")
    public void preview(@PathVariable Long id, HttpServletResponse response) throws IOException {
        TskDeliverable d = deliverableService.getEntity(id);
        if (d.getFilePath() == null) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        String ext = FileStorageService.extOf(d.getFilePath());
        Path path;
        if (DeliverableVo.isImage(ext)) {
            path = storageService.resolve(d.getFilePath());
            response.setContentType(switch (ext) {
                case "png" -> MediaType.IMAGE_PNG_VALUE;
                case "gif" -> MediaType.IMAGE_GIF_VALUE;
                case "webp" -> "image/webp";
                case "bmp" -> "image/bmp";
                default -> MediaType.IMAGE_JPEG_VALUE;
            });
        } else if ("pdf".equalsIgnoreCase(ext)) {
            path = storageService.resolve(d.getFilePath());
            response.setContentType(MediaType.APPLICATION_PDF_VALUE);
        } else if (DeliverableVo.isOffice(ext)) {
            path = storageService.previewPdf(d.getFilePath(), d.getMd5());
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
}
