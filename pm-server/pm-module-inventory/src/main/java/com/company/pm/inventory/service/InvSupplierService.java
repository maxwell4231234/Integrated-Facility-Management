package com.company.pm.inventory.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.audit.AuditContext;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.seq.SeqService;
import com.company.pm.common.util.JsonUtils;
import com.company.pm.inventory.dto.query.BaseQuery;
import com.company.pm.inventory.dto.request.SupplierSaveRequest;
import com.company.pm.inventory.entity.InvSupplier;
import com.company.pm.inventory.mapper.InvSupplierMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.List;

/** 供应商 */
@Service
public class InvSupplierService {

    private final InvSupplierMapper supplierMapper;
    private final SeqService seqService;

    public InvSupplierService(InvSupplierMapper supplierMapper, SeqService seqService) {
        this.supplierMapper = supplierMapper;
        this.seqService = seqService;
    }

    public PageResult<InvSupplier> page(BaseQuery q) {
        LambdaQueryWrapper<InvSupplier> w = new LambdaQueryWrapper<>();
        w.eq(q.getActive() != null, InvSupplier::getActive, q.getActive());
        if (StringUtils.hasText(q.getKeyword())) {
            String kw = q.getKeyword().trim();
            w.and(x -> x.like(InvSupplier::getCode, kw).or().like(InvSupplier::getName, kw));
        }
        w.orderByAsc(InvSupplier::getCode);
        Page<InvSupplier> p = supplierMapper.selectPage(q.toPage(), w);
        return PageResult.of(p);
    }

    public List<InvSupplier> listAll() {
        return supplierMapper.selectList(new LambdaQueryWrapper<InvSupplier>()
                .eq(InvSupplier::getActive, 1).orderByAsc(InvSupplier::getCode));
    }

    @Transactional
    public Long create(SupplierSaveRequest req) {
        validate(req);
        InvSupplier s = new InvSupplier();
        apply(s, req);
        if (!StringUtils.hasText(s.getCode())) {
            s.setCode(String.format("SUP-%04d", seqService.next("inv_sup_code", LocalDate.of(2020, 1, 1))));
        }
        supplierMapper.insert(s);
        AuditContext.setTargetId(s.getId());
        return s.getId();
    }

    @Transactional
    public void update(Long id, SupplierSaveRequest req) {
        InvSupplier s = getEntity(id);
        AuditContext.setBefore(JsonUtils.toJsonQuietly(s, 4000));
        AuditContext.setTargetId(id);
        validate(req);
        apply(s, req);
        supplierMapper.updateById(s);
    }

    @Transactional
    public void delete(Long id) {
        InvSupplier s = getEntity(id);
        AuditContext.setBefore(JsonUtils.toJsonQuietly(s, 4000));
        AuditContext.setTargetId(id);
        supplierMapper.deleteById(id);
    }

    private InvSupplier getEntity(Long id) {
        InvSupplier s = supplierMapper.selectById(id);
        if (s == null) {
            throw BizException.notFound("供应商不存在或已删除");
        }
        return s;
    }

    private void validate(SupplierSaveRequest req) {
        if (!StringUtils.hasText(req.getName())) {
            throw BizException.param("供应商名称不能为空");
        }
    }

    private void apply(InvSupplier s, SupplierSaveRequest req) {
        if (StringUtils.hasText(req.getCode())) {
            s.setCode(req.getCode().trim());
        }
        s.setName(req.getName().trim());
        s.setContact(req.getContact());
        s.setPhone(req.getPhone());
        s.setAddress(req.getAddress());
        s.setTaxNo(req.getTaxNo());
        s.setRemark(req.getRemark());
        s.setActive(req.getActive() == null ? 1 : req.getActive());
    }
}
