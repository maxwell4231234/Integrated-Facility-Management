package com.company.pm.task.controller;

import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.task.constant.TskConstants;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 工程任务模块枚举字典。前端下拉统一从这里取，避免前后端各写一份中文。
 */
@RestController("tskMetaController")
@RequestMapping("/api/task/meta")
public class MetaController {

    @GetMapping
    @RequirePermission(module = TskConstants.MODULE, action = "view")
    public R<Map<String, Object>> meta() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("types", options(TskConstants.TASK_TYPES));
        map.put("priorities", options(TskConstants.PRIORITIES));
        map.put("statuses", options(TskConstants.STATUS_LABELS));
        map.put("deliverableTypes", options(TskConstants.DELIVERABLE_TYPES));
        map.put("deliverableStatuses", options(TskConstants.DELIVERABLE_STATUS_LABELS));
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
