package com.company.pm.schedule.dto.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** 两个版本的差异。 */
@Data
public class CompareVo {

    private VersionVo left;
    private VersionVo right;
    private List<DiffItem> diffs = new ArrayList<>();

    @Data
    public static class DiffItem {
        private Long staffId;
        private String staffName;
        private Integer day;
        /** ADD 新增 / REMOVE 取消 / CHANGE 换班 */
        private String type;
        private String leftShift;
        private String rightShift;
    }
}
