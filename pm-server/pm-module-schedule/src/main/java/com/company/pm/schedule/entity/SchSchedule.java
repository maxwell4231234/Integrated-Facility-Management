package com.company.pm.schedule.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 排班明细（sch_schedule）：一人一天一条。
 * 只存要上班的格，休息/请假不落行；重新生成时按 (year, month) 物理删除后重建，
 * 避免逻辑删除的旧行撞唯一键。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sch_schedule")
public class SchSchedule extends BaseEntity {

    private Integer year;
    private Integer month;
    private Integer day;
    private Long staffId;
    /** 冗余岗位，便于按岗位统计 */
    private Long postId;
    private Long shiftId;
    /** WORK / REST / LEAVE */
    private String status;
    /** AUTO / MANUAL */
    private String source;
    /** 替岗：替谁上的这一班（被替人当天请假/休息），空表示正常出勤 */
    private Long substituteFor;
    private Integer isSubstitute;
    private String remark;
}
