package com.company.pm.schedule.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sch_plan")
public class SchPlan extends BaseEntity {
    private String name;
    private Integer year;
    private Integer month;
    private LocalDate dateFrom;
    private LocalDate dateTo;
    private Integer versionNo;
    private String status;
    private Long parentId;
    private String strategy;
    private String solveStatus;
    private Integer softScore;
    private String summary;
    private LocalDateTime generatedAt;
    private Long generatedBy;
    private LocalDateTime publishedAt;
    private Long publishedBy;
    private String remark;
}
