package com.company.pm.training.dto.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 培训概览：年度统计 + 本月应培训 + 逐月分布。
 *
 * <p>口径（S6-02 明确）：
 * <ul>
 *   <li>{@code total}：该年度全部可见计划数（含草稿/已发布/已关闭），与列表 total 一致；</li>
 *   <li>{@code implemented}/{@code pending}：按该年度全部可见计划统计（有实施记录 = 已实施）；</li>
 *   <li>完成率 {@code rateLabel}：分母 {@code rateBase} = 已发布计划数（草稿/已关闭不计入），
 *       分子 {@code rateDone} = 其中已有实施记录的已发布计划数；分母为 0 时显示 "-"；</li>
 *   <li>{@code attendeeTotal}：该年度全部可见计划下实施记录的累计参训人次（与列表同范围）；</li>
 *   <li>{@code monthDue}：仅当查询年度 = 当前年度时返回（否则为空数组），条件为已发布、计划含当前月、尚无实施记录；</li>
 *   <li>{@code monthly}：按计划月份展开逐月计划数（含全部状态）与已实施数。</li>
 * </ul>
 */
@Data
public class DashboardVo {

    private Integer year;
    /** 计划总数（含草稿/已发布/已关闭） */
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
    /** 完成率「61%」或「-」（分母为已发布计划数） */
    private String rateLabel;
    /** 完成率分子：已发布且有实施记录的计划数 */
    private int rateDone;
    /** 完成率分母：已发布计划数（草稿/已关闭不计入） */
    private int rateBase;
    /** 累计课时 */
    private double totalHours;
    /** 累计参训人次 */
    private int attendeeTotal;
    /** 本月应培训（仅当前年度返回：已发布、计划在本月、且尚未实施） */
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
