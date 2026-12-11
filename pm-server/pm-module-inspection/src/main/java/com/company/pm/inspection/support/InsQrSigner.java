package com.company.pm.inspection.support;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * 二维码签名/验签。
 *
 * <pre>
 * 内容：IFM1|A|{assetId}|{hmac16}
 * 签名：HMAC-SHA256(secret, "A|" + assetId + "|" + qrVer) 取前 16 位 hex
 * </pre>
 *
 * <p><b>密钥只从 {@code app.inspection.qr-secret}（环境变量 {@code PM_QR_SECRET}）来，库里不存。</b>
 * 未配置时启动告警、取码接口拒绝服务 —— 不能用一个默认密钥上生产，那等于没有签名。
 *
 * <p>换密钥会让所有已打印标签失效，所以 {@code qr_ver} 不跟着走：签名里带的
 * {@code qr_ver} 是「设备当前版本」，旧标签的版本号对不上就自然失效，
 * 不需要额外维护黑名单。
 */
@Slf4j
@Component
public class InsQrSigner {

    /** 标签格式版本。将来换格式改这里，旧标签按「非 IFM1 开头」走 eqp_no 兜底 */
    public static final String PREFIX = "IFM1";
    /** 目标类型：A = 设备（预留分类/位置扩展） */
    public static final String TYPE_ASSET = "A";

    private final String secret;
    private final boolean enabled;

    public InsQrSigner(@Value("${app.inspection.qr-secret:}") String secret) {
        this.secret = secret == null ? "" : secret.trim();
        this.enabled = !this.secret.isEmpty();
        if (!this.enabled) {
            log.warn("app.inspection.qr-secret 未配置（环境变量 PM_QR_SECRET）：取码与扫码验签将拒绝服务");
        }
    }

    public boolean enabled() {
        return enabled;
    }

    /** 设备标签内容 */
    public String assetCode(long assetId, int qrVer) {
        return PREFIX + "|" + TYPE_ASSET + "|" + assetId + "|" + sign(TYPE_ASSET, assetId, qrVer);
    }

    /** HMAC-SHA256(secret, "type|id|ver") 的前 16 位 hex；16 位 = 64 bit，碰撞概率对本场景足够 */
    public String sign(String type, long id, int ver) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] raw = mac.doFinal((type + "|" + id + "|" + ver).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(raw).substring(0, 16);
        } catch (Exception e) {
            throw new IllegalStateException("二维码签名失败", e);
        }
    }

    /** 常量时间比较，避免按位试探 */
    public boolean verify(String type, long id, int ver, String signature) {
        if (signature == null || signature.isBlank()) {
            return false;
        }
        byte[] expected = sign(type, id, ver).getBytes(StandardCharsets.US_ASCII);
        byte[] actual = signature.trim().toLowerCase().getBytes(StandardCharsets.US_ASCII);
        return MessageDigest.isEqual(expected, actual);
    }

    /**
     * 解析签名格式。不是 {@code IFM1|} 开头、段数不对、id 非数字，一律返回 {@code null} ——
     * 调用方据此走「纯 eqp_no」的旧标签兜底，而不是直接报无效。
     */
    public Parsed parse(String code) {
        if (code == null || !code.startsWith(PREFIX + "|")) {
            return null;
        }
        String[] parts = code.split("\\|");
        if (parts.length != 4 || !TYPE_ASSET.equals(parts[1])) {
            return null;
        }
        try {
            return new Parsed(Long.parseLong(parts[2].trim()), parts[3]);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** @param assetId 设备 id；@param signature 16 位 hex */
    public record Parsed(long assetId, String signature) {
    }
}
