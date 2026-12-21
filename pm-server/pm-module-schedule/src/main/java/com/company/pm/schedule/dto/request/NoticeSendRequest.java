package com.company.pm.schedule.dto.request;

import lombok.Data;

import java.util.List;

/** 管理端发送站内通知 / 通知列表查询入参。 */
@Data
public class NoticeSendRequest {
    /** PERSON 员工 / USER 系统用户 */
    private String receiverType = "PERSON";
    /** 空 = 全部在职员工 / 全部启用用户 */
    private List<Long> receiverIds;
    private String kind = "SYSTEM";
    private String title;
    private String content;
}
