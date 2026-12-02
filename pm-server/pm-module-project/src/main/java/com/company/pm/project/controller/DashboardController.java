package com.company.pm.project.controller;

import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.project.constant.PrjConstants;
import com.company.pm.project.dto.vo.DashboardVo;
import com.company.pm.project.service.PrjProjectService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 工程概览：在建 / 完工 / 逾期 / 长期未更新 / 资料不齐、金额、平均进度、类型分布、两张提醒清单。
 * 门户「工程逾期提醒」与列表页统计卡共用这个接口。
 */
@RestController("prjDashboardController")
@RequestMapping("/api/project/dashboard")
public class DashboardController {

    private final PrjProjectService projectService;

    public DashboardController(PrjProjectService projectService) {
        this.projectService = projectService;
    }

    @GetMapping
    @RequirePermission(module = PrjConstants.MODULE, action = "view")
    public R<DashboardVo> dashboard() {
        return R.ok(projectService.dashboard());
    }
}
