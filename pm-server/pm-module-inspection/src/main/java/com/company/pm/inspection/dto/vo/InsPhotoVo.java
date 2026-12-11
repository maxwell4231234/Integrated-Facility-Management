package com.company.pm.inspection.dto.vo;

import com.company.pm.inspection.entity.InsRecordPhoto;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 照片（上传返回 / 记录明细里回显）。
 *
 * <p>{@code recordId} 为空表示**暂存**：移动端先拍先传，记录要等填完提交才存在，
 * 提交时服务端再把照片绑定到记录上。前端拿到 {@code id} 就够了，预览用 {@code previewUrl}。
 */
@Data
public class InsPhotoVo {

    private Long id;
    /** 为空 = 暂存（尚未绑定记录） */
    private Long recordId;
    private Boolean bound;
    /** 归属的项目明细 id；与 recordId 一起在提交时绑定 */
    private Long itemId;
    private String fileName;
    private String filePath;
    private String md5;
    private Long fileSize;
    private LocalDateTime takenAt;
    private LocalDateTime createdAt;
    /** 相对路径，前端 <img src> 直接用（鉴权靠 cookie/header，见 request 拦截器） */
    private String previewUrl;

    public static InsPhotoVo of(InsRecordPhoto p) {
        InsPhotoVo v = new InsPhotoVo();
        v.id = p.getId();
        v.recordId = p.getRecordId();
        v.bound = p.getRecordId() != null;
        v.itemId = p.getItemId();
        v.fileName = p.getFileName();
        v.filePath = p.getFilePath();
        v.md5 = p.getMd5();
        v.fileSize = p.getFileSize();
        v.takenAt = p.getTakenAt();
        v.createdAt = p.getCreatedAt();
        v.previewUrl = "/api/inspection/photos/" + p.getId();
        return v;
    }
}
