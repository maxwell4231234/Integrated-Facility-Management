package com.company.pm.maintenance.support;

import org.apache.fontbox.ttf.CmapLookup;
import org.apache.fontbox.ttf.TTFParser;
import org.apache.fontbox.ttf.TrueTypeFont;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 把「存档部门：」这类短标签在固定宽度内<b>分散对齐</b>（冒号对齐、左右两端都齐）。
 *
 * <p>为什么不直接用 CSS：
 * <ul>
 *   <li>{@code text-align-last: justify} 是 CSS3，flying-saucer 不支持</li>
 *   <li>单行的 {@code text-align: justify} 也不生效 —— 单行即「最后一行」，
 *       按规范不做拉伸，实测会退化成左对齐</li>
 * </ul>
 *
 * <p>所以这里按字体的<b>真实字宽</b>（fontbox 读 TTF 的 hmtx/cmap，与渲染用的是同一个
 * 字体文件，宽度一致）算出总宽，再把「还差多少」平均分到每个空隙上，
 * 用等宽的内联 spacer 撑开：
 *
 * <pre>
 * 存&lt;span class="sp" style="width:9.21mm"&gt;&lt;/span&gt;档&lt;span ...&gt;&lt;/span&gt;部…
 * </pre>
 *
 * <p><b>为什么要切「原子」而不是逐字加空隙</b>：浏览器做 justify 时只在可断行处拉伸，
 * 拉丁字母/数字连写的部分（如 {@code OPPO}）是一个整体不会被拆开。这里用同样的规则切分，
 * 所以 {@code OPPO审核人：} 渲染出来是「OPPO 审 核 人 ：」，而不是「O P P O 审 核 人 ：」。
 */
public final class LabelJustifier {

    /** 拉丁字母/数字连写算一个原子，其余（汉字、标点）逐字算 */
    private static final String LATIN_EXTRA = ".-_/";

    private static volatile TrueTypeFont font;

    private LabelJustifier() {
    }

    /**
     * @param label      原始标签，如「存档部门：」
     * @param targetMm   目标总宽（mm），一般与 CSS 里标签列的宽度一致
     * @param fontSizePt 字号（pt），必须与 CSS 里该元素的 font-size 一致，否则算出来的空隙不准
     * @return 可直接放进 HTML 的片段（已转义）；宽度已经够或只有一个原子时原样返回
     */
    public static String spread(String label, double targetMm, double fontSizePt) {
        if (label == null || label.isEmpty()) {
            return "";
        }
        List<String> atoms = atoms(label);
        if (atoms.size() < 2) {
            return ReportHtmlBuilder.esc(label);
        }
        double natural;
        try {
            natural = widthMm(atoms, fontSizePt);
        } catch (IOException | RuntimeException e) {
            // 字体读不到就退化成不分散，不能因为排个版把 PDF 生成搞挂
            return ReportHtmlBuilder.esc(label);
        }
        double gap = (targetMm - natural) / (atoms.size() - 1);
        if (gap <= 0.01) {
            return ReportHtmlBuilder.esc(label);
        }
        String spacer = "<span class=\"sp\" style=\"width:"
                + String.format(Locale.ROOT, "%.2f", gap) + "mm\"></span>";
        StringBuilder sb = new StringBuilder(label.length() * 6);
        for (int i = 0; i < atoms.size(); i++) {
            if (i > 0) {
                sb.append(spacer);
            }
            sb.append(ReportHtmlBuilder.esc(atoms.get(i)));
        }
        return sb.toString();
    }

    /**
     * 切原子：ASCII 字母数字（含 {@code . - _ /}）连成一个，其余按码点逐个。
     * 与浏览器的断行机会一致，所以 justify 的落点也一致。
     */
    static List<String> atoms(String s) {
        List<String> out = new ArrayList<>(s.length());
        StringBuilder run = new StringBuilder();
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            boolean latin = cp < 128 && (Character.isLetterOrDigit(cp) || LATIN_EXTRA.indexOf(cp) >= 0);
            if (latin) {
                run.appendCodePoint(cp);
            } else {
                if (run.length() > 0) {
                    out.add(run.toString());
                    run.setLength(0);
                }
                out.add(new String(Character.toChars(cp)));
            }
            i += Character.charCount(cp);
        }
        if (run.length() > 0) {
            out.add(run.toString());
        }
        return out;
    }

    /** 一组原子在给定字号下的总宽（mm） */
    private static double widthMm(List<String> atoms, double fontSizePt) throws IOException {
        TrueTypeFont f = font();
        CmapLookup cmap = f.getUnicodeCmapLookup();
        int upem = f.getUnitsPerEm();
        double units = 0;
        for (String a : atoms) {
            for (int i = 0; i < a.length(); ) {
                int cp = a.codePointAt(i);
                units += f.getAdvanceWidth(cmap.getGlyphId(cp));
                i += Character.charCount(cp);
            }
        }
        return units / upem * fontSizePt * 25.4 / 72;
    }

    private static TrueTypeFont font() throws IOException {
        TrueTypeFont f = font;
        if (f == null) {
            synchronized (LabelJustifier.class) {
                f = font;
                if (f == null) {
                    try (InputStream in = LabelJustifier.class
                            .getResourceAsStream(ReportPdfRenderer.FONT_RESOURCE)) {
                        if (in == null) {
                            throw new IOException("缺少字体资源 " + ReportPdfRenderer.FONT_RESOURCE);
                        }
                        f = new TTFParser().parse(in);
                    }
                    font = f;
                }
            }
        }
        return f;
    }
}
