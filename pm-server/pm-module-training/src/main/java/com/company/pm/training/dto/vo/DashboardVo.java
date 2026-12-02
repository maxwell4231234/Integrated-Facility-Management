package com.company.pm.training.dto.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 培训概览：年度统计 + 本月应培训 + 逐月分布。
 */
@Data
public class DashboardVo {

    private Integer year;
    /** 计划总数 */
    private int total;
    /** 已发布 */
    private int published;
    /** 草稿 */
    private int draft;
    /** 已关闭 */
    private int closed;
    /** 已实施（有实施记录的计划数） */
    private int implemented;
    /** 未实施 */
    private int pending;
    /** 完成率「61%」 */
    private String rateLabel;
    /** 累计课时 */
    private double totalHours;
    /** 累计参训人次 */
    private int attendeeTotal;
    /** 本月应培训（已发布、计划在本月、且尚未实施） */
    private List<PlanVo> monthDue = new ArrayList<>();
    /** 逐月计划数，index 0 = 1 月 */
    private List<MonthCount> monthly = new ArrayList<>();

    @Data
    public static class MonthCount {
        private int month;
        private int count;
        private int implemented;

        public MonthCount(int month, int count, int implemented) {
            this.month = month;
            this.count = count;
            this.implemented = implemented;
        }
    }
}
