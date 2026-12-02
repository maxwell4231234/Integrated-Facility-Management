package com.company.pm.equipment.dto.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** 位置树节点 */
@Data
public class LocationNodeVo {

    private Long id;
    private String code;
    private String name;
    private Long parentId;
    private String level;
    private String levelLabel;
    private String path;
    private String manager;
    private Integer sort;
    private Integer active;
    private String remark;
    /** 该位置（含下级）下在账设备数 */
    private Long assetCount;
    private List<LocationNodeVo> children = new ArrayList<>();
}
