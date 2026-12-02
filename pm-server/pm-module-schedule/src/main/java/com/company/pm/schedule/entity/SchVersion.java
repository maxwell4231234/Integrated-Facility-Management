package com.company.pm.schedule.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 排班版本快照（sch_version）：保存/确认/回滚各生成一条，历史不覆盖。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sch_version")
public class SchVersion extends BaseEntity {

    private Integer year;
    private Integer month;
    /** 月份内递增 */
    private Integer versionNo;
    /** SAVE / CONFIRM / ROLLBACK */
    private String action;
    private Integer cellCount;
    private String changeSummary;
    /** [{staffId,staffName,day,shiftId,shiftName}] */
    private String snapshotJson;
}
