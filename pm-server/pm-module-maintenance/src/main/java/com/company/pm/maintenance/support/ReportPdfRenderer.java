package com.company.pm.maintenance.support;

import com.company.pm.common.exception.BizException;
import com.openhtmltopdf.outputdevice.helper.BaseRendererBuilder.FontStyle;
import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * HTML → PDF（openhtmltopdf / flying-saucer + PDFBox）。
 *
 * <p>纯 Java，不调用外部进程、不依赖目标机装浏览器或 Office。
 * 同一份报告数据在任何机器上渲染结果一致 —— 这正是把 PDF 从浏览器搬到后端的初衷。
 *
 * <p>字体：朱雀仿宋随 jar 分发（OFL-1.1，见 {@code resources/fonts/NOTICE.txt}），
 * 与前端预览用的是同一个字体文件，所以 PDF 与屏幕的字形一致。
 * 注册时 {@code subset=true}，只把用到的字形嵌进 PDF，不会每份都塞 8MB。
 */
public final class ReportPdfRenderer {

    /** CSS 里 font-family 引用的名字，必须与注册名一致 */
    public static final String FONT_FAMILY = "FangSong";

    /** 字体在 classpath 里的位置；{@link LabelJustifier} 量字宽也用同一个文件 */
    public static final String FONT_RESOURCE = "/fonts/ZhuqueFangsong-Regular.ttf";

    private ReportPdfRenderer() {
    }

    /**
     * 渲染成 PDF 字节。
     *
     * @param html 完整 HTML 文档（CSS 已内联、图片已转 data URI，不需要 baseUrl）
     */
    public static byte[] render(String html) {
        if (html == null || html.isBlank()) {
            throw new BizException("渲染内容为空");
        }
        try (ByteArrayOutputStream out = new ByteArrayOutputStream(256 * 1024)) {
            PdfRendererBuilder builder = new PdfRendererBuilder();
            builder.useFastMode();

            // 同一个字体文件注册两个字重：报告里的标题/表头是 bold，
            // 而这个字体只有一个字重，不注册 700 的话 bold 会退到默认西文字体，
            // 中文会变成方块或方框字。注册后至少保证「用对字体」。
            builder.useFont(fontSupplier(), FONT_FAMILY, 400, FontStyle.NORMAL, true);
            builder.useFont(fontSupplier(), FONT_FAMILY, 700, FontStyle.NORMAL, true);
            builder.useFont(fontSupplier(), FONT_FAMILY, 600, FontStyle.NORMAL, true);

            builder.withHtmlContent(html, null);
            builder.toStream(out);
            builder.run();

            byte[] pdf = out.toByteArray();
            if (pdf.length < 5 || pdf[0] != '%' || pdf[1] != 'P' || pdf[2] != 'D' || pdf[3] != 'F') {
                throw new BizException("PDF 渲染结果异常");
            }
            return pdf;
        } catch (IOException | RuntimeException e) {
            if (e instanceof BizException be) {
                throw be;
            }
            throw new BizException("生成 PDF 失败：" + e.getMessage());
        }
    }

    /**
     * 每次调用都要给一个<b>新的</b>流：openhtmltopdf 可能多次读取字体
     * （先探字体信息、再子集化嵌入），复用同一个流第二次就是空的。
     */
    private static com.openhtmltopdf.extend.FSSupplier<InputStream> fontSupplier() {
        return () -> {
            InputStream in = ReportPdfRenderer.class.getResourceAsStream(FONT_RESOURCE);
            if (in == null) {
                throw new IllegalStateException("缺少字体资源 " + FONT_RESOURCE);
            }
            return in;
        };
    }
}
