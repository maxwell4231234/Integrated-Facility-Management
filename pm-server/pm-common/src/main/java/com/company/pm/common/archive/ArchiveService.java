package com.company.pm.common.archive;

/**
 * 版本归档服务，实现在 system 模块（写 sys_archive_record）。
 * 归档失败不阻断主业务：调用方需捕获异常并写 sys_job_log / 待办告警。
 */
public interface ArchiveService {

    ArchiveResult archive(ArchiveCommand command);
}
