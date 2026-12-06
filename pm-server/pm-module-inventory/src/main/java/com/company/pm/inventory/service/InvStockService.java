package com.company.pm.inventory.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.company.pm.common.api.PageResult;
import com.company.pm.inventory.dto.query.StockQuery;
import com.company.pm.inventory.dto.vo.FlowVo;
import com.company.pm.inventory.dto.vo.StockVo;
import com.company.pm.inventory.entity.InvLocation;
import com.company.pm.inventory.entity.InvMaterial;
import com.company.pm.inventory.entity.InvOrder;
import com.company.pm.inventory.entity.InvStock;
import com.company.pm.inventory.entity.InvStockFlow;
import com.company.pm.inventory.entity.InvWarehouse;
import com.company.pm.inventory.mapper.InvLocationMapper;
import com.company.pm.inventory.mapper.InvMaterialMapper;
import com.company.pm.inventory.mapper.InvOrderMapper;
import com.company.pm.inventory.mapper.InvStockFlowMapper;
import com.company.pm.inventory.mapper.InvStockMapper;
import com.company.pm.inventory.mapper.InvWarehouseMapper;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** 库存台账与流水 */
@Service
public class InvStockService {

    private final InvStockMapper stockMapper;
    private final InvStockFlowMapper flowMapper;
    private final InvMaterialMapper materialMapper;
    private final InvWarehouseMapper warehouseMapper;
    private final InvLocationMapper locationMapper;
    private final InvOrderMapper orderMapper;

    public InvStockService(InvStockMapper stockMapper, InvStockFlowMapper flowMapper,
                           InvMaterialMapper materialMapper, InvWarehouseMapper warehouseMapper,
                           InvLocationMapper locationMapper, InvOrderMapper orderMapper) {
        this.stockMapper = stockMapper;
        this.flowMapper = flowMapper;
        this.materialMapper = materialMapper;
        this.warehouseMapper = warehouseMapper;
        this.locationMapper = locationMapper;
        this.orderMapper = orderMapper;
    }

    // ---------------------------------------------------------------- 库存台账

    public PageResult<StockVo> page(StockQuery q) {
        LambdaQueryWrapper<InvStock> w = new LambdaQueryWrapper<>();
        w.eq(q.getWarehouseId() != null, InvStock::getWarehouseId, q.getWarehouseId())
                .eq(q.getLocationId() != null, InvStock::getLocationId, q.getLocationId())
                .eq(q.getMaterialId() != null, InvStock::getMaterialId, q.getMaterialId());
        if (StringUtils.hasText(q.getKind())) {
            List<Long> matIds = materialMapper.selectList(new LambdaQueryWrapper<InvMaterial>()
                            .eq(InvMaterial::getKind, q.getKind()))
                    .stream().map(InvMaterial::getId).collect(Collectors.toList());
            w.in(!matIds.isEmpty(), InvStock::getMaterialId, matIds);
        }
        w.orderByAsc(InvStock::getWarehouseId).orderByAsc(InvStock::getMaterialId);
        Page<InvStock> p = stockMapper.selectPage(q.toPage(), w);
        return PageResult.of(toVos(p.getRecords()), p.getTotal(), p.getCurrent(), p.getSize());
    }

    /** 联动预留：校验某物料可用量是否够用 */
    public Map<String, Object> available(Long materialId, BigDecimal qty) {
        BigDecimal total = totalQty(materialId);
        boolean enough = qty == null || total.compareTo(qty) >= 0;
        Map<String, Object> ret = new HashMap<>();
        ret.put("materialId", materialId);
        ret.put("available", total);
        ret.put("enough", enough);
        return ret;
    }

    /** 盘点快照：某库房下所有库存（或按物料过滤），供盘点单快照账面 */
    public List<InvStock> snapshotStocks(Long warehouseId, List<Long> materialIds) {
        LambdaQueryWrapper<InvStock> w = new LambdaQueryWrapper<InvStock>()
                .eq(InvStock::getWarehouseId, warehouseId);
        if (materialIds != null && !materialIds.isEmpty()) {
            w.in(InvStock::getMaterialId, materialIds);
        }
        return stockMapper.selectList(w);
    }

    // ---------------------------------------------------------------- 流水

    public PageResult<FlowVo> flows(Long materialId, Long warehouseId, Integer page, Integer size) {
        long p = page == null || page < 1 ? 1 : page;
        long s = size == null || size < 1 ? 20 : Math.min(size, 500);
        Page<InvStockFlow> fp = new Page<>(p, s);
        LambdaQueryWrapper<InvStockFlow> w = new LambdaQueryWrapper<>();
        w.eq(materialId != null, InvStockFlow::getMaterialId, materialId)
                .eq(warehouseId != null, InvStockFlow::getWarehouseId, warehouseId)
                .orderByDesc(InvStockFlow::getId);
        Page<InvStockFlow> res = flowMapper.selectPage(fp, w);
        return PageResult.of(toFlowVos(res.getRecords()), res.getTotal(), res.getCurrent(), res.getSize());
    }

    // ---------------------------------------------------------------- 内部

    private BigDecimal totalQty(Long materialId) {
        List<InvStock> list = stockMapper.selectList(new LambdaQueryWrapper<InvStock>()
                .eq(InvStock::getMaterialId, materialId));
        BigDecimal total = BigDecimal.ZERO;
        for (InvStock s : list) {
            total = total.add(s.getQty() == null ? BigDecimal.ZERO : s.getQty());
        }
        return total;
    }

    private List<StockVo> toVos(List<InvStock> list) {
        if (list.isEmpty()) {
            return List.of();
        }
        Map<Long, String> whNames = warehouseMapper.selectList(null).stream()
                .collect(Collectors.toMap(InvWarehouse::getId, InvWarehouse::getName));
        Map<Long, String> locNames = locationMapper.selectList(null).stream()
                .collect(Collectors.toMap(InvLocation::getId, InvLocation::getName));
        Map<Long, InvMaterial> matMap = materialMapper.selectList(null).stream()
                .collect(Collectors.toMap(InvMaterial::getId, m -> m));
        return list.stream().map(s -> {
            StockVo vo = new StockVo();
            vo.setId(s.getId());
            vo.setWarehouseId(s.getWarehouseId());
            vo.setWarehouseName(whNames.get(s.getWarehouseId()));
            vo.setLocationId(s.getLocationId());
            vo.setLocationName(locNames.get(s.getLocationId()));
            vo.setMaterialId(s.getMaterialId());
            InvMaterial m = matMap.get(s.getMaterialId());
            if (m != null) {
                vo.setMaterialCode(m.getCode());
                vo.setMaterialName(m.getName());
                vo.setKind(m.getKind());
                vo.setKindLabel(com.company.pm.inventory.constant.InvConstants.kindLabel(m.getKind()));
                vo.setSpec(m.getSpec());
                vo.setUnit(m.getUnit());
                vo.setRefPrice(m.getRefPrice());
                vo.setMinStock(m.getMinStock());
            }
            vo.setQty(s.getQty());
            vo.setLowStock(m != null && m.getMinStock() != null
                    && s.getQty() != null && s.getQty().compareTo(m.getMinStock()) <= 0);
            vo.setLastInAt(s.getLastInAt());
            vo.setLastOutAt(s.getLastOutAt());
            return vo;
        }).collect(Collectors.toList());
    }

    private List<FlowVo> toFlowVos(List<InvStockFlow> list) {
        if (list.isEmpty()) {
            return List.of();
        }
        Map<Long, String> whNames = warehouseMapper.selectList(null).stream()
                .collect(Collectors.toMap(InvWarehouse::getId, InvWarehouse::getName));
        Map<Long, String> locNames = locationMapper.selectList(null).stream()
                .collect(Collectors.toMap(InvLocation::getId, InvLocation::getName));
        Map<Long, InvMaterial> matMap = materialMapper.selectList(null).stream()
                .collect(Collectors.toMap(InvMaterial::getId, m -> m));
        Map<Long, String> orderNoMap = orderMapper.selectList(null).stream()
                .collect(Collectors.toMap(InvOrder::getId, InvOrder::getOrderNo));
        return list.stream().map(f -> {
            FlowVo vo = new FlowVo();
            vo.setId(f.getId());
            vo.setMaterialId(f.getMaterialId());
            InvMaterial m = matMap.get(f.getMaterialId());
            if (m != null) {
                vo.setMaterialCode(m.getCode());
                vo.setMaterialName(m.getName());
                vo.setUnit(m.getUnit());
            }
            vo.setWarehouseId(f.getWarehouseId());
            vo.setWarehouseName(whNames.get(f.getWarehouseId()));
            vo.setLocationId(f.getLocationId());
            vo.setLocationName(locNames.get(f.getLocationId()));
            vo.setDirection(f.getDirection());
            vo.setDirectionLabel(com.company.pm.inventory.constant.InvConstants.DIR_IN.equals(f.getDirection()) ? "入库" : "出库");
            vo.setQty(f.getQty());
            vo.setBeforeQty(f.getBeforeQty());
            vo.setAfterQty(f.getAfterQty());
            vo.setBizType(f.getBizType());
            vo.setBizTypeLabel(com.company.pm.inventory.constant.InvConstants.bizTypeLabel(f.getBizType()));
            vo.setOrderId(f.getOrderId());
            vo.setOrderNo(orderNoMap.get(f.getOrderId()));
            vo.setOccurDate(f.getOccurDate());
            vo.setCreatedAt(f.getCreatedAt());
            return vo;
        }).collect(Collectors.toList());
    }
}
