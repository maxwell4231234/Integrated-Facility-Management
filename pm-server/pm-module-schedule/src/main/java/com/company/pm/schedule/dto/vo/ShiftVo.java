package com.company.pm.schedule.dto.vo;

import lombok.Data;

@Data
public class ShiftVo {

    private Long id;
    private String name;
    private String shortName;
    private String startTime;
    private String endTime;
    /** 「08:00-16:00」或「20:00-次日 08:00」 */
    private String timeLabel;
    private Integer crossDay;
    private String color;
    private Integer requiredCount;
    private Integer sortNo;
    private Integer active;
    private String remark;

    public static String label(String start, String end, Integer crossDay) {
        if (start == null || end == null) {
            return "";
        }
        return start + "-" + (crossDay != null && crossDay == 1 ? "次日 " : "") + end;
    }
}
