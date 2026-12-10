package com.company.pm.inspection.dto.request;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/** 版本内一个项目的编排参数（快照，保存时按当前项目库内容取值） */
@Data
public class InsTplItemSaveRequest {

    /** 来源项目库 id，仅追溯；从项目库挑进来时带，手工加条目不填 */
    private Long srcItemId;

    @NotBlank(message = "点检项目不能为空")
    private String itemName;

    private String itemType;
    private String judgeType;
    private String unit;
    private Integer numPrecision;
    private BigDecimal minVal;
    private BigDecimal maxVal;
    private List<InsItemSaveRequest.InsOption> options;
    private Integer required;
    private Integer photoRequired;
    private String refImage;
    /** 分组标题，如「电气部分」；同一版本内相邻同名的会显示成一个分组 */
    private String groupName;
    private Integer sortNo;
}
