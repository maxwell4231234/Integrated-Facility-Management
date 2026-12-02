package com.company.pm.schedule.dto.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 排班基础字典：岗位 / 人员 / 班次 / 默认约束，前端一次取全。 */
@Data
public class MetaVo {

    private List<PostVo> posts = new ArrayList<>();
    private List<StaffVo> staffs = new ArrayList<>();
    private List<ShiftVo> shifts = new ArrayList<>();
    private Map<String, Object> defaults = new LinkedHashMap<>();
    private List<String> colors = new ArrayList<>();
}
