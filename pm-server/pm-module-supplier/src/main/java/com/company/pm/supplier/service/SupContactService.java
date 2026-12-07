package com.company.pm.supplier.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.company.pm.common.audit.AuditContext;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.util.JsonUtils;
import com.company.pm.supplier.constant.SupConstants;
import com.company.pm.supplier.dto.request.ContactSaveRequest;
import com.company.pm.supplier.dto.vo.ContactVo;
import com.company.pm.supplier.entity.SupContact;
import com.company.pm.supplier.entity.SupSupplier;
import com.company.pm.supplier.mapper.SupContactMapper;
import com.company.pm.supplier.mapper.SupSupplierMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 供应商联系人。一商多条，主联系人同一时刻只有一条。
 *
 * <p>主联系人的处理是「自动降级」而不是报错：设 A 为主时把同供应商其它人的
 * is_primary 置 0。方案文档里预留的 12008（已存在主联系人）没有启用——让用户
 * 先去取消原主联系人是两步操作，前端一次勾选就该完成。
 *
 * <p>主档 sup_supplier 的 contact/phone/email 是主联系人的冗余快照，列表直接展示；
 * 因此任何联系人变动后都要回写，否则列表上的联系人和子表会各说各话。
 */
@Service
public class SupContactService {

    private final SupContactMapper contactMapper;
    private final SupSupplierMapper supplierMapper;

    public SupContactService(SupContactMapper contactMapper, SupSupplierMapper supplierMapper) {
        this.contactMapper = contactMapper;
        this.supplierMapper = supplierMapper;
    }

    // ---------------------------------------------------------------- 查询

    public List<ContactVo> listBySupplier(Long supplierId) {
        requireSupplier(supplierId);
        List<SupContact> list = contactMapper.selectList(new LambdaQueryWrapper<SupContact>()
                .eq(SupContact::getSupplierId, supplierId)
                .orderByDesc(SupContact::getIsPrimary)
                .orderByAsc(SupContact::getId));
        return list.stream().map(ContactVo::of).collect(Collectors.toList());
    }

    public SupContact getEntity(Long id) {
        SupContact c = contactMapper.selectById(id);
        if (c == null) {
            throw BizException.notFound("联系人不存在或已删除");
        }
        return c;
    }

    // ---------------------------------------------------------------- 写操作

    @Transactional
    public Long create(Long supplierId, ContactSaveRequest req) {
        requireSupplier(supplierId);
        validate(supplierId, req, null);
        SupContact c = new SupContact();
        c.setSupplierId(supplierId);
        apply(c, req);
        // 第一个联系人自动成为主联系人：否则供应商建完，主档的联系人列还是空的
        boolean first = contactMapper.selectCount(new LambdaQueryWrapper<SupContact>()
                .eq(SupContact::getSupplierId, supplierId)) == 0;
        if (first) {
            c.setIsPrimary(1);
        }
        if (Integer.valueOf(1).equals(c.getIsPrimary())) {
            demoteOthers(supplierId, null);
        }
        contactMapper.insert(c);
        AuditContext.setTargetId(c.getId());
        syncMaster(supplierId);
        return c.getId();
    }

    @Transactional
    public void update(Long id, ContactSaveRequest req) {
        SupContact c = getEntity(id);
        AuditContext.setBefore(JsonUtils.toJsonQuietly(c, 4000));
        AuditContext.setTargetId(id);
        validate(c.getSupplierId(), req, id);
        apply(c, req);
        if (Integer.valueOf(1).equals(c.getIsPrimary())) {
            demoteOthers(c.getSupplierId(), id);
        }
        contactMapper.updateById(c);
        syncMaster(c.getSupplierId());
    }

    /** 删除后若主联系人空缺，把 id 最小的剩余联系人顶上，避免主档快照悬空 */
    @Transactional
    public void delete(Long id) {
        SupContact c = getEntity(id);
        AuditContext.setBefore(JsonUtils.toJsonQuietly(c, 4000));
        AuditContext.setTargetId(id);
        contactMapper.deleteById(id);
        if (Integer.valueOf(1).equals(c.getIsPrimary())) {
            List<SupContact> rest = contactMapper.selectList(new LambdaQueryWrapper<SupContact>()
                    .eq(SupContact::getSupplierId, c.getSupplierId())
                    .orderByAsc(SupContact::getId));
            if (!rest.isEmpty()) {
                SupContact next = rest.get(0);
                next.setIsPrimary(1);
                contactMapper.updateById(next);
            }
        }
        syncMaster(c.getSupplierId());
    }

    @Transactional
    public void setPrimary(Long id) {
        SupContact c = getEntity(id);
        AuditContext.setTargetId(id);
        if (Integer.valueOf(1).equals(c.getIsPrimary())) {
            return;
        }
        demoteOthers(c.getSupplierId(), id);
        c.setIsPrimary(1);
        contactMapper.updateById(c);
        syncMaster(c.getSupplierId());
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

    private void validate(Long supplierId, ContactSaveRequest req, Long excludeId) {
        if (!StringUtils.hasText(req.getName())) {
            throw BizException.param("联系人姓名不能为空");
        }
        LambdaQueryWrapper<SupContact> w = new LambdaQueryWrapper<SupContact>()
                .eq(SupContact::getSupplierId, supplierId)
                .eq(SupContact::getName, req.getName().trim());
        if (excludeId != null) {
            w.ne(SupContact::getId, excludeId);
        }
        if (contactMapper.selectCount(w) > 0) {
            throw new BizException(SupConstants.ERR_CONTACT_DUP,
                    "该供应商下已存在联系人「" + req.getName().trim() + "」");
        }
    }

    private void apply(SupContact c, ContactSaveRequest req) {
        c.setName(req.getName().trim());
        c.setPosition(trimToNull(req.getPosition()));
        c.setPhone(trimToNull(req.getPhone()));
        c.setEmail(trimToNull(req.getEmail()));
        c.setRemark(trimToNull(req.getRemark()));
        c.setIsPrimary(Integer.valueOf(1).equals(req.getIsPrimary()) ? 1 : 0);
    }

    private void demoteOthers(Long supplierId, Long keepId) {
        LambdaUpdateWrapper<SupContact> uw = new LambdaUpdateWrapper<SupContact>()
                .eq(SupContact::getSupplierId, supplierId)
                .eq(SupContact::getIsPrimary, 1)
                .set(SupContact::getIsPrimary, 0);
        if (keepId != null) {
            uw.ne(SupContact::getId, keepId);
        }
        contactMapper.update(null, uw);
    }

    /**
     * 主联系人回写主档 contact/phone/email。没有联系人时清空这三个字段，
     * 因为主档里的值本来就是冗余快照，留着会指向一个已不存在的人。
     */
    private void syncMaster(Long supplierId) {
        SupContact primary = contactMapper.selectOne(new LambdaQueryWrapper<SupContact>()
                .eq(SupContact::getSupplierId, supplierId)
                .eq(SupContact::getIsPrimary, 1)
                .last("LIMIT 1"));
        LambdaUpdateWrapper<SupSupplier> uw = new LambdaUpdateWrapper<SupSupplier>()
                .eq(SupSupplier::getId, supplierId)
                .set(SupSupplier::getContact, primary == null ? null : primary.getName())
                .set(SupSupplier::getPhone, primary == null ? null : primary.getPhone())
                .set(SupSupplier::getEmail, primary == null ? null : primary.getEmail())
                .set(SupSupplier::getUpdatedAt, LocalDateTime.now());
        supplierMapper.update(null, uw);
    }

    private String trimToNull(String v) {
        return StringUtils.hasText(v) ? v.trim() : null;
    }
}
