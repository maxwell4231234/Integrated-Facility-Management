package com.company.pm.maintenance.dto.request;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class ImportCommitRequest {

    @NotNull(message = "预览令牌不能为空")
    private String token;

    @NotNull(message = "导入年度不能为空")
    private Integer year;

    /** 严格模式：周期与落月不一致的格子直接跳过（默认开启） */
    private Boolean strict = Boolean.TRUE;

    /** 提交前是否清理该年度空白未完成作业（默认关闭；只清空白 PENDING，已完成/已登记作业保留） */
    private Boolean clearYear = Boolean.FALSE;
}
