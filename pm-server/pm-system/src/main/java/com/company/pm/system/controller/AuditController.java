package com.company.pm.system.controller;

import com.company.pm.common.annotation.RequirePermission;
import com.company.pm.common.api.PageResult;
import com.company.pm.common.api.R;
import com.company.pm.system.constant.SysConstants;
import com.company.pm.system.entity.SysAuditLog;
import com.company.pm.system.service.impl.AuditServiceImpl;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 审计日志查询。注意：审计表只读，不提供任何修改/删除接口。
 */
@RestController
@RequestMapping("/api/system/audit-logs")
public class AuditController {

    private final AuditServiceImpl auditService;

    public AuditController(AuditServiceImpl auditService) {
        this.auditService = auditService;
    }

    @GetMapping
    @RequirePermission(module = SysConstants.SUB_AUDIT_LOGS, action = "audit")
    public R<PageResult<SysAuditLog>> page(@RequestParam(required = false) String module,
                                           @RequestParam(required = false) String action,
                                           @RequestParam(required = false) String keyword,
                                           @RequestParam(required = false)
                                           @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate from,
                                           @RequestParam(required = false)
                                           @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate to,
                                           @RequestParam(defaultValue = "1") long page,
                                           @RequestParam(defaultValue = "20") long size) {
        LocalDateTime fromTime = from == null ? null : from.atStartOfDay();
        LocalDateTime toTime = to == null ? null : to.plusDays(1).atStartOfDay();
        return R.ok(auditService.query(module, action, keyword, fromTime, toTime, page, size));
    }
}
