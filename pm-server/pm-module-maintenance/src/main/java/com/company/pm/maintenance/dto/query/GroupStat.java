package com.company.pm.maintenance.dto.query;

import lombok.Data;

/** 按系统 / 执行方式分组的统计行 */
@Data
public class GroupStat {

    /** 分组键：系统代码或执行方式代码 */
    private String grp;
    private Integer totalN;
    private Integer doneN;
    private Integer delayN;
}
