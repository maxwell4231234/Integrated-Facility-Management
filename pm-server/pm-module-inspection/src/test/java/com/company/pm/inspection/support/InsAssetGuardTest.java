package com.company.pm.inspection.support;

import com.company.pm.equipment.constant.EqpConstants;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 设备可用性口径（执行/提交前的二次校验）。
 *
 * <p>这段逻辑只有一个 {@code &&}，但它决定了「什么样的设备还能点检」，写在单测里是为了
 * 让口径显式、不被后人顺手放宽：<b>只有「启用 + 在用」算可用</b>，
 * 维修中、闲置、在库、停用、报废一律不行。
 */
class InsAssetGuardTest {

    private static InsAssetGuard.Asset asset(String status, int active) {
        return new InsAssetGuard.Asset(1L, "1 号冷水机组", status, active);
    }

    @Test
    @DisplayName("启用 + 在用 才算可用")
    void inUseAndActive() {
        assertTrue(asset(EqpConstants.STATUS_IN_USE, 1).usable());
    }

    @Test
    @DisplayName("停用 / 报废 / 维修中 / 闲置 / 在库 都不可用")
    void otherStatusesNotUsable() {
        assertFalse(asset(EqpConstants.STATUS_STOPPED, 1).usable());
        assertFalse(asset(EqpConstants.STATUS_SCRAPPED, 1).usable());
        // 「维修中」也算不可用：一台正在拆的机组让人去点检，数据没有意义
        assertFalse(asset(EqpConstants.STATUS_REPAIR, 1).usable());
        assertFalse(asset(EqpConstants.STATUS_IDLE, 1).usable());
        assertFalse(asset(EqpConstants.STATUS_STOCK, 1).usable());
    }

    @Test
    @DisplayName("状态还是在用、但台账被停用（active=0）也不可用")
    void inactiveOverride() {
        assertFalse(asset(EqpConstants.STATUS_IN_USE, 0).usable());
    }
}
