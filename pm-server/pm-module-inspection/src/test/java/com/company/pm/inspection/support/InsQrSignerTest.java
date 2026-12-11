package com.company.pm.inspection.support;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 二维码签名与解析。这里锁定三件现场一定会踩的事：
 * <ol>
 *   <li>改 1 位签名必须被拒（断言 20）—— 否则手写一张标签就能点检</li>
 *   <li>{@code qr_ver} 变了旧标签必须失效 —— 否则「重新生成」不解决标签丢失后被冒用的问题</li>
 *   <li>非 {@code IFM1|} 开头必须 {@code parse} 返回 null —— 旧纯 {@code eqp_no} 标签要能走兜底，
 *       不能被当成「格式错误」直接打死</li>
 * </ol>
 */
class InsQrSignerTest {

    private static final String SECRET = "test-secret";

    private final InsQrSigner signer = new InsQrSigner(SECRET);

    @Test
    @DisplayName("固定向量：A|123|1 → 642386f1b7c3f6fd（算法改了必须显式改这条）")
    void knownVector() {
        assertEquals("642386f1b7c3f6fd", signer.sign(InsQrSigner.TYPE_ASSET, 123, 1));
    }

    @Test
    @DisplayName("标签格式：IFM1|A|{id}|{16 位 hex}")
    void codeFormat() {
        String code = signer.assetCode(123, 1);
        String[] parts = code.split("\\|");
        assertEquals(4, parts.length);
        assertEquals("IFM1", parts[0]);
        assertEquals("A", parts[1]);
        assertEquals("123", parts[2]);
        assertEquals(16, parts[3].length());
        assertTrue(parts[3].matches("[0-9a-f]{16}"));
    }

    @Test
    @DisplayName("断言 20：签名改 1 位就验不过")
    void tamperedSignatureRejected() {
        InsQrSigner.Parsed p = signer.parse(signer.assetCode(123, 1));
        assertNotNull(p);
        assertTrue(signer.verify(InsQrSigner.TYPE_ASSET, 123, 1, p.signature()));

        // 逐位翻转，每一位都必须被拒（不是只有首位敏感）
        for (int i = 0; i < p.signature().length(); i++) {
            char old = p.signature().charAt(i);
            char flipped = old == '0' ? '1' : '0';
            String bad = p.signature().substring(0, i) + flipped + p.signature().substring(i + 1);
            assertFalse(signer.verify(InsQrSigner.TYPE_ASSET, 123, 1, bad),
                    "第 " + i + " 位被改却验过了：" + bad);
        }
    }

    @Test
    @DisplayName("qr_ver +1 后旧标签失效（重新生成二维码的意义）")
    void oldVersionRejected() {
        InsQrSigner.Parsed p = signer.parse(signer.assetCode(123, 1));
        assertNotNull(p);
        assertTrue(signer.verify(InsQrSigner.TYPE_ASSET, 123, 1, p.signature()));
        assertFalse(signer.verify(InsQrSigner.TYPE_ASSET, 123, 2, p.signature()));
    }

    @Test
    @DisplayName("把标签上的 id 改成别的设备，签名同样对不上")
    void swappedAssetRejected() {
        String code = signer.assetCode(123, 1);
        String signature = signer.parse(code).signature();
        String forged = "IFM1|A|124|" + signature;
        InsQrSigner.Parsed p = signer.parse(forged);
        assertNotNull(p);
        assertEquals(124, p.assetId());
        assertFalse(signer.verify(InsQrSigner.TYPE_ASSET, p.assetId(), 1, p.signature()));
    }

    @Test
    @DisplayName("换密钥后旧标签全部失效（生产换 secret 必须 qr_ver +1 的理论依据）")
    void differentSecretRejected() {
        String signature = signer.parse(signer.assetCode(123, 1)).signature();
        InsQrSigner other = new InsQrSigner("another-secret");
        assertFalse(other.verify(InsQrSigner.TYPE_ASSET, 123, 1, signature));
        assertNotEquals(signature, other.sign(InsQrSigner.TYPE_ASSET, 123, 1));
    }

    @Test
    @DisplayName("验签容错：大小写、首尾空白都不影响（扫码枪会带换行）")
    void verifyTolerantOfCaseAndSpace() {
        String signature = signer.sign(InsQrSigner.TYPE_ASSET, 123, 1);
        assertTrue(signer.verify(InsQrSigner.TYPE_ASSET, 123, 1, signature.toUpperCase()));
        assertTrue(signer.verify(InsQrSigner.TYPE_ASSET, 123, 1, "  " + signature + "\r\n"));
    }

    @Test
    @DisplayName("空签名一律不过，空密钥也签得出但不该启用")
    void blankSignatureRejected() {
        assertFalse(signer.verify(InsQrSigner.TYPE_ASSET, 123, 1, null));
        assertFalse(signer.verify(InsQrSigner.TYPE_ASSET, 123, 1, ""));
        assertFalse(signer.verify(InsQrSigner.TYPE_ASSET, 123, 1, "   "));

        InsQrSigner empty = new InsQrSigner("");
        assertFalse(empty.enabled());
        assertFalse(new InsQrSigner("   ").enabled());
        assertTrue(signer.enabled());
    }

    @Test
    @DisplayName("parse：正常标签解析出 id 与签名")
    void parseOk() {
        InsQrSigner.Parsed p = signer.parse("IFM1|A|987654|0123456789abcdef");
        assertNotNull(p);
        assertEquals(987654L, p.assetId());
        assertEquals("0123456789abcdef", p.signature());
    }

    @Test
    @DisplayName("parse：旧标签（纯编号）与非本格式一律 null，交给 eqp_no 兜底")
    void parseNonSignedReturnsNull() {
        assertNull(signer.parse("EQP-0001"));
        assertNull(signer.parse("12345"));
        assertNull(signer.parse(""));
        assertNull(signer.parse(null));
        assertNull(signer.parse("IFM2|A|1|0123456789abcdef"));
    }

    @Test
    @DisplayName("parse：段数不对 / 类型不是 A / id 非数字 → null，不抛异常")
    void parseMalformedReturnsNull() {
        assertNull(signer.parse("IFM1|A|1"));
        assertNull(signer.parse("IFM1|A|1|abc|extra"));
        assertNull(signer.parse("IFM1|C|1|0123456789abcdef"));
        assertNull(signer.parse("IFM1|A|abc|0123456789abcdef"));
        assertNull(signer.parse("IFM1|A||0123456789abcdef"));
    }

    @Test
    @DisplayName("同一设备同一版本签名稳定；版本不同签名不同（否则重生成没效果）")
    void signStableAndVersionSensitive() {
        String a1 = signer.sign(InsQrSigner.TYPE_ASSET, 42, 1);
        String a2 = signer.sign(InsQrSigner.TYPE_ASSET, 42, 1);
        String b = signer.sign(InsQrSigner.TYPE_ASSET, 42, 2);
        assertEquals(a1, a2);
        assertNotEquals(a1, b);
    }
}
