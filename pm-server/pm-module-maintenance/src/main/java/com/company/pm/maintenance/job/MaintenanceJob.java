package com.company.pm.maintenance.job;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.maintenance.constant.MntConstants;
import com.company.pm.maintenance.entity.MntItem;
import com.company.pm.maintenance.mapper.MntItemMapper;
import com.company.pm.maintenance.service.MntScheduleService;
import com.company.pm.system.service.JobLogService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

/**
 * 维保定时任务：
 *  · 12 月 1 日凌晨把下一年排程铺好，元旦上班就有单子（只对启用项目）
 *  · 每天凌晨统计逾期数量写任务日志，逾期状态由查询实时计算，不落库
 *
 * 幂等：排程按 (year,item,month,seq) 就地更新，重复执行不会重复建单，
 * 已完成的作业也不会被改回未完成。
 */
@Component
public class MaintenanceJob {

    private static final Logger log = LoggerFactory.getLogger(MaintenanceJob.class);
    private static final String JOB_ROLLOVER = "维保年度排程续期";
    private static final String JOB_OVERDUE = "维保逾期统计";

    private final MntItemMapper itemMapper;
    private final MntScheduleService scheduleService;
    private final JobLogService jobLogService;

    public MaintenanceJob(MntItemMapper itemMapper, MntScheduleService scheduleService,
                          JobLogService jobLogService) {
        this.itemMapper = itemMapper;
        this.scheduleService = scheduleService;
        this.jobLogService = jobLogService;
    }

    /** 每月 1 日 01:00：补齐当年排程（人工删过整年数据时兜底，不覆盖已有作业） */
    @Scheduled(cron = "${app.jobs.monthly-generate-cron:0 0 1 1 * ?}")
    public void ensureCurrentYear() {
        String owner = "pm-node";
        if (!jobLogService.tryLock(JOB_ROLLOVER, 30, owner)) {
            log.info("{}：其它实例正在执行，跳过", JOB_ROLLOVER);
            return;
        }
        Long logId = jobLogService.start(JOB_ROLLOVER, "auto");
        try {
            int year = LocalDate.now().getYear();
            List<MntItem> items = itemMapper.selectList(
                    new LambdaQueryWrapper<MntItem>().eq(MntItem::getActive, 1));
            int created = 0;
            for (MntItem it : items) {
                created += scheduleService.writeDates(it.getId(), year, it.getCycle(),
                        it.getStartMonth(), it.getAnchorDay()).getWorks();
            }
            jobLogService.finish(logId, "SUCCESS",
                    year + " 年度：项目 " + items.size() + " 个，作业 " + created + " 条");
        } catch (Exception e) {
            log.error("年度排程续期失败", e);
            jobLogService.finish(logId, "FAILED", e.getMessage());
        }
    }

    /** 每天 00:30：统计逾期，写任务日志（状态实时计算，不改数据） */
    @Scheduled(cron = "${app.jobs.overdue-cron:0 30 0 * * ?}")
    public void overdueReport() {
        String owner = "pm-node";
        if (!jobLogService.tryLock(JOB_OVERDUE, 10, owner)) {
            return;
        }
        Long logId = jobLogService.start(JOB_OVERDUE, "auto");
        try {
            int year = LocalDate.now().getYear();
            long overdue = scheduleService.countOverdue(year, LocalDate.now());
            jobLogService.finish(logId, "SUCCESS", year + " 年度逾期未完成 " + overdue + " 条");
        } catch (Exception e) {
            log.error("逾期统计失败", e);
            jobLogService.finish(logId, "FAILED", e.getMessage());
        }
    }

    @SuppressWarnings("unused")
    private static String statusOf(boolean done) {
        return done ? MntConstants.STATUS_DONE : MntConstants.STATUS_PENDING;
    }
}
