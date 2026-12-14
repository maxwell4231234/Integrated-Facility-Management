package com.company.pm.equipment.controller;

import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.equipment.constant.EqpConstants;
import com.company.pm.maintenance.constant.MntConstants;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 设备模块枚举字典。前端下拉、图例统一从这里取，避免前后端各写一份中文。
 */
@RestController("eqpMetaController")
@RequestMapping("/api/equipment/meta")
public class MetaController {

    @GetMapping
    @RequirePermission(module = EqpConstants.MODULE, action = "view")
    public R<Map<String, Object>> meta() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("systems", options(MntConstants.SYSTEMS));
        map.put("statuses", options(EqpConstants.STATUSES));
        map.put("criticals", options(EqpConstants.CRITICALS));
        map.put("levels", options(EqpConstants.LOC_LEVELS));
        map.put("logTypes", options(EqpConstants.LOG_TYPES));
        map.put("attachKinds", options(EqpConstants.ATTACH_KINDS));
        map.put("cycles", options(MntConstants.CYCLE_LABELS));
        map.put("modes", options(MntConstants.MODES));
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
