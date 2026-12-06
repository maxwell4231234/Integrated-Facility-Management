package com.company.pm.inventory.controller;

import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.inventory.constant.InvConstants;
import com.company.pm.inventory.dto.vo.DashboardVo;
import com.company.pm.inventory.service.InvDashboardService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 仓库概览 */
@RestController("invDashboardController")
@RequestMapping("/api/inventory/dashboard")
public class DashboardController {

    private final InvDashboardService dashboardService;

    public DashboardController(InvDashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping
    @RequirePermission(module = InvConstants.MODULE, action = "view")
    public R<DashboardVo> dashboard() {
        return R.ok(dashboardService.dashboard());
    }
}
