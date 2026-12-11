package com.company.pm.inspection.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.company.pm.common.security.LoginUser;
import com.company.pm.common.security.UserContext;
import com.company.pm.inspection.entity.InsTaskLog;
import com.company.pm.inspection.mapper.InsTaskLogMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 任务操作日志（{@code ins_task_log}，只增不改）。
 *
 * <p>八个动作每次都写：{@code CREATE / CLAIM / TRANSFER / VOID / START / SUBMIT / TIMEOUT / RELEASE}。
 * 定时任务里没有登录态（{@link UserContext} 为空），操作人记「系统」——
 * 这样「这条任务为什么超时了」「谁把它作废了」永远查得到，不用靠猜。
 */
@Service
public class InsTaskLogService {

    private final InsTaskLogMapper logMapper;

    public InsTaskLogService(InsTaskLogMapper logMapper) {
        this.logMapper = logMapper;
    }

    /** 带当前登录用户（接口调用） */
    public void write(Long taskId, String action, String fromStatus, String toStatus, String note) {
        LoginUser u = UserContext.get();
        write(taskId, action, fromStatus, toStatus, note,
                u == null ? null : u.getId(),
                u == null ? "系统" : u.getRealName());
    }

    /** 显式指定操作人（定时任务 / 代操作） */
    public void write(Long taskId, String action, String fromStatus, String toStatus, String note,
                      Long operatorId, String operatorName) {
        InsTaskLog l = new InsTaskLog();
        l.setTaskId(taskId);
        l.setAction(action);
        l.setFromStatus(fromStatus);
        l.setToStatus(toStatus);
        l.setNote(note);
        l.setOperatorId(operatorId);
        l.setOperatorName(operatorName);
        l.setCreatedAt(LocalDateTime.now());
        logMapper.insert(l);
    }

    /** 任务详情页的操作轨迹，按时间正序 */
    public List<InsTaskLog> listOf(Long taskId) {
        return logMapper.selectList(new LambdaQueryWrapper<InsTaskLog>()
                .eq(InsTaskLog::getTaskId, taskId)
                .orderByAsc(InsTaskLog::getId));
    }

    public long countOf(Long taskId) {
        return logMapper.selectCount(new LambdaQueryWrapper<InsTaskLog>()
                .eq(InsTaskLog::getTaskId, taskId));
    }
}
