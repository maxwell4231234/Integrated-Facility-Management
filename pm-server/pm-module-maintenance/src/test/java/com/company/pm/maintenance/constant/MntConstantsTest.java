package com.company.pm.maintenance.constant;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 作业状态机常量与流转规则单测（S4-02）：覆盖全部 4×4 组合 + null / 未知值 */
class MntConstantsTest {

    private static final List<String> ALL = List.of(
            MntConstants.STATUS_PENDING, MntConstants.STATUS_DONE,
            MntConstants.STATUS_DELAY, MntConstants.STATUS_CANCEL);

    /** 文档口径：PENDING→DONE/DELAY/CANCEL；DELAY→DONE/CANCEL/PENDING；DONE→PENDING；CANCEL→PENDING */
    private static final Map<String, List<String>> EXPECTED = Map.of(
            MntConstants.STATUS_PENDING, List.of(MntConstants.STATUS_DONE, MntConstants.STATUS_DELAY, MntConstants.STATUS_CANCEL),
            MntConstants.STATUS_DELAY, List.of(MntConstants.STATUS_DONE, MntConstants.STATUS_CANCEL, MntConstants.STATUS_PENDING),
            MntConstants.STATUS_DONE, List.of(MntConstants.STATUS_PENDING),
            MntConstants.STATUS_CANCEL, List.of(MntConstants.STATUS_PENDING));

    @Test
    void transitionsMatchDocumentedTable() {
        assertEquals(4, MntConstants.WORK_TRANSITIONS.size());
        for (String from : ALL) {
            assertEquals(EXPECTED.get(from), MntConstants.WORK_TRANSITIONS.get(from), "from=" + from);
        }
    }

    @Test
    void canTransitCoversAllCombinations() {
        for (String from : ALL) {
            for (String to : ALL) {
                boolean expected = EXPECTED.get(from).contains(to);
                if (expected) {
                    assertTrue(MntConstants.canTransit(from, to), from + " → " + to);
                } else {
                    assertFalse(MntConstants.canTransit(from, to), from + " → " + to);
                }
            }
        }
    }

    @Test
    void canTransitRejectsNullAndUnknown() {
        assertFalse(MntConstants.canTransit(null, MntConstants.STATUS_DONE));
        assertFalse(MntConstants.canTransit(MntConstants.STATUS_PENDING, null));
        assertFalse(MntConstants.canTransit(null, null));
        assertFalse(MntConstants.canTransit("UNKNOWN", MntConstants.STATUS_DONE));
        assertFalse(MntConstants.canTransit(MntConstants.STATUS_PENDING, "UNKNOWN"));
        // 同状态不算流转（PENDING → PENDING 等均为 false）
        for (String s : ALL) {
            assertFalse(MntConstants.canTransit(s, s), s + " → " + s);
        }
    }

    @Test
    void workActionLabelsCoverAllActions() {
        assertEquals("完成", MntConstants.workActionLabel(MntConstants.WORK_ACT_COMPLETE));
        assertEquals("延期", MntConstants.workActionLabel(MntConstants.WORK_ACT_DELAY));
        assertEquals("撤销", MntConstants.workActionLabel(MntConstants.WORK_ACT_UNDO));
        assertEquals("保存", MntConstants.workActionLabel(MntConstants.WORK_ACT_SAVE));
        assertEquals("取消", MntConstants.workActionLabel(MntConstants.WORK_ACT_CANCEL));
        assertEquals(5, MntConstants.WORK_ACTION_LABELS.size());
        assertEquals("", MntConstants.workActionLabel(null));
    }
}
