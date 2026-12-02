package com.company.pm.equipment.dto.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** 分类树节点 */
@Data
public class CategoryNodeVo {

    private Long id;
    private String code;
    private String name;
    private Long parentId;
    private String system;
    private String systemLabel;
    private String defaultCycle;
    private String defaultCycleLabel;
    private String defaultMode;
    private String defaultModeLabel;
    private String paramTemplate;
    private String abbr;
    private Integer sort;
    private Integer active;
    private String remark;
    /** 该分类（含下级）下在账设备数 */
    private Long assetCount;
    private List<CategoryNodeVo> children = new ArrayList<>();
}
