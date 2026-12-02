package com.company.pm.project.dto.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Data
public class DashboardVo {

    private long total;
    private long planning;
    private long doing;
    private long paused;
    private long done;

    /** 逾期未完工 */
    private long overdue;
    /** 进度长期未更新（默认 15 天） */
    private long stale;
    /** 资料不齐（必备资料有缺项） */
    private long docGap;

    /** 全部工程金额合计 / 未完工工程金额合计 */
    private BigDecimal amountTotal = BigDecimal.ZERO;
    private BigDecimal amountOpen = BigDecimal.ZERO;

    /** 平均进度（未完工项目口径），0-100 整数 */
    private int avgProgress;

    /** 按类型统计 */
    private List<TypeStat> byType = new ArrayList<>();
    /** 逾期清单（按逾期天数降序，最多 20 条） */
    private List<ProjectVo> overdueList = new ArrayList<>();
    /** 长期未更新清单（按距今天数降序，最多 20 条） */
    private List<ProjectVo> staleList = new ArrayList<>();

    @Data
    public static class TypeStat {
        private String type;
        private String typeLabel;
        private long count;
        private BigDecimal amount = BigDecimal.ZERO;

        public TypeStat(String type, String typeLabel, long count, BigDecimal amount) {
            this.type = type;
            this.typeLabel = typeLabel;
            this.count = count;
            this.amount = amount;
        }
    }
}
