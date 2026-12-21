package com.company.pm.schedule.job;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.schedule.constant.SchConstants;
import com.company.pm.schedule.entity.SchNotice;
import com.company.pm.schedule.entity.SchPerson;
import com.company.pm.schedule.entity.SchPersonQual;
import com.company.pm.schedule.entity.SchQualification;
import com.company.pm.schedule.mapper.SchNoticeMapper;
import com.company.pm.schedule.mapper.SchPersonMapper;
import com.company.pm.schedule.mapper.SchPersonQualMapper;
import com.company.pm.schedule.mapper.SchQualificationMapper;
import com.company.pm.schedule.service.SchNoticeService;
import com.company.pm.system.service.JobLogService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

/**
 * 资质到期提醒：每天 08:00 扫描 30 天内到期的人员资质，发站内信（同一资质 7 天内不重复发）。
 */
@Component
public class SchAlertJob {

    private static final Logger log = LoggerFactory.getLogger(SchAlertJob.class);
    private static final String OWNER = "scheduler";
    private static final String JOB_NAME = "排班资质到期提醒";

    private final SchPersonQualMapper personQualMapper;
    private final SchPersonMapper personMapper;
    private final SchQualificationMapper qualificationMapper;
    private final SchNoticeMapper noticeMapper;
    private final SchNoticeService noticeService;
    private final JobLogService jobLogService;

    public SchAlertJob(SchPersonQualMapper personQualMapper, SchPersonMapper personMapper,
                       SchQualificationMapper qualificationMapper, SchNoticeMapper noticeMapper,
                       SchNoticeService noticeService, JobLogService jobLogService) {
        this.personQualMapper = personQualMapper;
        this.personMapper = personMapper;
        this.qualificationMapper = qualificationMapper;
        this.noticeMapper = noticeMapper;
        this.noticeService = noticeService;
        this.jobLogService = jobLogService;
    }

    @Scheduled(cron = "${app.jobs.schedule-alert-cron:0 0 8 * * ?}")
    public void alertQualExpiry() {
        if (!jobLogService.tryLock(JOB_NAME, 10, OWNER)) {
            log.info("{}：其它实例正在执行，跳过", JOB_NAME);
            return;
        }
        Long logId = jobLogService.start(JOB_NAME, "auto");
        try {
            int count = runAlert();
            jobLogService.finish(logId, "SUCCESS", "发送资质到期提醒 " + count + " 条");
        } catch (Exception e) {
            log.error("资质到期提醒任务失败", e);
            jobLogService.finish(logId, "FAILED", e.getMessage() == null ? "任务异常" : e.getMessage());
        } finally {
            jobLogService.unlock(JOB_NAME);
        }
    }

    /** 返回本次新发通知数量（供定时任务与手工触发复用） */
    public int runAlert() {
        int created = 0;
        LocalDate today = LocalDate.now();
        LocalDateTime since = LocalDateTime.now().minusDays(7);
        for (SchPersonQual q : personQualMapper.selectList(null)) {
            if (q.getPersonId() == null || q.getQualificationId() == null || q.getValidTo() == null) {
                continue;
            }
            if ("REVOKED".equals(q.getStatus())) {
                continue;
            }
            long days = ChronoUnit.DAYS.between(today, q.getValidTo());
            if (days < 0 || days > 30) {
                continue;
            }
            Long exists = noticeMapper.selectCount(new LambdaQueryWrapper<SchNotice>()
                    .eq(SchNotice::getKind, "QUAL")
                    .eq(SchNotice::getRefType, "PERSON_QUAL")
                    .eq(SchNotice::getRefId, q.getId())
                    .ge(SchNotice::getCreatedAt, since));
            if (exists != null && exists > 0) {
                continue;
            }
            SchPerson p = personMapper.selectById(q.getPersonId());
            if (p == null) {
                continue;
            }
            SchQualification qual = qualificationMapper.selectById(q.getQualificationId());
            String qname = qual == null ? "资质#" + q.getQualificationId() : qual.getName();
            String title = "资质到期提醒：" + qname + "（" + (days == 0 ? "今天到期" : "剩余 " + days + " 天") + "）";
            String content = p.getName() + " 的「" + qname + "」有效期至 " + q.getValidTo()
                    + (days == 0 ? "，今天到期" : "，剩余 " + days + " 天")
                    + "，请及时复审换证，避免影响排班资格。";
            noticeService.sendToPerson(q.getPersonId(), "QUAL", title, content, "PERSON_QUAL", q.getId());
            created++;
        }
        if (created > 0) {
            log.info("{}：发送资质到期提醒 {} 条", JOB_NAME, created);
        }
        return created;
    }
}
