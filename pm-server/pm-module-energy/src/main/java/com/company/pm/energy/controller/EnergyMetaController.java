package com.company.pm.energy.controller;

import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.energy.constant.EnmConstants;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 能源管理字典：能源类型/单位、可选年份、当前年月、预算填充方式、导入说明 */
@RestController("energyMetaController")
@RequestMapping("/api/energy")
public class EnergyMetaController {

    @GetMapping("/meta")
    @RequirePermission(module = EnmConstants.MODULE, action = "view")
    public R<Map<String, Object>> meta() {
        Map<String, Object> ret = new LinkedHashMap<>();
        List<Map<String, Object>> types = new ArrayList<>();
        for (String t : EnmConstants.TYPES) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("value", t);
            item.put("label", EnmConstants.labelOf(t));
            item.put("unit", EnmConstants.unitOf(t));
            types.add(item);
        }
        ret.put("types", types);
        ret.put("minYear", EnmConstants.MIN_YEAR);
        ret.put("maxYear", EnmConstants.MAX_YEAR);
        LocalDate now = LocalDate.now();
        ret.put("currentYear", now.getYear());
        ret.put("currentMonth", now.getMonthValue());

        List<Map<String, Object>> modes = new ArrayList<>();
        modes.add(Map.of("value", EnmConstants.MODE_COPY_LAST_YEAR, "label", "复制上年预算"));
        modes.add(Map.of("value", EnmConstants.MODE_SPREAD_ANNUAL, "label", "按年总额均摊"));
        ret.put("modes", modes);

        ret.put("importAccept", ".xlsx,.xls");
        ret.put("importHint", "列：年份、月份、能源类型（水/电/燃气/燃油，或 WATER/ELECTRIC/GAS/FUEL）、用量、单价、备注；示例行导入时自动忽略");
        return R.ok(ret);
    }
}
