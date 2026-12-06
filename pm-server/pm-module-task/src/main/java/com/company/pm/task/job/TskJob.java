package com.company.pm.task.job;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.system.service.JobLogService;
import com.company.pm.task.entity.TskTask;
import com.company.pm.task.mapper.TskTaskMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

/**
 * 工程任务到期/逾期提醒。停机不补跑，只统计当前状态。
 */
@Component
public class TskJob {

    private static final Logger log = LoggerFactory.getLogger(TskJob.class);

    private final TskTaskMapper taskMapper;
    private final JobLogService jobLogService;

    public TskJob(TskTaskMapper taskMapper, JobLogService jobLogService) {
        this.taskMapper = taskMapper;
        this.jobLogService = jobLogService;
    }

    @Scheduled(cron = "${app.jobs.task-remind-cron:0 0 9 * * ?}")
    public void remind() {
        if (!jobLogService.tryLock("工程任务到期提醒", 10, "scheduler")) {
            return;
        }
        Long logId = jobLogService.start("工程任务到期提醒", "cron");
        try {
            LocalDate today = LocalDate.now();
            List<String> terminal = List.of("DONE", "CANCELLED");
            long overdue = taskMapper.selectCount(new LambdaQueryWrapper<TskTask>()
                    .lt(TskTask::getPlanEnd, today)
                    .notIn(TskTask::getStatus, terminal));
            long expiring = taskMapper.selectCount(new LambdaQueryWrapper<TskTask>()
                    .ge(TskTask::getPlanEnd, today)
                    .le(TskTask::getPlanEnd, today.plusDays(7))
                    .notIn(TskTask::getStatus, terminal));
            jobLogService.finish(logId, "SUCCESS", "逾期 " + overdue + " 项，近 7 天到期 " + expiring + " 项");
        } catch (Exception e) {
            log.warn("工程任务到期提醒执行失败：{}", e.getMessage());
            jobLogService.finish(logId, "FAILED", e.getMessage());
        } finally {
            jobLogService.unlock("工程任务到期提醒");
        }
    }
}
