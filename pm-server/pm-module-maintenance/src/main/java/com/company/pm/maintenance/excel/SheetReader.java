package com.company.pm.maintenance.excel;

import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.context.AnalysisContext;
import com.alibaba.excel.event.AnalysisEventListener;
import com.alibaba.excel.metadata.data.ReadCellData;
import com.company.pm.common.exception.BizException;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 按「原始单元格」读 Excel。
 *
 * 现场表格不规整：表头可能在第 4 行，前面有标题和说明，格内写「月○」「半月×2○」。
 * 按固定表头读会错行，所以这里读成 [行][列] 的文本矩阵，再由业务层按中文关键字定位列。
 */
public final class SheetReader {

    private SheetReader() {
    }

    /** 读出全部工作表：sheetName → 行列表（每行按列下标排列，缺列补空串） */
    public static Map<String, List<List<String>>> readAll(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw BizException.param("请选择要导入的文件");
        }
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase();
        if (!name.endsWith(".xlsx") && !name.endsWith(".xls")) {
            throw BizException.param("仅支持 xlsx / xls 文件");
        }
        final Map<String, List<List<String>>> sheets = new LinkedHashMap<>();
        try (InputStream in = file.getInputStream()) {
            AnalysisEventListener<Map<Integer, String>> listener = new AnalysisEventListener<>() {
                @Override
                public void invokeHead(Map<Integer, ReadCellData<?>> headMap, AnalysisContext context) {
                    collect(context, headMap);
                }

                @Override
                public void invoke(Map<Integer, String> data, AnalysisContext context) {
                    collect(context, data);
                }

                @Override
                public void doAfterAllAnalysed(AnalysisContext context) {
                }

                private void collect(AnalysisContext context, Map<Integer, ?> data) {
                    String sheet = context.readSheetHolder() == null ? null : context.readSheetHolder().getSheetName();
                    Integer idx = context.readRowHolder() == null ? null : context.readRowHolder().getRowIndex();
                    if (sheet == null || idx == null || data == null) {
                        return;
                    }
                    List<List<String>> rows = sheets.computeIfAbsent(sheet, k -> new ArrayList<>());
                    while (rows.size() <= idx) {
                        rows.add(null);
                    }
                    rows.set(idx, toRow(data));
                }
            };
            EasyExcel.read(in, listener).headRowNumber(0).doReadAll();
        } catch (Exception e) {
            throw BizException.param("读取文件失败：" + e.getMessage());
        }
        return sheets;
    }

    private static List<String> toRow(Map<Integer, ?> data) {
        int max = -1;
        for (Integer k : data.keySet()) {
            if (k != null && k > max) {
                max = k;
            }
        }
        List<String> line = new ArrayList<>(Collections.nCopies(max + 1, ""));
        for (Map.Entry<Integer, ?> e : data.entrySet()) {
            if (e.getKey() == null || e.getValue() == null) {
                continue;
            }
            line.set(e.getKey(), normalize(e.getValue()));
        }
        return line;
    }

    /** 去掉 Excel 数字转文本带出来的 .0，去掉首尾空白与不间断空格 */
    public static String normalize(Object v) {
        if (v == null) {
            return "";
        }
        String s = String.valueOf(v).replace('\u00a0', ' ').trim();
        if (s.endsWith(".0")) {
            String head = s.substring(0, s.length() - 2);
            if (head.matches("-?\\d+")) {
                s = head;
            }
        }
        return s;
    }
}
