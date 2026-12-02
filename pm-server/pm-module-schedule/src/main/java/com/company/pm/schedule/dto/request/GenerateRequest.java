package com.company.pm.schedule.dto.request;

import lombok.Data;

import java.util.List;

/**
 * 生成排班入参。不传约束时用 SchConstants 的默认值。
 */
@Data
public class GenerateRequest {

    private Integer year;
    private Integer month;

    /** 只排这些岗位；空 = 全部「参与排班」的岗位 */
    private List<Long> postIds;
    /** 只排这些班次；空 = 全部启用班次 */
    private List<Long> shiftIds;

    /** 连续上班上限，0 = 不限 */
    private Integer maxContinuous;
    /** 每周休息下限，0 = 不校验 */
    private Integer weeklyRest;
    /** 请假日期不排 */
    private Boolean respectLeave;

    /** 已有排班时是否覆盖重排（false 且当月已有数据则直接报错） */
    private Boolean overwrite;

    /** 班次均衡 + 少倒班：按「班次块」轮转，让人连续上同一班次、块满后轮到下一班（默认开启） */
    private Boolean balanceShifts;
    /** 班次块大小：累计出勤多少天换一次目标班次，默认 5（经 2/3/4/5/6/8/10/12 扫描，5 的倒班与均衡综合最优）。越大倒班越少 */
    private Integer shiftBlockSize;
    /** 参考上月最后几天的排班（连续上班 / 跨月周休 / 上次班次 / 轮转相位），默认 7，0 = 不参考 */
    private Integer carryOverDays;
}
