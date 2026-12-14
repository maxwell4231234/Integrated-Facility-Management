package com.company.pm.system.controller;

import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.api.R;
import com.company.pm.system.constant.SysConstants;
import com.company.pm.system.entity.SysJobLog;
import com.company.pm.system.service.JobLogService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/system/job-logs")
public class JobLogController {

    private final JobLogService jobLogService;

    public JobLogController(JobLogService jobLogService) {
        this.jobLogService = jobLogService;
    }

    @GetMapping
    @RequirePermission(module = SysConstants.SUB_JOB_LOGS, action = "job")
    public R<PageResult<SysJobLog>> page(@RequestParam(required = false) String jobName,
                                         @RequestParam(defaultValue = "1") long page,
                                         @RequestParam(defaultValue = "20") long size) {
        return R.ok(jobLogService.page(jobName, page, size));
    }
}
