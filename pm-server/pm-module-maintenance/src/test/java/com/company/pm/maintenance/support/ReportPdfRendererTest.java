package com.company.pm.maintenance.support;

import com.company.pm.maintenance.dto.ReportItem;
import com.company.pm.maintenance.entity.MntReport;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 服务端 PDF 渲染的冒烟测试。
 *
 * <p>重点不是「像素级比对」，而是守住几条底线：
 * <ol>
 *   <li>能出 PDF（%PDF 头、页数正确）</li>
 *   <li>中文真的写进去了（能抽出中文文本，说明字体嵌入成功，不是方块）</li>
 *   <li>HTML 转义有效（报告内容里的 {@code <script>} 不会变成标签）</li>
 *   <li>页数 = 1 封面 + 1 检查表 + N 照片页</li>
 * </ol>
 */
class ReportPdfRendererTest {

    /** 把渲染结果落到 /tmp，方便本地用 pdftoppm 转图看版式；CI 上就是个临时文件 */
    private static final Path OUT_DIR = Path.of("/tmp/pm-pdf-test");

    private static MntReport sample() {
        MntReport r = new MntReport();
        r.setId(1L);
        r.setSysCode("elevator");
        r.setTplCode("halfMonth");
        r.setTitlePrefix("客运电梯");
        r.setReportYear(2026);
        r.setReportMonth(12);
        r.setDocNo("CRML-C-TY-GC-008-F01");
        r.setDocVersion("02");
        r.setEffDate("2022年12月28日");
        r.setSeq("88");
        r.setDevNo("A-Q");
        r.setDevName("客运电梯");
        r.setDevModel("KONE-3000");
        r.setDevLoc("成都 OPPO 大厦");
        r.setCareType("半月保");
        r.setCareTime("12.02-12.03");
        r.setOwner("张工");
        r.setVendor("某某电梯维保公司");
        r.setWorker("李师傅");
        r.setMaterials("润滑油 1 桶\n毛刷 2 把");
        r.setTestRun("上下行各 3 次，运行平稳，无异常。");
        r.setRemark("无");
        r.setArchiveDept("工程部");
        r.setArchiveDate(LocalDate.of(2026, 12, 6));
        r.setArchiver("王主管");
        r.setReviewer("赵经理");
        r.setReviewDate(LocalDate.of(2026, 12, 6));
        // 一页六宫格
        r.setPhotoPages("[{\"type\":\"grid6\",\"slots\":[{\"cap\":\"轿厢\"},{\"cap\":\"层门\"}]}]");
        return r;
    }

    private static List<ReportItem> items(int n) {
        return java.util.stream.IntStream.rangeClosed(1, n)
                .mapToObj(i -> ReportItem.tpl("i" + i, "第 " + i + " 项检查内容示例"))
                .toList();
    }

    @Test
    void rendersCoverAndRecordPage() throws Exception {
        String html = ReportHtmlBuilder.build(sample(), items(11), Map.of());
        byte[] pdf = ReportPdfRenderer.render(html);

        assertTrue(pdf.length > 1000, "PDF 太小，可能是空页：" + pdf.length);
        assertEquals('%', pdf[0]);
        assertEquals('P', pdf[1]);

        try (PDDocument doc = PDDocument.load(pdf)) {
            // 1 封面 + 1 检查表 + 1 照片页
            assertEquals(3, doc.getNumberOfPages(), "页数应为 3");
            String text = new PDFTextStripper().getText(doc);
            assertTrue(text.contains("维保检查记录表"), "缺少标题，字体可能没嵌进去");
            assertTrue(text.contains("客运电梯"), "缺少标题前缀");
            assertTrue(text.contains("设备编号"), "缺少表格标签");
            assertTrue(text.contains("第 1 项检查内容示例"), "缺少检查项");
            assertTrue(text.contains("共 3 页"), "缺少页码");
            assertTrue(text.contains("现场检查维保照片"), "缺少照片页标题");
        }

        dump("cover-record", pdf);
    }

    @Test
    void pageCountFollowsPhotoPages() throws Exception {
        MntReport r = sample();
        r.setPhotoPages("[{\"type\":\"grid6\",\"slots\":[]},{\"type\":\"single\",\"slots\":[]},"
                + "{\"type\":\"grid6\",\"slots\":[]}]");
        byte[] pdf = ReportPdfRenderer.render(ReportHtmlBuilder.build(r, items(3), Map.of()));
        try (PDDocument doc = PDDocument.load(pdf)) {
            assertEquals(5, doc.getNumberOfPages(), "1 封面 + 1 检查表 + 3 照片页");
        }
    }

    @Test
    void escapesUserInput() throws Exception {
        MntReport r = sample();
        r.setRemark("<script>alert(1)</script>");
        r.setMaterials("A & B < C");
        byte[] pdf = ReportPdfRenderer.render(ReportHtmlBuilder.build(r, items(1), Map.of()));
        try (PDDocument doc = PDDocument.load(pdf)) {
            String text = new PDFTextStripper().getText(doc);
            // 转义后原样显示，不能被当成标签吃掉
            assertTrue(text.contains("<script>alert(1)</script>"), "转义失效，内容被当成标签");
            assertTrue(text.contains("A & B < C"), "转义失效，& 处理错了");
        }
    }

    @Test
    void emptyItemsStillRenders() throws Exception {
        byte[] pdf = ReportPdfRenderer.render(ReportHtmlBuilder.build(sample(), List.of(), Map.of()));
        assertTrue(pdf.length > 1000);
        try (PDDocument doc = PDDocument.load(pdf)) {
            assertEquals(3, doc.getNumberOfPages());
        }
    }

    /**
     * 带 OPPO 审核人时封面多一行，5 个标签仍要等宽分散。
     *
     * <p>分散对齐是靠插等宽 spacer 实现的，抽出来的文本里字与字之间会有空白，
     * 所以「标签存在」要按去空白后的文本判断；反过来，「标签被撑开」又必须靠
     * 空白存在来证明——两个断言方向相反，正好把这件事卡死。
     */
    @Test
    void coverWithOppoReviewer() throws Exception {
        MntReport r = sample();
        r.setOppo(1);
        r.setOppoReviewer("钱总");
        byte[] pdf = ReportPdfRenderer.render(ReportHtmlBuilder.build(r, items(3), Map.of()));
        try (PDDocument doc = PDDocument.load(pdf)) {
            assertEquals(3, doc.getNumberOfPages());
            String text = new PDFTextStripper().getText(doc);

            String flat = text.replaceAll("\\s+", "");
            for (String label : List.of("存档部门", "存档日期", "存档人", "审核人", "OPPO审核人")) {
                assertTrue(flat.contains(label), "缺标签「" + label + "」：" + text);
            }
            assertTrue(flat.contains("钱总"));

            // OPPO 要连写，不能被拆成 O P P O
            assertTrue(!spread(text, "OPPO"), "OPPO 被逐字拆开了：" + text);
            // 其余四个标签必须逐字撑开，否则就是又回到右对齐挤在一起了
            assertTrue(spread(text, "存档部门"), "「存档部门」没分散对齐：" + text);
            assertTrue(spread(text, "存档日期"), "「存档日期」没分散对齐：" + text);
            assertTrue(spread(text, "审核人"), "「审核人」没分散对齐：" + text);
        }
        dump("cover-oppo", pdf);
    }

    /** 文本里 {@code label} 的每个字之间是否都有空白（即被 spacer 撑开过） */
    private static boolean spread(String text, String label) {
        StringBuilder re = new StringBuilder();
        for (char c : label.toCharArray()) {
            if (re.length() > 0) {
                re.append("\\s+");
            }
            re.append(java.util.regex.Pattern.quote(String.valueOf(c)));
        }
        return java.util.regex.Pattern.compile(re.toString()).matcher(text).find();
    }

    /** 坏 JSON 不能把整份报告打死：退回「一页六宫格」 */
    @Test
    void brokenPhotoPagesFallsBack() throws Exception {
        MntReport r = sample();
        r.setPhotoPages("not-a-json");
        byte[] pdf = ReportPdfRenderer.render(ReportHtmlBuilder.build(r, items(2), Map.of()));
        try (PDDocument doc = PDDocument.load(pdf)) {
            assertEquals(3, doc.getNumberOfPages(), "坏 JSON 应兜底成 1 页照片页");
        }
    }

    /**
     * 照片要真的嵌进 PDF，且按格子尺寸等比缩放（不能用 object-fit，得自己算）。
     * 横图、竖图各放一张，落盘后可人工核对有没有变形或撑破格子。
     */
    @Test
    void rendersPhotosScaledIntoSlots() throws Exception {
        byte[] landscape = jpeg(800, 600);
        byte[] portrait = jpeg(600, 900);
        Map<String, ReportHtmlBuilder.Photo> photos = Map.of(
                "0-0", new ReportHtmlBuilder.Photo(landscape, "image/jpeg", 800, 600),
                "0-1", new ReportHtmlBuilder.Photo(portrait, "image/jpeg", 600, 900));

        String html = ReportHtmlBuilder.build(sample(), items(5), photos);
        Files.createDirectories(OUT_DIR);
        Files.writeString(OUT_DIR.resolve("with-photos.html"), html);

        byte[] pdf = ReportPdfRenderer.render(html);
        dump("with-photos", pdf);
        try (PDDocument doc = PDDocument.load(pdf)) {
            assertEquals(3, doc.getNumberOfPages());
            // 照片页（第 3 页）应有 2 个 XObject 图片
            int images = 0;
            for (org.apache.pdfbox.cos.COSName ignored : doc.getPage(2).getResources().getXObjectNames()) {
                images++;
            }
            assertEquals(2, images, "照片页应嵌入 2 张图");
        }
    }

    /** 生成一张纯色 JPEG，避免测试依赖外部素材 */
    private static byte[] jpeg(int w, int h) throws Exception {
        java.awt.image.BufferedImage img =
                new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = img.createGraphics();
        g.setColor(new java.awt.Color(60, 120, 190));
        g.fillRect(0, 0, w, h);
        g.setColor(java.awt.Color.WHITE);
        g.fillRect(w / 4, h / 4, w / 2, h / 2);
        g.dispose();
        var out = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(img, "jpg", out);
        return out.toByteArray();
    }

    private static void dump(String name, byte[] pdf) throws Exception {
        Files.createDirectories(OUT_DIR);
        Files.write(OUT_DIR.resolve(name + ".pdf"), pdf);
    }
}
