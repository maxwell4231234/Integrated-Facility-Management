package com.company.pm.contract.dto.vo;

import com.company.pm.common.mask.MaskType;
import com.company.pm.common.mask.Masked;
import lombok.Data;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Data
public class DashboardVo {

    private long total;
    private long active;
    private long expiring;
    private long expired;
    private long terminated;

    /** 全部合同金额合计 */
    @Masked(module = "contract", type = MaskType.AMOUNT)
    private BigDecimal amountTotal = BigDecimal.ZERO;
    /** 生效中合同金额合计 */
    @Masked(module = "contract", type = MaskType.AMOUNT)
    private BigDecimal activeAmount = BigDecimal.ZERO;

    /** 到期档位：90 / 30 / 7 天各多少份 */
    private List<Bucket> buckets = new ArrayList<>();
    /** 按类型统计 */
    private List<TypeStat> byType = new ArrayList<>();
    /** 即将到期清单（默认 90 天内，按到期日升序，最多 20 条） */
    private List<ContractVo> expiringList = new ArrayList<>();

    @Data
    public static class Bucket {
        private int days;
        private String label;
        private long count;

        public Bucket(int days, String label, long count) {
            this.days = days;
            this.label = label;
            this.count = count;
        }
    }

    @Data
    public static class TypeStat {
        private String type;
        private String typeLabel;
        private long count;
        @Masked(module = "contract", type = MaskType.AMOUNT)
        private BigDecimal amount = BigDecimal.ZERO;

        /** MyBatis 聚合映射需要无参构造（type/typeLabel 由服务层补齐） */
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
