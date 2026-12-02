package com.company.pm.schedule.dto.vo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class VersionVo {

    private Long id;
    private Integer year;
    private Integer month;
    private Integer versionNo;
    private String action;
    private String actionLabel;
    private Integer cellCount;
    private String changeSummary;
    private LocalDateTime createdAt;
    private String createdByName;
}
