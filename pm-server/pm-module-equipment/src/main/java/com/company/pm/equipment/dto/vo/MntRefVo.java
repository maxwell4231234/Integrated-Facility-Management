package com.company.pm.equipment.dto.vo;

import lombok.Data;

/** 设备详情里展示的维保项目（由 mnt_item + mnt_work 派生，不在设备表冗余存储） */
@Data
public class MntRefVo {
    private Long id;
    private String name;
    private String cycle;
    private String cycleLabel;
    private String mode;
    private String modeLabel;
    private Integer active;
    /** 最近一次实施日期 */
    private String lastDate;
    /** 最近一次的下一计划日期（未来最近一条未完成） */
    private String nextDate;
    /** 累计实施次数 */
    private Integer doneCount;
    /** 是否超期：有未完成且计划日期已过 */
    private Boolean overdue;
}
