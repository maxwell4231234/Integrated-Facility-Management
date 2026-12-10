package com.company.pm.inspection.dto.vo;

import com.company.pm.common.util.JsonUtils;
import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.dto.request.InsItemSaveRequest.InsOption;
import com.company.pm.inspection.entity.InsItem;
import lombok.Data;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 项目库行 */
@Data
public class InsItemVo {

    private Long id;
    private String code;
    private String name;
    private String itemType;
    private String itemTypeLabel;
    private String judgeType;
    private String judgeTypeLabel;
    private String unit;
    private Integer numPrecision;
    private BigDecimal minVal;
    private BigDecimal maxVal;
    private List<InsOption> options;
    private Integer required;
    private Integer photoRequired;
    private String refImage;
    private Integer sortNo;
    private Integer active;
    private String remark;
    /** 被模板版本引用次数（停用/删除前提示用） */
    private Integer refCount;

    public static InsItemVo of(InsItem i) {
        InsItemVo v = new InsItemVo();
        v.id = i.getId();
        v.code = i.getCode();
        v.name = i.getName();
        v.itemType = i.getItemType();
        v.itemTypeLabel = InsConstants.itemTypeLabel(i.getItemType());
        v.judgeType = i.getJudgeType();
        v.judgeTypeLabel = InsConstants.judgeTypeLabel(i.getJudgeType());
        v.unit = i.getUnit();
        v.numPrecision = i.getNumPrecision();
        v.minVal = i.getMinVal();
        v.maxVal = i.getMaxVal();
        v.options = parseOptions(i.getOptionsJson());
        v.required = i.getRequired();
        v.photoRequired = i.getPhotoRequired();
        v.refImage = i.getRefImage();
        v.sortNo = i.getSortNo();
        v.active = i.getActive();
        v.remark = i.getRemark();
        return v;
    }

    /** options_json 是 [{v,ok}]，解析失败返回空列表，不让脏数据把列表页打挂 */
    public static List<InsOption> parseOptions(String json) {
        List<InsOption> out = new ArrayList<>();
        if (json == null || json.isBlank()) {
            return out;
        }
        List<Map<String, Object>> rows = JsonUtils.parseList(json);
        for (Map<String, Object> row : rows) {
            InsOption o = new InsOption();
            o.setV(row.get("v") == null ? null : String.valueOf(row.get("v")));
            Object ok = row.get("ok");
            o.setOk(ok instanceof Boolean b ? b : "true".equalsIgnoreCase(String.valueOf(ok)));
            out.add(o);
        }
        return out;
    }
}
