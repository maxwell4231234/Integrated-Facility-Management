package com.company.pm.system.controller;

import com.company.pm.common.annotation.PublicApi;
import com.company.pm.common.api.R;
import com.company.pm.system.entity.SysDict;
import com.company.pm.system.service.DictService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@PublicApi(reason = "数据字典：渲染表单用的静态枚举，不含业务单据与个人信息")
@RestController
@RequestMapping("/api/system/dict")
public class DictController {

    private final DictService dictService;

    public DictController(DictService dictService) {
        this.dictService = dictService;
    }

    @GetMapping("/all")
    public R<Map<String, List<SysDict>>> all() {
        return R.ok(dictService.all());
    }

    @GetMapping("/{type}")
    public R<List<SysDict>> byType(@PathVariable String type) {
        return R.ok(dictService.byType(type));
    }
}
