package com.company.pm.maintenance.dto.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** 排程预览：改周期/起始月/基准日时，先把落点算给用户看 */
@Data
public class SchedulePreviewVo {

    private Integer year;
    private Integer count;
    private List<String> dates = new ArrayList<>();
    private List<MonthCount> months = new ArrayList<>();
    private List<Integer> emptyMonths = new ArrayList<>();

    @Data
    public static class MonthCount {
        private Integer month;
        private Integer count;

        public MonthCount(Integer month, Integer count) {
            this.month = month;
            this.count = count;
        }
    }
}
