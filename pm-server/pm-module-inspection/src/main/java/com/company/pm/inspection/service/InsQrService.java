package com.company.pm.inspection.service;

import com.company.pm.common.exception.BizException;
import com.company.pm.equipment.constant.EqpConstants;
import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.dto.vo.InsQrCodeVo;
import com.company.pm.inspection.dto.vo.InsQrResolvedVo;
import com.company.pm.inspection.support.InsQrSigner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 二维码取码、验签与重生成。
 *
 * <p>签名口径见 {@link InsQrSigner}。这里的职责是「把签名和设备台账对起来」：
 * <ol>
 *   <li>取码：设备必须在用，签名带当前 {@code qr_ver}</li>
 *   <li>扫码：<b>先验签、再判状态</b> —— 顺序反了的话，篡改过的停用设备标签会返回「设备停用」
 *       而不是「标签无效」，看起来像正常提示</li>
 *   <li>兼容旧标签：不以 {@code IFM1|} 开头的，先按 {@code eqp_no} 查，再按 id 查</li>
 * </ol>
 */
@Service
public class InsQrService {

    private final InsQrSigner signer;
    private final JdbcTemplate jdbcTemplate;

    public InsQrService(InsQrSigner signer, JdbcTemplate jdbcTemplate) {
        this.signer = signer;
        this.jdbcTemplate = jdbcTemplate;
    }

    /** 单台取码 */
    public InsQrCodeVo codeOf(Long assetId) {
        requireSigner();
        AssetRow a = byId(assetId);
        if (a == null) {
            throw new BizException(InsConstants.ERR_TARGET_INACTIVE, "设备不存在：" + assetId);
        }
        if (!a.usable()) {
            throw new BizException(InsConstants.ERR_TARGET_INACTIVE,
                    "设备「" + a.name() + "」已" + EqpConstants.statusLabel(a.status()) + "，不能打印点检码");
        }
        return toVo(a);
    }

    /** 批量取码（打印）：不可用的设备跳过，不让一次批量因为一台报废设备整体失败 */
    public List<InsQrCodeVo> batch(List<Long> assetIds) {
        requireSigner();
        if (assetIds == null || assetIds.isEmpty()) {
            return List.of();
        }
        List<Long> ids = assetIds.stream().filter(java.util.Objects::nonNull).distinct().toList();
        String in = ids.stream().map(x -> "?").collect(Collectors.joining(","));
        List<InsQrCodeVo> out = new ArrayList<>();
        for (Map<String, Object> r : jdbcTemplate.queryForList(
                "SELECT id, eqp_no, name, status, active, qr_ver, category_id FROM eqp_asset"
                        + " WHERE deleted = 0 AND id IN (" + in + ") ORDER BY id", ids.toArray())) {
            AssetRow a = row(r);
            if (a.usable()) {
                out.add(toVo(a));
            }
        }
        return out;
    }

    /**
     * 扫码解析：返回设备，移动端再据此取当天可执行任务。
     *
     * @param raw 扫到的原始字符串
     */
    public InsQrResolvedVo resolve(String raw) {
        if (!StringUtils.hasText(raw)) {
            throw qrBad("二维码内容为空");
        }
        String code = raw.trim();

        if (code.startsWith(InsQrSigner.PREFIX + "|")) {
            if (!signer.enabled()) {
                throw qrBad("二维码签名未启用（未配置密钥），无法校验此标签");
            }
            InsQrSigner.Parsed parsed = signer.parse(code);
            if (parsed == null) {
                throw qrBad("二维码格式不正确");
            }
            AssetRow a = byId(parsed.assetId());
            if (a == null) {
                throw qrBad("二维码指向的设备不存在");
            }
            // 先验签：qr_ver 变过 / 内容被改过，都落到这里
            if (!signer.verify(InsQrSigner.TYPE_ASSET, a.id(), a.qrVer(), parsed.signature())) {
                throw qrBad("二维码已失效：签名不匹配（可能是重新生成前的旧标签，或内容被改动）");
            }
            requireUsable(a);
            return toResolved(a, "SIGNED");
        }

        // 旧标签兼容：纯 eqp_no，查不到再按 id
        AssetRow a = byEqpNo(code);
        String via = "EQP_NO";
        if (a == null) {
            Long id = tryParseLong(code);
            if (id != null) {
                a = byId(id);
                via = "ID";
            }
        }
        if (a == null) {
            throw qrBad("二维码无效：不是本系统标签，也查不到对应设备");
        }
        requireUsable(a);
        return toResolved(a, via);
    }

    /**
     * 重新生成二维码：{@code qr_ver + 1}，旧标签立即失效（断言 20 的延续）。
     * 只改版本号，不动别的字段 —— 标签丢了/贴错了才用，不要把设备台账整体保存一遍。
     */
    @Transactional
    public int regenerate(Long assetId) {
        AssetRow a = byId(assetId);
        if (a == null) {
            throw new BizException(InsConstants.ERR_TARGET_INACTIVE, "设备不存在：" + assetId);
        }
        jdbcTemplate.update(
                "UPDATE eqp_asset SET qr_ver = COALESCE(qr_ver, 1) + 1, updated_at = ?"
                        + " WHERE id = ? AND deleted = 0", LocalDateTime.now(), assetId);
        return a.qrVer() + 1;
    }

    // ---------------------------------------------------------------- 内部

    private record AssetRow(Long id, String eqpNo, String name, String status, int active,
                            int qrVer, Long categoryId) {
        boolean usable() {
            return active == 1 && EqpConstants.STATUS_IN_USE.equals(status);
        }
    }

    private AssetRow byId(Long id) {
        if (id == null) {
            return null;
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, eqp_no, name, status, active, qr_ver, category_id FROM eqp_asset"
                        + " WHERE deleted = 0 AND id = ?", id);
        return rows.isEmpty() ? null : row(rows.get(0));
    }

    private AssetRow byEqpNo(String eqpNo) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, eqp_no, name, status, active, qr_ver, category_id FROM eqp_asset"
                        + " WHERE deleted = 0 AND eqp_no = ?", eqpNo);
        return rows.isEmpty() ? null : row(rows.get(0));
    }

    private static AssetRow row(Map<String, Object> r) {
        Object qr = r.get("qr_ver");
        Object cat = r.get("category_id");
        return new AssetRow(
                ((Number) r.get("id")).longValue(),
                (String) r.get("eqp_no"),
                (String) r.get("name"),
                (String) r.get("status"),
                r.get("active") == null ? 0 : ((Number) r.get("active")).intValue(),
                qr == null ? 1 : ((Number) qr).intValue(),
                cat == null ? null : ((Number) cat).longValue());
    }

    private InsQrCodeVo toVo(AssetRow a) {
        InsQrCodeVo v = new InsQrCodeVo();
        v.setAssetId(a.id());
        v.setEqpNo(a.eqpNo());
        v.setName(a.name());
        v.setQrVer(a.qrVer());
        v.setCode(signer.assetCode(a.id(), a.qrVer()));
        return v;
    }

    private InsQrResolvedVo toResolved(AssetRow a, String via) {
        InsQrResolvedVo v = new InsQrResolvedVo();
        v.setAssetId(a.id());
        v.setEqpNo(a.eqpNo());
        v.setName(a.name());
        v.setCategoryId(a.categoryId());
        v.setStatus(a.status());
        v.setStatusLabel(EqpConstants.statusLabel(a.status()));
        v.setVia(via);
        return v;
    }

    private void requireUsable(AssetRow a) {
        if (!a.usable()) {
            throw new BizException(InsConstants.ERR_TARGET_INACTIVE,
                    "设备「" + a.name() + "」已" + EqpConstants.statusLabel(a.status()) + "，不能点检");
        }
    }

    private void requireSigner() {
        if (!signer.enabled()) {
            throw qrBad("二维码签名未启用：未配置 app.inspection.qr-secret（PM_QR_SECRET）");
        }
    }

    private static BizException qrBad(String msg) {
        return new BizException(InsConstants.ERR_QR_INVALID, msg);
    }

    private static Long tryParseLong(String s) {
        try {
            return Long.valueOf(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
