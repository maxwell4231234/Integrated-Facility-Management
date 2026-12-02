package com.company.pm.contract.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.api.R;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.storage.FileStorageService;
import com.company.pm.contract.constant.CtrConstants;
import com.company.pm.contract.dto.query.ContractQuery;
import com.company.pm.contract.dto.request.ContractSaveRequest;
import com.company.pm.contract.dto.request.ItemRelRequest;
import com.company.pm.contract.dto.request.TerminateRequest;
import com.company.pm.contract.dto.vo.ContractVo;
import com.company.pm.contract.entity.CtrContract;
import com.company.pm.contract.service.CtrContractService;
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
 * 合同台账：CRUD、状态刷新、到期清单、终止、维保项目关联、扫描件、导出。
 * 注意 Bean 名必须显式指定，避免与其它模块的 ContractController 冲突。
 */
@RestController("ctrContractController")
@RequestMapping("/api/contract/contracts")
public class ContractController {

    private final CtrContractService contractService;
    private final FileStorageService storageService;

    public ContractController(CtrContractService contractService, FileStorageService storageService) {
        this.contractService = contractService;
        this.storageService = storageService;
    }

    // ---------------------------------------------------------------- 台账

    @GetMapping
    @RequirePermission(module = CtrConstants.MODULE, action = "view")
    public R<PageResult<ContractVo>> page(ContractQuery query) {
        return R.ok(contractService.page(query));
    }

    /** 批量刷新到期状态（幂等）。前端进入列表页时调用一次，把跨过到期日的合同置为「已到期」 */
    @PostMapping("/refresh-status")
    @RequirePermission(module = CtrConstants.MODULE, action = "manage")
    @AuditLog(module = CtrConstants.MODULE, action = "refresh_status", target = "ctr_contract")
    public R<Map<String, Object>> refreshStatus() {
        return R.ok(contractService.refreshStatus());
    }

    /** 即将到期清单，默认 90 天 */
    @GetMapping("/expiring")
    @RequirePermission(module = CtrConstants.MODULE, action = "view")
    public R<List<ContractVo>> expiring(@RequestParam(required = false) Integer days) {
        return R.ok(contractService.expiring(days));
    }

    @GetMapping("/export")
    @RequirePermission(module = CtrConstants.MODULE, action = "export")
    @AuditLog(module = CtrConstants.MODULE, action = "export", target = "ctr_contract")
    public void export(ContractQuery query, HttpServletResponse response) {
        contractService.export(query, response);
    }

    @GetMapping("/{id}")
    @RequirePermission(module = CtrConstants.MODULE, action = "view")
    public R<ContractVo> get(@PathVariable Long id) {
        return R.ok(contractService.get(id));
    }

    @PostMapping
    @RequireManagePassword
    @RequirePermission(module = CtrConstants.MODULE, action = "manage")
    @AuditLog(module = CtrConstants.MODULE, action = "create", target = "ctr_contract")
    public R<Long> create(@Valid @RequestBody ContractSaveRequest req) {
        return R.ok(contractService.create(req));
    }

    @PutMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = CtrConstants.MODULE, action = "manage")
    @AuditLog(module = CtrConstants.MODULE, action = "update", target = "ctr_contract")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody ContractSaveRequest req) {
        contractService.update(id, req);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = CtrConstants.MODULE, action = "manage")
    @AuditLog(module = CtrConstants.MODULE, action = "delete", target = "ctr_contract")
    public R<Void> delete(@PathVariable Long id) {
        contractService.delete(id);
        return R.ok();
    }

    /** 终止：原因必填，记录终止日期 */
    @PostMapping("/{id}/terminate")
    @RequireManagePassword
    @RequirePermission(module = CtrConstants.MODULE, action = "manage")
    @AuditLog(module = CtrConstants.MODULE, action = "terminate", target = "ctr_contract")
    public R<Map<String, Object>> terminate(@PathVariable Long id, @Valid @RequestBody TerminateRequest req) {
        return R.ok(contractService.terminate(id, req));
    }

    // ---------------------------------------------------------------- 维保项目关联

    @GetMapping("/{id}/items")
    @RequirePermission(module = CtrConstants.MODULE, action = "view")
    public R<List<Map<String, Object>>> items(@PathVariable Long id) {
        return R.ok(contractService.items(id));
    }

    @PutMapping("/{id}/items")
    @RequireManagePassword
    @RequirePermission(module = CtrConstants.MODULE, action = "manage")
    @AuditLog(module = CtrConstants.MODULE, action = "relate_items", target = "ctr_item_rel")
    public R<Map<String, Object>> saveItems(@PathVariable Long id, @RequestBody ItemRelRequest req) {
        return R.ok(contractService.saveItems(id, req.getItemIds()));
    }

    // ---------------------------------------------------------------- 扫描件

    @PostMapping("/{id}/file")
    @RequireManagePassword
    @RequirePermission(module = CtrConstants.MODULE, action = "manage")
    @AuditLog(module = CtrConstants.MODULE, action = "upload", target = "ctr_contract")
    public R<ContractVo> upload(@PathVariable Long id, @RequestParam("file") MultipartFile file) {
        return R.ok(contractService.uploadFile(id, file));
    }

    @GetMapping("/{id}/file")
    @RequirePermission(module = CtrConstants.MODULE, action = "view")
    public void download(@PathVariable Long id, HttpServletResponse response) throws IOException {
        CtrContract c = contractService.fileOwner(id);
        Path path = storageService.resolve(c.getFilePath());
        if (!Files.exists(path)) {
            throw BizException.notFound("扫描件已不存在，可能被清理");
        }
        String encoded = URLEncoder.encode(c.getFileName() == null ? "contract" : c.getFileName(),
                StandardCharsets.UTF_8).replace("+", "%20");
        response.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
        response.setHeader("Content-Disposition", "attachment;filename*=UTF-8''" + encoded);
        response.setContentLengthLong(Files.size(path));
        try (OutputStream out = response.getOutputStream()) {
            Files.copy(path, out);
        }
    }

    @GetMapping("/{id}/file/preview")
    @RequirePermission(module = CtrConstants.MODULE, action = "view")
    public void preview(@PathVariable Long id, HttpServletResponse response) throws IOException {
        CtrContract c = contractService.fileOwner(id);
        String ext = FileStorageService.extOf(c.getFileName() == null ? "" : c.getFileName()).toLowerCase();
        Path path;
        if (isImage(ext)) {
            path = storageService.resolve(c.getFilePath());
            response.setContentType(switch (ext) {
                case "png" -> MediaType.IMAGE_PNG_VALUE;
                case "gif" -> MediaType.IMAGE_GIF_VALUE;
                case "webp" -> "image/webp";
                case "bmp" -> "image/bmp";
                default -> MediaType.IMAGE_JPEG_VALUE;
            });
        } else if ("pdf".equals(ext)) {
            path = storageService.resolve(c.getFilePath());
            response.setContentType(MediaType.APPLICATION_PDF_VALUE);
        } else if (isOffice(ext)) {
            // 合同表没存文件 md5，用相对路径的 md5 作缓存键（路径含 UUID，天然唯一）
            String cacheKey = org.springframework.util.DigestUtils.md5DigestAsHex(
                    c.getFilePath().getBytes(StandardCharsets.UTF_8));
            path = storageService.previewPdf(c.getFilePath(), cacheKey);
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

    @DeleteMapping("/{id}/file")
    @RequireManagePassword
    @RequirePermission(module = CtrConstants.MODULE, action = "manage")
    @AuditLog(module = CtrConstants.MODULE, action = "delete_file", target = "ctr_contract")
    public R<Void> deleteFile(@PathVariable Long id) {
        contractService.deleteFile(id);
        return R.ok();
    }

    private static boolean isImage(String ext) {
        return List.of("jpg", "jpeg", "png", "gif", "webp", "bmp").contains(ext);
    }

    private static boolean isOffice(String ext) {
        return List.of("doc", "docx", "xls", "xlsx", "ppt", "pptx").contains(ext);
    }
}
