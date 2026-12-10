package com.company.pm.inspection.dto.vo;

import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.entity.InsPlan;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 计划列表行 / 详情。名称类字段（目标名、模板名、执行人名）由 Service 批量补齐，
 * {@link #of} 只负责把实体自己的字段搬过来，避免每行都去查库。
 */
@Data
public class InsPlanVo {

    private Long id;
    private String name;

    private String targetType;
    private String targetTypeLabel;
    private Long targetId;
    /** 设备名 或 分类名 */
    private String targetName;

    private Long tplId;
    private String tplName;
    /** 当前「此刻可用」的已发布版本号；没有可发布版本时为空 */
    private Integer tplVerNo;

    private String cycleType;
    private String cycleTypeLabel;
    private String cycleValue;
    /** 人类可读的周期描述，如「每周周一、周三、周五」「每季首月（1/4/7/10 月）10 号」 */
    private String cycleText;

    /** 逗号拆分后的班次列表，下标即 slot */
    private List<String> runTimes;
    private String windowStart;
    private String windowEnd;
    /** 1 表示窗口跨天（22:00 → 次日 02:00） */
    private Integer crossDay;
    private Integer advanceDays;
    private Integer delayDays;

    private String assigneeType;
    private String assigneeTypeLabel;
    private Long assigneeId;
    /** 指定人员姓名 或 分组名 或「设备责任人」 */
    private String assigneeName;
    private Long fallbackGroupId;
    private String fallbackGroupName;

    private Integer skipWeekend;
    private Integer skipHoliday;
    private LocalDate effectiveFrom;
    private LocalDate effectiveTo;
    private Integer active;
    private String remark;
    private LocalDateTime createdAt;
    private String createdByName;

    public static InsPlanVo of(InsPlan p) {
        InsPlanVo v = new InsPlanVo();
        v.id = p.getId();
        v.name = p.getName();
        v.targetType = p.getTargetType();
        v.targetTypeLabel = InsConstants.TARGET_TYPES.getOrDefault(p.getTargetType(), p.getTargetType());
        v.targetId = p.getTargetId();
        v.tplId = p.getTplId();
        v.cycleType = p.getCycleType();
        v.cycleTypeLabel = InsConstants.cycleTypeLabel(p.getCycleType());
        v.cycleValue = p.getCycleValue();
        v.runTimes = splitTimes(p.getRunTimes());
        v.windowStart = p.getWindowStart();
        v.windowEnd = p.getWindowEnd();
        v.crossDay = p.getCrossDay();
        v.advanceDays = p.getAdvanceDays();
        v.delayDays = p.getDelayDays();
        v.assigneeType = p.getAssigneeType();
        v.assigneeTypeLabel = InsConstants.assigneeTypeLabel(p.getAssigneeType());
        v.assigneeId = p.getAssigneeId();
        v.fallbackGroupId = p.getFallbackGroupId();
        v.skipWeekend = p.getSkipWeekend();
        v.skipHoliday = p.getSkipHoliday();
        v.effectiveFrom = p.getEffectiveFrom();
        v.effectiveTo = p.getEffectiveTo();
        v.active = p.getActive();
        v.remark = p.getRemark();
        v.createdAt = p.getCreatedAt();
        return v;
    }

    private static List<String> splitTimes(String v) {
        List<String> out = new ArrayList<>();
        if (v == null) {
            return out;
        }
        for (String s : v.split(",")) {
            String t = s.trim();
            if (!t.isEmpty()) {
                out.add(t);
            }
        }
        return out;
    }
}
