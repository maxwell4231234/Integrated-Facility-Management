package com.company.pm.inventory.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.audit.AuditContext;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.util.JsonUtils;
import com.company.pm.inventory.dto.request.LocationSaveRequest;
import com.company.pm.inventory.entity.InvLocation;
import com.company.pm.inventory.entity.InvWarehouse;
import com.company.pm.inventory.mapper.InvLocationMapper;
import com.company.pm.inventory.mapper.InvWarehouseMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;

/** 货位 */
@Service
public class InvLocationService {

    private final InvLocationMapper locationMapper;
    private final InvWarehouseMapper warehouseMapper;

    public InvLocationService(InvLocationMapper locationMapper, InvWarehouseMapper warehouseMapper) {
        this.locationMapper = locationMapper;
        this.warehouseMapper = warehouseMapper;
    }

    public List<InvLocation> listByWarehouse(Long warehouseId) {
        return locationMapper.selectList(new LambdaQueryWrapper<InvLocation>()
                .eq(warehouseId != null, InvLocation::getWarehouseId, warehouseId)
                .orderByAsc(InvLocation::getSortNo).orderByAsc(InvLocation::getCode));
    }

    @Transactional
    public Long create(LocationSaveRequest req) {
        validate(req);
        InvLocation l = new InvLocation();
        apply(l, req);
        locationMapper.insert(l);
        AuditContext.setTargetId(l.getId());
        return l.getId();
    }

    @Transactional
    public void update(Long id, LocationSaveRequest req) {
        InvLocation l = getEntity(id);
        AuditContext.setBefore(JsonUtils.toJsonQuietly(l, 4000));
        AuditContext.setTargetId(id);
        validate(req);
        apply(l, req);
        locationMapper.updateById(l);
    }

    @Transactional
    public void delete(Long id) {
        InvLocation l = getEntity(id);
        AuditContext.setBefore(JsonUtils.toJsonQuietly(l, 4000));
        AuditContext.setTargetId(id);
        locationMapper.deleteById(id);
    }

    private InvLocation getEntity(Long id) {
        InvLocation l = locationMapper.selectById(id);
        if (l == null) {
            throw BizException.notFound("货位不存在或已删除");
        }
        return l;
    }

    private void validate(LocationSaveRequest req) {
        if (req.getWarehouseId() == null) {
            throw BizException.param("库房不能为空");
        }
        if (!StringUtils.hasText(req.getCode())) {
            throw BizException.param("货位编码不能为空");
        }
        InvWarehouse w = warehouseMapper.selectById(req.getWarehouseId());
        if (w == null) {
            throw BizException.notFound("库房不存在");
        }
    }

    private void apply(InvLocation l, LocationSaveRequest req) {
        l.setWarehouseId(req.getWarehouseId());
        l.setCode(req.getCode().trim());
        l.setName(req.getName());
        l.setSortNo(req.getSortNo() == null ? 1 : req.getSortNo());
        l.setActive(req.getActive() == null ? 1 : req.getActive());
    }
}
