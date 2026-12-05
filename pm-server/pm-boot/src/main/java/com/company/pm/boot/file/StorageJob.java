package com.company.pm.boot.file;

import com.company.pm.system.service.JobLogService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 存储类定时任务：孤儿文件回收 + 预览缓存轮转。
 *
 * <p>放在 pm-boot 而不是某个业务模块，因为回收要横跨全部模块的附件表，
 * 只有聚合模块能同时看到它们。
 *
 * <p>两个任务都带数据库任务锁（{@link JobLogService#tryLock}），多实例部署时不会重复跑。
 */
@Component
public class StorageJob {

    private static final Logger log = LoggerFactory.getLogger(StorageJob.class);

    private static final String JOB_GC = "孤儿文件回收";
    private static final String JOB_CACHE = "预览缓存轮转";

    private final FileGcService gcService;
    private final PreviewCacheService cacheService;
    private final JobLogService jobLogService;

    public StorageJob(FileGcService gcService, PreviewCacheService cacheService,
                      JobLogService jobLogService) {
        this.gcService = gcService;
        this.cacheService = cacheService;
        this.jobLogService = jobLogService;
    }

    /** 每月 1 日 03:00：回收没有台账引用的附件 */
    @Scheduled(cron = "${app.jobs.file-gc-cron:0 0 3 1 * ?}")
    public void fileGc() {
        String owner = "pm-node";
        if (!jobLogService.tryLock(JOB_GC, 120, owner)) {
            log.info("{}：其它实例正在执行，跳过", JOB_GC);
            return;
        }
        Long logId = jobLogService.start(JOB_GC, "auto");
        try {
            GcResult r = gcService.run(false);
            jobLogService.finish(logId, "SUCCESS", String.format(
                    "扫描 %d，保留 %d（其中报告包 %d），孤儿 %d，移入回收站 %d（%s），保护期跳过 %d，超上限 %d，耗时 %dms",
                    r.getScanned(), r.getKept(), r.getKeptByBundle(), r.getOrphan(),
                    r.getMoved(), human(r.getBytes()), r.getProtectedNew(),
                    r.getSkippedByLimit(), r.getCostMs()));
        } catch (Exception e) {
            log.error("孤儿文件回收失败", e);
            jobLogService.finish(logId, "FAILED", e.getMessage());
        }
    }

    /** 每周日 03:30：清理超期的预览缓存 */
    @Scheduled(cron = "${app.jobs.cache-clean-cron:0 30 3 ? * SUN}")
    public void previewCache() {
        String owner = "pm-node";
        if (!jobLogService.tryLock(JOB_CACHE, 60, owner)) {
            return;
        }
        Long logId = jobLogService.start(JOB_CACHE, "auto");
        try {
            CleanResult r = cacheService.clean();
            jobLogService.finish(logId, "SUCCESS", String.format(
                    "保留 %d 天，候选 %d，清理 %d（%s），耗时 %dms",
                    r.getKeepDays(), r.getScanned(), r.getDeleted(), human(r.getBytes()), r.getCostMs()));
        } catch (Exception e) {
            log.error("预览缓存轮转失败", e);
            jobLogService.finish(logId, "FAILED", e.getMessage());
        }
    }

    static String human(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return String.format("%.1f KB", bytes / 1024.0);
        }
        if (bytes < 1024L * 1024 * 1024) {
            return String.format("%.1f MB", bytes / 1024.0 / 1024);
        }
        return String.format("%.2f GB", bytes / 1024.0 / 1024 / 1024);
    }
}
