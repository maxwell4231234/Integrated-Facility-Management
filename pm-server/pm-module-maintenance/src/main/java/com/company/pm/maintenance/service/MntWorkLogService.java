package com.company.pm.maintenance.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.security.LoginUser;
import com.company.pm.common.security.UserContext;
import com.company.pm.maintenance.dto.vo.MntWorkLogVo;
import com.company.pm.maintenance.entity.MntWorkLog;
import com.company.pm.maintenance.mapper.MntWorkLogMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 作业操作日志（mnt_work_log，只增不改）。
 * 操作人取登录态；定时任务等无登录态场景兜底记「system」。
 */
@Service
public class MntWorkLogService {

    private final MntWorkLogMapper logMapper;

    public MntWorkLogService(MntWorkLogMapper logMapper) {
        this.logMapper = logMapper;
    }

    /** 带当前登录用户写一条日志 */
    public void write(Long workId, String action, String fromStatus, String toStatus, String note) {
        LoginUser u = UserContext.get();
        write(workId, action, fromStatus, toStatus, note,
                u == null ? null : u.getId(),
                u == null ? "system" : (u.getRealName() == null || u.getRealName().isBlank() ? u.getUsername() : u.getRealName()));
    }

    /** 显式指定操作人 */
    public void write(Long workId, String action, String fromStatus, String toStatus, String note,
                      Long operatorId, String operatorName) {
        MntWorkLog l = new MntWorkLog();
        l.setWorkId(workId);
        l.setAction(action);
        l.setFromStatus(fromStatus);
        l.setToStatus(toStatus);
        l.setNote(note);
        l.setOperatorId(operatorId);
        l.setOperatorName(operatorName);
        l.setCreatedAt(LocalDateTime.now());
        logMapper.insert(l);
    }

    /** 某作业的操作记录，按时间倒序（最新在前） */
    public List<MntWorkLogVo> logsOf(Long workId) {
        return logMapper.selectList(new LambdaQueryWrapper<MntWorkLog>()
                        .eq(MntWorkLog::getWorkId, workId)
                        .orderByDesc(MntWorkLog::getCreatedAt)
                        .orderByDesc(MntWorkLog::getId))
                .stream().map(MntWorkLogVo::of).toList();
    }

    public long countOf(Long workId) {
        Long n = logMapper.selectCount(new LambdaQueryWrapper<MntWorkLog>()
                .eq(MntWorkLog::getWorkId, workId));
        return n == null ? 0 : n;
    }
}
