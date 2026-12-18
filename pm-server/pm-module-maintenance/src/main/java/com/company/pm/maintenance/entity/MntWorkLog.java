package com.company.pm.maintenance.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 维保作业操作日志（mnt_work_log）。只增不改，不继承 BaseEntity。
 * 每次完成 / 延期 / 撤销 / 保存 / 取消各一条，记录操作人、前后状态与备注。
 */
@Data
@TableName("mnt_work_log")
public class MntWorkLog {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long workId;
    /** COMPLETE / DELAY / UNDO / SAVE / CANCEL */
    private String action;
    private String fromStatus;
    private String toStatus;
    private String note;
    private Long operatorId;
    /** 操作人姓名快照 */
    private String operatorName;
    private LocalDateTime createdAt;
}
