package com.company.pm.maintenance.support;

import com.company.pm.maintenance.dto.ReportItem;
import com.company.pm.maintenance.entity.MntReport;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * 把报告数据拼成 A4 打印版 HTML，交给 {@link ReportPdfRenderer} 渲染成 PDF。
 *
 * <p>与前端 {@code ReportPageSet.vue} + {@code report.css} 是同一套版式的两份实现。
 * 之所以不复用前端 CSS：openhtmltopdf 不支持 flex / grid / box-sizing / object-fit，
 * 所以这里用表格 + 绝对定位重写，并且把两件「浏览器里靠 CSS 或 JS 才能做到」的事
 * 提前算好：
 *
 * <ul>
 *   <li><b>页码</b>：不用 CSS 计数器（flying-saucer 支持不稳），直接算
 *       {@code 1 封面 + 1 检查表 + N 照片页}</li>
 *   <li><b>照片缩放</b>：不用 {@code object-fit: contain}，按格子尺寸算出宽高写进
 *       {@code style}，等比缩放后居中</li>
 * </ul>
 *
 * <p>纯函数，不依赖 Spring，便于单测。
 */
public final class ReportHtmlBuilder {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 页脚左侧文案，与前端 footerLeft 默认值一致 */
    public static final String FOOTER_LEFT = "工程运维 · 设备设施维保";

    /**
     * 「检查（保养）内容」这一行的高度（mm，内容盒）。
     *
     * <p>前端靠 {@code stretchContainer()} 量出页面剩余高度再撑满，后端量不了，
     * 所以按整页几何反推一个常量：页身 244 − 标题 11 − 编号行 6 − 签字行 10 = 217，
     * 减去其余固定行（3×12.2 + 15.7 + 17.7 + 12.2 ≈ 82.2）≈ 134.8，
     * 再扣掉单元格自己的 padding 与边框 ≈ 131。
     *
     * <p>调这个值可以让表格底边正好贴住签字行；改版式后要重新对一次。
     */
    private static final double CONTENT_ROW_MM = 131;

    /** 照片格子内可用尺寸（mm），扣掉边框后的实测值 */
    private static final double GRID_BOX_W = 85.4;
    private static final double GRID_BOX_H = 64.0;
    private static final double SINGLE_BOX_W = 176.8;
    private static final double SINGLE_BOX_H = 223.0;

    /** 单页最多 6 格；照片页 JSON 里 slots 数量应与之一致 */
    private static final int GRID_SLOTS = 6;

    /**
     * 封面标签列的宽度与字号：必须与 report-print.css 里
     * {@code table.cover-form td.cover-label} 的 width / font-size 一致，
     * 否则 {@link LabelJustifier} 算出的空隙对不上，标签会顶出列宽或撑不满。
     */
    private static final double COVER_LABEL_MM = 46;
    private static final double COVER_LABEL_PT = 13;

    /**
     * 分散对齐的目标宽度要留一点余量，不能正好等于列宽。
     *
     * <p>原因：{@link LabelJustifier} 按字体度量算出的宽度与渲染器实际排出的宽度
     * 会有零点几毫米的差（小数取整、字距累加），一旦算出「正好 46mm」而列宽也是 46mm，
     * 冒号就会被挤到下一行。留 0.6mm 后所有标签都稳稳落在一行里。
     */
    private static final double COVER_LABEL_SPREAD_MM = COVER_LABEL_MM - 0.6;

    private static final String CSS = loadCss();

    private ReportHtmlBuilder() {
    }

    /** 一张照片：原始字节 + 可直接嵌入的 mime + 像素尺寸（算等比缩放用） */
    public record Photo(byte[] bytes, String mime, int width, int height) {
    }

    /** 照片页结构：type = grid6 / single */
    private record PageSpec(String type, List<String> caps) {
        boolean single() {
            return "single".equals(type);
        }
    }

    // ---------------------------------------------------------------- 入口

    /**
     * @param r      报告实体
     * @param items  检查项（模板项 + 补充项，顺序即打印顺序）
     * @param photos key = {@code 页序号-格序号}（都从 0 起），与前端 photos 的键一致
     */
    public static String build(MntReport r, List<ReportItem> items, Map<String, Photo> photos) {
        List<PageSpec> pages = parsePhotoPages(r.getPhotoPages());
        int total = 2 + pages.size();

        StringBuilder sb = new StringBuilder(20 * 1024);
        sb.append("<!DOCTYPE html>\n<html><head><meta charset=\"utf-8\"/>\n");
        sb.append("<title>").append(esc(titleOf(r))).append("</title>\n");
        sb.append("<style>\n").append(CSS).append("\n</style>\n</head>\n<body><div class=\"wb-rpt\">\n");

        coverPage(sb, r, 1, total);
        recordPage(sb, r, items, 2, total);
        for (int i = 0; i < pages.size(); i++) {
            photoPage(sb, r, pages.get(i), i, 3 + i, total, photos);
        }

        sb.append("</div></body></html>\n");
        return sb.toString();
    }

    // ---------------------------------------------------------------- 封面

    private static void coverPage(StringBuilder sb, MntReport r, int pageNo, int total) {
        sb.append("<div class=\"page\">\n");
        header(sb);
        sb.append("<div class=\"page-body\">\n");
        sb.append("<div class=\"cover-title\">").append(titleHtml(r)).append("</div>\n");

        sb.append("<table class=\"cover-form\">\n");
        // 固定列宽：标签 46mm + 下划线 84mm = 130mm（与前端 .cover-form 的 width 一致）
        sb.append("<colgroup><col style=\"width:46mm\"/><col style=\"width:84mm\"/></colgroup>\n");
        coverRow(sb, "存档部门：", r.getArchiveDept());
        gapRow(sb);
        coverRow(sb, "存档日期：", dateText(r.getArchiveDate()));
        gapRow(sb);
        coverRow(sb, "存档人：", r.getArchiver());
        gapRow(sb);
        coverRow(sb, "审核人：", r.getReviewer());
        if (r.getOppo() != null && r.getOppo() == 1) {
            gapRow(sb);
            coverRow(sb, "OPPO审核人：", r.getOppoReviewer());
        }
        sb.append("</table>\n");

        sb.append("</div>\n");
        footer(sb, pageNo, total);
        sb.append("</div>\n");
    }

    private static void coverRow(StringBuilder sb, String label, String value) {
        sb.append("<tr><td class=\"cover-label\">")
                .append(LabelJustifier.spread(label, COVER_LABEL_SPREAD_MM, COVER_LABEL_PT))
                .append("</td>");
        sb.append("<td class=\"cover-line\">").append(esc(nz(value))).append("</td></tr>\n");
    }

    /** 封面行间距 13mm，用一条空行撑开（flying-saucer 没有 gap） */
    private static void gapRow(StringBuilder sb) {
        sb.append("<tr class=\"gap\"><td colspan=\"2\"></td></tr>\n");
    }

    // ---------------------------------------------------------------- 检查记录表

    private static void recordPage(StringBuilder sb, MntReport r, List<ReportItem> items,
                                   int pageNo, int total) {
        sb.append("<div class=\"page\">\n");
        header(sb);
        sb.append("<div class=\"page-body\">\n");

        sb.append("<div class=\"record-title\">").append(titleHtml(r)).append("</div>\n");

        sb.append("<div class=\"meta-line\"><table><tr>");
        sb.append("<td>编号：<b>").append(esc(nz(r.getDocNo()))).append("</b></td>");
        sb.append("<td class=\"mid\">版本：<b>").append(esc(nz(r.getDocVersion()))).append("</b></td>");
        sb.append("<td class=\"mid\">生效日期：").append(esc(nz(r.getEffDate()))).append("</td>");
        sb.append("<td class=\"end\">序号：").append(esc(nz(r.getSeq()))).append("</td>");
        sb.append("</tr></table></div>\n");

        sb.append("<table class=\"form\">\n");
        // 列宽合计 178mm：标签 22 / 18 / 20，三个值列等分
        sb.append("<colgroup>")
                .append("<col style=\"width:22mm\"/>")
                .append("<col style=\"width:39mm\"/>")
                .append("<col style=\"width:18mm\"/>")
                .append("<col style=\"width:39mm\"/>")
                .append("<col style=\"width:20mm\"/>")
                .append("<col style=\"width:40mm\"/>")
                .append("</colgroup>\n");

        // 1 设备编号 / 设备名称 / 型号规格
        row3(sb, "设备编号", r.getDevNo(), "设备名称", r.getDevName(), "型号/规格", r.getDevModel());
        // 2 设备位置 / 保养类别 / 保养时间
        row3(sb, "设备位置", r.getDevLoc(), "保养类别", r.getCareType(), "保养时间", r.getCareTime());
        // 3 设备责任人 / 维保单位 / 维保人
        row3(sb, "设备责任人", r.getOwner(), "维保单位", r.getVendor(), "维保人", r.getWorker());

        // 4 检查内容
        sb.append("<tr><td class=\"lab vtop\">检查（保养）内容：</td>");
        sb.append("<td class=\"vtop content\" colspan=\"5\" style=\"height:")
                .append(fmt(CONTENT_ROW_MM)).append("mm\">");
        sb.append(itemsHtml(items));
        sb.append("</td></tr>\n");

        // 5 维修材料
        sb.append("<tr><td class=\"lab vtop\">维修（保养）材料：</td>");
        sb.append("<td class=\"material\" colspan=\"5\" style=\"height:12mm\">")
                .append(esc(nz(r.getMaterials()))).append("</td></tr>\n");

        // 6 试运行记录
        sb.append("<tr><td class=\"lab vtop\">试运行（检查）记录</td>");
        sb.append("<td class=\"testrun\" colspan=\"5\" style=\"height:14mm\">")
                .append(esc(nz(r.getTestRun()))).append("</td></tr>\n");

        // 7 备注
        sb.append("<tr><td class=\"lab vtop\">备注：</td>");
        sb.append("<td class=\"remark\" colspan=\"5\">")
                .append(esc(nz(r.getRemark()))).append("</td></tr>\n");

        sb.append("</table>\n");

        sb.append("<div class=\"sign-row\"><table><tr>");
        sb.append("<td>审核：<span class=\"uline\">").append(esc(nz(r.getReviewer()))).append("</span></td>");
        sb.append("<td class=\"end\">日期：<span class=\"uline\">")
                .append(esc(dateText(r.getReviewDate()))).append("</span></td>");
        sb.append("</tr></table></div>\n");

        sb.append("</div>\n");
        footer(sb, pageNo, total);
        sb.append("</div>\n");
    }

    private static void row3(StringBuilder sb, String l1, String v1,
                             String l2, String v2, String l3, String v3) {
        sb.append("<tr>");
        sb.append("<td class=\"lab\">").append(esc(l1)).append("</td><td>").append(esc(nz(v1))).append("</td>");
        sb.append("<td class=\"lab\">").append(esc(l2)).append("</td><td>").append(esc(nz(v2))).append("</td>");
        sb.append("<td class=\"lab\">").append(esc(l3)).append("</td><td>").append(esc(nz(v3))).append("</td>");
        sb.append("</tr>\n");
    }

    /**
     * 检查项正文：{@code 1、名称（　　）}，一项一行。
     *
     * <p>括号里<b>故意留空</b>：与前端打印视图保持一致（前端也只打印名称，
     * 括号由用户手写）。结构化结果 {@code result} 只在 items_json 里，
     * 打勾展示属于阶段 2 第 4 步的界面改造，这里先不动版式。
     */
    private static String itemsHtml(List<ReportItem> items) {
        if (items == null || items.isEmpty()) {
            return "&#160;";
        }
        StringBuilder sb = new StringBuilder(items.size() * 64);
        int i = 1;
        for (ReportItem it : items) {
            if (it == null || it.name() == null || it.name().isBlank()) {
                continue;
            }
            sb.append(i++).append("、").append(esc(it.name().trim())).append("（　　）<br/>");
        }
        return sb.length() == 0 ? "&#160;" : sb.toString();
    }

    // ---------------------------------------------------------------- 照片页

    private static void photoPage(StringBuilder sb, MntReport r, PageSpec spec, int pageIdx,
                                  int pageNo, int total, Map<String, Photo> photos) {
        sb.append("<div class=\"page\">\n");
        header(sb);
        sb.append("<div class=\"page-body\">\n");
        sb.append("<div class=\"photo-title\">现场检查维保照片</div>\n");

        sb.append("<table class=\"photo-grid").append(spec.single() ? " single" : "").append("\">\n");

        if (spec.single()) {
            sb.append("<tr>");
            slotCell(sb, photos.get(pageIdx + "-0"), spec.caps(), 0, true);
            sb.append("</tr>\n");
        } else {
            for (int row = 0; row < 3; row++) {
                if (row > 0) {
                    sb.append("<tr class=\"row-gap\"><td></td><td></td><td></td></tr>\n");
                }
                sb.append("<tr>");
                slotCell(sb, photos.get(pageIdx + "-" + (row * 2)), spec.caps(), row * 2, false);
                sb.append("<td class=\"gap\"></td>");
                slotCell(sb, photos.get(pageIdx + "-" + (row * 2 + 1)), spec.caps(), row * 2 + 1, false);
                sb.append("</tr>\n");
            }
        }

        sb.append("</table>\n");
        sb.append("</div>\n");
        footer(sb, pageNo, total);
        sb.append("</div>\n");
    }

    private static void slotCell(StringBuilder sb, Photo photo, List<String> caps, int slotNo,
                                 boolean single) {
        sb.append("<td class=\"slot\"><div class=\"imgbox\">");
        if (photo != null) {
            double boxW = single ? SINGLE_BOX_W : GRID_BOX_W;
            double boxH = single ? SINGLE_BOX_H : GRID_BOX_H;
            // 等比缩放（等价于 object-fit: contain），尺寸直接算成 mm
            double s = Math.min(boxW / photo.width(), boxH / photo.height());
            double w = photo.width() * s;
            double h = photo.height() * s;
            sb.append("<img src=\"data:").append(photo.mime()).append(";base64,")
                    .append(Base64.getEncoder().encodeToString(photo.bytes()))
                    .append("\" style=\"width:").append(fmt(w)).append("mm;height:")
                    .append(fmt(h)).append("mm\"/>");
        }
        sb.append("</div><div class=\"cap\">")
                .append(esc(capOf(caps, slotNo)))
                .append("</div></td>");
    }

    private static String capOf(List<String> caps, int i) {
        return i >= 0 && i < caps.size() ? nz(caps.get(i)) : "";
    }

    // ---------------------------------------------------------------- 公共片段

    private static void header(StringBuilder sb) {
        sb.append("<div class=\"page-header\"><div class=\"brand\">综合设施管理 IFM</div></div>\n");
    }

    private static void footer(StringBuilder sb, int pageNo, int total) {
        sb.append("<div class=\"page-footer\"><table><tr>");
        sb.append("<td>").append(esc(FOOTER_LEFT)).append("</td>");
        sb.append("<td class=\"fr\">第 ").append(pageNo).append(" 页 / 共 ").append(total).append(" 页</td>");
        sb.append("</tr></table></div>\n");
    }

    /** 标题：下划线空白（标题前缀）+ 维保检查记录表 + (N月) */
    private static String titleHtml(MntReport r) {
        String prefix = nz(r.getTitlePrefix()).trim();
        String blank = prefix.isEmpty() ? "　" : prefix;
        int month = r.getReportMonth() == null ? 1 : r.getReportMonth();
        return "<span class=\"title-blank\">" + esc(blank) + "</span>维保检查记录表(" + month + "月)";
    }

    private static String titleOf(MntReport r) {
        String prefix = nz(r.getTitlePrefix()).trim();
        int month = r.getReportMonth() == null ? 1 : r.getReportMonth();
        return (prefix.isEmpty() ? "" : prefix) + "维保检查记录表(" + month + "月)";
    }

    // ---------------------------------------------------------------- 照片页 JSON

    /**
     * 解析 {@code mnt_report.photo_pages}：{@code [{type:'grid6'|'single', slots:[{cap:''}]}]}。
     * 解析失败按「一页六宫格」兜底，保证报告永远能出 PDF。
     */
    private static List<PageSpec> parsePhotoPages(String json) {
        List<PageSpec> out = new ArrayList<>();
        if (json == null || json.isBlank()) {
            out.add(new PageSpec("grid6", List.of()));
            return out;
        }
        try {
            JsonNode root = MAPPER.readTree(json);
            if (!root.isArray()) {
                out.add(new PageSpec("grid6", List.of()));
                return out;
            }
            for (JsonNode pg : root) {
                String type = pg.path("type").asText("grid6");
                List<String> caps = new ArrayList<>();
                JsonNode slots = pg.path("slots");
                if (slots.isArray()) {
                    for (JsonNode s : slots) {
                        caps.add(s.path("cap").asText(""));
                    }
                }
                out.add(new PageSpec("single".equals(type) ? "single" : "grid6", caps));
            }
            if (out.isEmpty()) {
                out.add(new PageSpec("grid6", List.of()));
            }
        } catch (Exception e) {
            out.clear();
            out.add(new PageSpec("grid6", List.of()));
        }
        return out;
    }

    // ---------------------------------------------------------------- 工具

    private static String loadCss() {
        try (InputStream in = ReportHtmlBuilder.class.getResourceAsStream("/report/report-print.css")) {
            if (in == null) {
                throw new IllegalStateException("缺少资源 /report/report-print.css");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("读取版式 CSS 失败", e);
        }
    }

    /** mm 保留两位小数，避免 style 里出现一长串浮点尾巴 */
    private static String fmt(double v) {
        return String.format(java.util.Locale.ROOT, "%.2f", v);
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private static String dateText(java.time.LocalDate d) {
        return d == null ? "" : d.toString();
    }

    /** HTML 转义：报告内容全是用户输入，必须全量转义 */
    static String esc(String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&' -> sb.append("&amp;");
                case '<' -> sb.append("&lt;");
                case '>' -> sb.append("&gt;");
                case '"' -> sb.append("&quot;");
                case '\'' -> sb.append("&#39;");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }
}
