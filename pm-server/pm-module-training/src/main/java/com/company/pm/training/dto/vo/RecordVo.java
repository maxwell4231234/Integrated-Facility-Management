package com.company.pm.training.dto.vo;

import com.company.pm.training.dto.request.RecordSaveRequest;
import lombok.Data;

import java.time.LocalDate;
import java.util.List;

@Data
public class RecordVo {

    private Long id;
    private Long planId;
    /** 所属计划主题，记录列表里直接显示 */
    private String planTopic;
    private LocalDate actualDate;
    private List<RecordSaveRequest.Attendee> attendees;
    private Integer attendeeCount;
    private String summary;
    /** 签到表 / 照片等材料 */
    private List<AttachVo> attachments;
}
