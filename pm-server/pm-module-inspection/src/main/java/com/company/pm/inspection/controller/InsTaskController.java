package com.company.pm.inspection.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.api.R;
import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.dto.query.InsTaskQuery;
import com.company.pm.inspection.dto.vo.InsTaskVo;
import com.company.pm.inspection.service.InsTaskGenService;
import com.company.pm.inspection.service.InsTaskService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 点检任务。S3-09 会把列表 / 认领 / 转派 / 作废 / 释放补齐；
 * 这里先开「手工补跑生成」——定时任务在 00:05，现场出问题要能立刻重跑，
 * 而且它本身就是断言 5 的验证入口（同一个日期连调 3 次，任务数必须不变）。
 */
@RestController("insTaskController")
@RequestMapping("/api/inspection/tasks")
public class InsTaskController {

    private final InsTaskGenService genService;
    private final InsTaskService taskService;

    public InsTaskController(InsTaskGenService genService, InsTaskService taskService) {
        this.genService = genService;
        this.taskService = taskService;
    }

    @GetMapping
    @RequirePermission(module = InsConstants.MODULE, action = "view")
    public R<PageResult<InsTaskVo>> page(InsTaskQuery q) {
        return R.ok(taskService.page(q));
    }

    /** 某业务日按计划 + 设备分组的任务数（回归脚本核对目标展开用） */
    @GetMapping("/count-by-plan")
    @RequirePermission(module = InsConstants.MODULE, action = "view")
    public R<List<Map<String, Object>>> countByPlan(@RequestParam String date) {
        return R.ok(taskService.countByPlan(LocalDate.parse(date.trim())));
    }

    @GetMapping("/{id}")
    @RequirePermission(module = InsConstants.MODULE, action = "view")
    public R<InsTaskVo> detail(@PathVariable Long id) {
        return R.ok(taskService.detail(id));
    }

    /**
     * @param date 业务日，缺省今天。传历史日期可以补跑，幂等保证不会重复建
     */
    @PostMapping("/generate")
    @RequirePermission(module = InsConstants.MODULE, action = "write")
    @AuditLog(module = InsConstants.MODULE, action = "create", target = "ins_task")
    public R<InsTaskGenService.GenStat> generate(@RequestParam(required = false) String date) {
        LocalDate d = (date == null || date.isBlank()) ? LocalDate.now() : LocalDate.parse(date.trim());
        return R.ok(genService.generateFor(d));
    }
}
