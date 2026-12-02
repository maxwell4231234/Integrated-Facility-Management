package com.company.pm.equipment.service;

import com.company.pm.common.excel.ExcelHelper;
import com.company.pm.common.excel.IndexedRow;
import com.company.pm.equipment.constant.EqpConstants;
import com.company.pm.equipment.dto.request.AssetSaveRequest;
import com.company.pm.equipment.dto.request.StatusChangeRequest;
import com.company.pm.equipment.dto.vo.AssetImportResultVo;
import com.company.pm.equipment.entity.EqpAsset;
import com.company.pm.equipment.entity.EqpCategory;
import com.company.pm.equipment.excel.AssetExportRow;
import com.company.pm.equipment.excel.AssetImportRow;
import com.company.pm.equipment.mapper.EqpAssetMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * 设备台账导入：按「设备编号」判重。
 * 不勾覆盖则跳过已有编号；勾了则用表格内容更新该设备（技术参数不动）。
 * 一行失败不影响其它行，错误明细带回前端。
 */
@Service
public class EqpImportService {

    private static final Logger log = LoggerFactory.getLogger(EqpImportService.class);
    private static final DateTimeFormatter[] DATE_PATTERNS = {
            DateTimeFormatter.ofPattern("yyyy-MM-dd"),
            DateTimeFormatter.ofPattern("yyyy/M/d"),
            DateTimeFormatter.ofPattern("yyyy.MM.dd"),
            DateTimeFormatter.ofPattern("yyyyMMdd")
    };

    private final EqpAssetService assetService;
    private final EqpAssetMapper assetMapper;
    private final EqpCategoryService categoryService;
    private final EqpLocationService locationService;

    public EqpImportService(EqpAssetService assetService, EqpAssetMapper assetMapper,
                            EqpCategoryService categoryService, EqpLocationService locationService) {
        this.assetService = assetService;
        this.assetMapper = assetMapper;
        this.categoryService = categoryService;
        this.locationService = locationService;
    }

    /** 模板：表头 + 两行示例，示例行写清楚「分类 / 位置」怎么填 */
    public void template(HttpServletResponse response) {
        List<AssetExportRow> rows = new ArrayList<>();
        AssetExportRow r1 = new AssetExportRow();
        r1.setNo(1);
        r1.setEqpNo("（留空自动生成）");
        r1.setName("1# 离心式冷水机组");
        r1.setCategoryName("离心式冷水机组");
        r1.setSystemLabel("暖通空调");
        r1.setLocationPath("A 栋 / B1 / 冷冻机房");
        r1.setBrand("约克");
        r1.setModel("YK-800");
        r1.setSerialNo("SN2023001");
        r1.setPower("450kW");
        r1.setKeeper("暖通班组");
        r1.setVendor("约克（中国）");
        r1.setInstallDate("2023-06-01");
        r1.setWarrantyEnd("2026-06-01");
        r1.setStatusLabel("在用");
        r1.setCritical("A");
        r1.setRemark("示例行，导入前请删除");
        rows.add(r1);
        ExcelHelper.write(response, "设备台账导入模板", "设备台账", AssetExportRow.class, rows);
    }

    public AssetImportResultVo importAssets(MultipartFile file, boolean overwrite) {
        List<IndexedRow<AssetImportRow>> rows = ExcelHelper.read(file, AssetImportRow.class);
        AssetImportResultVo result = new AssetImportResultVo();
        for (IndexedRow<AssetImportRow> ir : rows) {
            AssetImportRow r = ir.getData();
            if (r == null || !StringUtils.hasText(r.getName())) {
                continue;
            }
            result.setTotal(result.getTotal() + 1);
            int rowNo = ir.getRowNo();
            try {
                importOne(r, overwrite, result, rowNo);
            } catch (Exception e) {
                log.warn("导入设备第 {} 行失败: {}", rowNo, e.getMessage());
                result.addError(rowNo, "整行", e.getMessage() == null ? "导入失败" : e.getMessage());
            }
        }
        return result;
    }

    private void importOne(AssetImportRow r, boolean overwrite, AssetImportResultVo result, int rowNo) {
        String eqpNo = trim(r.getEqpNo());
        // 模板里的提示文字不算编号
        if (eqpNo != null && eqpNo.startsWith("（")) {
            eqpNo = null;
        }

        EqpCategory cat = categoryService.resolve(r.getCategoryName());
        if (cat == null) {
            result.addError(rowNo, "设备分类", "分类「" + trim(r.getCategoryName()) + "」不存在，请先在分类树里建好");
            return;
        }
        Long locationId = locationService.resolveByPathOrName(r.getLocationPath());
        if (locationId == null) {
            result.addError(rowNo, "位置", "位置「" + trim(r.getLocationPath()) + "」匹配不到，请填位置全路径或末级名称");
            return;
        }

        AssetSaveRequest req = new AssetSaveRequest();
        req.setEqpNo(eqpNo);
        req.setName(r.getName().trim());
        req.setCategoryId(cat.getId());
        req.setSystem(StringUtils.hasText(r.getSystemLabel())
                ? normalizeSystem(r.getSystemLabel(), cat.getSystem()) : cat.getSystem());
        req.setLocationId(locationId);
        req.setInstallPlace(trim(r.getInstallPlace()));
        req.setBrand(trim(r.getBrand()));
        req.setModel(trim(r.getModel()));
        req.setSerialNo(trim(r.getSerialNo()));
        req.setPower(trim(r.getPower()));
        req.setKeeper(trim(r.getKeeper()));
        req.setVendor(trim(r.getVendor()));
        req.setInstallDate(parseDate(r.getInstallDate()));
        req.setWarrantyEnd(parseDate(r.getWarrantyEnd()));
        req.setCritical(StringUtils.hasText(r.getCritical()) ? r.getCritical().trim().toUpperCase() : "B");
        req.setRemark(trim(r.getRemark()));
        req.setReason("Excel 导入");
        String status = parseStatus(r.getStatusLabel());
        req.setStatus(EqpConstants.STATUS_SCRAPPED.equals(status) ? null : status);

        EqpAsset exist = eqpNo == null ? null : assetMapper.selectOne(new LambdaQueryWrapper<EqpAsset>()
                .eq(EqpAsset::getEqpNo, eqpNo).last("LIMIT 1"));
        if (exist != null) {
            if (!overwrite) {
                result.setSkipped(result.getSkipped() + 1);
                return;
            }
            assetService.update(exist.getId(), req);
            result.setUpdated(result.getUpdated() + 1);
        } else {
            Long id = assetService.create(req);
            result.setCreated(result.getCreated() + 1);
            if (EqpConstants.STATUS_SCRAPPED.equals(status)) {
                StatusChangeRequest sc = new StatusChangeRequest();
                sc.setStatus(EqpConstants.STATUS_SCRAPPED);
                sc.setReason("导入时标记为报废");
                assetService.changeStatus(id, sc);
            }
        }
    }

    private String parseStatus(String label) {
        if (!StringUtils.hasText(label)) {
            return EqpConstants.STATUS_IN_USE;
        }
        String t = label.trim();
        for (var e : EqpConstants.STATUSES.entrySet()) {
            if (e.getValue().equals(t) || e.getKey().equalsIgnoreCase(t)) {
                return e.getKey();
            }
        }
        if (t.contains("报废")) {
            return EqpConstants.STATUS_SCRAPPED;
        }
        if (t.contains("维修")) {
            return EqpConstants.STATUS_REPAIR;
        }
        if (t.contains("停用")) {
            return EqpConstants.STATUS_STOPPED;
        }
        if (t.contains("闲置")) {
            return EqpConstants.STATUS_IDLE;
        }
        if (t.contains("库")) {
            return EqpConstants.STATUS_STOCK;
        }
        return EqpConstants.STATUS_IN_USE;
    }

    private String normalizeSystem(String text, String fallback) {
        String code = com.company.pm.maintenance.constant.MntConstants.normalizeSystem(text);
        return StringUtils.hasText(code) && !"OTHER".equals(code) ? code : fallback;
    }

    private LocalDate parseDate(String text) {
        if (!StringUtils.hasText(text)) {
            return null;
        }
        String t = text.trim();
        for (DateTimeFormatter f : DATE_PATTERNS) {
            try {
                return LocalDate.parse(t, f);
            } catch (Exception ignored) {
                // 换下一个格式
            }
        }
        return null;
    }

    private String trim(String s) {
        return StringUtils.hasText(s) ? s.trim() : null;
    }
}
