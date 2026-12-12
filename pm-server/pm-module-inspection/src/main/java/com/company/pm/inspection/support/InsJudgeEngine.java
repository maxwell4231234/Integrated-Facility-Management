package com.company.pm.inspection.support;

import com.company.pm.common.exception.BizException;
import com.company.pm.common.util.JsonUtils;
import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.dto.request.InsRecordSubmitRequest.ItemAnswer;
import com.company.pm.inspection.entity.InsRecordItem;
import com.company.pm.inspection.entity.InsTplItem;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 判定引擎：模板项 + 现场填的值 + 照片 → 明细判定（OK / NG / NA）与记录总体结果。
 *
 * <p>纯函数，不碰库、不碰事务，边界全部由 {@code InsJudgeEngineTest} 固定。照片的
 * <b>归属</b>校验要查库（是不是当前执行人上传的），放在 {@code InsPhotoService.bindToRecord}，
 * 本类只负责「有没有照片」。
 *
 * <p>判定口径与方案 §4.5 一致，几处按现场可操作性做了收口（都在这里写死，不留配置）：
 * <ul>
 *   <li><b>CHECK</b> —— {@code ABNORMAL} → {@code NG}，{@code OK} → {@code OK}；
 *       空值按 {@code required} 处理；别的字符串<b>报参数错误</b>，不猜</li>
 *   <li><b>NUMBER</b> —— {@code judge_type=RANGE} 且上下限齐全时越界判 {@code NG}，
 *       <b>等于上下限算合格</b>（现场抄表刚好到边界不该被罚）；没配阈值一律 {@code OK}</li>
 *   <li><b>SINGLE / MULTI</b> —— 勾的选项<b>全部</b>是合格项才算 {@code OK}；
 *       多选里只要有一个不合格项就是 {@code NG}（宁可误报也不漏报）；
 *       勾了模板里没有的值直接报参数错误，避免前端老版本把脏值写进库</li>
 *   <li><b>PHOTO</b> —— 有照片 {@code OK}；没照片按 {@code required} 处理</li>
 *   <li><b>TEXT</b> —— 只收值不判定，统一 {@code NA}（要判定就用 CHECK / SINGLE）</li>
 *   <li><b>{@code judge_type=NONE}</b> —— 有值的类型一律 {@code NA}（照收值，不打判定）</li>
 * </ul>
 *
 * <p><b>客户端传的 {@code judge} 一律忽略。</b>它是不可信输入，落库的判定只能由这里算出来。
 */
@Component
public class InsJudgeEngine {

    /** 明细备注上限，与 {@code ins_record_item.remark} 列宽对齐 */
    private static final int MAX_REMARK = 500;

    /**
     * 校验并判定整单。返回可直接落库的明细行 + 记录总体结果。
     *
     * <p>调用方（{@code InsRecordService.submit}）拿到 {@code Outcome} 后依次写
     * {@code ins_record} / {@code ins_record_item}，照片绑定另走 {@code InsPhotoService.bindToRecord}。
     *
     * @param tplItems 任务所用<b>模板版本</b>的项目（快照，不是项目库的当前值）
     * @param answers  客户端提交的明细
     * @throws BizException 13014：缺项 / 多项 / 重复项 / 必填无值 / 必拍照无照片 / NG 无说明
     */
    public Outcome evaluate(List<InsTplItem> tplItems, List<ItemAnswer> answers) {
        if (tplItems == null || tplItems.isEmpty()) {
            throw param("该模板版本没有点检项，无法提交");
        }
        List<ItemAnswer> list = answers == null ? List.of() : answers;

        Map<Long, ItemAnswer> byItem = new HashMap<>();
        for (ItemAnswer a : list) {
            if (a == null || a.getTplItemId() == null) {
                throw param("提交明细缺少项目 id");
            }
            if (byItem.putIfAbsent(a.getTplItemId(), a) != null) {
                throw param("项目重复提交：" + a.getTplItemId());
            }
        }

        List<InsTplItem> ordered = new ArrayList<>(tplItems);
        ordered.sort(Comparator
                .comparing((InsTplItem i) -> i.getSortNo() == null ? Integer.MAX_VALUE : i.getSortNo())
                .thenComparing(i -> i.getId() == null ? 0L : i.getId()));

        Set<Long> known = new LinkedHashSet<>();
        for (InsTplItem i : ordered) {
            known.add(i.getId());
        }
        for (Long id : byItem.keySet()) {
            if (!known.contains(id)) {
                throw param("提交了不属于该模板版本的项目：" + id);
            }
        }
        for (InsTplItem i : ordered) {
            if (!byItem.containsKey(i.getId())) {
                throw param("缺少点检项：" + nz(i.getItemName(), i.getId()));
            }
        }

        List<InsRecordItem> rows = new ArrayList<>(ordered.size());
        Set<Long> allPhotos = new LinkedHashSet<>();
        Map<Long, List<Long>> photosByItem = new LinkedHashMap<>();
        int abnormal = 0;

        for (InsTplItem item : ordered) {
            ItemAnswer answer = byItem.get(item.getId());
            List<Long> photos = cleanIds(answer.getPhotoIds());
            if (on(item.getPhotoRequired()) && photos.isEmpty()) {
                throw param("项目「" + nz(item.getItemName(), item.getId()) + "」要求拍照，未上传照片");
            }

            String judge = judge(item, answer, !photos.isEmpty());
            String remark = trim(answer.getRemark());
            if (InsConstants.NG.equals(judge)) {
                if (remark == null) {
                    throw param("项目「" + nz(item.getItemName(), item.getId())
                            + "」判为不合格，必须填写异常说明");
                }
                abnormal++;
            }

            InsRecordItem row = new InsRecordItem();
            row.setTplItemId(item.getId());
            row.setItemName(item.getItemName());
            row.setItemType(item.getItemType());
            row.setValueText(trim(answer.getValueText()));
            row.setValueNum(answer.getValueNum());
            row.setValueJson(trim(answer.getValueJson()));
            row.setJudge(judge);
            row.setRemark(remark);
            row.setSortNo(item.getSortNo());
            rows.add(row);

            photosByItem.put(item.getId(), photos);
            allPhotos.addAll(photos);
        }

        String result = abnormal > 0 ? InsConstants.RESULT_ABNORMAL : InsConstants.RESULT_NORMAL;
        return new Outcome(List.copyOf(rows), result, abnormal, List.copyOf(allPhotos), Map.copyOf(photosByItem));
    }

    /**
     * 单项判定。{@code hasPhoto} 由调用方给出，本类不查库。
     *
     * @throws BizException 13014：值不合法（CHECK 传了非法字符串、选项不在模板配置内、必填却空）
     */
    public String judge(InsTplItem item, ItemAnswer answer, boolean hasPhoto) {
        boolean required = on(item.getRequired());
        String type = item.getItemType() == null ? "" : item.getItemType();
        boolean judged = !InsConstants.JUDGE_NONE.equals(item.getJudgeType());

        switch (type) {
            case InsConstants.ITEM_CHECK: {
                String v = trim(answer.getValueText());
                if (v == null) {
                    return requiredOrNa(required, item);
                }
                if (InsConstants.CHECK_ABNORMAL.equalsIgnoreCase(v)) {
                    return judged ? InsConstants.NG : InsConstants.NA;
                }
                if (InsConstants.CHECK_OK.equalsIgnoreCase(v)) {
                    return judged ? InsConstants.OK : InsConstants.NA;
                }
                throw param("项目「" + nz(item.getItemName(), item.getId()) + "」的勾选值不合法：" + v);
            }
            case InsConstants.ITEM_NUMBER: {
                BigDecimal num = answer.getValueNum();
                if (num == null) {
                    return requiredOrNa(required, item);
                }
                if (!judged) {
                    return InsConstants.NA;
                }
                if (!InsConstants.JUDGE_RANGE.equals(item.getJudgeType())
                        || item.getMinVal() == null || item.getMaxVal() == null) {
                    return InsConstants.OK;
                }
                boolean inRange = num.compareTo(item.getMinVal()) >= 0
                        && num.compareTo(item.getMaxVal()) <= 0;
                return inRange ? InsConstants.OK : InsConstants.NG;
            }
            case InsConstants.ITEM_SINGLE:
            case InsConstants.ITEM_MULTI: {
                List<String> selected = selectedValues(answer.getValueJson());
                if (selected.isEmpty()) {
                    return requiredOrNa(required, item);
                }
                List<Option> options = options(item.getOptionsJson());
                assertKnown(item, selected, options);
                if (!judged) {
                    return InsConstants.NA;
                }
                if (!InsConstants.JUDGE_OPTION.equals(item.getJudgeType()) || options.isEmpty()) {
                    return InsConstants.OK;
                }
                return optionAllOk(item.getOptionsJson(), answer.getValueJson())
                        ? InsConstants.OK : InsConstants.NG;
            }
            case InsConstants.ITEM_PHOTO: {
                if (hasPhoto) {
                    return InsConstants.OK;
                }
                return requiredOrNa(required, item);
            }
            case InsConstants.ITEM_TEXT:
            default: {
                if (trim(answer.getValueText()) == null) {
                    return requiredOrNa(required, item);
                }
                return InsConstants.NA;
            }
        }
    }

    /**
     * 选项是否全部合格：勾中的每一个选项都必须在 {@code options_json} 里且 {@code ok=true}。
     *
     * <p>单选天然退化成「这个选项合不合格」；多选则是「勾的都不合格项才算合格」。
     * 未知选项值一律 {@code false}（宁可判 NG，不静默放过）。模板没配选项时返回 {@code true}。
     */
    public static boolean optionAllOk(String optionsJson, String valueJson) {
        List<String> selected = selectedValues(valueJson);
        if (selected.isEmpty()) {
            return false;
        }
        List<Option> options = options(optionsJson);
        if (options.isEmpty()) {
            return true;
        }
        for (String v : selected) {
            boolean hit = false;
            for (Option o : options) {
                if (o.v().equals(v)) {
                    hit = true;
                    if (!o.ok()) {
                        return false;
                    }
                    break;
                }
            }
            if (!hit) {
                return false;
            }
        }
        return true;
    }

    /** {@code options_json} 的解析结果，{@code ok=true} 表示该项合格 */
    public record Option(String v, boolean ok) {
    }

    /**
     * 选项值：正常是 JSON 字符串数组 {@code ["A","B"]}，单选老客户端可能只传裸字符串 {@code A}，
     * 也容忍 {@code [{"v":"A"}]} 的对象数组；空数组/空串视为「没填」。
     */
    public static List<String> selectedValues(String valueJson) {
        String raw = trim(valueJson);
        if (raw == null) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        if (raw.startsWith("[")) {
            for (Object element : JsonUtils.parseArray(raw)) {
                Object v = element instanceof Map<?, ?> m ? m.get("v") : element;
                String s = v == null ? null : trim(String.valueOf(v));
                if (s != null) {
                    out.add(s);
                }
            }
            return out;
        }
        out.add(raw);
        return out;
    }

    /** 解析 {@code options_json}（{@code [{"v":"A","ok":true}]}）；脏数据按空处理，不把提交打挂 */
    public static List<Option> options(String optionsJson) {
        List<Option> out = new ArrayList<>();
        for (Map<String, Object> row : JsonUtils.parseList(optionsJson)) {
            Object v = row.get("v");
            if (v == null) {
                continue;
            }
            Object ok = row.get("ok");
            boolean pass = ok instanceof Boolean b ? b : "true".equalsIgnoreCase(String.valueOf(ok));
            out.add(new Option(String.valueOf(v), pass));
        }
        return out;
    }

    private static void assertKnown(InsTplItem item, List<String> selected, List<Option> options) {
        if (options.isEmpty()) {
            return;
        }
        for (String v : selected) {
            if (options.stream().noneMatch(o -> o.v().equals(v))) {
                throw param("项目「" + nz(item.getItemName(), item.getId())
                        + "」提交了模板里没有的选项：" + v);
            }
        }
    }

    private static String requiredOrNa(boolean required, InsTplItem item) {
        if (required) {
            throw param("项目「" + nz(item.getItemName(), item.getId()) + "」为必填，未填写");
        }
        return InsConstants.NA;
    }

    private static List<Long> cleanIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return ids.stream().filter(Objects::nonNull).distinct().toList();
    }

    private static boolean on(Integer flag) {
        return flag != null && flag == 1;
    }

    private static String trim(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    private static String nz(String name, Long id) {
        return name == null || name.isBlank() ? String.valueOf(id) : name;
    }

    static BizException param(String message) {
        return new BizException(InsConstants.ERR_PARAM_INVALID, message);
    }

    /**
     * 整单判定结果。
     *
     * @param items         待落库明细（{@code recordId} 由调用方补）
     * @param result        {@code NORMAL} / {@code ABNORMAL}
     * @param abnormalCount NG 项数
     * @param photoIds      本单引用到的照片 id（已去重，按明细顺序）
     * @param photosByItem  按模板项目分组的照片 id —— 提交时要拿它把照片绑到明细行上
     *                      （{@code ins_record_photo.item_id} 指向本条明细），
     *                      只给一个扁平列表的话，服务端还得再解析一遍请求
     */
    public record Outcome(List<InsRecordItem> items, String result, int abnormalCount,
                          List<Long> photoIds, Map<Long, List<Long>> photosByItem) {

        public int photoCount() {
            return photoIds.size();
        }

        public boolean abnormal() {
            return abnormalCount > 0;
        }

        /** 某个模板项目带的照片 id，没有则空列表 */
        public List<Long> photosOf(Long tplItemId) {
            return photosByItem.getOrDefault(tplItemId, List.of());
        }
    }
}
