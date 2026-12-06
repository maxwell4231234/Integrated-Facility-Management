package com.company.pm.inventory.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.excel.ExcelHelper;
import com.company.pm.common.excel.IndexedRow;
import com.company.pm.inventory.constant.InvConstants;
import com.company.pm.inventory.dto.request.MaterialSaveRequest;
import com.company.pm.inventory.dto.vo.MaterialImportResultVo;
import com.company.pm.inventory.entity.InvCategory;
import com.company.pm.inventory.entity.InvMaterial;
import com.company.pm.inventory.entity.InvWarehouse;
import com.company.pm.inventory.excel.MaterialExportRow;
import com.company.pm.inventory.excel.MaterialImportRow;
import com.company.pm.inventory.mapper.InvMaterialMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * 物料档案导入：按「物料编号」判重。
 * 不勾覆盖则跳过已有编号；勾了则用表格内容更新该物料。
 * 一行失败不影响其它行，错误明细带回前端。
 */
@Service
public class InvImportService {

    private static final Logger log = LoggerFactory.getLogger(InvImportService.class);

    private final InvMaterialService materialService;
    private final InvMaterialMapper materialMapper;
    private final InvCategoryService categoryService;
    private final InvWarehouseService warehouseService;

    public InvImportService(InvMaterialService materialService, InvMaterialMapper materialMapper,
                            InvCategoryService categoryService, InvWarehouseService warehouseService) {
        this.materialService = materialService;
        this.materialMapper = materialMapper;
        this.categoryService = categoryService;
        this.warehouseService = warehouseService;
    }

    /** 模板：表头 + 一行示例，示例行写清楚「分类 / 类别 / 库房」怎么填 */
    public void template(HttpServletResponse response) {
        List<MaterialExportRow> rows = new ArrayList<>();
        MaterialExportRow r1 = new MaterialExportRow();
        r1.setNo(1);
        r1.setCode("（留空自动生成）");
        r1.setName("空调滤网 M6");
        r1.setCategoryName("暖通配件");
        r1.setKindLabel("备件");
        r1.setSpec("592×592×46mm");
        r1.setUnit("片");
        r1.setRefPrice("85.00");
        r1.setMinStock("20");
        r1.setMaxStock("200");
        r1.setShelfLifeDays(null);
        r1.setDefaultWarehouseName("1 号备件库");
        r1.setBarcode("");
        r1.setTotalQty("");
        r1.setRemark("示例行，导入前请删除");
        rows.add(r1);
        ExcelHelper.write(response, "物料档案导入模板", "物料档案", MaterialExportRow.class, rows);
    }

    public MaterialImportResultVo importMaterials(MultipartFile file, boolean overwrite) {
        List<IndexedRow<MaterialImportRow>> rows = ExcelHelper.read(file, MaterialImportRow.class);
        MaterialImportResultVo result = new MaterialImportResultVo();
        for (IndexedRow<MaterialImportRow> ir : rows) {
            MaterialImportRow r = ir.getData();
            if (r == null || !StringUtils.hasText(r.getName())) {
                continue;
            }
            result.setTotal(result.getTotal() + 1);
            int rowNo = ir.getRowNo();
            try {
                importOne(r, overwrite, result, rowNo);
            } catch (Exception e) {
                log.warn("导入物料第 {} 行失败: {}", rowNo, e.getMessage());
                result.addError(rowNo, "整行", e.getMessage() == null ? "导入失败" : e.getMessage());
            }
        }
        return result;
    }

    private void importOne(MaterialImportRow r, boolean overwrite, MaterialImportResultVo result, int rowNo) {
        String code = trim(r.getCode());
        // 模板里的提示文字不算编号
        if (code != null && code.startsWith("（")) {
            code = null;
        }

        InvCategory cat = categoryService.resolveByName(r.getCategoryName());
        if (cat == null && StringUtils.hasText(r.getCategoryName())) {
            result.addError(rowNo, "分类", "分类「" + trim(r.getCategoryName()) + "」不存在，请先在分类里建好");
            return;
        }

        Long warehouseId = null;
        if (StringUtils.hasText(r.getDefaultWarehouseName())) {
            InvWarehouse wh = warehouseService.resolveByName(r.getDefaultWarehouseName());
            if (wh == null) {
                result.addError(rowNo, "默认库房", "库房「" + trim(r.getDefaultWarehouseName()) + "」不存在");
                return;
            }
            warehouseId = wh.getId();
        }

        MaterialSaveRequest req = new MaterialSaveRequest();
        req.setCode(code);
        req.setName(r.getName().trim());
        req.setCategoryId(cat == null ? null : cat.getId());
        req.setKind(parseKind(r.getKindLabel()));
        req.setSpec(trim(r.getSpec()));
        req.setUnit(trim(r.getUnit()));
        req.setRefPrice(parseDecimal(r.getRefPrice()));
        req.setMinStock(parseDecimal(r.getMinStock()));
        req.setMaxStock(parseDecimal(r.getMaxStock()));
        req.setShelfLifeDays(parseInt(r.getShelfLifeDays()));
        req.setDefaultWarehouseId(warehouseId);
        req.setBarcode(trim(r.getBarcode()));
        req.setRemark(trim(r.getRemark()));
        req.setActive(1);

        InvMaterial exist = code == null ? null : materialMapper.selectOne(new LambdaQueryWrapper<InvMaterial>()
                .eq(InvMaterial::getCode, code).last("LIMIT 1"));
        if (exist != null) {
            if (!overwrite) {
                result.setSkipped(result.getSkipped() + 1);
                return;
            }
            materialService.update(exist.getId(), req);
            result.setUpdated(result.getUpdated() + 1);
        } else {
            materialService.create(req);
            result.setCreated(result.getCreated() + 1);
        }
    }

    private String parseKind(String label) {
        if (!StringUtils.hasText(label)) {
            return InvConstants.KIND_MATERIAL;
        }
        String t = label.trim();
        if (InvConstants.KIND_PART.equalsIgnoreCase(t) || t.contains("备件")) {
            return InvConstants.KIND_PART;
        }
        if (InvConstants.KIND_TOOL.equalsIgnoreCase(t) || t.contains("工具")) {
            return InvConstants.KIND_TOOL;
        }
        if (InvConstants.KIND_CONSUMABLE.equalsIgnoreCase(t) || t.contains("耗材")) {
            return InvConstants.KIND_CONSUMABLE;
        }
        if (InvConstants.KIND_MATERIAL.equalsIgnoreCase(t) || t.contains("物料")) {
            return InvConstants.KIND_MATERIAL;
        }
        return InvConstants.KIND_MATERIAL;
    }

    private BigDecimal parseDecimal(String text) {
        if (!StringUtils.hasText(text)) {
            return null;
        }
        String t = text.trim();
        try {
            return new BigDecimal(t);
        } catch (Exception e) {
            return null;
        }
    }

    private Integer parseInt(String text) {
        if (!StringUtils.hasText(text)) {
            return null;
        }
        String t = text.trim();
        try {
            return Integer.parseInt(t);
        } catch (Exception e) {
            return null;
        }
    }

    private String trim(String s) {
        return StringUtils.hasText(s) ? s.trim() : null;
    }
}
