package com.company.pm.task.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.audit.AuditContext;
import com.company.pm.common.base.RowGuard;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.security.UserContext;
import com.company.pm.common.storage.FileStorageService;
import com.company.pm.common.storage.StoredFile;
import com.company.pm.common.util.JsonUtils;
import com.company.pm.task.constant.TskConstants;
import com.company.pm.task.dto.request.DeliverableSaveRequest;
import com.company.pm.task.dto.vo.DeliverableVo;
import com.company.pm.task.entity.TskDeliverable;
import com.company.pm.task.entity.TskTask;
import com.company.pm.task.mapper.TskDeliverableMapper;
import com.company.pm.task.mapper.TskTaskMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 交付物：一个任务 N 份。附件复用 FileStorageService。
 * 状态：PENDING 待提交 → SUBMITTED 已提交 → ACCEPTED 已验收 / REJECTED 不合格。
 */
@Service
public class TskDeliverableService {

    private final TskDeliverableMapper deliverableMapper;
    private final TskTaskMapper taskMapper;
    private final FileStorageService storageService;

    public TskDeliverableService(TskDeliverableMapper deliverableMapper, TskTaskMapper taskMapper,
                                 FileStorageService storageService) {
        this.deliverableMapper = deliverableMapper;
        this.taskMapper = taskMapper;
        this.storageService = storageService;
    }

    public List<DeliverableVo> listByTask(Long taskId) {
        requireTask(taskId);
        return toVos(deliverableMapper.selectList(new LambdaQueryWrapper<TskDeliverable>()
                .eq(TskDeliverable::getTaskId, taskId).orderByAsc(TskDeliverable::getId)));
    }

    @Transactional
    public Long create(Long taskId, DeliverableSaveRequest req) {
        TskTask t = requireTask(taskId);
        assertEditable(t);
        validate(req);
        TskDeliverable d = new TskDeliverable();
        d.setTaskId(taskId);
        apply(d, req);
        d.setStatus(TskConstants.DEL_PENDING);
        deliverableMapper.insert(d);
        AuditContext.setTargetId(d.getId());
        return d.getId();
    }

    @Transactional
    public void update(Long id, DeliverableSaveRequest req) {
        TskDeliverable d = getEntity(id);
        TskTask t = requireTask(d.getTaskId());
        assertEditable(t);
        assertDeliverableEditable(d, "修改");
        validate(req);
        AuditContext.setBefore(JsonUtils.toJsonQuietly(toVo(d), 4000));
        AuditContext.setTargetId(id);
        apply(d, req);
        RowGuard.updated(deliverableMapper.updateById(d), "交付物已被他人修改，请刷新后重试");
    }

    @Transactional
    public void delete(Long id) {
        TskDeliverable d = getEntity(id);
        TskTask t = requireTask(d.getTaskId());
        assertEditable(t);
        assertDeliverableEditable(d, "删除");
        AuditContext.setBefore(JsonUtils.toJsonQuietly(toVo(d), 4000));
        AuditContext.setTargetId(id);
        // 只删台账行，物理文件由 FileGcService 回收
        deliverableMapper.deleteById(id);
    }

    /**
     * 上传附件并提交（PENDING → SUBMITTED）。一个交付物一份附件，重复提交覆盖旧附件。
     */
    @Transactional
    public DeliverableVo submit(Long id, MultipartFile file) {
        TskDeliverable d = getEntity(id);
        TskTask t = requireTask(d.getTaskId());
        assertEditable(t);
        if (TskConstants.DEL_ACCEPTED.equals(d.getStatus())) {
            throw BizException.conflict("已验收的交付物不能重新提交");
        }
        if (!TskConstants.DEL_PENDING.equals(d.getStatus()) && !TskConstants.DEL_REJECTED.equals(d.getStatus())) {
            throw BizException.conflict("已提交的交付物不能重复提交，如需替换请先驳回");
        }
        if (file == null || file.isEmpty()) {
            throw BizException.param("请选择要提交的文件");
        }
        AuditContext.setTargetId(id);
        StoredFile sf = storageService.store(file, TskConstants.MODULE, "deliverable");
        d.setFileName(sf.getOriginalName());
        d.setFilePath(sf.getRelPath());
        d.setFileSize(sf.getSize());
        d.setMd5(sf.getMd5());
        d.setStatus(TskConstants.DEL_SUBMITTED);
        d.setSubmittedBy(UserContext.realName());
        d.setSubmittedAt(LocalDateTime.now());
        d.setAcceptBy(null);
        d.setAcceptAt(null);
        RowGuard.updated(deliverableMapper.updateById(d), "交付物已被他人修改，请刷新后重试");
        return toVo(d);
    }

    @Transactional
    public DeliverableVo accept(Long id) {
        TskDeliverable d = getEntity(id);
        TskTask t = requireTask(d.getTaskId());
        assertEditable(t);
        if (!TskConstants.DEL_SUBMITTED.equals(d.getStatus())) {
            throw BizException.conflict("只有已提交的交付物才能验收");
        }
        AuditContext.setTargetId(id);
        d.setStatus(TskConstants.DEL_ACCEPTED);
        d.setAcceptBy(UserContext.realName());
        d.setAcceptAt(LocalDateTime.now());
        RowGuard.updated(deliverableMapper.updateById(d), "交付物已被他人修改，请刷新后重试");
        return toVo(d);
    }

    @Transactional
    public DeliverableVo reject(Long id) {
        TskDeliverable d = getEntity(id);
        TskTask t = requireTask(d.getTaskId());
        assertEditable(t);
        if (!TskConstants.DEL_SUBMITTED.equals(d.getStatus())) {
            throw BizException.conflict("只有已提交的交付物才能驳回");
        }
        AuditContext.setTargetId(id);
        d.setStatus(TskConstants.DEL_REJECTED);
        RowGuard.updated(deliverableMapper.updateById(d), "交付物已被他人修改，请刷新后重试");
        return toVo(d);
    }

    /**
     * 交付物按所属任务做可见性校验（D-G）：tsk_task 受数据范围过滤，
     * 看不到任务就一律按「交付物不存在」处理，下载/预览/写操作都不泄露。
     */
    public TskDeliverable getEntity(Long id) {
        TskDeliverable d = deliverableMapper.selectById(id);
        if (d == null) {
            throw BizException.notFound("交付物不存在或已删除");
        }
        if (d.getTaskId() == null || taskMapper.selectById(d.getTaskId()) == null) {
            throw BizException.notFound("交付物不存在或已删除");
        }
        return d;
    }

    // ---------------------------------------------------------------- 转换

    public DeliverableVo toVo(TskDeliverable d) {
        DeliverableVo vo = new DeliverableVo();
        vo.setId(d.getId());
        vo.setTaskId(d.getTaskId());
        vo.setName(d.getName());
        vo.setDeliverableType(d.getDeliverableType());
        vo.setDeliverableTypeLabel(TskConstants.deliverableTypeLabel(d.getDeliverableType()));
        vo.setRequiredFlag(d.getRequiredFlag());
        vo.setStatus(d.getStatus());
        vo.setStatusLabel(TskConstants.deliverableStatusLabel(d.getStatus()));
        vo.setFileName(d.getFileName());
        vo.setFileSize(d.getFileSize());
        vo.setSizeLabel(DeliverableVo.sizeLabel(d.getFileSize()));
        vo.setMd5(d.getMd5());
        vo.setSubmittedBy(d.getSubmittedBy());
        vo.setSubmittedAt(d.getSubmittedAt());
        vo.setAcceptBy(d.getAcceptBy());
        vo.setAcceptAt(d.getAcceptAt());
        vo.setRemark(d.getRemark());
        if (StringUtils.hasText(d.getFilePath())) {
            String ext = d.getFilePath().contains(".") ? d.getFilePath().substring(d.getFilePath().lastIndexOf('.') + 1) : "";
            vo.setPreviewable(DeliverableVo.isImage(ext) || DeliverableVo.isOffice(ext) || "pdf".equalsIgnoreCase(ext));
            vo.setPreviewUrl("/api/task/deliverables/" + d.getId() + "/preview");
            vo.setDownloadUrl("/api/task/deliverables/" + d.getId() + "/download");
        } else {
            vo.setPreviewable(false);
        }
        return vo;
    }

    public List<DeliverableVo> toVos(List<TskDeliverable> list) {
        return list.stream().map(this::toVo).collect(Collectors.toList());
    }

    // ---------------------------------------------------------------- 内部

    private TskTask requireTask(Long taskId) {
        TskTask t = taskMapper.selectById(taskId);
        if (t == null) {
            throw BizException.notFound("任务不存在或已删除");
        }
        return t;
    }

    private void assertEditable(TskTask t) {
        if (TskConstants.isTerminal(t.getStatus())) {
            throw BizException.conflict("已" + TskConstants.statusLabel(t.getStatus()) + "的任务不能修改交付物");
        }
    }

    /** 已提交 / 已验收的交付物冻结，需先驳回；只有待提交 / 不合格可改可删 */
    private void assertDeliverableEditable(TskDeliverable d, String action) {
        if (TskConstants.DEL_PENDING.equals(d.getStatus()) || TskConstants.DEL_REJECTED.equals(d.getStatus())) {
            return;
        }
        String state = TskConstants.DEL_ACCEPTED.equals(d.getStatus()) ? "已验收" : "已提交";
        throw BizException.conflict(state + "的交付物不能" + action + "，请先驳回");
    }

    private void validate(DeliverableSaveRequest req) {
        if (!StringUtils.hasText(req.getName())) {
            throw BizException.param("交付物名称不能为空");
        }
    }

    private void apply(TskDeliverable d, DeliverableSaveRequest req) {
        d.setName(req.getName().trim());
        d.setDeliverableType(TskConstants.deliverableTypeOrDefault(req.getDeliverableType()));
        d.setRequiredFlag(req.getRequiredFlag() == null ? 0 : req.getRequiredFlag());
        d.setRemark(req.getRemark());
    }
}
