package com.company.pm.inspection.job;

import com.company.pm.inspection.service.InsTaskGenService;
import com.company.pm.system.service.JobLogService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

/**
 * 点检任务生成定时任务。每天 00:05 生成「今天 + 各计划 advance_days」内的任务。
 *
 * <p>为什么不是「只生成今天」：有些计划要提前备料/排班，{@code advance_days} 就是给这个用的。
 * 天数取所有启用计划的最大值（上限 30），一次循环覆盖，不做「每个计划各跑一趟」。
 *
 * <p>幂等：{@link InsTaskGenService#generateFor} 本身幂等，这个 job 被重复触发、多实例并发
 * （有 {@code tryLock} 兜底）、或者手工补跑，都不会多建任务。
 *
 * <p>单日失败不中断整体：某一天抛异常只记日志，继续往后一天 —— 否则一个脏计划会让整批生成停下。
 */
@Component
public class InsTaskJob {

    private static final Logger log = LoggerFactory.getLogger(InsTaskJob.class);
    private static final String OWNER = "pm-node";
    private static final String JOB_GENERATE = "点检任务生成";
    private static final String JOB_OVERDUE = "点检超时标记";
    private static final String JOB_DEVICE_SWEEP = "点检设备状态巡检";

    private final InsTaskGenService genService;
    private final JobLogService jobLogService;

    public InsTaskJob(InsTaskGenService genService, JobLogService jobLogService) {
        this.genService = genService;
        this.jobLogService = jobLogService;
    }

    @Scheduled(cron = "${app.jobs.inspection-generate-cron:0 5 0 * * ?}")
    public void generateDaily() {
        if (!jobLogService.tryLock(JOB_GENERATE, 30, OWNER)) {
            log.info("{}：其它实例正在执行，跳过", JOB_GENERATE);
            return;
        }
        Long logId = jobLogService.start(JOB_GENERATE, "auto");
        try {
            LocalDate today = LocalDate.now();
            int maxAdvance = genService.maxAdvanceDays();
            int created = 0;
            int refreshed = 0;
            int days = 0;
            for (int i = 0; i <= maxAdvance; i++) {
                LocalDate d = today.plusDays(i);
                try {
                    InsTaskGenService.GenStat stat = genService.generateFor(d);
                    created += stat.created();
                    refreshed += stat.refreshed();
                    days++;
                } catch (Exception e) {
                    // 单日失败不拖垮整批：幂等特性保证下次跑能补上
                    log.error("点检任务生成失败 date={}", d, e);
                }
            }
            jobLogService.finish(logId, "SUCCESS",
                    "生成 " + days + " 天（今天 + " + maxAdvance + " 天）：新建 " + created
                            + "，刷新 " + refreshed);
        } catch (Exception e) {
            log.error("点检任务生成失败", e);
            jobLogService.finish(logId, "FAILED", e.getMessage());
        }
    }

    /** 每 10 分钟：窗口 + 延后期都过完的待执行任务标超时（只标 PENDING，执行中的不动） */
    @Scheduled(cron = "${app.jobs.inspection-overdue-cron:0 */10 * * * ?}")
    public void markOverdue() {
        if (!jobLogService.tryLock(JOB_OVERDUE, 10, OWNER)) {
            return;
        }
        Long logId = jobLogService.start(JOB_OVERDUE, "auto");
        try {
            int marked = genService.markOverdue();
            jobLogService.finish(logId, "SUCCESS", "标记超时 " + marked + " 条");
        } catch (Exception e) {
            log.error("点检超时标记失败", e);
            jobLogService.finish(logId, "FAILED", e.getMessage());
        }
    }

    /**
     * 每天 00:20：设备停用/报废后，把它的待执行任务作废。
     * 放在凌晨跑而不是实时：设备状态变更的当下就把任务全掀了容易误伤，
     * 隔一晚跑给现场留出「先把今天做完」的余地。
     */
    @Scheduled(cron = "${app.jobs.inspection-device-sweep-cron:0 20 0 * * ?}")
    public void deviceSweep() {
        if (!jobLogService.tryLock(JOB_DEVICE_SWEEP, 10, OWNER)) {
            return;
        }
        Long logId = jobLogService.start(JOB_DEVICE_SWEEP, "auto");
        try {
            int voided = genService.sweepInactiveDevices();
            jobLogService.finish(logId, "SUCCESS", "作废未执行任务 " + voided + " 条");
        } catch (Exception e) {
            log.error("设备状态巡检失败", e);
            jobLogService.finish(logId, "FAILED", e.getMessage());
        }
    }
}
