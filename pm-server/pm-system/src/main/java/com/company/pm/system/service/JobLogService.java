package com.company.pm.system.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.company.pm.common.api.PageResult;
import com.company.pm.system.entity.SysJobLock;
import com.company.pm.system.entity.SysJobLog;
import com.company.pm.system.mapper.SysJobLockMapper;
import com.company.pm.system.mapper.SysJobLogMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 定时任务日志 + 数据库任务锁。
 */
@Service
public class JobLogService {

    private static final Logger log = LoggerFactory.getLogger(JobLogService.class);

    private final SysJobLogMapper logMapper;
    private final SysJobLockMapper lockMapper;

    public JobLogService(SysJobLogMapper logMapper, SysJobLockMapper lockMapper) {
        this.logMapper = logMapper;
        this.lockMapper = lockMapper;
    }

    /**
     * 记录一次失败（独立事务提交，不随调用方事务回滚丢日志）。
     * 用于归档失败等「不回滚主业务但需要可追溯」的场景。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Long recordFailure(String jobName, String triggerType, String message) {
        Long id = start(jobName, triggerType);
        finish(id, "FAILED", message);
        return id;
    }

    public Long start(String jobName, String triggerType) {
        SysJobLog l = new SysJobLog();
        l.setJobName(jobName);
        l.setTriggerType(triggerType);
        l.setStatus("RUNNING");
        l.setStartedAt(LocalDateTime.now());
        logMapper.insert(l);
        return l.getId();
    }

    public void finish(Long logId, String status, String message) {
        if (logId == null) {
            return;
        }
        SysJobLog l = logMapper.selectById(logId);
        if (l == null) {
            return;
        }
        l.setStatus(status);
        l.setMessage(message != null && message.length() > 3000 ? message.substring(0, 3000) : message);
        l.setFinishedAt(LocalDateTime.now());
        logMapper.updateById(l);
    }

    /** 取锁：拿不到返回 false（另一实例正在执行） */
    public boolean tryLock(String jobName, int keepMinutes, String owner) {
        LocalDateTime now = LocalDateTime.now();
        SysJobLock lock = lockMapper.selectOne(new LambdaQueryWrapper<SysJobLock>()
                .eq(SysJobLock::getJobName, jobName));
        if (lock == null) {
            SysJobLock l = new SysJobLock();
            l.setJobName(jobName);
            l.setLockedUntil(now.plusMinutes(keepMinutes));
            l.setLockedBy(owner);
            try {
                lockMapper.insert(l);
                return true;
            } catch (Exception e) {
                log.debug("任务锁并发插入失败 {}", jobName);
                return false;
            }
        }
        if (lock.getLockedUntil() != null && lock.getLockedUntil().isAfter(now)) {
            return false;
        }
        lock.setLockedUntil(now.plusMinutes(keepMinutes));
        lock.setLockedBy(owner);
        lockMapper.updateById(lock);
        return true;
    }

    public void unlock(String jobName) {
        SysJobLock lock = lockMapper.selectOne(new LambdaQueryWrapper<SysJobLock>()
                .eq(SysJobLock::getJobName, jobName));
        if (lock != null) {
            lock.setLockedUntil(LocalDateTime.now().minusSeconds(1));
            lockMapper.updateById(lock);
        }
    }

    public PageResult<SysJobLog> page(String jobName, long page, long size) {
        LambdaQueryWrapper<SysJobLog> w = new LambdaQueryWrapper<>();
        w.like(jobName != null && !jobName.isBlank(), SysJobLog::getJobName, jobName)
                .orderByDesc(SysJobLog::getId);
        return PageResult.of(logMapper.selectPage(new Page<>(page, size), w));
    }
}
