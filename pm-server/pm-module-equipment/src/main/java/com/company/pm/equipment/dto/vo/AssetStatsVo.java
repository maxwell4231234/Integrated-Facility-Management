package com.company.pm.equipment.dto.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** 设备统计：顶部卡片 + 按系统 / 位置 / 状态的分组 */
@Data
public class AssetStatsVo {

    private long total;
    private long inUse;
    private long repair;
    private long idle;
    private long stopped;
    private long stock;
    private long scrapped;
    private long criticalA;
    /** 完好率 =（在用 - 维修中）/ 在用，百分比字符串 */
    private String intactRate;
    /** 质保 90 天内到期台数 */
    private long warrantySoon;
    /** 挂了维保项目但已超期未做的台数 */
    private long overdueMaint;

    private List<GroupRow> bySystem = new ArrayList<>();
    private List<GroupRow> byStatus = new ArrayList<>();
    private List<GroupRow> byLocation = new ArrayList<>();
    private List<GroupRow> byCategory = new ArrayList<>();

    @Data
    public static class GroupRow {
        private String key;
        private String label;
        private long count;

        public GroupRow() {
        }

        public GroupRow(String key, String label, long count) {
            this.key = key;
            this.label = label;
            this.count = count;
        }
    }
}
