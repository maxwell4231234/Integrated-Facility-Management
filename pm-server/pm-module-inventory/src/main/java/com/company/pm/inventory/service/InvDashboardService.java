package com.company.pm.inventory.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.inventory.constant.InvConstants;
import com.company.pm.inventory.dto.vo.DashboardVo;
import com.company.pm.inventory.entity.InvMaterial;
import com.company.pm.inventory.entity.InvStock;
import com.company.pm.inventory.entity.InvStockFlow;
import com.company.pm.inventory.entity.InvWarehouse;
import com.company.pm.inventory.mapper.InvMaterialMapper;
import com.company.pm.inventory.mapper.InvStockFlowMapper;
import com.company.pm.inventory.mapper.InvStockMapper;
import com.company.pm.supplier.service.SupLookupService;
import com.company.pm.inventory.mapper.InvWarehouseMapper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 仓库概览 */
@Service
public class InvDashboardService {

    /** 临期失效判定窗口（天） */
    private static final int EXPIRE_WINDOW_DAYS = 30;

    private final InvMaterialMapper materialMapper;
    /** 供应商数改从主档统计（inv_supplier 已迁入 sup_supplier） */
    private final SupLookupService supLookupService;
    private final InvWarehouseMapper warehouseMapper;
    private final InvStockMapper stockMapper;
    private final InvStockFlowMapper flowMapper;

    public InvDashboardService(InvMaterialMapper materialMapper, SupLookupService supLookupService,
                               InvWarehouseMapper warehouseMapper, InvStockMapper stockMapper,
                               InvStockFlowMapper flowMapper) {
        this.materialMapper = materialMapper;
        this.supLookupService = supLookupService;
        this.warehouseMapper = warehouseMapper;
        this.stockMapper = stockMapper;
        this.flowMapper = flowMapper;
    }

    public DashboardVo dashboard() {
        DashboardVo vo = new DashboardVo();
        vo.setMaterialCount(materialMapper.selectCount(null));
        vo.setSupplierCount(supLookupService.countAll());
        vo.setWarehouseCount(warehouseMapper.selectCount(null));

        LocalDate today = LocalDate.now();

        // 库存总值 + 低库存计数 + 临期计数 + 预警清单
        Map<Long, BigDecimal> qtyMap = new HashMap<>();
        List<InvStock> stocks = stockMapper.selectList(null);
        BigDecimal value = BigDecimal.ZERO;
        int lowCount = 0;
        int expiringCount = 0;
        for (InvStock s : stocks) {
            qtyMap.merge(s.getMaterialId(), s.getQty() == null ? BigDecimal.ZERO : s.getQty(), BigDecimal::add);
        }

        // 每物料最近一次入库日期（流水方向 IN，取最大 occur_date）
        List<InvStockFlow> inFlows = flowMapper.selectList(new LambdaQueryWrapper<InvStockFlow>()
                .eq(InvStockFlow::getDirection, InvConstants.DIR_IN)
                .isNotNull(InvStockFlow::getOccurDate));
        Map<Long, LocalDate> lastInMap = new HashMap<>();
        for (InvStockFlow f : inFlows) {
            LocalDate cur = lastInMap.get(f.getMaterialId());
            if (cur == null || (f.getOccurDate() != null && f.getOccurDate().isAfter(cur))) {
                lastInMap.put(f.getMaterialId(), f.getOccurDate());
            }
        }

        // 遍历所有启用物料：库存为 0（无 stock 行）的物料也要正确判定低库存
        for (InvMaterial m : materialMapper.selectList(null)) {
            if (m.getActive() == null || m.getActive() != 1) {
                continue;
            }
            BigDecimal qty = qtyMap.getOrDefault(m.getId(), BigDecimal.ZERO);
            if (m.getRefPrice() != null) {
                value = value.add(m.getRefPrice().multiply(qty));
            }
            if (m.getMinStock() != null && qty.compareTo(m.getMinStock()) <= 0) {
                lowCount++;
                vo.getAlerts().add(buildAlert(m, qty, "LOW", null));
            }
        }

        // 临期失效：启用物料、设了保质期、最近入库批次预计失效日在窗口内
        for (InvMaterial m : materialMapper.selectList(null)) {
            if (m.getActive() == null || m.getActive() != 1) {
                continue;
            }
            if (m.getShelfLifeDays() == null || m.getShelfLifeDays() <= 0) {
                continue;
            }
            LocalDate lastIn = lastInMap.get(m.getId());
            if (lastIn == null) {
                continue;
            }
            LocalDate expireAt = lastIn.plusDays(m.getShelfLifeDays());
            if (!expireAt.isAfter(today.plusDays(EXPIRE_WINDOW_DAYS))) {
                expiringCount++;
                vo.getAlerts().add(buildAlert(m, qtyMap.getOrDefault(m.getId(), BigDecimal.ZERO), "EXPIRE", expireAt.toString()));
            }
        }

        // 清单最多 50 条，低库存在前、临期在后
        if (vo.getAlerts().size() > 50) {
            vo.setAlerts(vo.getAlerts().subList(0, 50));
        }
        vo.setLowStockCount(lowCount);
        vo.setExpiringCount(expiringCount);
        vo.setStockValue(value);

        // 近 12 个月出入库数量
        LocalDate start = LocalDate.now().minusMonths(11).withDayOfMonth(1);
        List<InvStockFlow> flows = flowMapper.selectList(new LambdaQueryWrapper<InvStockFlow>()
                .ge(InvStockFlow::getOccurDate, start));
        BigDecimal[] in = new BigDecimal[13];
        BigDecimal[] out = new BigDecimal[13];
        for (int i = 0; i < 13; i++) {
            in[i] = BigDecimal.ZERO;
            out[i] = BigDecimal.ZERO;
        }
        for (InvStockFlow f : flows) {
            if (f.getOccurDate() == null) {
                continue;
            }
            int m = f.getOccurDate().getMonthValue();
            if ("IN".equals(f.getDirection())) {
                in[m] = in[m].add(f.getQty());
            } else {
                out[m] = out[m].add(f.getQty());
            }
        }
        for (int m = 1; m <= 12; m++) {
            vo.getMonthly().add(new DashboardVo.MonthFlow(m, in[m], out[m]));
        }
        return vo;
    }

    private DashboardVo.AlertItem buildAlert(InvMaterial m, BigDecimal qty, String type, String expireDate) {
        DashboardVo.AlertItem a = new DashboardVo.AlertItem();
        a.setMaterialId(m.getId());
        a.setCode(m.getCode());
        a.setName(m.getName());
        a.setSpec(m.getSpec());
        a.setUnit(m.getUnit());
        a.setKindLabel(InvConstants.kindLabel(m.getKind()));
        a.setQty(qty);
        a.setMinStock(m.getMinStock());
        a.setShelfLifeDays(m.getShelfLifeDays());
        a.setType(type);
        a.setExpireDate(expireDate);
        return a;
    }
}
