package com.company.pm.task.controller;

import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.task.constant.TskConstants;
import com.company.pm.task.dto.vo.DashboardVo;
import com.company.pm.task.service.TskTaskService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 工程任务概览统计。
 */
@RestController("tskDashboardController")
@RequestMapping("/api/task/dashboard")
public class DashboardController {

    private final TskTaskService taskService;

    public DashboardController(TskTaskService taskService) {
        this.taskService = taskService;
    }

    @GetMapping
    @RequirePermission(module = TskConstants.MODULE, action = "view")
    public R<DashboardVo> dashboard() {
        return R.ok(taskService.dashboard());
    }
}
