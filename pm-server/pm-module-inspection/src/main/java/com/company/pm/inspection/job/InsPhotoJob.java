package com.company.pm.inspection.job;

import com.company.pm.inspection.service.InsPhotoService;
import com.company.pm.system.service.JobLogService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 暂存照片清理：每天 03:10 删掉「拍了但没提交」的照片行。
 *
 * <p>为什么必须有：移动端是先传后提交，点了提交才绑定记录。现场会出现「拍了 5 张、
 * 网络断了、直接退出 App」的情况 —— 不清理的话这些行会一直挂着（磁盘文件由
 * {@code FileGcService} 按引用关系回收，行删了文件自然就没人引用了）。
 *
 * <p>只删行、不删文件：文件名是内容 MD5，同一张照片可能被某条真实记录共用，
 * 谁都不能直接删文件。
 */
@Component
public class InsPhotoJob {

    private static final Logger log = LoggerFactory.getLogger(InsPhotoJob.class);
    private static final String OWNER = "pm-node";
    private static final String JOB_NAME = "点检暂存照片清理";

    private final InsPhotoService photoService;
    private final JobLogService jobLogService;

    public InsPhotoJob(InsPhotoService photoService, JobLogService jobLogService) {
        this.photoService = photoService;
        this.jobLogService = jobLogService;
    }

    @Scheduled(cron = "${app.jobs.inspection-photo-cleanup-cron:0 10 3 * * ?}")
    public void purgeStaged() {
        if (!jobLogService.tryLock(JOB_NAME, 10, OWNER)) {
            log.info("{}：其它实例正在执行，跳过", JOB_NAME);
            return;
        }
        Long logId = jobLogService.start(JOB_NAME, "auto");
        try {
            int n = photoService.purgeStaged(InsPhotoService.STAGE_HOURS);
            jobLogService.finish(logId, "SUCCESS", "清理暂存照片 " + n + " 张（保留 "
                    + InsPhotoService.STAGE_HOURS + " 小时）");
        } catch (Exception e) {
            log.error("暂存照片清理失败", e);
            jobLogService.finish(logId, "FAILED", e.getMessage());
        }
    }
}
