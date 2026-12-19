package com.company.pm.training.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.storage.FileStorageService;
import com.company.pm.common.storage.StoredFile;
import com.company.pm.training.constant.TrnConstants;
import com.company.pm.training.dto.vo.AttachVo;
import com.company.pm.training.entity.TrnAttach;
import com.company.pm.training.entity.TrnPlan;
import com.company.pm.training.entity.TrnRecord;
import com.company.pm.training.mapper.TrnAttachMapper;
import com.company.pm.training.mapper.TrnPlanMapper;
import com.company.pm.training.mapper.TrnRecordMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 培训材料：计划课件与实施记录材料（签到表、现场照片）共用 trn_attach。
 * 物理文件统一走 FileStorageService（MD5 去重、Office 转 PDF 预览）。
 */
@Service
public class TrnAttachService {

    private final TrnAttachMapper attachMapper;
    private final TrnPlanMapper planMapper;
    private final TrnRecordMapper recordMapper;
    private final FileStorageService storageService;

    public TrnAttachService(TrnAttachMapper attachMapper, TrnPlanMapper planMapper,
                            TrnRecordMapper recordMapper, FileStorageService storageService) {
        this.attachMapper = attachMapper;
        this.planMapper = planMapper;
        this.recordMapper = recordMapper;
        this.storageService = storageService;
    }

    /** 某个计划下全部材料（课件 + 各记录的材料）；先校验计划可见（不可见按不存在处理） */
    public List<AttachVo> listByPlan(Long planId, String kind) {
        if (planId == null || planMapper.selectById(planId) == null) {
            throw BizException.notFound("培训计划不存在或已删除");
        }
        LambdaQueryWrapper<TrnAttach> w = new LambdaQueryWrapper<TrnAttach>()
                .eq(TrnAttach::getPlanId, planId)
                .eq(kind != null && !kind.isBlank(), TrnAttach::getKind, kind)
                .orderByAsc(TrnAttach::getOwnerType).orderByAsc(TrnAttach::getId);
        return attachMapper.selectList(w).stream().map(this::toVo).collect(Collectors.toList());
    }

    /** 多条记录的材料一次取回，key = 记录 id */
    public Map<Long, List<AttachVo>> mapByRecords(List<Long> recordIds) {
        if (recordIds == null || recordIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<AttachVo>> map = new HashMap<>();
        for (TrnAttach a : attachMapper.selectList(new LambdaQueryWrapper<TrnAttach>()
                .eq(TrnAttach::getOwnerType, TrnConstants.OWNER_RECORD)
                .in(TrnAttach::getOwnerId, recordIds)
                .orderByAsc(TrnAttach::getId))) {
            map.computeIfAbsent(a.getOwnerId(), k -> new ArrayList<>()).add(toVo(a));
        }
        return map;
    }

    /**
     * 上传。ownerType=PLAN 时 ownerId 为计划 id；ownerType=RECORD 时 ownerId 为记录 id。
     * kind 不合法时归到 other，不报错（现场上传时不希望因为选错分类被挡）。
     */
    @Transactional
    public List<AttachVo> upload(String ownerType, Long ownerId, MultipartFile[] files, String kind) {
        String type = TrnConstants.OWNER_RECORD.equalsIgnoreCase(ownerType)
                ? TrnConstants.OWNER_RECORD : TrnConstants.OWNER_PLAN;
        String k = TrnConstants.isKind(kind) ? kind : TrnConstants.DEFAULT_KIND;

        Long planId;
        TrnPlan ownerPlan;
        if (TrnConstants.OWNER_RECORD.equals(type)) {
            TrnRecord r = recordMapper.selectById(ownerId);
            if (r == null) {
                throw BizException.notFound("实施记录不存在或已删除");
            }
            planId = r.getPlanId();
            ownerPlan = planId == null ? null : planMapper.selectById(planId);
            if (ownerPlan == null) {
                throw BizException.notFound("培训计划不存在或已删除");
            }
        } else {
            ownerPlan = planMapper.selectById(ownerId);
            if (ownerPlan == null) {
                throw BizException.notFound("培训计划不存在或已删除");
            }
            planId = ownerPlan.getId();
        }
        if (TrnConstants.STATUS_CLOSED.equals(ownerPlan.getStatus())) {
            throw BizException.conflict("计划已关闭，不能上传材料");
        }

        if (files != null) {
            for (MultipartFile f : files) {
                if (f == null || f.isEmpty()) {
                    continue;
                }
                StoredFile sf = storageService.store(f, TrnConstants.MODULE,
                        TrnConstants.OWNER_RECORD.equals(type) ? "record" : "plan");
                TrnAttach a = new TrnAttach();
                a.setOwnerType(type);
                a.setOwnerId(ownerId);
                a.setPlanId(planId);
                a.setKind(k);
                a.setFileName(sf.getOriginalName());
                a.setFilePath(sf.getRelPath());
                a.setFileType(sf.getExt());
                a.setFileSize(sf.getSize());
                a.setMd5(sf.getMd5());
                attachMapper.insert(a);
            }
        }
        return TrnConstants.OWNER_RECORD.equals(type) ? mapByRecords(List.of(ownerId))
                .getOrDefault(ownerId, List.of()) : listByPlan(planId, null);
    }

    public TrnAttach getEntity(Long id) {
        TrnAttach a = attachMapper.selectById(id);
        if (a == null) {
            throw BizException.notFound("附件不存在或已删除");
        }
        // 附件不单独进数据范围白名单（D-G）：按所属计划的可见性判定
        if (a.getPlanId() == null || planMapper.selectById(a.getPlanId()) == null) {
            throw BizException.notFound("附件不存在或已删除");
        }
        return a;
    }

    @Transactional
    public void delete(Long id) {
        TrnAttach a = getEntity(id);
        TrnPlan plan = a.getPlanId() == null ? null : planMapper.selectById(a.getPlanId());
        if (plan != null && TrnConstants.STATUS_CLOSED.equals(plan.getStatus())) {
            throw BizException.conflict("计划已关闭，不能删除材料");
        }
        // 只删记录，物理文件保留：同一 md5 可能被多条记录引用，且便于事后追溯
        attachMapper.deleteById(id);
    }

    public AttachVo toVo(TrnAttach a) {
        AttachVo vo = new AttachVo();
        vo.setId(a.getId());
        vo.setOwnerType(a.getOwnerType());
        vo.setOwnerId(a.getOwnerId());
        vo.setPlanId(a.getPlanId());
        vo.setKind(a.getKind());
        vo.setKindLabel(AttachVo.kindLabel(a.getKind()));
        vo.setFileName(a.getFileName());
        vo.setFileType(a.getFileType());
        vo.setFileSize(a.getFileSize());
        vo.setSizeLabel(AttachVo.sizeLabel(a.getFileSize()));
        vo.setPreviewable(AttachVo.isImage(a.getFileType()) || AttachVo.isOffice(a.getFileType())
                || "pdf".equalsIgnoreCase(a.getFileType()));
        vo.setPreviewUrl("/api/training/attachments/" + a.getId() + "/preview");
        vo.setDownloadUrl("/api/training/attachments/" + a.getId() + "/download");
        return vo;
    }
}
