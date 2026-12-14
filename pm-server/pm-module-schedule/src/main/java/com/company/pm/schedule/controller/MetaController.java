package com.company.pm.schedule.controller;

import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.dto.vo.MetaVo;
import com.company.pm.schedule.dto.vo.PostVo;
import com.company.pm.schedule.dto.vo.StaffVo;
import com.company.pm.schedule.service.SchPostService;
import com.company.pm.schedule.service.SchShiftService;
import com.company.pm.schedule.service.SchStaffService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 排班基础字典一次取全：岗位 / 人员 / 班次 / 默认约束 / 色板。
 * 排班页打开时只调这一个接口，避免前端串行发四次请求。
 */
@RestController("schMetaController")
@RequestMapping("/api/schedule/meta")
public class MetaController {

    private final SchPostService postService;
    private final SchStaffService staffService;
    private final SchShiftService shiftService;

    public MetaController(SchPostService postService, SchStaffService staffService,
                          SchShiftService shiftService) {
        this.postService = postService;
        this.staffService = staffService;
        this.shiftService = shiftService;
    }

    @GetMapping
    @RequirePermission(module = SchConstants.MODULE, action = "view")
    public R<MetaVo> meta() {
        MetaVo vo = new MetaVo();
        List<PostVo> posts = postService.list(null);
        vo.setPosts(posts);
        vo.setStaffs(staffService.list(null, null, null));
        vo.setShifts(shiftService.list());
        vo.setColors(new ArrayList<>(Arrays.asList(SchConstants.COLORS)));

        Map<String, Object> defaults = new LinkedHashMap<>();
        defaults.put("maxContinuous", SchConstants.DEFAULT_MAX_CONTINUOUS);
        defaults.put("weeklyRest", SchConstants.DEFAULT_WEEKLY_REST);
        defaults.put("maxShiftPerDay", SchConstants.MAX_SHIFT_PER_DAY);
        vo.setDefaults(defaults);
        return R.ok(vo);
    }

    /** 状态 / 动作 / 岗位休息规则 / 星期 / 来源的中文，前端图例与表单直接用 */
    @GetMapping("/labels")
    @RequirePermission(module = SchConstants.MODULE, action = "view")
    public R<Map<String, Object>> labels() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("statuses", toOptions(SchConstants.STATUS_LABELS));
        map.put("actions", toOptions(SchConstants.ACTION_LABELS));
        map.put("sources", toOptions(SchConstants.SOURCE_LABELS));
        map.put("ruleTypes", toOptions(SchConstants.RULE_LABELS));
        map.put("weekdays", weekdayOptions());
        return R.ok(map);
    }

    private List<Map<String, Object>> weekdayOptions() {
        List<Map<String, Object>> list = new ArrayList<>();
        for (int wd = 1; wd <= 7; wd++) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("value", wd);
            item.put("label", SchConstants.weekdayCn(wd));
            list.add(item);
        }
        return list;
    }

    private List<Map<String, Object>> toOptions(Map<String, String> source) {
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map.Entry<String, String> e : source.entrySet()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("value", e.getKey());
            item.put("label", e.getValue());
            list.add(item);
        }
        return list;
    }
}
