package com.company.pm.contract.controller;

import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.contract.constant.CtrConstants;
import com.company.pm.contract.service.CtrContractService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 合同模块字典：类型、状态、付款方式、到期档位、默认约束。
 * 前端一律从这里取中文，不在页面里硬编码。
 */
@RestController("ctrMetaController")
@RequestMapping("/api/contract/meta")
public class MetaController {

    private final CtrContractService contractService;

    public MetaController(CtrContractService contractService) {
        this.contractService = contractService;
    }

    @GetMapping
    @RequirePermission(module = CtrConstants.MODULE, action = "view")
    public R<Map<String, Object>> meta() {
        Map<String, Object> ret = new LinkedHashMap<>();
        ret.put("types", options(CtrConstants.TYPES));
        ret.put("statuses", options(CtrConstants.STATUS_LABELS));
        ret.put("payMethods", options(CtrConstants.PAY_METHODS));

        List<Map<String, Object>> buckets = new ArrayList<>();
        for (int d : CtrConstants.EXPIRY_BUCKETS) {
            buckets.add(Map.of("days", d, "label", d + " 天内"));
        }
        ret.put("expiryBuckets", buckets);

        Map<String, Object> defaults = new LinkedHashMap<>();
        defaults.put("expiryDays", CtrConstants.DEFAULT_EXPIRY_DAYS);
        defaults.put("type", CtrConstants.TYPE_SERVICE);
        ret.put("defaults", defaults);

        ret.put("nextContractNo", "留空自动生成（HT-年-序号）");
        return R.ok(ret);
    }

    private List<Map<String, Object>> options(Map<String, String> map) {
        List<Map<String, Object>> list = new ArrayList<>();
        map.forEach((k, v) -> list.add(Map.of("value", k, "label", v)));
        return list;
    }
}
