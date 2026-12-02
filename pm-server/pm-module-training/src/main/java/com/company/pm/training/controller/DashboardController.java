package com.company.pm.training.controller;

import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.training.constant.TrnConstants;
import com.company.pm.training.dto.vo.DashboardVo;
import com.company.pm.training.service.TrnPlanService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 培训概览：年度完成率、逐月分布、本月应培训（供门户「待办」取数）。
 */
@RestController("trnDashboardController")
@RequestMapping("/api/training/dashboard")
public class DashboardController {

    private final TrnPlanService planService;

    public DashboardController(TrnPlanService planService) {
        this.planService = planService;
    }

    @GetMapping
    @RequirePermission(module = TrnConstants.MODULE, action = "view")
    public R<DashboardVo> dashboard(@RequestParam(required = false) Integer year) {
        return R.ok(planService.dashboard(year));
    }
}
