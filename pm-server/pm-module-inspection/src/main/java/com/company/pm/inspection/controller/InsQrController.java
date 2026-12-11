package com.company.pm.inspection.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.dto.vo.InsQrCodeVo;
import com.company.pm.inspection.dto.vo.InsQrResolvedVo;
import com.company.pm.inspection.service.InsQrService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 点检二维码：取码 / 批量打印 / 扫码解析 / 重生成。
 *
 * <p>权限分档：
 * <ul>
 *   <li>取码、扫码 → {@code view}（点检员扫码是最基础的动线，不该卡权限）</li>
 *   <li>重生成 → {@code audit} + 审计日志 —— 它会让现场已贴的标签立刻失效，
 *       属于「必须能追到人」的动作</li>
 * </ul>
 */
@RestController("insQrController")
@RequestMapping("/api/inspection/qr")
public class InsQrController {

    private final InsQrService qrService;

    public InsQrController(InsQrService qrService) {
        this.qrService = qrService;
    }

    /** 单台取码（设备详情页「打印二维码」） */
    @GetMapping("/asset/{assetId}")
    @RequirePermission(module = InsConstants.MODULE, action = "view")
    public R<InsQrCodeVo> codeOf(@PathVariable Long assetId) {
        return R.ok(qrService.codeOf(assetId));
    }

    /** 批量取码（勾选多台一次打印）；不可用设备自动跳过，不回整体失败 */
    @PostMapping("/batch")
    @RequirePermission(module = InsConstants.MODULE, action = "view")
    public R<List<InsQrCodeVo>> batch(@RequestBody List<Long> assetIds) {
        return R.ok(qrService.batch(assetIds));
    }

    /**
     * 扫码解析：移动端扫到码后调这里换设备信息，再取当天任务。
     * 签名不匹配一律 13010（不区分「旧标签」还是「被篡改」，避免成为探测手段）。
     */
    @GetMapping("/scan")
    @RequirePermission(module = InsConstants.MODULE, action = "view")
    public R<InsQrResolvedVo> scan(@RequestParam String code) {
        return R.ok(qrService.resolve(code));
    }

    /** 重生成：qr_ver + 1，旧标签立即失效 */
    @PostMapping("/asset/{assetId}/regenerate")
    @RequirePermission(module = InsConstants.MODULE, action = "audit")
    @AuditLog(module = InsConstants.MODULE, action = "regenerate", target = "eqp_asset")
    public R<Map<String, Object>> regenerate(@PathVariable Long assetId) {
        int ver = qrService.regenerate(assetId);
        return R.ok(Map.of("assetId", assetId, "qrVer", ver));
    }
}
