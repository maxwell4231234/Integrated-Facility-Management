package com.company.pm.inspection.support;

import com.company.pm.common.exception.BizException;
import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.dto.request.InsRecordSubmitRequest.ItemAnswer;
import com.company.pm.inspection.entity.InsRecordItem;
import com.company.pm.inspection.entity.InsTplItem;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 判定引擎。锁死方案 §4.5 的口径，以及六条提交校验里能纯函数验证的部分（照片归属要看库，不在这里）。
 *
 * <p>重点覆盖三件现场容易扯皮的事：
 * <ol>
 *   <li><b>边界值</b>：抄表刚好等于上限必须算合格，不能因为 {@code >} / {@code >=} 写反把好设备判成 NG</li>
 *   <li><b>客户端传的 judge 不采信</b>：传 OK 但数值越界，落库仍是 NG</li>
 *   <li><b>覆盖率</b>：少传一项、多传一项、同一项传两次都必须 13014，不能悄悄少判一项</li>
 * </ol>
 */
class InsJudgeEngineTest {

    private final InsJudgeEngine engine = new InsJudgeEngine();

    // ---------------------------------------------------------------- CHECK

    @Test
    @DisplayName("CHECK：勾『异常』判 NG，勾『正常』判 OK")
    void checkJudges() {
        InsTplItem item = item(1L, InsConstants.ITEM_CHECK, InsConstants.JUDGE_NORMAL);
        assertEquals(InsConstants.NG, engine.judge(item, check("ABNORMAL"), false));
        assertEquals(InsConstants.OK, engine.judge(item, check("OK"), false));
        // 大小写不敏感：客户端老版本传小写
        assertEquals(InsConstants.NG, engine.judge(item, check("abnormal"), false));
    }

    @Test
    @DisplayName("CHECK：空值按 required 处理，非法字符串直接 13014（不猜）")
    void checkInvalid() {
        assertEquals(InsConstants.NA, engine.judge(item(1L, InsConstants.ITEM_CHECK, InsConstants.JUDGE_NORMAL), check(null), false));

        InsTplItem required = item(1L, InsConstants.ITEM_CHECK, InsConstants.JUDGE_NORMAL);
        required.setRequired(1);
        assertEquals(InsConstants.ERR_PARAM_INVALID, assertThrows(BizException.class,
                () -> engine.judge(required, check("  "), false)).getCode());

        assertEquals(InsConstants.ERR_PARAM_INVALID, assertThrows(BizException.class,
                () -> engine.judge(item(1L, InsConstants.ITEM_CHECK, InsConstants.JUDGE_NORMAL),
                check("不正常"), false)).getCode());
    }

    // ---------------------------------------------------------------- NUMBER

    @Test
    @DisplayName("断言 10：数值超上限 / 低于下限判 NG，等于上下限算合格")
    void numberOutOfRange() {
        InsTplItem item = number(1L, "0", "100");
        assertEquals(InsConstants.NG, engine.judge(item, num("100.01"), false));
        assertEquals(InsConstants.NG, engine.judge(item, num("-0.01"), false));
        assertEquals(InsConstants.OK, engine.judge(item, num("100"), false));
        assertEquals(InsConstants.OK, engine.judge(item, num("0"), false));
        assertEquals(InsConstants.OK, engine.judge(item, num("37.5"), false));
    }

    @Test
    @DisplayName("NUMBER：没配阈值（judge_type=NORMAL）只收值，一律 OK")
    void numberWithoutThreshold() {
        InsTplItem item = item(1L, InsConstants.ITEM_NUMBER, InsConstants.JUDGE_NORMAL);
        item.setMinVal(new BigDecimal("0"));
        item.setMaxVal(new BigDecimal("10"));
        assertEquals(InsConstants.OK, engine.judge(item, num("999"), false));
    }

    @Test
    @DisplayName("NUMBER：空值必填报错，非必填判 NA")
    void numberMissing() {
        assertEquals(InsConstants.NA, engine.judge(number(1L, "0", "100"), num(null), false));

        InsTplItem required = number(1L, "0", "100");
        required.setRequired(1);
        assertEquals(InsConstants.ERR_PARAM_INVALID, assertThrows(BizException.class,
                () -> engine.judge(required, num(null), false)).getCode());
    }

    // ---------------------------------------------------------------- SINGLE / MULTI

    @Test
    @DisplayName("SINGLE：选合格项 OK、选不合格项 NG、选模板外的值 13014")
    void singleOption() {
        InsTplItem item = item(1L, InsConstants.ITEM_SINGLE, InsConstants.JUDGE_OPTION);
        item.setOptionsJson(OPTIONS);

        assertEquals(InsConstants.OK, engine.judge(item, opts("[\"GOOD\"]"), false));
        assertEquals(InsConstants.NG, engine.judge(item, opts("[\"BAD\"]"), false));
        // 单选老客户端可能只传裸字符串
        assertEquals(InsConstants.OK, engine.judge(item, opts("GOOD"), false));
        assertEquals(InsConstants.ERR_PARAM_INVALID, assertThrows(BizException.class,
                () -> engine.judge(item, opts("[\"UNKNOWN\"]"), false)).getCode());
    }

    @Test
    @DisplayName("MULTI：勾中的选项全是合格项才 OK，有一个不合格就 NG")
    void multiOption() {
        InsTplItem item = item(1L, InsConstants.ITEM_MULTI, InsConstants.JUDGE_OPTION);
        item.setOptionsJson(OPTIONS);

        assertEquals(InsConstants.OK, engine.judge(item, opts("[\"GOOD\"]"), false));
        assertEquals(InsConstants.OK, engine.judge(item, opts("[\"GOOD\",\"GOOD2\"]"), false));
        assertEquals(InsConstants.NG, engine.judge(item, opts("[\"GOOD\",\"BAD\"]"), false));
        assertEquals(InsConstants.NG, engine.judge(item, opts("[\"BAD\"]"), false));
    }

    @Test
    @DisplayName("选项：空值必填报错 / 非必填 NA；ok 字段是字符串 true 也认")
    void optionEdgeCases() {
        InsTplItem item = item(1L, InsConstants.ITEM_SINGLE, InsConstants.JUDGE_OPTION);
        item.setOptionsJson(OPTIONS);
        assertEquals(InsConstants.NA, engine.judge(item, opts("[]"), false));

        item.setOptionsJson("[{\"v\":\"A\",\"ok\":\"true\"},{\"v\":\"B\",\"ok\":false}]");
        assertEquals(InsConstants.OK, engine.judge(item, opts("[\"A\"]"), false));
        assertEquals(InsConstants.NG, engine.judge(item, opts("[\"B\"]"), false));
    }

    @Test
    @DisplayName("optionAllOk 静态口径：空值 false、未知 false、模板没配选项 true")
    void optionAllOkDirect() {
        assertFalse(InsJudgeEngine.optionAllOk(OPTIONS, null));
        assertTrue(InsJudgeEngine.optionAllOk(OPTIONS, "[\"GOOD\"]"));
        assertFalse(InsJudgeEngine.optionAllOk(OPTIONS, "[\"NOPE\"]"));
        assertTrue(InsJudgeEngine.optionAllOk(null, "[\"ANY\"]"));
    }

    // ---------------------------------------------------------------- PHOTO

    @Test
    @DisplayName("断言 11：photo_required 未拍照提交返回参数错误（13014）")
    void photoRequired() {
        InsTplItem item = item(1L, InsConstants.ITEM_CHECK, InsConstants.JUDGE_NORMAL);
        item.setPhotoRequired(1);

        BizException ex = assertThrows(BizException.class, () -> engine.evaluate(
                List.of(item), List.of(check("OK"))));
        assertEquals(InsConstants.ERR_PARAM_INVALID, ex.getCode());
        assertTrue(ex.getMessage().contains("要求拍照"), ex.getMessage());
    }

    @Test
    @DisplayName("PHOTO：有照片 OK；没照片必填报错、非必填 NA")
    void photoItem() {
        InsTplItem item = item(1L, InsConstants.ITEM_PHOTO, InsConstants.JUDGE_NONE);
        assertEquals(InsConstants.OK, engine.judge(item, withPhotos(check(null), 11L), true));
        assertEquals(InsConstants.NA, engine.judge(item, check(null), false));

        item.setRequired(1);
        assertEquals(InsConstants.ERR_PARAM_INVALID, assertThrows(BizException.class,
                () -> engine.judge(item, check(null), false)).getCode());
    }

    // ---------------------------------------------------------------- TEXT / NONE

    @Test
    @DisplayName("TEXT 只收值不判定：有值 NA、必填空值 13014")
    void textItem() {
        InsTplItem item = item(1L, InsConstants.ITEM_TEXT, InsConstants.JUDGE_NORMAL);
        assertEquals(InsConstants.NA, engine.judge(item, text("机组运行平稳"), false));
        assertEquals(InsConstants.NA, engine.judge(item, text(""), false));

        item.setRequired(1);
        assertEquals(InsConstants.ERR_PARAM_INVALID, assertThrows(BizException.class,
                () -> engine.judge(item, text("  "), false)).getCode());
    }

    @Test
    @DisplayName("judge_type=NONE：有值也不打判定，统一 NA")
    void judgeNone() {
        InsTplItem check = item(1L, InsConstants.ITEM_CHECK, InsConstants.JUDGE_NONE);
        assertEquals(InsConstants.NA, engine.judge(check, check("ABNORMAL"), false));

        InsTplItem number = item(1L, InsConstants.ITEM_NUMBER, InsConstants.JUDGE_NONE);
        assertEquals(InsConstants.NA, engine.judge(number, num("999"), false));
    }

    // ---------------------------------------------------------------- 整单 evaluate

    @Test
    @DisplayName("整单：明细全合格 → result=NORMAL，明细条数 = 模板项数")
    void evaluateAllOk() {
        List<InsTplItem> tpl = List.of(
                item(1L, InsConstants.ITEM_CHECK, InsConstants.JUDGE_NORMAL),
                number(2L, "0", "100"),
                text(3L));
        InsJudgeEngine.Outcome out = engine.evaluate(tpl,
                List.of(check(1L, "OK"), num(2L, "50"), text(3L, "正常")));

        assertEquals(InsConstants.RESULT_NORMAL, out.result());
        assertEquals(0, out.abnormalCount());
        assertEquals(3, out.items().size());
        assertFalse(out.abnormal());
        assertEquals(InsConstants.OK, out.items().get(0).getJudge());
        assertEquals(InsConstants.NA, out.items().get(2).getJudge());
    }

    @Test
    @DisplayName("整单：任一 NG → result=ABNORMAL，abnormalCount 只数 NG（NA 不算）")
    void evaluateAbnormal() {
        List<InsTplItem> tpl = List.of(
                item(1L, InsConstants.ITEM_CHECK, InsConstants.JUDGE_NORMAL),
                number(2L, "0", "100"),
                text(3L));
        ItemAnswer bad = num(2L, "120");
        bad.setRemark("压缩机电流偏高");
        InsJudgeEngine.Outcome out = engine.evaluate(tpl,
                List.of(check(1L, "OK"), bad, text(3L, "电流偏大")));

        assertEquals(InsConstants.RESULT_ABNORMAL, out.result());
        assertEquals(1, out.abnormalCount());
        assertEquals(InsConstants.NG, out.items().get(1).getJudge());
        assertEquals("压缩机电流偏高", out.items().get(1).getRemark());
    }

    @Test
    @DisplayName("客户端传 judge=OK 但数值越界：落库仍是 NG（不可信输入）")
    void clientJudgeIgnored() {
        InsTplItem item = number(1L, "0", "100");
        ItemAnswer a = num("999");
        a.setJudge(InsConstants.OK);
        a.setRemark("表计爆表");

        InsJudgeEngine.Outcome out = engine.evaluate(List.of(item), List.of(a));
        assertEquals(InsConstants.NG, out.items().get(0).getJudge());
        assertEquals(InsConstants.RESULT_ABNORMAL, out.result());
    }

    @Test
    @DisplayName("NG 项必须写异常说明，否则 13014")
    void ngRequiresRemark() {
        InsTplItem item = number(1L, "0", "100");
        BizException ex = assertThrows(BizException.class,
                () -> engine.evaluate(List.of(item), List.of(num("101"))));
        assertEquals(InsConstants.ERR_PARAM_INVALID, ex.getCode());
        assertTrue(ex.getMessage().contains("异常说明"), ex.getMessage());

        // 只填空格也算没填
        ItemAnswer blank = num("101");
        blank.setRemark("   ");
        assertEquals(InsConstants.ERR_PARAM_INVALID, assertThrows(BizException.class,
                () -> engine.evaluate(List.of(item), List.of(blank))).getCode());
    }

    @Test
    @DisplayName("覆盖率：少传 / 多传 / 重复传都是 13014")
    void coverage() {
        List<InsTplItem> tpl = List.of(item(1L, InsConstants.ITEM_CHECK, InsConstants.JUDGE_NORMAL), text(2L));

        BizException missing = assertThrows(BizException.class,
                () -> engine.evaluate(tpl, List.of(check(1L, "OK"))));
        assertEquals(InsConstants.ERR_PARAM_INVALID, missing.getCode());
        assertTrue(missing.getMessage().startsWith("缺少点检项"), missing.getMessage());

        InsTplItem extra = item(9L, InsConstants.ITEM_CHECK, InsConstants.JUDGE_NORMAL);
        BizException unknown = assertThrows(BizException.class,
                () -> engine.evaluate(tpl,
                List.of(check(1L, "OK"), text(2L, "a"), itemAnswer(extra.getId(), "OK"))));
        assertEquals(InsConstants.ERR_PARAM_INVALID, unknown.getCode());
        assertTrue(unknown.getMessage().contains("不属于该模板版本"), unknown.getMessage());

        BizException dup = assertThrows(BizException.class,
                () -> engine.evaluate(tpl,
                List.of(check(1L, "OK"), text(2L, "a"), check(1L, "OK"))));
        assertEquals(InsConstants.ERR_PARAM_INVALID, dup.getCode());
        assertTrue(dup.getMessage().startsWith("项目重复提交"), dup.getMessage());
    }

    @Test
    @DisplayName("明细按 sort_no 落库，与客户端提交顺序无关")
    void rowsFollowSortNo() {
        InsTplItem a = item(1L, InsConstants.ITEM_CHECK, InsConstants.JUDGE_NORMAL);
        a.setSortNo(20);
        a.setItemName("第二项");
        InsTplItem b = item(2L, InsConstants.ITEM_CHECK, InsConstants.JUDGE_NORMAL);
        b.setSortNo(10);
        b.setItemName("第一项");

        InsJudgeEngine.Outcome out = engine.evaluate(List.of(a, b),
                List.of(itemAnswer(1L, "OK"), itemAnswer(2L, "OK")));
        assertEquals("第一项", out.items().get(0).getItemName());
        assertEquals(10, out.items().get(0).getSortNo());
        assertEquals("第二项", out.items().get(1).getItemName());
    }

    @Test
    @DisplayName("照片：明细里的照片按顺序去重汇总，photoCount 用于回填 ins_record")
    void photoAggregation() {
        InsTplItem a = item(1L, InsConstants.ITEM_CHECK, InsConstants.JUDGE_NORMAL);
        a.setPhotoRequired(1);
        InsTplItem b = item(2L, InsConstants.ITEM_PHOTO, InsConstants.JUDGE_NONE);

        ItemAnswer first = withPhotos(check(1L, "OK"), 11L, 12L, 11L);
        ItemAnswer second = withPhotos(answer(2L), 12L, 13L);

        InsJudgeEngine.Outcome out = engine.evaluate(List.of(a, b), List.of(first, second));
        assertEquals(List.of(11L, 12L, 13L), out.photoIds());
        assertEquals(3, out.photoCount());
    }

    @Test
    @DisplayName("模板版本一个项目都没有：直接拒，不写空记录")
    void emptyTemplate() {
        assertEquals(InsConstants.ERR_PARAM_INVALID, assertThrows(BizException.class,
                () -> engine.evaluate(List.of(), List.of())).getCode());
    }

    @Test
    @DisplayName("明细行字段快照：itemName / itemType 取模板版本，不取项目库当前值")
    void rowSnapshot() {
        InsTplItem item = number(1L, "0", "100");
        item.setItemName("排气压力");
        item.setUnit("MPa");
        InsRecordItem row = engine.evaluate(List.of(item), List.of(num("50"))).items().get(0);

        assertEquals(1L, row.getTplItemId());
        assertEquals("排气压力", row.getItemName());
        assertEquals(InsConstants.ITEM_NUMBER, row.getItemType());
        assertEquals(new BigDecimal("50"), row.getValueNum());
        assertNull(row.getRecordId());
        assertNull(row.getRemark());
    }

    // ---------------------------------------------------------------- fixtures

    private static final String OPTIONS = "[{\"v\":\"GOOD\",\"ok\":true},{\"v\":\"GOOD2\",\"ok\":true},{\"v\":\"BAD\",\"ok\":false}]";

    private static InsTplItem item(Long id, String type, String judgeType) {
        InsTplItem i = new InsTplItem();
        i.setId(id);
        i.setItemName("项目" + id);
        i.setItemType(type);
        i.setJudgeType(judgeType);
        i.setRequired(0);
        i.setPhotoRequired(0);
        i.setSortNo(10);
        return i;
    }

    private static InsTplItem number(Long id, String min, String max) {
        InsTplItem i = item(id, InsConstants.ITEM_NUMBER, InsConstants.JUDGE_RANGE);
        i.setMinVal(new BigDecimal(min));
        i.setMaxVal(new BigDecimal(max));
        return i;
    }

    private static InsTplItem text(Long id) {
        return item(id, InsConstants.ITEM_TEXT, InsConstants.JUDGE_NORMAL);
    }

    private static ItemAnswer itemAnswer(Long tplItemId, String valueText) {
        ItemAnswer a = new ItemAnswer();
        a.setTplItemId(tplItemId);
        a.setValueText(valueText);
        return a;
    }

    /** 只有 id、没有任何值的明细（未填） */
    private static ItemAnswer answer(Long tplItemId) {
        return itemAnswer(tplItemId, null);
    }

    /** 单项场景（模板只有一个项目）默认挂到 id=1 */
    private static ItemAnswer check(String valueText) {
        return check(1L, valueText);
    }

    private static ItemAnswer check(Long id, String valueText) {
        return itemAnswer(id, valueText);
    }

    private static ItemAnswer text(String value) {
        return text(3L, value);
    }

    private static ItemAnswer text(Long id, String value) {
        return itemAnswer(id, value);
    }

    private static ItemAnswer num(String value) {
        return num(1L, value);
    }

    private static ItemAnswer num(Long id, String value) {
        ItemAnswer a = new ItemAnswer();
        a.setTplItemId(id);
        a.setValueNum(value == null ? null : new BigDecimal(value));
        return a;
    }

    private static ItemAnswer opts(String valueJson) {
        return opts(1L, valueJson);
    }

    private static ItemAnswer opts(Long id, String valueJson) {
        ItemAnswer a = new ItemAnswer();
        a.setTplItemId(id);
        a.setValueJson(valueJson);
        return a;
    }

    private static ItemAnswer withPhotos(ItemAnswer a, Long... ids) {
        a.setPhotoIds(List.of(ids));
        return a;
    }
}
