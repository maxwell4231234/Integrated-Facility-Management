package com.company.pm.maintenance.controller;

import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.maintenance.constant.MntConstants;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 维保模块的枚举字典。前端下拉、筛选、图例统一从这里取，
 * 避免前后端各写一份中文标签导致对不上。
 */
@RestController
@RequestMapping("/api/maintenance/meta")
public class MetaController {

    @GetMapping
    @RequirePermission(module = MntConstants.MODULE, action = "view")
    public R<Map<String, Object>> meta() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("systems", options(MntConstants.SYSTEMS));
        map.put("modes", options(MntConstants.MODES));
        map.put("cycles", options(MntConstants.CYCLE_LABELS));
        map.put("statuses", options(MntConstants.STATUS_LABELS));
        map.put("attachKinds", options(MntConstants.ATTACH_KINDS));
        map.put("defaultAnchor", MntConstants.DEFAULT_ANCHOR);
        return R.ok(map);
    }

    private List<Map<String, Object>> options(Map<String, String> source) {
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
