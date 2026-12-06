package com.company.pm.inventory.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.audit.AuditContext;
import com.company.pm.common.exception.BizException;
import com.company.pm.common.excel.ExcelHelper;
import com.company.pm.common.seq.SeqService;
import com.company.pm.common.util.JsonUtils;
import com.company.pm.inventory.constant.InvConstants;
import com.company.pm.inventory.dto.query.MaterialQuery;
import com.company.pm.inventory.dto.request.MaterialSaveRequest;
import com.company.pm.inventory.dto.vo.MaterialVo;
import com.company.pm.inventory.entity.InvCategory;
import com.company.pm.inventory.entity.InvMaterial;
import com.company.pm.inventory.entity.InvStock;
import com.company.pm.inventory.entity.InvWarehouse;
import com.company.pm.inventory.excel.MaterialExportRow;
import com.company.pm.inventory.mapper.InvCategoryMapper;
import com.company.pm.inventory.mapper.InvMaterialMapper;
import com.company.pm.inventory.mapper.InvStockMapper;
import com.company.pm.inventory.mapper.InvWarehouseMapper;
import jakarta.servlet.http.HttpServletResponse;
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

/** 物料档案 */
@Service
public class InvMaterialService {

    private final InvMaterialMapper materialMapper;
    private final InvCategoryMapper categoryMapper;
    private final InvWarehouseMapper warehouseMapper;
    private final InvStockMapper stockMapper;
    private final SeqService seqService;

    public InvMaterialService(InvMaterialMapper materialMapper, InvCategoryMapper categoryMapper,
                              InvWarehouseMapper warehouseMapper, InvStockMapper stockMapper,
                              SeqService seqService) {
        this.materialMapper = materialMapper;
        this.categoryMapper = categoryMapper;
        this.warehouseMapper = warehouseMapper;
        this.stockMapper = stockMapper;
        this.seqService = seqService;
    }

    // ---------------------------------------------------------------- 查询

    public PageResult<MaterialVo> page(MaterialQuery q) {
        LambdaQueryWrapper<InvMaterial> w = new LambdaQueryWrapper<>();
        w.eq(StringUtils.hasText(q.getKind()), InvMaterial::getKind, q.getKind())
                .eq(q.getCategoryId() != null, InvMaterial::getCategoryId, q.getCategoryId())
                .eq(q.getActive() != null, InvMaterial::getActive, q.getActive());
        if (StringUtils.hasText(q.getKeyword())) {
            String kw = q.getKeyword().trim();
            w.and(x -> x.like(InvMaterial::getCode, kw)
                    .or().like(InvMaterial::getName, kw)
                    .or().like(InvMaterial::getSpec, kw));
        }
        w.orderByAsc(InvMaterial::getCode);
        Page<InvMaterial> p = materialMapper.selectPage(q.toPage(), w);
        return PageResult.of(toVos(p.getRecords()), p.getTotal(), p.getCurrent(), p.getSize());
    }

    public MaterialVo get(Long id) {
        InvMaterial m = getEntity(id);
        return toVos(List.of(m)).get(0);
    }

    // ---------------------------------------------------------------- 导入导出

    /** 导出：按查询条件列出全部物料（不分页），转为 Excel 行 */
    public void export(MaterialQuery q, HttpServletResponse response) {
        LambdaQueryWrapper<InvMaterial> w = new LambdaQueryWrapper<>();
        w.eq(StringUtils.hasText(q.getKind()), InvMaterial::getKind, q.getKind())
                .eq(q.getCategoryId() != null, InvMaterial::getCategoryId, q.getCategoryId())
                .eq(q.getActive() != null, InvMaterial::getActive, q.getActive());
        if (StringUtils.hasText(q.getKeyword())) {
            String kw = q.getKeyword().trim();
            w.and(x -> x.like(InvMaterial::getCode, kw)
                    .or().like(InvMaterial::getName, kw)
                    .or().like(InvMaterial::getSpec, kw));
        }
        w.orderByAsc(InvMaterial::getCode);
        List<MaterialVo> list = toVos(materialMapper.selectList(w));
        List<MaterialExportRow> rows = new ArrayList<>(list.size());
        int i = 1;
        for (MaterialVo v : list) {
            MaterialExportRow r = new MaterialExportRow();
            r.setNo(i++);
            r.setCode(v.getCode());
            r.setName(v.getName());
            r.setCategoryName(v.getCategoryName());
            r.setKindLabel(v.getKindLabel());
            r.setSpec(v.getSpec());
            r.setUnit(v.getUnit());
            r.setRefPrice(v.getRefPrice() == null ? "" : v.getRefPrice().toPlainString());
            r.setMinStock(v.getMinStock() == null ? "" : v.getMinStock().toPlainString());
            r.setMaxStock(v.getMaxStock() == null ? "" : v.getMaxStock().toPlainString());
            r.setShelfLifeDays(v.getShelfLifeDays());
            r.setDefaultWarehouseName(v.getDefaultWarehouseName());
            r.setBarcode(v.getBarcode());
            r.setTotalQty(v.getTotalQty() == null ? "" : v.getTotalQty().toPlainString());
            r.setRemark(v.getRemark());
            rows.add(r);
        }
        String file = "物料档案-" + LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        ExcelHelper.write(response, file, "物料档案", MaterialExportRow.class, rows);
    }

    // ---------------------------------------------------------------- 写操作

    @Transactional
    public Long create(MaterialSaveRequest req) {
        validate(req);
        InvMaterial m = new InvMaterial();
        apply(m, req);
        if (!StringUtils.hasText(m.getCode())) {
            m.setCode(nextCode());
        }
        materialMapper.insert(m);
        AuditContext.setTargetId(m.getId());
        return m.getId();
    }

    @Transactional
    public void update(Long id, MaterialSaveRequest req) {
        InvMaterial m = getEntity(id);
        AuditContext.setBefore(JsonUtils.toJsonQuietly(m, 4000));
        AuditContext.setTargetId(id);
        validate(req);
        apply(m, req);
        materialMapper.updateById(m);
    }

    @Transactional
    public void delete(Long id) {
        InvMaterial m = getEntity(id);
        // 有库存的物料不允许删除
        Long stockCnt = stockMapper.selectCount(new LambdaQueryWrapper<InvStock>()
                .eq(InvStock::getMaterialId, id)
                .gt(InvStock::getQty, BigDecimal.ZERO));
        if (stockCnt != null && stockCnt > 0) {
            throw BizException.conflict("该物料存在库存，不能删除；请先清零库存");
        }
        AuditContext.setBefore(JsonUtils.toJsonQuietly(m, 4000));
        AuditContext.setTargetId(id);
        materialMapper.deleteById(id);
    }

    // ---------------------------------------------------------------- 内部

    private InvMaterial getEntity(Long id) {
        InvMaterial m = materialMapper.selectById(id);
        if (m == null) {
            throw BizException.notFound("物料不存在或已删除");
        }
        return m;
    }

    private void validate(MaterialSaveRequest req) {
        if (!StringUtils.hasText(req.getName())) {
            throw BizException.param("物料名称不能为空");
        }
        if (StringUtils.hasText(req.getKind()) && !isKind(req.getKind())) {
            throw BizException.param("物料类别不合法");
        }
        if (req.getMinStock() != null && req.getMinStock().compareTo(BigDecimal.ZERO) < 0) {
            throw BizException.param("安全库存不能为负数");
        }
    }

    private boolean isKind(String kind) {
        return InvConstants.KIND_PART.equals(kind) || InvConstants.KIND_MATERIAL.equals(kind)
                || InvConstants.KIND_TOOL.equals(kind) || InvConstants.KIND_CONSUMABLE.equals(kind);
    }

    private void apply(InvMaterial m, MaterialSaveRequest req) {
        if (StringUtils.hasText(req.getCode())) {
            m.setCode(req.getCode().trim());
        }
        m.setName(req.getName().trim());
        m.setCategoryId(req.getCategoryId());
        m.setKind(StringUtils.hasText(req.getKind()) ? req.getKind() : InvConstants.KIND_MATERIAL);
        m.setSpec(req.getSpec());
        m.setUnit(StringUtils.hasText(req.getUnit()) ? req.getUnit() : "件");
        m.setRefPrice(req.getRefPrice());
        m.setMinStock(req.getMinStock() == null ? BigDecimal.ZERO : req.getMinStock());
        m.setMaxStock(req.getMaxStock());
        m.setShelfLifeDays(req.getShelfLifeDays());
        m.setDefaultWarehouseId(req.getDefaultWarehouseId());
        m.setBarcode(req.getBarcode());
        m.setRemark(req.getRemark());
        m.setActive(req.getActive() == null ? 1 : req.getActive());
    }

    /** 物料编码：MTL-0001，跨日不重置（按年递增更稳妥，用固定 1 月 1 日归零） */
    private String nextCode() {
        long seq = seqService.next("inv_material_code", LocalDate.of(2020, 1, 1));
        return String.format("MTL-%04d", seq);
    }

    private List<MaterialVo> toVos(List<InvMaterial> list) {
        if (list.isEmpty()) {
            return List.of();
        }
        // 分类名
        Map<Long, String> catNames = new HashMap<>();
        for (InvCategory c : categoryMapper.selectList(null)) {
            catNames.put(c.getId(), c.getName());
        }
        Map<Long, String> whNames = new HashMap<>();
        for (InvWarehouse w : warehouseMapper.selectList(null)) {
            whNames.put(w.getId(), w.getName());
        }
        // 库存汇总
        List<Long> ids = list.stream().map(InvMaterial::getId).collect(Collectors.toList());
        Map<Long, BigDecimal> qtyMap = new HashMap<>();
        for (InvStock s : stockMapper.selectList(new LambdaQueryWrapper<InvStock>()
                .in(InvStock::getMaterialId, ids))) {
            BigDecimal cur = qtyMap.getOrDefault(s.getMaterialId(), BigDecimal.ZERO);
            qtyMap.put(s.getMaterialId(), cur.add(s.getQty() == null ? BigDecimal.ZERO : s.getQty()));
        }
        return list.stream().map(m -> {
            MaterialVo vo = new MaterialVo();
            vo.setId(m.getId());
            vo.setCode(m.getCode());
            vo.setName(m.getName());
            vo.setCategoryId(m.getCategoryId());
            vo.setCategoryName(catNames.get(m.getCategoryId()));
            vo.setKind(m.getKind());
            vo.setKindLabel(InvConstants.kindLabel(m.getKind()));
            vo.setSpec(m.getSpec());
            vo.setUnit(m.getUnit());
            vo.setRefPrice(m.getRefPrice());
            vo.setMinStock(m.getMinStock());
            vo.setMaxStock(m.getMaxStock());
            vo.setShelfLifeDays(m.getShelfLifeDays());
            vo.setDefaultWarehouseId(m.getDefaultWarehouseId());
            vo.setDefaultWarehouseName(whNames.get(m.getDefaultWarehouseId()));
            vo.setBarcode(m.getBarcode());
            vo.setRemark(m.getRemark());
            vo.setActive(m.getActive());
            BigDecimal qty = qtyMap.getOrDefault(m.getId(), BigDecimal.ZERO);
            vo.setTotalQty(qty);
            vo.setLowStock(m.getMinStock() != null && qty.compareTo(m.getMinStock()) <= 0);
            vo.setCreatedAt(m.getCreatedAt());
            return vo;
        }).collect(Collectors.toList());
    }
}
