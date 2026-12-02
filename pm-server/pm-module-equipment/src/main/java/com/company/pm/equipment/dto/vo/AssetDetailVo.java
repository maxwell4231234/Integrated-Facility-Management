package com.company.pm.equipment.dto.vo;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.ArrayList;
import java.util.List;

/** 设备详情：基本信息 + 参数 + 履历 + 附件 + 维保项目 */
@Data
@EqualsAndHashCode(callSuper = true)
public class AssetDetailVo extends AssetVo {

    private List<ParamVo> params = new ArrayList<>();
    private List<LogVo> logs = new ArrayList<>();
    private List<AttachVo> attaches = new ArrayList<>();
    private List<MntRefVo> mntItems = new ArrayList<>();
}
