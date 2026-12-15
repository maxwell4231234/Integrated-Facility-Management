package com.company.pm.inspection.job;

import com.company.pm.inspection.service.InsIssueService;
import com.company.pm.system.service.JobLogService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 点检异常升级作业：每 30 分钟检查一次，到期未关闭的异常单打 {@code escalated_at} 标。
 *
 * <p>P0 只打标不发通知（站内信/短信/企微推送放 P1，接在这里）。幂等：打过标的不会再命中，
 * 重复触发、手工补跑都安全。
 */
@Component
public class InsIssueJob {

    private static final Logger log = LoggerFactory.getLogger(InsIssueJob.class);
    private static final String OWNER = "pm-node";
    private static final String JOB_ESCALATE = "点检异常升级";

    private final InsIssueService issueService;
    private final JobLogService jobLogService;

    public InsIssueJob(InsIssueService issueService, JobLogService jobLogService) {
        this.issueService = issueService;
        this.jobLogService = jobLogService;
    }

    @Scheduled(cron = "${app.jobs.inspection-issue-escalate-cron:0 */30 * * * ?}")
    public void escalate() {
        if (!jobLogService.tryLock(JOB_ESCALATE, 30, OWNER)) {
            log.info("{}：其它实例正在执行，跳过", JOB_ESCALATE);
            return;
        }
        Long logId = jobLogService.start(JOB_ESCALATE, "auto");
        try {
            int n = issueService.escalateOverdue();
            jobLogService.finish(logId, "SUCCESS", "打超期标 " + n + " 条（P1 通知留空壳）");
        } catch (Exception e) {
            log.error("点检异常升级失败", e);
            jobLogService.finish(logId, "FAILED", e.getMessage());
        }
    }
}
