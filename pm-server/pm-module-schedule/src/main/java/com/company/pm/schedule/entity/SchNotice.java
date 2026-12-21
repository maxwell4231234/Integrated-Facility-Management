package com.company.pm.schedule.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sch_notice")
public class SchNotice extends BaseEntity {
    private String receiverType;
    private Long receiverId;
    private String kind;
    private String title;
    private String content;
    private String refType;
    private Long refId;
    private Integer readFlag;
    private LocalDateTime readAt;
}
