package com.company.pm.inventory.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.audit.AuditContext;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.seq.SeqService;
import com.company.pm.common.util.JsonUtils;
import com.company.pm.inventory.dto.query.BaseQuery;
import com.company.pm.inventory.dto.request.WarehouseSaveRequest;
import com.company.pm.inventory.entity.InvLocation;
import com.company.pm.inventory.entity.InvWarehouse;
import com.company.pm.inventory.mapper.InvLocationMapper;
import com.company.pm.inventory.mapper.InvWarehouseMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.List;

/** 库房 */
@Service
public class InvWarehouseService {

    private final InvWarehouseMapper warehouseMapper;
    private final InvLocationMapper locationMapper;
    private final SeqService seqService;

    public InvWarehouseService(InvWarehouseMapper warehouseMapper, InvLocationMapper locationMapper,
                               SeqService seqService) {
        this.warehouseMapper = warehouseMapper;
        this.locationMapper = locationMapper;
        this.seqService = seqService;
    }

    public PageResult<InvWarehouse> page(BaseQuery q) {
        LambdaQueryWrapper<InvWarehouse> w = new LambdaQueryWrapper<>();
        w.eq(q.getActive() != null, InvWarehouse::getActive, q.getActive());
        if (StringUtils.hasText(q.getKeyword())) {
            String kw = q.getKeyword().trim();
            w.and(x -> x.like(InvWarehouse::getCode, kw).or().like(InvWarehouse::getName, kw));
        }
        w.orderByAsc(InvWarehouse::getCode);
        Page<InvWarehouse> p = warehouseMapper.selectPage(q.toPage(), w);
        return PageResult.of(p);
    }

    public List<InvWarehouse> listAll() {
        return warehouseMapper.selectList(new LambdaQueryWrapper<InvWarehouse>()
                .eq(InvWarehouse::getActive, 1).orderByAsc(InvWarehouse::getCode));
    }

    /** 按名称或编码解析库房（导入用），找不到返回 null */
    public InvWarehouse resolveByName(String nameOrCode) {
        if (!StringUtils.hasText(nameOrCode)) {
            return null;
        }
        String t = nameOrCode.trim();
        List<InvWarehouse> list = warehouseMapper.selectList(new LambdaQueryWrapper<InvWarehouse>()
                .eq(InvWarehouse::getName, t).or().eq(InvWarehouse::getCode, t));
        return list.isEmpty() ? null : list.get(0);
    }

    @Transactional
    public Long create(WarehouseSaveRequest req) {
        validate(req);
        InvWarehouse w = new InvWarehouse();
        apply(w, req);
        if (!StringUtils.hasText(w.getCode())) {
            w.setCode(String.format("WH-%03d", seqService.next("inv_wh_code", LocalDate.of(2020, 1, 1))));
        }
        warehouseMapper.insert(w);
        AuditContext.setTargetId(w.getId());
        return w.getId();
    }

    @Transactional
    public void update(Long id, WarehouseSaveRequest req) {
        InvWarehouse w = getEntity(id);
        AuditContext.setBefore(JsonUtils.toJsonQuietly(w, 4000));
        AuditContext.setTargetId(id);
        validate(req);
        apply(w, req);
        warehouseMapper.updateById(w);
    }

    @Transactional
    public void delete(Long id) {
        InvWarehouse w = getEntity(id);
        Long locCnt = locationMapper.selectCount(new LambdaQueryWrapper<InvLocation>()
                .eq(InvLocation::getWarehouseId, id));
        if (locCnt != null && locCnt > 0) {
            throw BizException.conflict("该库房下存在货位，不能删除；请先删除货位");
        }
        AuditContext.setBefore(JsonUtils.toJsonQuietly(w, 4000));
        AuditContext.setTargetId(id);
        warehouseMapper.deleteById(id);
    }

    private InvWarehouse getEntity(Long id) {
        InvWarehouse w = warehouseMapper.selectById(id);
        if (w == null) {
            throw BizException.notFound("库房不存在或已删除");
        }
        return w;
    }

    private void validate(WarehouseSaveRequest req) {
        if (!StringUtils.hasText(req.getName())) {
            throw BizException.param("库房名称不能为空");
        }
    }

    private void apply(InvWarehouse w, WarehouseSaveRequest req) {
        if (StringUtils.hasText(req.getCode())) {
            w.setCode(req.getCode().trim());
        }
        w.setName(req.getName().trim());
        w.setManager(req.getManager());
        w.setPhone(req.getPhone());
        w.setAddress(req.getAddress());
        w.setRemark(req.getRemark());
        w.setActive(req.getActive() == null ? 1 : req.getActive());
    }
}
