package com.company.pm.contract.controller;

import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.contract.constant.CtrConstants;
import com.company.pm.contract.dto.vo.DashboardVo;
import com.company.pm.contract.service.CtrContractService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 合同概览：生效 / 即将到期 / 已到期 / 已终止、金额合计、到期档位、类型分布。
 * 门户「合同到期提醒」与列表页统计卡共用这个接口。
 */
@RestController("ctrDashboardController")
@RequestMapping("/api/contract/dashboard")
public class DashboardController {

    private final CtrContractService contractService;

    public DashboardController(CtrContractService contractService) {
        this.contractService = contractService;
    }

    @GetMapping
    @RequirePermission(module = CtrConstants.MODULE, action = "view")
    public R<DashboardVo> dashboard() {
        return R.ok(contractService.dashboard());
    }
}
