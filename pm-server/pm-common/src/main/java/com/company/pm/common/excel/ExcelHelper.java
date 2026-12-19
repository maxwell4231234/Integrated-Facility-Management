package com.company.pm.common.excel;

import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.context.AnalysisContext;
import com.alibaba.excel.event.AnalysisEventListener;
import com.company.pm.common.exception.BizException;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * EasyExcel 统一封装：模板下载 / 导出 / 导入（带行号）。
 */
public final class ExcelHelper {

    private ExcelHelper() {
    }

    public static <T> void write(HttpServletResponse response, String fileName, String sheet,
                                 Class<T> head, List<T> data) {
        try {
            applyHeaders(response, fileName);
            EasyExcel.write(response.getOutputStream(), head).sheet(sheet).doWrite(data);
        } catch (IOException e) {
            throw new BizException("导出失败：" + e.getMessage());
        }
    }

    /**
     * 先序列化到内存（xlsx 字节）。用于「导出内容与归档文件同源」：只序列化一次，
     * 响应输出与归档保存复用同一份字节，不再二次 EasyExcel 写盘（S6-06 合同导出）。
     */
    public static <T> byte[] toBytes(String sheet, Class<T> head, List<T> data) {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        EasyExcel.write(bos, head).sheet(sheet).doWrite(data);
        return bos.toByteArray();
    }

    /**
     * 输出已生成好的 xlsx 字节（与 {@link #write} 响应头一致）。
     * 调用方若已设置 {@code X-Export-Truncated} 等响应头并写好了
     * {@code Access-Control-Expose-Headers}，这里保留原值不覆盖。
     */
    public static void write(HttpServletResponse response, String fileName, byte[] bytes) {
        try {
            applyHeaders(response, fileName);
            response.setContentLength(bytes.length);
            response.getOutputStream().write(bytes);
            response.getOutputStream().flush();
        } catch (IOException e) {
            throw new BizException("导出失败：" + e.getMessage());
        }
    }

    private static void applyHeaders(HttpServletResponse response, String fileName) {
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setCharacterEncoding("utf-8");
        String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
        response.setHeader("Content-Disposition",
                "attachment;filename=" + encoded + ".xlsx;filename*=UTF-8''" + encoded + ".xlsx");
        // 调用方可能已追加导出截断提示头（X-Export-Truncated 等），已设置时保留原值
        String expose = response.getHeader("Access-Control-Expose-Headers");
        response.setHeader("Access-Control-Expose-Headers",
                expose == null || expose.isBlank() ? "Content-Disposition" : expose);
    }

    /**
     * 动态表头导出（列由运行时决定，如统计报表：列清单与页面列表同源，保证「导出字段 = 页面列」）。
     *
     * @param headers 列标题（顺序即列顺序）
     * @param rows    每行按 headers 顺序给值；null 写成空串
     */
    public static void writeDynamic(HttpServletResponse response, String fileName, String sheet,
                                    List<String> headers, List<List<Object>> rows) {
        try {
            applyHeaders(response, fileName);
            List<List<String>> head = new ArrayList<>(headers.size());
            for (String h : headers) {
                head.add(List.of(h));
            }
            EasyExcel.write(response.getOutputStream()).head(head).sheet(sheet).doWrite(rows);
        } catch (IOException e) {
            throw new BizException("导出失败：" + e.getMessage());
        }
    }

    public static <T> List<IndexedRow<T>> read(MultipartFile file, Class<T> head) {        if (file == null || file.isEmpty()) {
            throw BizException.param("请选择要导入的文件");
        }
        String name = file.getOriginalFilename();
        if (name == null || !(name.toLowerCase().endsWith(".xlsx") || name.toLowerCase().endsWith(".xls"))) {
            throw BizException.param("仅支持 xlsx / xls 文件");
        }
        List<IndexedRow<T>> rows = new ArrayList<>();
        try (InputStream in = file.getInputStream()) {
            EasyExcel.read(in, head, new AnalysisEventListener<T>() {
                @Override
                public void invoke(T data, AnalysisContext context) {
                    int rowNo = context.readRowHolder().getRowIndex() + 1;
                    rows.add(new IndexedRow<>(rowNo, data));
                }

                @Override
                public void doAfterAllAnalysed(AnalysisContext context) {
                }
            }).sheet().doRead();
        } catch (IOException e) {
            throw new BizException("读取文件失败：" + e.getMessage());
        }
        return rows;
    }
}
