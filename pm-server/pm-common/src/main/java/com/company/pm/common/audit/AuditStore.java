package com.company.pm.common.audit;

/**
 * 审计落库接口，由 system 模块实现（pm-system 提供 SysAuditLog 表）。
 * 审计表只插入，不提供删除/更新接口。
 */
public interface AuditStore {

    void save(AuditEntry entry);
}
