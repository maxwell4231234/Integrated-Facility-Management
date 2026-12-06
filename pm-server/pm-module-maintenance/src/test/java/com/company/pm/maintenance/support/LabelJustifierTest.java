package com.company.pm.maintenance.support;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 封面标签分散对齐。
 *
 * <p>守住的点：切原子规则（拉丁连写不拆）、空隙数量、宽度收敛、
 * 以及「算不出就退化」而不是抛异常。
 */
class LabelJustifierTest {

    @Test
    void keepsLatinRunTogether() {
        // OPPO 是一个整体，不能被拆成 O P P O —— 否则 justify 出来很难看
        assertEquals(List.of("OPPO", "审", "核", "人", "："),
                LabelJustifier.atoms("OPPO审核人："));
        assertEquals(List.of("存", "档", "部", "门", "："),
                LabelJustifier.atoms("存档部门："));
    }

    @Test
    void oneSpacerPerGap() {
        // 5 个原子 → 4 个空隙
        String html = LabelJustifier.spread("存档部门：", 45.4, 13);
        assertEquals(4, count(html, "<span class=\"sp\""), html);
        // 4 个原子 → 3 个空隙
        String html2 = LabelJustifier.spread("存档人：", 45.4, 13);
        assertEquals(3, count(html2, "<span class=\"sp\""), html2);
    }

    /** 不同长度的标签，散开后总宽应该收敛到同一个目标值 */
    @Test
    void differentLabelsConvergeToSameWidth() {
        double target = 45.4;
        for (String label : List.of("存档部门：", "存档日期：", "存档人：", "审核人：", "OPPO审核人：")) {
            String html = LabelJustifier.spread(label, target, 13);
            double total = naturalMm(html) + gaps(html) * gapMm(html);
            assertEquals(target, total, 0.15, label + " 散开后宽度应为 " + target + "mm");
        }
    }

    @Test
    void leavesShortTargetAlone() {
        // 目标比自然宽还窄 → 不插空隙，原样返回（不能让字叠在一起）
        String html = LabelJustifier.spread("存档部门：", 5, 13);
        assertFalse(html.contains("class=\"sp\""), html);
        assertTrue(html.startsWith("存档部门"), html);
    }

    @Test
    void escapesInput() {
        String html = LabelJustifier.spread("A<B&\"C\"：", 45.4, 13);
        assertFalse(html.contains("<B"), "尖括号未转义：" + html);
        assertTrue(html.contains("&lt;") && html.contains("&amp;"));
    }

    // ---------------------------------------------------------------- 工具

    private static int count(String s, String sub) {
        int n = 0;
        int i = 0;
        while ((i = s.indexOf(sub, i)) >= 0) {
            n++;
            i += sub.length();
        }
        return n;
    }

    private static int gaps(String html) {
        return count(html, "<span class=\"sp\"");
    }

    private static double gapMm(String html) {
        int i = html.indexOf("width:");
        if (i < 0) {
            return 0;
        }
        int end = html.indexOf("mm", i);
        return Double.parseDouble(html.substring(i + 6, end));
    }

    /** 把 HTML 去掉 spacer 后，用字体度量算回自然宽度 */
    private static double naturalMm(String html) {
        String text = html.replaceAll("<span class=\"sp\"[^>]*></span>", "")
                .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
                .replace("&quot;", "\"").replace("&#39;", "'");
        try {
            var f = new org.apache.fontbox.ttf.TTFParser().parse(
                    LabelJustifier.class.getResourceAsStream(ReportPdfRenderer.FONT_RESOURCE));
            var cmap = f.getUnicodeCmapLookup();
            int upem = f.getUnitsPerEm();
            double units = 0;
            for (int i = 0; i < text.length(); ) {
                int cp = text.codePointAt(i);
                units += f.getAdvanceWidth(cmap.getGlyphId(cp));
                i += Character.charCount(cp);
            }
            return units / upem * 13 * 25.4 / 72;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
