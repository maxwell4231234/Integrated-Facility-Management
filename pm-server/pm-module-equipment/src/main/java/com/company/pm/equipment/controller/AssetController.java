package com.company.pm.equipment.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequireManagePassword;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.api.R;
import com.company.pm.equipment.constant.EqpConstants;
import com.company.pm.equipment.dto.query.AssetQuery;
import com.company.pm.equipment.dto.request.AssetSaveRequest;
import com.company.pm.equipment.dto.request.DeriveRequest;
import com.company.pm.equipment.dto.request.MoveRequest;
import com.company.pm.equipment.dto.request.StatusChangeRequest;
import com.company.pm.equipment.dto.vo.AssetDetailVo;
import com.company.pm.equipment.dto.vo.AssetImportResultVo;
import com.company.pm.equipment.dto.vo.AssetStatsVo;
import com.company.pm.equipment.dto.vo.AssetVo;
import com.company.pm.equipment.dto.vo.DeriveResultVo;
import com.company.pm.equipment.service.EqpAssetService;
import com.company.pm.equipment.service.EqpDeriveService;
import com.company.pm.equipment.service.EqpImportService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * 设备台账：列表 / 详情 / 建档 / 改档 / 状态变更 / 调拨 / 统计 / 导入导出 / 反推。
 */
@RestController("eqpAssetController")
@RequestMapping("/api/equipment/assets")
public class AssetController {

    private final EqpAssetService assetService;
    private final EqpImportService importService;
    private final EqpDeriveService deriveService;

    public AssetController(EqpAssetService assetService, EqpImportService importService,
                           EqpDeriveService deriveService) {
        this.assetService = assetService;
        this.importService = importService;
        this.deriveService = deriveService;
    }

    @GetMapping
    @RequirePermission(module = EqpConstants.MODULE, action = "view")
    public R<PageResult<AssetVo>> page(AssetQuery query) {
        return R.ok(assetService.page(query));
    }

    /** 维保项目里选设备用 */
    @GetMapping("/options")
    @RequirePermission(module = EqpConstants.MODULE, action = "view")
    public R<List<Map<String, Object>>> options(@RequestParam(required = false) String keyword) {
        return R.ok(assetService.options(keyword));
    }

    @GetMapping("/stats")
    @RequirePermission(module = EqpConstants.MODULE, action = "view")
    public R<AssetStatsVo> stats() {
        return R.ok(assetService.stats());
    }

    @GetMapping("/export")
    @RequirePermission(module = EqpConstants.MODULE, action = "export")
    @AuditLog(module = EqpConstants.MODULE, action = "export", target = "eqp_asset")
    public void export(AssetQuery query, HttpServletResponse response) {
        assetService.export(query, response);
    }

    @GetMapping("/template")
    @RequirePermission(module = EqpConstants.MODULE, action = "import")
    @AuditLog(module = EqpConstants.MODULE, action = "download_template", target = "eqp_asset")
    public void template(HttpServletResponse response) {
        importService.template(response);
    }

    @PostMapping("/import")
    @RequireManagePassword
    @RequirePermission(module = EqpConstants.MODULE, action = "import")
    @AuditLog(module = EqpConstants.MODULE, action = "import", target = "eqp_asset")
    public R<AssetImportResultVo> importAssets(@RequestParam("file") MultipartFile file,
                                               @RequestParam(defaultValue = "false") boolean overwrite) {
        return R.ok(importService.importAssets(file, overwrite));
    }

    /** 从现有维保项目反推设备；dryRun=true 只出清单不落库 */
    @PostMapping("/derive")
    @RequireManagePassword
    @RequirePermission(module = EqpConstants.MODULE, action = "manage")
    @AuditLog(module = EqpConstants.MODULE, action = "derive", target = "eqp_asset")
    public R<DeriveResultVo> derive(@RequestBody(required = false) DeriveRequest req) {
        DeriveRequest r = req == null ? new DeriveRequest() : req;
        boolean dryRun = r.getDryRun() == null || r.getDryRun();
        boolean onlyUnlinked = r.getOnlyUnlinked() == null || r.getOnlyUnlinked();
        return R.ok(deriveService.derive(dryRun, onlyUnlinked));
    }

    /** 二维码标签打印后回写打印时间 */
    @PostMapping("/qr-printed")
    @RequirePermission(module = EqpConstants.MODULE, action = "manage")
    public R<Void> qrPrinted(@RequestBody List<Long> ids) {
        assetService.markQrPrinted(ids);
        return R.ok();
    }

    @GetMapping("/{id}")
    @RequirePermission(module = EqpConstants.MODULE, action = "view")
    public R<AssetDetailVo> detail(@PathVariable Long id) {
        return R.ok(assetService.detail(id));
    }

    @PostMapping
    @RequireManagePassword
    @RequirePermission(module = EqpConstants.MODULE, action = "manage")
    @AuditLog(module = EqpConstants.MODULE, action = "create", target = "eqp_asset")
    public R<Long> create(@Valid @RequestBody AssetSaveRequest req) {
        req.setId(null);
        return R.ok(assetService.create(req));
    }

    @PutMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = EqpConstants.MODULE, action = "manage")
    @AuditLog(module = EqpConstants.MODULE, action = "update", target = "eqp_asset")
    public R<Void> update(@PathVariable Long id, @Valid @RequestBody AssetSaveRequest req) {
        assetService.update(id, req);
        return R.ok();
    }

    /** 状态变更：维修中 / 停用 / 闲置 / 在用 / 报废，原因必填 */
    @PutMapping("/{id}/status")
    @RequireManagePassword
    @RequirePermission(module = EqpConstants.MODULE, action = "manage")
    @AuditLog(module = EqpConstants.MODULE, action = "change_status", target = "eqp_asset")
    public R<Map<String, Object>> changeStatus(@PathVariable Long id,
                                               @Valid @RequestBody StatusChangeRequest req) {
        return R.ok(assetService.changeStatus(id, req));
    }

    /** 位置调拨：换位置但编号不变 */
    @PutMapping("/{id}/move")
    @RequireManagePassword
    @RequirePermission(module = EqpConstants.MODULE, action = "manage")
    @AuditLog(module = EqpConstants.MODULE, action = "move", target = "eqp_asset")
    public R<Void> move(@PathVariable Long id, @Valid @RequestBody MoveRequest req) {
        assetService.move(id, req);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @RequireManagePassword
    @RequirePermission(module = EqpConstants.MODULE, action = "manage")
    @AuditLog(module = EqpConstants.MODULE, action = "delete", target = "eqp_asset")
    public R<Void> delete(@PathVariable Long id) {
        assetService.delete(id);
        return R.ok();
    }
}
