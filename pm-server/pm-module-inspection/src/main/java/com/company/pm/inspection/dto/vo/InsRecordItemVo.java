package com.company.pm.inspection.dto.vo;

import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.entity.InsRecordItem;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 记录明细（回显给移动端结果页 / 后台详情抽屉）。
 *
 * <p>{@code valueText} / {@code valueNum} / {@code valueJson} 三者按类型取其一：
 * CHECK·TEXT 用文本，NUMBER 用数值，SINGLE·MULTI 用 JSON 数组，前端不必再判空转类型。
 */
@Data
public class InsRecordItemVo {

    private Long id;
    private Long recordId;
    private Long tplItemId;
    private String itemName;
    private String itemType;
    private String itemTypeLabel;
    private String valueText;
    private BigDecimal valueNum;
    private String valueJson;
    /** OK / NG / NA，服务端判定 */
    private String judge;
    private String judgeLabel;
    /** NG 的异常说明 */
    private String remark;
    private Integer sortNo;
    /** 挂在本条明细下的照片 */
    private List<InsPhotoVo> photos;

    public static InsRecordItemVo of(InsRecordItem i) {
        InsRecordItemVo v = new InsRecordItemVo();
        v.id = i.getId();
        v.recordId = i.getRecordId();
        v.tplItemId = i.getTplItemId();
        v.itemName = i.getItemName();
        v.itemType = i.getItemType();
        v.itemTypeLabel = InsConstants.itemTypeLabel(i.getItemType());
        v.valueText = i.getValueText();
        v.valueNum = i.getValueNum();
        v.valueJson = i.getValueJson();
        v.judge = i.getJudge();
        v.judgeLabel = InsConstants.judgeResultLabel(i.getJudge());
        v.remark = i.getRemark();
        v.sortNo = i.getSortNo();
        return v;
    }
}
