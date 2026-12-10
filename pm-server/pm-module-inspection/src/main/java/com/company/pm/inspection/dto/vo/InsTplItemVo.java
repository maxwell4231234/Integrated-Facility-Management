package com.company.pm.inspection.dto.vo;

import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.dto.request.InsItemSaveRequest.InsOption;
import com.company.pm.inspection.entity.InsTplItem;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/** 版本内项目（回显给编排页） */
@Data
public class InsTplItemVo {

    private Long id;
    private Long srcItemId;
    private String itemName;
    private String itemType;
    private String itemTypeLabel;
    private String judgeType;
    private String unit;
    private Integer numPrecision;
    private BigDecimal minVal;
    private BigDecimal maxVal;
    private List<InsOption> options;
    private Integer required;
    private Integer photoRequired;
    private String refImage;
    private String groupName;
    private Integer sortNo;

    public static InsTplItemVo of(InsTplItem i) {
        InsTplItemVo v = new InsTplItemVo();
        v.id = i.getId();
        v.srcItemId = i.getSrcItemId();
        v.itemName = i.getItemName();
        v.itemType = i.getItemType();
        v.itemTypeLabel = InsConstants.itemTypeLabel(i.getItemType());
        v.judgeType = i.getJudgeType();
        v.unit = i.getUnit();
        v.numPrecision = i.getNumPrecision();
        v.minVal = i.getMinVal();
        v.maxVal = i.getMaxVal();
        v.options = InsItemVo.parseOptions(i.getOptionsJson());
        v.required = i.getRequired();
        v.photoRequired = i.getPhotoRequired();
        v.refImage = i.getRefImage();
        v.groupName = i.getGroupName();
        v.sortNo = i.getSortNo();
        return v;
    }
}
