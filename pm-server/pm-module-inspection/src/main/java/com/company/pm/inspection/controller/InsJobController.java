package com.company.pm.inspection.controller;

import com.company.pm.common.annotation.AuditLog;
import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.R;
import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.service.InsIssueService;
import com.company.pm.inspection.service.InsTaskGenService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 点检后台作业的「立刻跑一次」入口。
 *
 * <p>两个作业都有固定 cron（超时 10 分钟一次、设备状态巡检每天 00:20），
 * 但现场会遇到「cron 没跑成 / 刚改完设备状态想马上生效 / 演示要即时看到结果」。
 * 没有这个入口，测试与运维只能改系统时间或直连数据库。
 *
 * <p>权限收到 {@code audit}：它会批量改任务状态，不是日常工作。
 * 注意这里直接调 service，不经过 {@code InsTaskJob} 的 {@code tryLock} ——
 * 手工触发的语义就是「不管定时任务在不在跑，我现在就要一次结果」。
 */
@RestController("insJobController")
@RequestMapping("/api/inspection/jobs")
public class InsJobController {

    private final InsTaskGenService genService;
    private final InsIssueService issueService;

    public InsJobController(InsTaskGenService genService, InsIssueService issueService) {
        this.genService = genService;
        this.issueService = issueService;
    }

    /** 立即执行超时标记：PENDING 且 窗口 + 延后期 已过 → TIMEOUT */
    @PostMapping("/overdue/run")
    @RequirePermission(module = InsConstants.SUB_JOBS, action = "audit")
    @AuditLog(module = InsConstants.MODULE, action = "run-job", target = "ins_task")
    public R<Map<String, Object>> runOverdue() {
        int marked = genService.markOverdue();
        return R.ok(Map.of("job", "overdue", "marked", marked));
    }

    /** 立即执行设备状态巡检：停用/报废设备的 PENDING 任务作废（原因 DEVICE_STATUS） */
    @PostMapping("/device-sweep/run")
    @RequirePermission(module = InsConstants.SUB_JOBS, action = "audit")
    @AuditLog(module = InsConstants.MODULE, action = "run-job", target = "ins_task")
    public R<Map<String, Object>> runDeviceSweep() {
        int voided = genService.sweepInactiveDevices();
        return R.ok(Map.of("job", "device-sweep", "voided", voided));
    }

    /** 立即执行异常升级：到期未关闭的异常单打 escalated_at 标（幂等） */
    @PostMapping("/issues/run")
    @RequirePermission(module = InsConstants.SUB_JOBS, action = "audit")
    @AuditLog(module = InsConstants.MODULE, action = "run-job", target = "ins_issue")
    public R<Map<String, Object>> runIssueEscalate() {
        int n = issueService.escalateOverdue();
        return R.ok(Map.of("job", "issue-escalate", "escalated", n));
    }
}
