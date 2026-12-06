package com.company.pm.inventory.controller;

import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.inventory.constant.InvConstants;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/** 仓库管理元数据：物料类别、单据业务类型等下拉选项 */
@RestController("invMetaController")
@RequestMapping("/api/inventory/meta")
public class MetaController {

    @GetMapping
    @RequirePermission(module = InvConstants.MODULE, action = "view")
    public R<Map<String, Object>> meta() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("kinds", list(
                InvConstants.KIND_PART, "备件",
                InvConstants.KIND_MATERIAL, "物料",
                InvConstants.KIND_TOOL, "工具",
                InvConstants.KIND_CONSUMABLE, "耗材"));
        data.put("inTypes", list(
                InvConstants.BIZ_PURCHASE, "采购入库",
                InvConstants.BIZ_RETURN, "退料入库",
                InvConstants.BIZ_GAIN, "盘盈入库",
                InvConstants.BIZ_OTHER_IN, "其他入库"));
        data.put("outTypes", list(
                InvConstants.BIZ_PICK, "领用出库",
                InvConstants.BIZ_BORROW, "借用出库",
                InvConstants.BIZ_SCRAP, "报损出库",
                InvConstants.BIZ_LOSS, "盘亏出库",
                InvConstants.BIZ_OTHER_OUT, "其他出库"));
        return R.ok(data);
    }

    private java.util.List<Map<String, String>> list(String... kv) {
        java.util.List<Map<String, String>> list = new java.util.ArrayList<>();
        for (int i = 0; i < kv.length; i += 2) {
            Map<String, String> m = new LinkedHashMap<>();
            m.put("value", kv[i]);
            m.put("label", kv[i + 1]);
            list.add(m);
        }
        return list;
    }
}
