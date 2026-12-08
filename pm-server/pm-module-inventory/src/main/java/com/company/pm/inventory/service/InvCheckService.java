package com.company.pm.inventory.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.audit.AuditContext;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.seq.SeqService;
import com.company.pm.inventory.constant.InvConstants;
import com.company.pm.inventory.dto.query.CheckQuery;
import com.company.pm.inventory.dto.request.CheckCreateRequest;
import com.company.pm.inventory.dto.request.CheckItemUpdateRequest;
import com.company.pm.inventory.dto.vo.CheckVo;
import com.company.pm.inventory.entity.InvCheck;
import com.company.pm.inventory.entity.InvCheckItem;
import com.company.pm.inventory.entity.InvMaterial;
import com.company.pm.inventory.entity.InvOrder;
import com.company.pm.inventory.entity.InvOrderItem;
import com.company.pm.inventory.entity.InvStock;
import com.company.pm.inventory.entity.InvWarehouse;
import com.company.pm.inventory.mapper.InvCheckItemMapper;
import com.company.pm.inventory.mapper.InvCheckMapper;
import com.company.pm.inventory.mapper.InvMaterialMapper;
import com.company.pm.inventory.mapper.InvWarehouseMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 盘点：全盘/抽盘，实盘录入，提交时盘盈盘亏自动生成调整单（复用出/入库单的过账）。
 * 本期不冻结业务，差异按「提交时点账面」为准（账面在盘点单创建时快照，提交时以快照 book_qty 为准）。
 */
@Service
public class InvCheckService {

    private final InvCheckMapper checkMapper;
    private final InvCheckItemMapper checkItemMapper;
    private final InvMaterialMapper materialMapper;
    private final InvWarehouseMapper warehouseMapper;
    private final InvOrderService orderService;
    private final InvStockService stockService;
    private final SeqService seqService;

    public InvCheckService(InvCheckMapper checkMapper, InvCheckItemMapper checkItemMapper,
                           InvMaterialMapper materialMapper, InvWarehouseMapper warehouseMapper,
                           InvOrderService orderService, InvStockService stockService,
                           SeqService seqService) {
        this.checkMapper = checkMapper;
        this.checkItemMapper = checkItemMapper;
        this.materialMapper = materialMapper;
        this.warehouseMapper = warehouseMapper;
        this.orderService = orderService;
        this.stockService = stockService;
        this.seqService = seqService;
    }

    // ---------------------------------------------------------------- 查询

    public PageResult<CheckVo> page(CheckQuery q) {
        LambdaQueryWrapper<InvCheck> w = new LambdaQueryWrapper<>();
        w.eq(q.getWarehouseId() != null, InvCheck::getWarehouseId, q.getWarehouseId())
                .eq(StringUtils.hasText(q.getStatus()), InvCheck::getStatus, q.getStatus());
        if (StringUtils.hasText(q.getKeyword())) {
            w.like(InvCheck::getCheckNo, q.getKeyword().trim());
        }
        w.orderByDesc(InvCheck::getCheckDate).orderByDesc(InvCheck::getId);
        Page<InvCheck> p = checkMapper.selectPage(q.toPage(), w);
        return PageResult.of(toVos(p.getRecords()), p.getTotal(), p.getCurrent(), p.getSize());
    }

    public CheckVo get(Long id) {
        InvCheck c = getEntity(id);
        return toVos(List.of(c)).get(0);
    }

    // ---------------------------------------------------------------- 写操作

    /** 新建盘点单：快照账面库存 */
    @Transactional
    public Long create(CheckCreateRequest req) {
        if (req.getWarehouseId() == null) {
            throw BizException.param("库房不能为空");
        }
        InvCheck c = new InvCheck();
        c.setCheckNo(nextCheckNo());
        c.setWarehouseId(req.getWarehouseId());
        c.setScope(InvConstants.SCOPE_PARTIAL.equals(req.getScope()) ? InvConstants.SCOPE_PARTIAL : InvConstants.SCOPE_ALL);
        c.setStatus(InvConstants.STATUS_DRAFT);
        c.setCheckDate(req.getCheckDate() == null ? LocalDate.now() : req.getCheckDate());
        c.setRemark(req.getRemark());
        checkMapper.insert(c);

        List<InvStock> stocks = stockService.snapshotStocks(req.getWarehouseId(), req.getMaterialIds());
        for (InvStock s : stocks) {
            InvCheckItem item = new InvCheckItem();
            item.setCheckId(c.getId());
            item.setMaterialId(s.getMaterialId());
            item.setLocationId(s.getLocationId());
            item.setBookQty(s.getQty());
            item.setActualQty(null);
            item.setDiffQty(BigDecimal.ZERO);
            checkItemMapper.insert(item);
        }
        AuditContext.setTargetId(c.getId());
        return c.getId();
    }

    /** 录入实盘数 */
    @Transactional
    public void updateItems(Long id, CheckItemUpdateRequest req) {
        InvCheck c = getEntity(id);
        if (!InvConstants.STATUS_DRAFT.equals(c.getStatus())) {
            throw BizException.conflict("只有草稿盘点单可以录入");
        }
        AuditContext.setTargetId(id);
        if (req.getItems() == null) {
            return;
        }
        for (CheckItemUpdateRequest.Item it : req.getItems()) {
            LambdaQueryWrapper<InvCheckItem> iw = new LambdaQueryWrapper<InvCheckItem>()
                    .eq(InvCheckItem::getCheckId, id)
                    .eq(InvCheckItem::getMaterialId, it.getMaterialId());
            if (it.getLocationId() == null) {
                iw.isNull(InvCheckItem::getLocationId);
            } else {
                iw.eq(InvCheckItem::getLocationId, it.getLocationId());
            }
            InvCheckItem item = checkItemMapper.selectOne(iw);
            if (item == null) {
                continue;
            }
            item.setActualQty(it.getActualQty());
            BigDecimal actual = it.getActualQty() == null ? BigDecimal.ZERO : it.getActualQty();
            BigDecimal book = item.getBookQty() == null ? BigDecimal.ZERO : item.getBookQty();
            item.setDiffQty(actual.subtract(book));
            item.setReason(it.getReason());
            checkItemMapper.updateById(item);
        }
    }

    /** 提交盘点：盘盈盘亏自动生成调整单并过账 */
    @Transactional
    public void submit(Long id) {
        InvCheck c = getEntity(id);
        if (!InvConstants.STATUS_DRAFT.equals(c.getStatus())) {
            throw BizException.conflict("只有草稿盘点单可以提交");
        }
        AuditContext.setTargetId(id);
        List<InvCheckItem> items = checkItemMapper.selectList(new LambdaQueryWrapper<InvCheckItem>()
                .eq(InvCheckItem::getCheckId, id));

        List<InvCheckItem> gains = new ArrayList<>();
        List<InvCheckItem> losses = new ArrayList<>();
        for (InvCheckItem it : items) {
            if (it.getDiffQty() == null || it.getDiffQty().compareTo(BigDecimal.ZERO) == 0) {
                continue;
            }
            if (it.getDiffQty().compareTo(BigDecimal.ZERO) > 0) {
                gains.add(it);
            } else {
                losses.add(it);
            }
        }

        // 盘盈 → 入库单
        if (!gains.isEmpty()) {
            Long orderId = orderService.create(buildOrder(c, InvConstants.TYPE_IN, InvConstants.BIZ_GAIN, gains));
            orderService.confirm(orderId);
        }
        // 盘亏 → 出库单
        if (!losses.isEmpty()) {
            Long orderId = orderService.create(buildOrder(c, InvConstants.TYPE_OUT, InvConstants.BIZ_LOSS, losses));
            orderService.confirm(orderId);
        }

        c.setStatus(InvConstants.STATUS_DONE);
        checkMapper.updateById(c);
    }

    // ---------------------------------------------------------------- 内部

    private com.company.pm.inventory.dto.request.OrderSaveRequest buildOrder(
            InvCheck c, String type, String bizType, List<InvCheckItem> items) {
        com.company.pm.inventory.dto.request.OrderSaveRequest req = new com.company.pm.inventory.dto.request.OrderSaveRequest();
        req.setType(type);
        req.setBizType(bizType);
        req.setWarehouseId(c.getWarehouseId());
        req.setOccurDate(LocalDate.now());
        req.setRemark("盘点单 " + c.getCheckNo());
        List<com.company.pm.inventory.dto.request.OrderSaveRequest.Item> list = new ArrayList<>();
        for (InvCheckItem it : items) {
            com.company.pm.inventory.dto.request.OrderSaveRequest.Item oi =
                    new com.company.pm.inventory.dto.request.OrderSaveRequest.Item();
            oi.setMaterialId(it.getMaterialId());
            oi.setLocationId(it.getLocationId());
            oi.setQty(it.getDiffQty().abs());
            list.add(oi);
        }
        req.setItems(list);
        return req;
    }

    /**
     * 盘点单号 PD-202612-0001：按月编号，序列也必须按月归零（锚点传当月 1 号）。
     * 与入库单同一处坑：原先传 now()，每天清零而单号年月不变，每月 2 号起必撞唯一键。
     */
    private String nextCheckNo() {
        String head = "PD-" + LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMM")) + "-";
        LocalDate monthStart = LocalDate.now().withDayOfMonth(1);
        for (int i = 0; i < 1000; i++) {
            long seq = seqService.next("inv_check_no", monthStart);
            String no = head + String.format("%04d", seq);
            if (checkMapper.selectCount(new LambdaQueryWrapper<InvCheck>()
                    .eq(InvCheck::getCheckNo, no)) == 0) {
                return no;
            }
        }
        throw BizException.conflict("当月单号已用尽，无法生成新的盘点单号");
    }

    private InvCheck getEntity(Long id) {
        InvCheck c = checkMapper.selectById(id);
        if (c == null) {
            throw BizException.notFound("盘点单不存在或已删除");
        }
        return c;
    }

    private List<CheckVo> toVos(List<InvCheck> list) {
        if (list.isEmpty()) {
            return List.of();
        }
        Map<Long, String> whNames = warehouseMapper.selectList(null).stream()
                .collect(Collectors.toMap(InvWarehouse::getId, InvWarehouse::getName));
        Map<Long, InvMaterial> matMap = materialMapper.selectList(null).stream()
                .collect(Collectors.toMap(InvMaterial::getId, m -> m));
        List<Long> ids = list.stream().map(InvCheck::getId).collect(Collectors.toList());
        Map<Long, List<InvCheckItem>> itemMap = new HashMap<>();
        for (InvCheckItem it : checkItemMapper.selectList(new LambdaQueryWrapper<InvCheckItem>()
                .in(InvCheckItem::getCheckId, ids))) {
            itemMap.computeIfAbsent(it.getCheckId(), k -> new ArrayList<>()).add(it);
        }
        return list.stream().map(c -> {
            CheckVo vo = new CheckVo();
            vo.setId(c.getId());
            vo.setCheckNo(c.getCheckNo());
            vo.setWarehouseId(c.getWarehouseId());
            vo.setWarehouseName(whNames.get(c.getWarehouseId()));
            vo.setScope(c.getScope());
            vo.setScopeLabel(InvConstants.SCOPE_ALL.equals(c.getScope()) ? "全盘" : "抽盘");
            vo.setStatus(c.getStatus());
            vo.setStatusLabel(InvConstants.statusLabel(c.getStatus()));
            vo.setCheckDate(c.getCheckDate());
            vo.setCheckerId(c.getCheckerId());
            vo.setRemark(c.getRemark());
            vo.setCreatedAt(c.getCreatedAt());
            List<CheckVo.Item> vos = new ArrayList<>();
            int diff = 0;
            for (InvCheckItem it : itemMap.getOrDefault(c.getId(), List.of())) {
                CheckVo.Item iv = new CheckVo.Item();
                iv.setId(it.getId());
                iv.setMaterialId(it.getMaterialId());
                InvMaterial m = matMap.get(it.getMaterialId());
                if (m != null) {
                    iv.setMaterialCode(m.getCode());
                    iv.setMaterialName(m.getName());
                    iv.setUnit(m.getUnit());
                }
                iv.setLocationId(it.getLocationId());
                iv.setBookQty(it.getBookQty());
                iv.setActualQty(it.getActualQty());
                iv.setDiffQty(it.getDiffQty());
                iv.setReason(it.getReason());
                if (it.getDiffQty() != null && it.getDiffQty().compareTo(BigDecimal.ZERO) != 0) {
                    diff++;
                }
                vos.add(iv);
            }
            vo.setItems(vos);
            vo.setDiffCount(diff);
            return vo;
        }).collect(Collectors.toList());
    }
}
