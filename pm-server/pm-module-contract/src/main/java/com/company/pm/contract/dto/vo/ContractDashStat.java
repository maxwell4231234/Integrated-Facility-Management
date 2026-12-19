package com.company.pm.contract.dto.vo;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 合同看板聚合结果（S6-06）：一条 SQL 取数，口径与 {@code CtrConstants.calcStatus} 一致。
 * active = 未终止且（无到期日或到期日 >= today）；expired = 未终止且到期日 < today；
 * expiring90/30/7 = 生效中且剩余天数在对应档位内（含今天）。
 */
@Data
public class ContractDashStat {

    private Long total;
    private Long active;
    private Long expired;
    private Long terminated;
    private Long expiring90;
    private Long expiring30;
    private Long expiring7;
    private BigDecimal amountTotal;
    private BigDecimal activeAmount;
}
