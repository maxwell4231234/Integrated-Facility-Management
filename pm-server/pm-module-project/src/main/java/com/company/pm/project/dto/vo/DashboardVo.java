package com.company.pm.project.dto.vo;

import com.company.pm.common.mask.MaskType;
import com.company.pm.common.mask.Masked;
import lombok.Data;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Data
public class DashboardVo {

    private long total;
    /** 规划中 */
    private long planning;
    /** 招标中 */
    private long bidding;
    /** 准备中 */
    private long preparing;
    /** 施工中 */
    private long doing;
    /** 已完工 */
    private long done;
    /** 已验收 */
    private long accepted;

    /** 逾期未完工 */
    private long overdue;
    /** 进度长期未更新（默认 15 天） */
    private long stale;
    /** 资料不齐（必备资料有缺项） */
    private long docGap;

    /** 全部工程金额合计 / 未完工工程金额合计 */
    @Masked(module = "project", type = MaskType.AMOUNT)
    private BigDecimal amountTotal = BigDecimal.ZERO;
    @Masked(module = "project", type = MaskType.AMOUNT)
    private BigDecimal amountOpen = BigDecimal.ZERO;

    /**
     * 平均进度：未完工口径（status 非 DONE/ACCEPTED，含规划/招标/准备/施工中），
     * 四舍五入取整；无未完工工程时为 0。与 amountOpen 同为「未结项」口径。
     */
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
        @Masked(module = "project", type = MaskType.AMOUNT)
        private BigDecimal amount = BigDecimal.ZERO;

        /** MyBatis 聚合查询（selectTypeStats）实例化用 */
        public TypeStat() {
        }

        public TypeStat(String type, String typeLabel, long count, BigDecimal amount) {
            this.type = type;
            this.typeLabel = typeLabel;
            this.count = count;
            this.amount = amount;
        }
    }
}
