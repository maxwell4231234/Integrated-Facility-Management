package com.company.pm.maintenance.support;

import com.company.pm.maintenance.dto.ReportItem;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReportItemConverterTest {

    @Test
    @DisplayName("items_text + extra_items 转结构化：模板项在前、补充项在后，id 连续")
    void fromText() {
        List<ReportItem> items = ReportItemConverter.fromText(
                "厅轿门触点运行状态\n抱闸间隙、制动器各销轴部位",
                "机房空调滤网清洗");

        assertEquals(3, items.size());
        assertEquals("i1", items.get(0).id());
        assertEquals("厅轿门触点运行状态", items.get(0).name());
        assertEquals(ReportItem.SOURCE_TPL, items.get(0).source());
        assertNull(items.get(0).result(), "历史数据没有结果，应为 null");

        assertEquals("i3", items.get(2).id());
        assertEquals("机房空调滤网清洗", items.get(2).name());
        assertEquals(ReportItem.SOURCE_EXTRA, items.get(2).source());
    }

    @Test
    @DisplayName("空行与首尾空白被过滤")
    void fromTextIgnoresBlankLines() {
        List<ReportItem> items = ReportItemConverter.fromText("  a  \n\n  \nb\n", "  ");
        assertEquals(2, items.size());
        assertEquals("a", items.get(0).name());
        assertEquals("b", items.get(1).name());
    }

    @Test
    @DisplayName("两个字段都为空时返回空列表")
    void fromTextEmpty() {
        assertTrue(ReportItemConverter.fromText(null, null).isEmpty());
        assertTrue(ReportItemConverter.fromText("", "").isEmpty());
    }

    @Test
    @DisplayName("转回纯文本只保留名称 —— 保证旧版本渲染不出双括号")
    void toTextOnlyNames() {
        List<ReportItem> items = List.of(
                new ReportItem("i1", "厅轿门触点运行状态", ReportItem.SOURCE_TPL, "OK", "", ""),
                new ReportItem("i2", "抱闸间隙", ReportItem.SOURCE_TPL, "NG", "间隙 0.8mm", ""),
                new ReportItem("i3", "机房空调滤网清洗", ReportItem.SOURCE_EXTRA, "NA", "", ""));

        String text = ReportItemConverter.toText(items);

        assertEquals("厅轿门触点运行状态\n抱闸间隙\n机房空调滤网清洗", text);
        assertFalse(text.contains("合格"), "纯文本视图不应含结果，否则旧版本会渲染成「名称　合格（　　）」");
        assertFalse(text.contains("（　　）"), "括号由前端拼，文本里不能带");
    }

    @Test
    @DisplayName("JSON 往返不丢字段")
    void jsonRoundTrip() {
        List<ReportItem> src = List.of(
                new ReportItem("i1", "厅轿门触点运行状态", ReportItem.SOURCE_TPL, "OK", "", ""),
                new ReportItem("i2", "抱闸间隙", ReportItem.SOURCE_TPL, "NG", "间隙 0.8mm", "已调整至 0.4mm"));

        String json = ReportItemConverter.toJson(src);
        List<ReportItem> back = ReportItemConverter.fromJson(json);

        assertEquals(src, back);
        assertTrue(json.contains("\"action\":\"已调整至 0.4mm\""));
    }

    @Test
    @DisplayName("非法 JSON 返回空列表，不抛异常")
    void fromJsonInvalid() {
        assertTrue(ReportItemConverter.fromJson("not json").isEmpty());
        assertTrue(ReportItemConverter.fromJson("").isEmpty());
        assertTrue(ReportItemConverter.fromJson(null).isEmpty());
    }

    @Test
    @DisplayName("照片页升级：给 slot 补 itemRef:null，结构不变")
    void normalizePhotoPages() {
        String old = "[{\"type\":\"grid6\",\"slots\":[{\"cap\":\"轿顶\"},{\"cap\":\"\"}]}]";
        String out = ReportItemConverter.normalizePhotoPages(old);

        assertTrue(out.contains("\"itemRef\":null"));
        assertTrue(out.contains("\"cap\":\"轿顶\""), "原有 cap 必须保留");
        assertTrue(out.startsWith("["), "外层仍是数组 —— 旧代码读数组才不会崩");
    }

    @Test
    @DisplayName("已经是新结构时原样返回，避免无意义写库")
    void normalizePhotoPagesIdempotent() {
        String v2 = "[{\"type\":\"grid6\",\"slots\":[{\"cap\":\"轿顶\",\"itemRef\":\"i3\"}]}]";
        assertEquals(v2, ReportItemConverter.normalizePhotoPages(v2));
    }

    @Test
    @DisplayName("非数组或非法 JSON 原样返回")
    void normalizePhotoPagesInvalid() {
        assertEquals("{\"a\":1}", ReportItemConverter.normalizePhotoPages("{\"a\":1}"));
        assertEquals("bad", ReportItemConverter.normalizePhotoPages("bad"));
        assertNull(ReportItemConverter.normalizePhotoPages(null));
    }

    @Test
    @DisplayName("photoPagesHasItemRef 用于迁移器判断是否已处理")
    void hasItemRef() {
        assertTrue(ReportItemConverter.photoPagesHasItemRef("[{\"slots\":[{\"itemRef\":null}]}]"));
        assertFalse(ReportItemConverter.photoPagesHasItemRef("[{\"slots\":[{\"cap\":\"x\"}]}]"));
        assertTrue(ReportItemConverter.photoPagesHasItemRef(""), "空值视为无需处理");
    }

    // ---------------------------------------------------------------- 规范化

    @Test
    @DisplayName("规范化：id 一律重排，不信任前端传来的 id")
    void normalizeReassignsIds() {
        List<ReportItem> raw = List.of(
                new ReportItem("x9", "第一项", ReportItem.SOURCE_TPL, null, null, null),
                new ReportItem("x9", "第二项", ReportItem.SOURCE_TPL, null, null, null),
                new ReportItem(null, "第三项", ReportItem.SOURCE_EXTRA, null, null, null));

        List<ReportItem> out = ReportItemConverter.normalize(raw);

        assertEquals(List.of("i1", "i2", "i3"), out.stream().map(ReportItem::id).toList(),
                "重复或缺失的 id 会让照片挂错项，必须按顺序重排");
    }

    @Test
    @DisplayName("规范化：空名称项丢弃，名称去首尾空白")
    void normalizeDropsBlankNames() {
        List<ReportItem> raw = List.of(
                new ReportItem("i1", "  检查项甲  ", ReportItem.SOURCE_TPL, null, null, null),
                new ReportItem("i2", "   ", ReportItem.SOURCE_TPL, null, null, null),
                new ReportItem("i3", null, ReportItem.SOURCE_TPL, null, null, null),
                new ReportItem("i4", "检查项乙", ReportItem.SOURCE_TPL, null, null, null));

        List<ReportItem> out = ReportItemConverter.normalize(raw);

        assertEquals(2, out.size());
        assertEquals("检查项甲", out.get(0).name());
        assertEquals("检查项乙", out.get(1).name());
        assertEquals("i2", out.get(1).id(), "丢弃后 id 仍连续");
    }

    @Test
    @DisplayName("规范化：非法 source 当模板项，空 result 归一为 null")
    void normalizeSourceAndResult() {
        List<ReportItem> raw = List.of(
                new ReportItem("i1", "甲", "模板", "", "", ""),
                new ReportItem("i2", "乙", null, "OK", "", ""));

        List<ReportItem> out = ReportItemConverter.normalize(raw);

        assertEquals(ReportItem.SOURCE_TPL, out.get(0).source());
        assertNull(out.get(0).result(), "空串要归一为 null，否则打印判断会走错分支");
        assertEquals("OK", out.get(1).result());
    }

    @Test
    @DisplayName("规范化：非法 result 直接报错，不静默吞掉")
    void normalizeRejectsBadResult() {
        List<ReportItem> raw = List.of(
                new ReportItem("i1", "甲", ReportItem.SOURCE_TPL, "合格", null, null));

        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> ReportItemConverter.normalize(raw));
        assertTrue(e.getMessage().contains("合格"));
    }

    @Test
    @DisplayName("规范化：名称超长、条数超限都报错")
    void normalizeRejectsTooLong() {
        String longName = "字".repeat(ReportItemConverter.MAX_NAME_LEN + 1);
        assertThrows(IllegalArgumentException.class, () -> ReportItemConverter.normalize(
                List.of(new ReportItem("i1", longName, ReportItem.SOURCE_TPL, null, null, null))));

        List<ReportItem> tooMany = new java.util.ArrayList<>();
        for (int i = 0; i <= ReportItemConverter.MAX_ITEMS; i++) {
            tooMany.add(new ReportItem("i" + i, "项" + i, ReportItem.SOURCE_TPL, null, null, null));
        }
        assertThrows(IllegalArgumentException.class, () -> ReportItemConverter.normalize(tooMany));
    }

    @Test
    @DisplayName("规范化：null / 空列表返回空列表，不抛异常")
    void normalizeEmpty() {
        assertTrue(ReportItemConverter.normalize(null).isEmpty());
        assertTrue(ReportItemConverter.normalize(List.of()).isEmpty());
    }

    @Test
    @DisplayName("双写拆分：items_text 只放模板项、extra_items 只放补充项")
    void namesOfSplitsBySource() {
        List<ReportItem> items = List.of(
                ReportItem.tpl("i1", "甲"),
                ReportItem.tpl("i2", "乙"),
                ReportItem.extra("i3", "补充丙"));

        assertEquals("甲\n乙", ReportItemConverter.namesOf(items, ReportItem.SOURCE_TPL));
        assertEquals("补充丙", ReportItemConverter.namesOf(items, ReportItem.SOURCE_EXTRA));
        assertEquals("", ReportItemConverter.namesOf(List.of(), ReportItem.SOURCE_EXTRA));
        assertEquals("", ReportItemConverter.namesOf(null, ReportItem.SOURCE_TPL));
    }

    @Test
    @DisplayName("拆分后再拼回文本，与旧版 splitLines 的结果一致（回滚闭环）")
    void splitRoundTripWithOldEditor() {
        // 旧编辑器：itemsText 拆成 items 区、extraItems 拆成补充区
        List<ReportItem> items = ReportItemConverter.fromText("甲\n乙", "丙\n丁");
        String tplText = ReportItemConverter.namesOf(items, ReportItem.SOURCE_TPL);
        String extraText = ReportItemConverter.namesOf(items, ReportItem.SOURCE_EXTRA);

        // 旧编辑器保存时按同样方式回传，重新解析后不应重复也不应丢失
        List<ReportItem> again = ReportItemConverter.fromText(tplText, extraText);
        assertEquals(items, again);
    }
}
