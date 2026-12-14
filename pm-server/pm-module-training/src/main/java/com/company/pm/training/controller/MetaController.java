package com.company.pm.training.controller;

import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.training.constant.TrnConstants;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 培训模块枚举字典。前端下拉与图例统一从这里取，避免前后端各写一份中文。
 */
@RestController("trnMetaController")
@RequestMapping("/api/training/meta")
public class MetaController {

    @GetMapping
    @RequirePermission(module = TrnConstants.MODULE, action = "view")
    public R<Map<String, Object>> meta() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("forms", options(TrnConstants.FORMS));
        map.put("statuses", options(TrnConstants.STATUS_LABELS));
        map.put("attachKinds", options(TrnConstants.ATTACH_KINDS));
        // 矩阵用：培训周期与格子三色状态
        map.put("cycles", options(TrnConstants.CYCLES));
        map.put("tracks", options(TrnConstants.TRACKS));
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
