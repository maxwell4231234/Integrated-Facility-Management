package com.company.pm.maintenance.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.maintenance.constant.MntConstants;
import com.company.pm.maintenance.dto.vo.BundleFileVo;
import com.company.pm.maintenance.dto.vo.ReportPhotoVo;
import com.company.pm.maintenance.service.ReportBundleService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * 维保报告包：照片 / 项目 json / 导出 pdf 都落在同一目录，这里是对外的读写口。
 *
 * <p>目录结构见 {@link ReportBundleService}。
 */
@RestController
@RequestMapping("/api/maintenance/reports/{id}/bundle")
public class ReportBundleController {

    private final ReportBundleService bundleService;

    public ReportBundleController(ReportBundleService bundleService) {
        this.bundleService = bundleService;
    }

    // ---------------------------------------------------------------- 文件清单

    @GetMapping("/files")
    @RequirePermission(module = MntConstants.SUB_REPORTS, action = "view")
    public R<List<BundleFileVo>> files(@PathVariable Long id) {
        return R.ok(bundleService.listFiles(id));
    }

    /** 下载/预览包内文件：图片与 PDF 走 inline，json 与其它走 attachment */
    @GetMapping("/files/{fileName}")
    @RequirePermission(module = MntConstants.SUB_REPORTS, action = "view")
    public void file(@PathVariable Long id, @PathVariable String fileName,
                     HttpServletResponse response) throws IOException {
        Path path = bundleService.file(id, fileName);
        String ext = extOf(fileName);
        boolean inline = switch (ext) {
            case "png", "jpg", "jpeg", "webp", "gif", "bmp", "pdf" -> true;
            default -> false;
        };
        response.setContentType(contentType(ext));
        String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
        response.setHeader("Content-Disposition",
                (inline ? "inline" : "attachment") + ";filename*=UTF-8''" + encoded);
        response.setContentLengthLong(Files.size(path));
        response.setHeader("Cache-Control", "private, max-age=600");
        try (OutputStream out = response.getOutputStream()) {
            Files.copy(path, out);
        }
    }

    // ---------------------------------------------------------------- 照片

    @GetMapping("/photos")
    @RequirePermission(module = MntConstants.SUB_REPORTS, action = "view")
    public R<List<ReportPhotoVo>> photos(@PathVariable Long id) {
        return R.ok(bundleService.listPhotos(id));
    }

    @PostMapping("/photos")
    @RequirePermission(module = MntConstants.SUB_REPORTS, action = "write")
    @AuditLog(module = MntConstants.MODULE, action = "upload_photo", target = "mnt_report_photo")
    public R<ReportPhotoVo> uploadPhoto(@PathVariable Long id,
                                        @RequestParam int pageNo,
                                        @RequestParam int slotNo,
                                        @RequestPart("file") MultipartFile file) {
        return R.ok(bundleService.savePhoto(id, pageNo, slotNo, file));
    }

    @DeleteMapping("/photos")
    @RequirePermission(module = MntConstants.SUB_REPORTS, action = "write")
    @AuditLog(module = MntConstants.MODULE, action = "delete_photo", target = "mnt_report_photo")
    public R<Void> deletePhoto(@PathVariable Long id,
                               @RequestParam int pageNo,
                               @RequestParam int slotNo) {
        bundleService.deletePhoto(id, pageNo, slotNo);
        return R.ok();
    }

    // ---------------------------------------------------------------- 项目 json / 导出 pdf

    /** 「存项目」：项目文件落包目录 */
    @PostMapping("/json")
    @RequirePermission(module = MntConstants.SUB_REPORTS, action = "write")
    @AuditLog(module = MntConstants.MODULE, action = "save_project", target = "mnt_report")
    public R<String> saveJson(@PathVariable Long id,
                              @RequestPart("file") MultipartFile file) throws IOException {
        return R.ok(bundleService.saveJson(id, file.getBytes()));
    }

    /**
     * 生成报告 PDF 并归档。
     *
     * <p><b>没有请求体</b>：PDF 由后端渲染，前端不再上传文件。
     * 这样同一份报告在任何客户端、任何时间生成的结果都一致，
     * 不受浏览器版本 / 字体 / 缩放比例影响。
     *
     * <p>调用前必须先把报告和照片存好（前端保存顺序：入库 → 照片 → json → 本接口）。
     */
    @PostMapping("/pdf")
    @RequirePermission(module = MntConstants.SUB_REPORTS, action = "write")
    @AuditLog(module = MntConstants.MODULE, action = "save_pdf", target = "mnt_report")
    public R<String> generatePdf(@PathVariable Long id) {
        return R.ok(bundleService.generatePdf(id));
    }

    // ---------------------------------------------------------------- 内部

    private static String extOf(String name) {
        int i = name.lastIndexOf('.');
        return i < 0 ? "" : name.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    private static String contentType(String ext) {
        return switch (ext) {
            case "png" -> MediaType.IMAGE_PNG_VALUE;
            case "gif" -> MediaType.IMAGE_GIF_VALUE;
            case "webp" -> "image/webp";
            case "bmp" -> "image/bmp";
            case "jpg", "jpeg" -> MediaType.IMAGE_JPEG_VALUE;
            case "pdf" -> MediaType.APPLICATION_PDF_VALUE;
            case "json" -> MediaType.APPLICATION_JSON_VALUE;
            default -> MediaType.APPLICATION_OCTET_STREAM_VALUE;
        };
    }
}
