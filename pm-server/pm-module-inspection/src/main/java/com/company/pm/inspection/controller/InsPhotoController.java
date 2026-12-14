package com.company.pm.inspection.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.common.exception.BizException;
import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.dto.vo.InsPhotoVo;
import com.company.pm.inspection.entity.InsRecordPhoto;
import com.company.pm.inspection.service.InsPhotoService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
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

/**
 * 点检现场照片：上传（暂存）、预览、下载。
 *
 * <p>上传用 {@code execute}（点检员就能拍）；预览/下载用 {@code view}（记录页要能看）。
 * 但权限只解决「有没有点检模块的访问权」，<b>照片归属由 {@link InsPhotoService#requireReadable} 兜</b>：
 * 暂存照片只有上传者本人能看，别人的 id 拿到也读不出来（1006）。
 */
@RestController("insPhotoController")
@RequestMapping("/api/inspection/photos")
public class InsPhotoController {

    private final InsPhotoService photoService;

    public InsPhotoController(InsPhotoService photoService) {
        this.photoService = photoService;
    }

    /**
     * 上传一张照片，返回暂存照片（{@code recordId} 为空）。
     *
     * @param file      图片；非图片或改名的脚本由 UploadPolicy 拦下（1001）
     * @param takenAt   拍摄时间，格式 {@code yyyy-MM-dd HH:mm:ss}，可不传
     * @param watermark 水印信息 JSON（时间/地点/设备），可不传
     */
    @PostMapping
    @RequirePermission(module = InsConstants.SUB_PHOTOS, action = "execute")
    @AuditLog(module = InsConstants.MODULE, action = "upload-photo", target = "ins_record_photo")
    public R<InsPhotoVo> upload(@RequestParam("file") MultipartFile file,
                               @RequestParam(required = false) String takenAt,
                               @RequestParam(required = false) String watermark) {
        return R.ok(photoService.upload(file, takenAt, watermark));
    }

    /** 预览：内联返回图片，前端 <img src> 直接指这里 */
    @GetMapping("/{id}")
    @RequirePermission(module = InsConstants.SUB_PHOTOS, action = "view")
    public void preview(@PathVariable Long id, HttpServletResponse response) throws IOException {
        InsRecordPhoto p = photoService.requireReadable(id);
        Path file = photoService.pathOf(p);
        if (!Files.exists(file)) {
            throw BizException.notFound("照片文件已不存在，可能被清理");
        }
        response.setContentType(imageType(p.getFilePath()));
        // 照片内容不可变（文件名就是 MD5），可以放心让浏览器缓存一会儿
        response.setHeader("Cache-Control", "private, max-age=600");
        response.setContentLengthLong(Files.size(file));
        try (OutputStream out = response.getOutputStream()) {
            Files.copy(file, out);
        }
    }

    /** 下载原图：取证、写报告附件时用 */
    @GetMapping("/{id}/download")
    @RequirePermission(module = InsConstants.SUB_PHOTOS, action = "view")
    public void download(@PathVariable Long id, HttpServletResponse response) throws IOException {
        InsRecordPhoto p = photoService.requireReadable(id);
        Path file = photoService.pathOf(p);
        if (!Files.exists(file)) {
            throw BizException.notFound("照片文件已不存在，可能被清理");
        }
        String name = p.getFileName() == null || p.getFileName().isBlank()
                ? ("photo-" + id + ".jpg") : p.getFileName();
        String encoded = URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20");
        response.setContentType(MediaType.APPLICATION_OCTET_STREAM_VALUE);
        response.setHeader("Content-Disposition", "attachment;filename*=UTF-8''" + encoded);
        response.setContentLengthLong(Files.size(file));
        try (OutputStream out = response.getOutputStream()) {
            Files.copy(file, out);
        }
    }

    /** 按扩展名给 Content-Type；点检照片白名单只有 jpg/jpeg/png/webp，仍留兜底 */
    private static String imageType(String name) {
        int dot = name == null ? -1 : name.lastIndexOf('.');
        String ext = dot < 0 ? "" : name.substring(dot + 1).toLowerCase();
        return switch (ext) {
            case "png" -> MediaType.IMAGE_PNG_VALUE;
            case "webp" -> "image/webp";
            case "gif" -> MediaType.IMAGE_GIF_VALUE;
            case "bmp" -> "image/bmp";
            default -> MediaType.IMAGE_JPEG_VALUE;
        };
    }
}
