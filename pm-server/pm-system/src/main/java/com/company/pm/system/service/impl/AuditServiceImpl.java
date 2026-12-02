package com.company.pm.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.audit.AuditEntry;
import com.company.pm.common.audit.AuditStore;
import com.company.pm.system.entity.SysAuditLog;
import com.company.pm.system.mapper.SysAuditLogMapper;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;

@Service
public class AuditServiceImpl implements AuditStore {

    private final SysAuditLogMapper mapper;

    public AuditServiceImpl(SysAuditLogMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public void save(AuditEntry e) {
        SysAuditLog log = new SysAuditLog();
        log.setUserId(e.getUserId());
        log.setUserName(e.getUserName());
        log.setModule(e.getModule());
        log.setAction(e.getAction());
        log.setTargetType(e.getTargetType());
        log.setTargetId(e.getTargetId());
        log.setBeforeJson(e.getBeforeJson());
        log.setAfterJson(e.getAfterJson());
        log.setIp(e.getIp());
        log.setCreatedAt(e.getCreatedAt() == null ? LocalDateTime.now() : e.getCreatedAt());
        mapper.insert(log);
    }

    public PageResult<SysAuditLog> query(String module, String action, String keyword,
                                         LocalDateTime from, LocalDateTime to, long page, long size) {
        LambdaQueryWrapper<SysAuditLog> w = new LambdaQueryWrapper<>();
        w.eq(StringUtils.hasText(module), SysAuditLog::getModule, module)
                .like(StringUtils.hasText(action), SysAuditLog::getAction, action)
                .and(StringUtils.hasText(keyword), q -> q.like(SysAuditLog::getUserName, keyword)
                        .or().like(SysAuditLog::getTargetType, keyword))
                .ge(from != null, SysAuditLog::getCreatedAt, from)
                .le(to != null, SysAuditLog::getCreatedAt, to)
                .orderByDesc(SysAuditLog::getId);
        Page<SysAuditLog> p = mapper.selectPage(new Page<>(page, size), w);
        return PageResult.of(p);
    }
}
