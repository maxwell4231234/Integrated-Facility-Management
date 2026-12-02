package com.company.pm.maintenance.controller;

import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.maintenance.constant.MntConstants;
import com.company.pm.maintenance.dto.vo.DashboardVo;
import com.company.pm.maintenance.service.MntWorkService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 首页概览：完成率、逐月进度、分系统统计、近 7 天到期、合同到期提醒。
 */
@RestController
@RequestMapping("/api/maintenance/dashboard")
public class DashboardController {

    private final MntWorkService workService;

    public DashboardController(MntWorkService workService) {
        this.workService = workService;
    }

    @GetMapping
    @RequirePermission(module = MntConstants.MODULE, action = "view")
    public R<DashboardVo> dashboard(@RequestParam(required = false) Integer year) {
        return R.ok(workService.dashboard(year));
    }
}
