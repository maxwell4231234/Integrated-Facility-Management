package com.company.pm.project.controller;

import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.project.constant.PrjConstants;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 工程施工字典：类型、状态、资料类别、必备类别、默认值。
 * 前端一律从这里取中文，不在页面里硬编码。
 */
@RestController("prjMetaController")
@RequestMapping("/api/project/meta")
public class MetaController {

    @GetMapping
    @RequirePermission(module = PrjConstants.MODULE, action = "view")
    public R<Map<String, Object>> meta() {
        Map<String, Object> ret = new LinkedHashMap<>();
        ret.put("types", options(PrjConstants.TYPES));
        ret.put("statuses", options(PrjConstants.STATUS_LABELS));
        ret.put("docCategories", options(PrjConstants.DOC_CATEGORIES));
        ret.put("requiredCategories", PrjConstants.REQUIRED_CATEGORIES);

        Map<String, Object> defaults = new LinkedHashMap<>();
        defaults.put("type", PrjConstants.TYPE_RENOVATE);
        defaults.put("status", PrjConstants.STATUS_PLANNING);
        defaults.put("staleDays", PrjConstants.STALE_DAYS);
        ret.put("defaults", defaults);

        List<Map<String, Object>> manual = new ArrayList<>();
        for (String s : PrjConstants.MANUAL_STATUSES) {
            manual.add(Map.of("value", s, "label", PrjConstants.statusLabel(s)));
        }
        ret.put("manualStatuses", manual);
        ret.put("projectNoRule", "留空自动生成（GC-年-三位序号）");
        return R.ok(ret);
    }

    private List<Map<String, Object>> options(Map<String, String> map) {
        List<Map<String, Object>> list = new ArrayList<>();
        map.forEach((k, v) -> list.add(Map.of("value", k, "label", v)));
        return list;
    }
}
