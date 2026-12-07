package com.company.pm.supplier.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.audit.AuditContext;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.storage.FileStorageService;
import com.company.pm.common.storage.StoredFile;
import com.company.pm.common.util.JsonUtils;
import com.company.pm.supplier.constant.SupConstants;
import com.company.pm.supplier.dto.request.QualificationSaveRequest;
import com.company.pm.supplier.dto.vo.QualificationVo;
import com.company.pm.supplier.entity.SupQualification;
import com.company.pm.supplier.entity.SupSupplier;
import com.company.pm.supplier.mapper.SupQualificationMapper;
import com.company.pm.supplier.mapper.SupSupplierMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 供应商资质证照。一商多条，营业执照限一条；扫描件一证一件，走 FileStorageService 落盘。
 *
 * <p>到期口径：不修改供应商准入状态，只产出预警清单（{@link #expiring}）与行上的
 * expireState。自动暂停会误伤正在履约的供应商，这个决定权留给人。
 */
@Service
public class SupQualificationService {

    private final SupQualificationMapper qualMapper;
    private final SupSupplierMapper supplierMapper;
    private final FileStorageService storageService;

    public SupQualificationService(SupQualificationMapper qualMapper,
                                   SupSupplierMapper supplierMapper,
                                   FileStorageService storageService) {
        this.qualMapper = qualMapper;
        this.supplierMapper = supplierMapper;
        this.storageService = storageService;
    }

    // ---------------------------------------------------------------- 查询

    /** 某供应商全部证照，按下发证优先、到期日升序（长期有效排最后） */
    public List<QualificationVo> listBySupplier(Long supplierId) {
        requireSupplier(supplierId);
        List<SupQualification> list = qualMapper.selectList(
                new LambdaQueryWrapper<SupQualification>()
                        .eq(SupQualification::getSupplierId, supplierId));
        return sort(list).stream().map(QualificationVo::of).collect(Collectors.toList());
    }

    /**
     * 到期预警清单：已过期 + N 天内到期。带供应商编码与名称，供概览页与详情红点直接渲染。
     * 上限 200 条，避免把全库证照一次吐出去。
     */
    public List<QualificationVo> expiring(int days) {
        int window = days <= 0 ? SupConstants.QUAL_EXPIRE_WARN_DAYS : days;
        LocalDate limit = LocalDate.now().plusDays(window);
        List<SupQualification> quals = qualMapper.selectList(
                new LambdaQueryWrapper<SupQualification>()
                        .isNotNull(SupQualification::getExpireDate)
                        .le(SupQualification::getExpireDate, limit));
        if (quals.isEmpty()) {
            return List.of();
        }
        Set<Long> supplierIds = quals.stream().map(SupQualification::getSupplierId).collect(Collectors.toSet());
        Map<Long, SupSupplier> suppliers = new HashMap<>();
        for (SupSupplier s : supplierMapper.selectBatchIds(supplierIds)) {
            suppliers.put(s.getId(), s);
        }
        List<QualificationVo> vos = new ArrayList<>();
        for (SupQualification q : sort(quals)) {
            QualificationVo v = QualificationVo.of(q);
            SupSupplier s = suppliers.get(q.getSupplierId());
            if (s != null) {
                v.setSupplierCode(s.getCode());
                v.setSupplierName(s.getName());
            }
            vos.add(v);
            if (vos.size() >= 200) {
                break;
            }
        }
        return vos;
    }

    public SupQualification getEntity(Long id) {
        SupQualification q = qualMapper.selectById(id);
        if (q == null) {
            throw BizException.notFound("资质证照不存在或已删除");
        }
        return q;
    }

    // ---------------------------------------------------------------- 写操作

    @Transactional
    public Long create(Long supplierId, QualificationSaveRequest req) {
        requireSupplier(supplierId);
        validate(supplierId, req, null);
        SupQualification q = new SupQualification();
        q.setSupplierId(supplierId);
        apply(q, req);
        qualMapper.insert(q);
        AuditContext.setTargetId(q.getId());
        return q.getId();
    }

    @Transactional
    public void update(Long id, QualificationSaveRequest req) {
        SupQualification q = getEntity(id);
        AuditContext.setBefore(JsonUtils.toJsonQuietly(q, 4000));
        AuditContext.setTargetId(id);
        validate(q.getSupplierId(), req, id);
        apply(q, req);
        qualMapper.updateById(q);
    }

    /** 只删台账行，磁盘文件交给 FileGcService 按引用回收 */
    @Transactional
    public void delete(Long id) {
        SupQualification q = getEntity(id);
        AuditContext.setBefore(JsonUtils.toJsonQuietly(q, 4000));
        AuditContext.setTargetId(id);
        qualMapper.deleteById(id);
    }

    /**
     * 上传/替换扫描件。同名内容（MD5 相同）不会重复占盘。
     * 旧文件不做物理删除：可能被别的记录共用同一 MD5，统一交给回收任务。
     */
    @Transactional
    public QualificationVo uploadFile(Long id, MultipartFile file) {
        SupQualification q = getEntity(id);
        AuditContext.setTargetId(id);
        StoredFile sf = storageService.store(file, SupConstants.MODULE, "qual");
        q.setFilePath(sf.getRelPath());
        q.setFileName(sf.getOriginalName());
        qualMapper.updateById(q);
        return QualificationVo.of(q);
    }

    // ---------------------------------------------------------------- 内部

    private void requireSupplier(Long supplierId) {
        if (supplierId == null) {
            throw BizException.param("供应商 id 不能为空");
        }
        if (supplierMapper.selectById(supplierId) == null) {
            throw BizException.notFound("供应商不存在或已删除");
        }
    }

    private void validate(Long supplierId, QualificationSaveRequest req, Long excludeId) {
        String type = StringUtils.hasText(req.getQualType())
                ? req.getQualType().trim() : SupConstants.QUAL_OTHER;
        if (!SupConstants.isQualType(type)) {
            throw BizException.param("资质类型不合法：" + type);
        }
        if (!StringUtils.hasText(req.getQualName())) {
            throw BizException.param("证照名称不能为空");
        }
        if (req.getIssueDate() != null && req.getExpireDate() != null
                && req.getExpireDate().isBefore(req.getIssueDate())) {
            throw BizException.param("到期日不能早于发证日");
        }

        // 营业执照：一商一条。多张营业执照在业务上不成立，重复录入只说明数据错了
        if (SupConstants.QUAL_BUSINESS_LICENSE.equals(type)) {
            LambdaQueryWrapper<SupQualification> w = new LambdaQueryWrapper<SupQualification>()
                    .eq(SupQualification::getSupplierId, supplierId)
                    .eq(SupQualification::getQualType, type);
            if (excludeId != null) {
                w.ne(SupQualification::getId, excludeId);
            }
            if (qualMapper.selectCount(w) > 0) {
                throw new BizException(SupConstants.ERR_QUAL_DUP, "该供应商已有营业执照记录，请直接编辑");
            }
        }

        // 同类型 + 同证书编号：重复录入同一张证
        if (StringUtils.hasText(req.getQualNo())) {
            LambdaQueryWrapper<SupQualification> w = new LambdaQueryWrapper<SupQualification>()
                    .eq(SupQualification::getSupplierId, supplierId)
                    .eq(SupQualification::getQualType, type)
                    .eq(SupQualification::getQualNo, req.getQualNo().trim());
            if (excludeId != null) {
                w.ne(SupQualification::getId, excludeId);
            }
            if (qualMapper.selectCount(w) > 0) {
                throw new BizException(SupConstants.ERR_QUAL_DUP, "同类型下证书编号已存在：" + req.getQualNo().trim());
            }
        }
    }

    private void apply(SupQualification q, QualificationSaveRequest req) {
        q.setQualType(StringUtils.hasText(req.getQualType())
                ? req.getQualType().trim() : SupConstants.QUAL_OTHER);
        q.setQualName(req.getQualName().trim());
        q.setQualNo(trimToNull(req.getQualNo()));
        q.setIssueDate(req.getIssueDate());
        q.setExpireDate(req.getExpireDate());
        q.setRemark(trimToNull(req.getRemark()));
    }

    private String trimToNull(String v) {
        return StringUtils.hasText(v) ? v.trim() : null;
    }

    /** 到期日升序，长期有效（无到期日）排最后，同日按 id 升序保证输出稳定 */
    private List<SupQualification> sort(List<SupQualification> src) {
        List<SupQualification> list = new ArrayList<>(src);
        list.sort(Comparator
                .comparing((SupQualification q) -> q.getExpireDate() == null)
                .thenComparing(q -> q.getExpireDate() == null ? LocalDate.MAX : q.getExpireDate())
                .thenComparing(q -> q.getId() == null ? 0L : q.getId()));
        return list;
    }
}
