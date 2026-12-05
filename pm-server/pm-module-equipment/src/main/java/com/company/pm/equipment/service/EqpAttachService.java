package com.company.pm.equipment.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.storage.FileStorageService;
import com.company.pm.common.storage.StoredFile;
import com.company.pm.equipment.constant.EqpConstants;
import com.company.pm.equipment.dto.vo.AttachVo;
import com.company.pm.equipment.entity.EqpAsset;
import com.company.pm.equipment.entity.EqpAttach;
import com.company.pm.equipment.mapper.EqpAssetMapper;
import com.company.pm.equipment.mapper.EqpAttachMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 设备附件：铭牌照、合格证、说明书、验收单。
 * 物理文件统一走 FileStorageService（MD5 去重、Office 转 PDF 预览）。
 */
@Service
public class EqpAttachService {

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final EqpAttachMapper attachMapper;
    private final EqpAssetMapper assetMapper;
    private final FileStorageService storageService;

    public EqpAttachService(EqpAttachMapper attachMapper, EqpAssetMapper assetMapper,
                            FileStorageService storageService) {
        this.attachMapper = attachMapper;
        this.assetMapper = assetMapper;
        this.storageService = storageService;
    }

    public List<AttachVo> listByAsset(Long assetId, String kind) {
        LambdaQueryWrapper<EqpAttach> w = new LambdaQueryWrapper<EqpAttach>()
                .eq(EqpAttach::getAssetId, assetId)
                .eq(StringUtils.hasText(kind), EqpAttach::getKind, kind)
                .orderByDesc(EqpAttach::getId);
        return attachMapper.selectList(w).stream().map(this::toVo).collect(Collectors.toList());
    }

    public EqpAttach getEntity(Long id) {
        EqpAttach a = attachMapper.selectById(id);
        if (a == null) {
            throw BizException.notFound("附件不存在或已删除");
        }
        return a;
    }

    @Transactional
    public List<AttachVo> upload(Long assetId, MultipartFile[] files, String kind) {
        EqpAsset asset = assetMapper.selectById(assetId);
        if (asset == null) {
            throw BizException.notFound("设备不存在或已删除");
        }
        String k = EqpConstants.isAttachKind(kind) ? kind : "OTHER";
        List<AttachVo> out = new ArrayList<>();
        if (files == null) {
            return out;
        }
        for (MultipartFile f : files) {
            if (f == null || f.isEmpty()) {
                continue;
            }
            StoredFile stored = storageService.store(f, "equipment", "asset");
            EqpAttach row = new EqpAttach();
            row.setAssetId(assetId);
            row.setKind(k);
            row.setFileName(stored.getOriginalName());
            row.setFilePath(stored.getRelPath());
            row.setFileSize(stored.getSize());
            row.setContentType(f.getContentType());
            row.setMd5(stored.getMd5());
            attachMapper.insert(row);
            out.add(toVo(row));
        }
        return out;
    }

    @Transactional
    public void delete(Long id) {
        EqpAttach a = getEntity(id);
        attachMapper.deleteById(id);
        // 物理文件可能有多个附件共用（MD5 相同），这里只删台账行，文件留给归档清理任务
        if (!StringUtils.hasText(a.getFilePath())) {
            return;
        }
    }

    /**
     * 附件预览缓存键：优先用落库的 MD5；历史行 md5 为空时现算并回写，
     * 保证缓存口径与其它模块一致（不再用路径哈希凑）。
     */
    public String md5Of(EqpAttach a) {
        if (a.getMd5() != null && !a.getMd5().isBlank()) {
            return a.getMd5();
        }
        Path p = storageService.resolve(a.getFilePath());
        if (!Files.exists(p)) {
            return null;
        }
        try {
            String md5 = org.springframework.util.DigestUtils.md5DigestAsHex(Files.readAllBytes(p));
            attachMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<EqpAttach>()
                    .eq(EqpAttach::getId, a.getId())
                    .set(EqpAttach::getMd5, md5));
            a.setMd5(md5);
            return md5;
        } catch (IOException e) {
            return null;
        }
    }

    private AttachVo toVo(EqpAttach a) {
        AttachVo v = new AttachVo();
        v.setId(a.getId());
        v.setAssetId(a.getAssetId());
        v.setKind(a.getKind());
        v.setKindLabel(EqpConstants.attachKindLabel(a.getKind()));
        v.setFileName(a.getFileName());
        v.setFileSize(a.getFileSize());
        v.setSizeLabel(sizeLabel(a.getFileSize()));
        v.setContentType(a.getContentType());
        v.setRemark(a.getRemark());
        v.setCreatedAt(a.getCreatedAt() == null ? "" : a.getCreatedAt().format(TS));
        return v;
    }

    private String sizeLabel(Long size) {
        if (size == null) {
            return "";
        }
        if (size < 1024) {
            return size + " B";
        }
        if (size < 1024 * 1024) {
            return String.format("%.0f KB", size / 1024.0);
        }
        return String.format("%.1f MB", size / 1024.0 / 1024.0);
    }
}
