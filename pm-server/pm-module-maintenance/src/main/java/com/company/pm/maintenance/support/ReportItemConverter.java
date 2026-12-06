package com.company.pm.maintenance.support;

import com.company.pm.maintenance.dto.ReportItem;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 检查项的文本 ⇄ 结构互转，以及照片页结构升级。
 *
 * <p>全部是纯函数，不依赖 Spring，便于单测。
 *
 * <p><b>关于 {@link #toText}</b>：只输出「名称」，不含结果。
 * 因为旧版渲染逻辑是 {@code 序号、名称（　　）}——括号由前端自己拼。
 * 如果文本里带结果，回滚到旧版本就会显示成「名称　合格（　　）」，重复且错乱。
 * 所以纯文本视图只承担「旧版本能读 + 能 LIKE 检索」的职责，结果信息只在 items_json。
 */
public final class ReportItemConverter {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ReportItemConverter() {
    }

    /**
     * {@code items_text} + {@code extra_items} → 结构化列表。
     * 模板项在前（source=tpl），补充项在后（source=extra），id 从 i1 连续编号。
     */
    public static List<ReportItem> fromText(String itemsText, String extraItems) {
        List<ReportItem> out = new ArrayList<>();
        int n = 1;
        for (String line : splitLines(itemsText)) {
            out.add(ReportItem.tpl("i" + n++, line));
        }
        for (String line : splitLines(extraItems)) {
            out.add(ReportItem.extra("i" + n++, line));
        }
        return out;
    }

    /**
     * 结构化列表 → 纯文本视图（只存名称，一行一项）。
     * 与旧版 {@code items_text} 格式完全一致，保证回滚后旧代码渲染正常。
     */
    public static String toText(List<ReportItem> items) {
        if (items == null || items.isEmpty()) {
            return "";
        }
        return items.stream()
                .map(ReportItem::name)
                .filter(s -> s != null && !s.isBlank())
                .map(String::trim)
                .collect(Collectors.joining("\n"));
    }

    public static String toJson(List<ReportItem> items) {
        try {
            return MAPPER.writeValueAsString(items == null ? List.of() : items);
        } catch (Exception e) {
            throw new IllegalStateException("检查项序列化失败", e);
        }
    }

    /** 解析失败返回空列表（调用方回退到文本解析），不抛异常 */
    public static List<ReportItem> fromJson(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            List<ReportItem> list = MAPPER.readValue(json, new TypeReference<List<ReportItem>>() {
            });
            return list == null ? List.of() : list;
        } catch (Exception e) {
            return List.of();
        }
    }

    /**
     * 照片页结构升级：给每个 slot 补上 {@code itemRef: null}（已存在则不动）。
     *
     * <p>只加内层字段，不改外层数组结构 —— 旧代码读 slots 时只取 {@code cap}，
     * 多出来的 {@code itemRef} 会被忽略，所以这一步是向后兼容的。
     *
     * @return 升级后的 JSON；无需改动或解析失败时原样返回
     */
    public static String normalizePhotoPages(String json) {
        if (json == null || json.isBlank()) {
            return json;
        }
        try {
            JsonNode root = MAPPER.readTree(json);
            if (!root.isArray()) {
                return json;
            }
            boolean changed = false;
            for (JsonNode page : root) {
                JsonNode slots = page.get("slots");
                if (slots == null || !slots.isArray()) {
                    continue;
                }
                for (JsonNode slot : slots) {
                    if (slot instanceof ObjectNode obj && !obj.has("itemRef")) {
                        obj.putNull("itemRef");
                        changed = true;
                    }
                }
            }
            return changed ? MAPPER.writeValueAsString(root) : json;
        } catch (Exception e) {
            // 结构异常的报告不强行改写，留给人工处理
            return json;
        }
    }

    /** 照片页是否已经是新结构（用于迁移器判断是否还需处理） */
    public static boolean photoPagesHasItemRef(String json) {
        if (json == null || json.isBlank()) {
            return true;
        }
        return json.contains("\"itemRef\"");
    }

    private static List<String> splitLines(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        return text.lines()
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }
}
