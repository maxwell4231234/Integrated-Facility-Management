package com.company.pm.inventory.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.audit.AuditContext;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.seq.SeqService;
import com.company.pm.inventory.constant.InvConstants;
import com.company.pm.inventory.dto.query.OrderQuery;
import com.company.pm.inventory.dto.request.OrderSaveRequest;
import com.company.pm.inventory.dto.vo.OrderVo;
import com.company.pm.inventory.entity.InvMaterial;
import com.company.pm.inventory.entity.InvOrder;
import com.company.pm.inventory.entity.InvOrderItem;
import com.company.pm.inventory.entity.InvStock;
import com.company.pm.inventory.entity.InvStockFlow;
import com.company.pm.inventory.entity.InvWarehouse;
import com.company.pm.inventory.mapper.InvMaterialMapper;
import com.company.pm.inventory.mapper.InvOrderItemMapper;
import com.company.pm.inventory.mapper.InvOrderMapper;
import com.company.pm.inventory.mapper.InvStockFlowMapper;
import com.company.pm.inventory.mapper.InvStockMapper;
import com.company.pm.inventory.mapper.InvWarehouseMapper;
import com.company.pm.supplier.dto.vo.SupOption;
import com.company.pm.supplier.service.SupLookupService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 出入库单核心服务。
 *
 * 核心口径：
 * 1. 单据只增不改：草稿可改，过账(DONE)后不可改删，只能红冲。
 * 2. 库存流水是唯一真相：任何数量变更先落 inv_stock_flow（含 before/after），再更新 inv_stock。
 * 3. 借用/领用不区分，仅作出库 biz_type 标签。
 */
@Service
public class InvOrderService {

    private final InvOrderMapper orderMapper;
    private final InvOrderItemMapper itemMapper;
    private final InvStockMapper stockMapper;
    private final InvStockFlowMapper flowMapper;
    private final InvMaterialMapper materialMapper;
    private final InvWarehouseMapper warehouseMapper;
    /** 供应商名称改读主档（inv_supplier 已迁入 sup_supplier，只读门面拿名字） */
    private final SupLookupService supLookupService;
    private final SeqService seqService;

    public InvOrderService(InvOrderMapper orderMapper, InvOrderItemMapper itemMapper,
                           InvStockMapper stockMapper, InvStockFlowMapper flowMapper,
                           InvMaterialMapper materialMapper, InvWarehouseMapper warehouseMapper,
                           SupLookupService supLookupService, SeqService seqService) {
        this.orderMapper = orderMapper;
        this.itemMapper = itemMapper;
        this.stockMapper = stockMapper;
        this.flowMapper = flowMapper;
        this.materialMapper = materialMapper;
        this.warehouseMapper = warehouseMapper;
        this.supLookupService = supLookupService;
        this.seqService = seqService;
    }

    // ---------------------------------------------------------------- 查询

    public PageResult<OrderVo> page(OrderQuery q) {
        LambdaQueryWrapper<InvOrder> w = new LambdaQueryWrapper<>();
        w.eq(StringUtils.hasText(q.getType()), InvOrder::getType, q.getType())
                .eq(StringUtils.hasText(q.getBizType()), InvOrder::getBizType, q.getBizType())
                .eq(StringUtils.hasText(q.getStatus()), InvOrder::getStatus, q.getStatus())
                .eq(q.getWarehouseId() != null, InvOrder::getWarehouseId, q.getWarehouseId())
                .ge(q.getStartDate() != null, InvOrder::getOccurDate, q.getStartDate())
                .le(q.getEndDate() != null, InvOrder::getOccurDate, q.getEndDate());
        if (StringUtils.hasText(q.getKeyword())) {
            String kw = q.getKeyword().trim();
            w.like(InvOrder::getOrderNo, kw);
        }
        w.orderByDesc(InvOrder::getOccurDate).orderByDesc(InvOrder::getId);
        Page<InvOrder> p = orderMapper.selectPage(q.toPage(), w);
        return PageResult.of(toVos(p.getRecords()), p.getTotal(), p.getCurrent(), p.getSize());
    }

    public OrderVo get(Long id) {
        InvOrder o = getEntity(id);
        return toVos(List.of(o)).get(0);
    }

    // ---------------------------------------------------------------- 写操作

    @Transactional
    public Long create(OrderSaveRequest req) {
        validate(req);
        InvOrder o = new InvOrder();
        o.setOrderNo(nextOrderNo(req.getType()));
        o.setType(req.getType());
        o.setBizType(req.getBizType());
        o.setWarehouseId(req.getWarehouseId());
        o.setSupplierId(req.getSupplierId());
        o.setOccurDate(req.getOccurDate() == null ? LocalDate.now() : req.getOccurDate());
        o.setStatus(InvConstants.STATUS_DRAFT);
        o.setRemark(req.getRemark());
        orderMapper.insert(o);

        for (OrderSaveRequest.Item it : req.getItems()) {
            InvOrderItem item = new InvOrderItem();
            item.setOrderId(o.getId());
            item.setMaterialId(it.getMaterialId());
            item.setLocationId(it.getLocationId());
            item.setQty(it.getQty());
            item.setRefPrice(it.getRefPrice());
            item.setNote(it.getNote());
            itemMapper.insert(item);
        }
        AuditContext.setTargetId(o.getId());
        return o.getId();
    }

    /** 过账：草稿 → 完成。落流水、回算库存。 */
    @Transactional
    public void confirm(Long id) {
        InvOrder o = getEntity(id);
        if (!InvConstants.STATUS_DRAFT.equals(o.getStatus())) {
            throw BizException.conflict("只有草稿单可以过账");
        }
        AuditContext.setTargetId(id);
        List<InvOrderItem> items = itemMapper.selectList(new LambdaQueryWrapper<InvOrderItem>()
                .eq(InvOrderItem::getOrderId, id));
        if (items.isEmpty()) {
            throw BizException.param("单据没有明细行，不能过账");
        }
        for (InvOrderItem item : items) {
            post(o, item);
        }
        o.setStatus(InvConstants.STATUS_DONE);
        orderMapper.updateById(o);
    }

    /** 红冲：生成一张方向相反、关联原单的反向单，直接过账。 */
    @Transactional
    public Long reverse(Long id) {
        InvOrder o = getEntity(id);
        if (!InvConstants.STATUS_DONE.equals(o.getStatus())) {
            throw BizException.conflict("只有已过账的单据可以红冲");
        }
        AuditContext.setTargetId(id);
        List<InvOrderItem> items = itemMapper.selectList(new LambdaQueryWrapper<InvOrderItem>()
                .eq(InvOrderItem::getOrderId, id));

        InvOrder reverse = new InvOrder();
        String newType = InvConstants.TYPE_IN.equals(o.getType()) ? InvConstants.TYPE_OUT : InvConstants.TYPE_IN;
        reverse.setOrderNo(nextOrderNo(newType));
        reverse.setType(newType);
        reverse.setBizType(reverseBizType(o.getBizType(), newType));
        reverse.setWarehouseId(o.getWarehouseId());
        reverse.setRelatedOrderId(o.getId());
        reverse.setSupplierId(o.getSupplierId());
        reverse.setOccurDate(LocalDate.now());
        reverse.setStatus(InvConstants.STATUS_DONE);
        reverse.setRemark("红冲原单 " + o.getOrderNo());
        orderMapper.insert(reverse);

        for (InvOrderItem item : items) {
            InvOrderItem ri = new InvOrderItem();
            ri.setOrderId(reverse.getId());
            ri.setMaterialId(item.getMaterialId());
            ri.setLocationId(item.getLocationId());
            ri.setQty(item.getQty());
            ri.setRefPrice(item.getRefPrice());
            ri.setNote(item.getNote());
            itemMapper.insert(ri);
            // 反向过账
            post(reverse, ri);
        }
        return reverse.getId();
    }

    /** 作废草稿 */
    @Transactional
    public void void_(Long id) {
        InvOrder o = getEntity(id);
        if (!InvConstants.STATUS_DRAFT.equals(o.getStatus())) {
            throw BizException.conflict("只有草稿单可以作废");
        }
        AuditContext.setTargetId(id);
        o.setStatus(InvConstants.STATUS_VOID);
        orderMapper.updateById(o);
    }

    // ---------------------------------------------------------------- 内部

    /** 对一张单的一条明细做过账：落流水 + 回算库存 */
    private void post(InvOrder order, InvOrderItem item) {
        boolean isIn = InvConstants.TYPE_IN.equals(order.getType());
        String direction = isIn ? InvConstants.DIR_IN : InvConstants.DIR_OUT;

        InvMaterial material = materialMapper.selectById(item.getMaterialId());
        if (material == null) {
            throw BizException.notFound("物料不存在：" + item.getMaterialId());
        }

        // 锁定库存行：仓库 × 货位 × 物料
        LambdaQueryWrapper<InvStock> sw = new LambdaQueryWrapper<InvStock>()
                .eq(InvStock::getWarehouseId, order.getWarehouseId())
                .eq(InvStock::getMaterialId, item.getMaterialId());
        if (item.getLocationId() == null) {
            sw.isNull(InvStock::getLocationId);
        } else {
            sw.eq(InvStock::getLocationId, item.getLocationId());
        }
        InvStock stock = stockMapper.selectOne(sw);

        BigDecimal before = stock == null ? BigDecimal.ZERO : (stock.getQty() == null ? BigDecimal.ZERO : stock.getQty());

        if (!isIn && before.compareTo(item.getQty()) < 0) {
            throw BizException.conflict("库存不足：物料「" + material.getName()
                    + "」当前可用 " + before + " " + material.getUnit());
        }

        BigDecimal after = isIn ? before.add(item.getQty()) : before.subtract(item.getQty());

        if (stock == null) {
            stock = new InvStock();
            stock.setWarehouseId(order.getWarehouseId());
            stock.setLocationId(item.getLocationId());
            stock.setMaterialId(item.getMaterialId());
            stock.setQty(after);
            stockMapper.insert(stock);
        } else {
            stock.setQty(after);
            if (isIn) {
                stock.setLastInAt(LocalDateTime.now());
            } else {
                stock.setLastOutAt(LocalDateTime.now());
            }
            stockMapper.updateById(stock);
        }

        // 落流水（唯一真相）
        InvStockFlow flow = new InvStockFlow();
        flow.setMaterialId(item.getMaterialId());
        flow.setWarehouseId(order.getWarehouseId());
        flow.setLocationId(item.getLocationId());
        flow.setDirection(direction);
        flow.setQty(item.getQty());
        flow.setBeforeQty(before);
        flow.setAfterQty(after);
        flow.setBizType(order.getBizType());
        flow.setOrderId(order.getId());
        flow.setOrderItemId(item.getId());
        flow.setOccurDate(order.getOccurDate());
        flowMapper.insert(flow);
    }

    private String reverseBizType(String bizType, String newType) {
        if (InvConstants.TYPE_IN.equals(newType)) {
            return InvConstants.BIZ_OTHER_IN;
        }
        return InvConstants.BIZ_OTHER_OUT;
    }

    /**
     * 单号 RK-202612-0001：按月编号，所以序列也必须按月归零（锚点传当月 1 号）。
     *
     * <p>原先传的是 {@code LocalDate.now()}，序列每天清零，而单号里的年月不变 ——
     * 结果是每月 2 号起第一张入库单必然撞 uk_inv_order_no。
     * 再加一层「库里已占用就继续取下一个」的兜底，覆盖历史数据与序列被重置过的情况。
     */
    private String nextOrderNo(String type) {
        String prefix = InvConstants.TYPE_IN.equals(type) ? "RK" : "CK";
        String head = prefix + "-"
                + LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMM")) + "-";
        LocalDate monthStart = LocalDate.now().withDayOfMonth(1);
        for (int i = 0; i < 1000; i++) {
            long seq = seqService.next("inv_order_no:" + prefix, monthStart);
            String no = head + String.format("%04d", seq);
            if (orderMapper.selectCount(new LambdaQueryWrapper<InvOrder>()
                    .eq(InvOrder::getOrderNo, no)) == 0) {
                return no;
            }
        }
        throw BizException.conflict("当月单号已用尽，无法生成新的单据号");
    }

    private InvOrder getEntity(Long id) {
        InvOrder o = orderMapper.selectById(id);
        if (o == null) {
            throw BizException.notFound("单据不存在或已删除");
        }
        return o;
    }

    private void validate(OrderSaveRequest req) {
        if (!InvConstants.TYPE_IN.equals(req.getType()) && !InvConstants.TYPE_OUT.equals(req.getType())) {
            throw BizException.param("单据类型不合法");
        }
        if (req.getWarehouseId() == null) {
            throw BizException.param("库房不能为空");
        }
        // 供应商改读主档后，这里挡住前端传错 id：否则单据会静默存一个查不到名字的 supplier_id
        if (req.getSupplierId() != null && supLookupService.get(req.getSupplierId()) == null) {
            throw BizException.param("供应商不存在或已删除，请重新选择");
        }
        if (req.getItems() == null || req.getItems().isEmpty()) {
            throw BizException.param("明细行不能为空");
        }
        for (OrderSaveRequest.Item it : req.getItems()) {
            if (it.getMaterialId() == null) {
                throw BizException.param("明细行物料不能为空");
            }
            if (it.getQty() == null || it.getQty().compareTo(BigDecimal.ZERO) <= 0) {
                throw BizException.param("明细行数量必须为正数");
            }
        }
    }

    private List<OrderVo> toVos(List<InvOrder> list) {
        if (list.isEmpty()) {
            return List.of();
        }
        Map<Long, String> whNames = new HashMap<>();
        for (InvWarehouse w : warehouseMapper.selectList(null)) {
            whNames.put(w.getId(), w.getName());
        }
        // 只取本页涉及的供应商，不再整表拉；包含各状态，保证历史单据名字不丢
        Map<Long, SupOption> supMap = supLookupService.optionMapOf(
                list.stream().map(InvOrder::getSupplierId).filter(java.util.Objects::nonNull).toList());
        Map<Long, String> matMap = new HashMap<>();
        Map<Long, String> matUnit = new HashMap<>();
        for (InvMaterial m : materialMapper.selectList(null)) {
            matMap.put(m.getId(), m.getCode() + " " + m.getName());
            matUnit.put(m.getId(), m.getUnit());
        }
        List<Long> ids = list.stream().map(InvOrder::getId).collect(Collectors.toList());
        Map<Long, List<InvOrderItem>> itemMap = new HashMap<>();
        for (InvOrderItem it : itemMapper.selectList(new LambdaQueryWrapper<InvOrderItem>()
                .in(InvOrderItem::getOrderId, ids))) {
            itemMap.computeIfAbsent(it.getOrderId(), k -> new ArrayList<>()).add(it);
        }
        return list.stream().map(o -> {
            OrderVo vo = new OrderVo();
            vo.setId(o.getId());
            vo.setOrderNo(o.getOrderNo());
            vo.setType(o.getType());
            vo.setTypeLabel(InvConstants.TYPE_IN.equals(o.getType()) ? "入库" : "出库");
            vo.setBizType(o.getBizType());
            vo.setBizTypeLabel(InvConstants.bizTypeLabel(o.getBizType()));
            vo.setWarehouseId(o.getWarehouseId());
            vo.setWarehouseName(whNames.get(o.getWarehouseId()));
            vo.setRelatedOrderId(o.getRelatedOrderId());
            vo.setSupplierId(o.getSupplierId());
            SupOption sup = o.getSupplierId() == null ? null : supMap.get(o.getSupplierId());
            vo.setSupplierName(sup == null ? null : sup.getName());
            vo.setOperatorId(o.getOperatorId());
            vo.setOccurDate(o.getOccurDate());
            vo.setStatus(o.getStatus());
            vo.setStatusLabel(InvConstants.statusLabel(o.getStatus()));
            vo.setRemark(o.getRemark());
            vo.setCreatedAt(o.getCreatedAt());

            List<OrderVo.Item> vos = new ArrayList<>();
            BigDecimal total = BigDecimal.ZERO;
            for (InvOrderItem it : itemMap.getOrDefault(o.getId(), List.of())) {
                OrderVo.Item iv = new OrderVo.Item();
                iv.setId(it.getId());
                iv.setMaterialId(it.getMaterialId());
                iv.setMaterialCode(matMap.get(it.getMaterialId()));
                iv.setMaterialName(matMap.get(it.getMaterialId()));
                iv.setUnit(matUnit.get(it.getMaterialId()));
                iv.setLocationId(it.getLocationId());
                iv.setQty(it.getQty());
                iv.setRefPrice(it.getRefPrice());
                iv.setAmount(it.getRefPrice() == null ? null : it.getRefPrice().multiply(it.getQty()));
                iv.setNote(it.getNote());
                if (iv.getAmount() != null) {
                    total = total.add(iv.getAmount());
                }
                vos.add(iv);
            }
            vo.setItems(vos);
            vo.setTotalAmount(total);
            return vo;
        }).collect(Collectors.toList());
    }
}
