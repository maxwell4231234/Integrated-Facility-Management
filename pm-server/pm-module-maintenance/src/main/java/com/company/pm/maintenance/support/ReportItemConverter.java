package com.company.pm.maintenance.support;

import com.company.pm.maintenance.constant.MntConstants;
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

    /** 单份报告的检查项条数上限，防滥用（正常模板 10~30 条，补充项几十条） */
    public static final int MAX_ITEMS = 200;
    public static final int MAX_NAME_LEN = 200;
    public static final int MAX_TEXT_LEN = 500;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ReportItemConverter() {
    }

    /**
     * 服务端规范化：<b>不信任前端传来的 id 与顺序</b>。
     *
     * <ul>
     *   <li>id 一律按 i1..iN 重排 —— 前端若重复或乱序，照片的 itemRef 会挂错人</li>
     *   <li>名称去空白，空名称项丢弃（与旧版 splitLines 过滤空行保持一致）</li>
     *   <li>source 只认 tpl / extra，其它值当 tpl</li>
     *   <li>result 只认 OK / NG / NA / 空，其它值直接报错（静默吞掉会让人以为填上了）</li>
     * </ul>
     *
     * @throws IllegalArgumentException 条数、长度或结果值不合法
     */
    public static List<ReportItem> normalize(List<ReportItem> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        if (raw.size() > MAX_ITEMS) {
            throw new IllegalArgumentException("检查项最多 " + MAX_ITEMS + " 条");
        }
        List<ReportItem> out = new ArrayList<>(raw.size());
        int n = 1;
        for (ReportItem it : raw) {
            if (it == null) {
                continue;
            }
            String name = trim(it.name());
            if (name.isEmpty()) {
                continue;
            }
            if (name.length() > MAX_NAME_LEN) {
                throw new IllegalArgumentException("检查项名称不能超过 " + MAX_NAME_LEN + " 字："
                        + name.substring(0, 20) + "…");
            }
            String result = trim(it.result());
            if (!MntConstants.isValidResult(result)) {
                throw new IllegalArgumentException("检查结果只能是 OK / NG / NA，收到：" + result);
            }
            String source = ReportItem.SOURCE_EXTRA.equals(it.source())
                    ? ReportItem.SOURCE_EXTRA : ReportItem.SOURCE_TPL;
            out.add(new ReportItem(
                    "i" + n++,
                    name,
                    source,
                    result.isEmpty() ? null : result,
                    clip(trim(it.note()), "检查项说明"),
                    clip(trim(it.action()), "处理措施")));
        }
        return out;
    }

    /** 取某一来源的全部名称，一行一个（用于双写 items_text / extra_items） */
    public static String namesOf(List<ReportItem> items, String source) {
        if (items == null || items.isEmpty()) {
            return "";
        }
        return items.stream()
                .filter(i -> source.equals(i.source()))
                .map(ReportItem::name)
                .collect(Collectors.joining("\n"));
    }

    private static String clip(String s, String what) {
        if (s != null && s.length() > MAX_TEXT_LEN) {
            throw new IllegalArgumentException(what + "不能超过 " + MAX_TEXT_LEN + " 字");
        }
        return s;
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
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
