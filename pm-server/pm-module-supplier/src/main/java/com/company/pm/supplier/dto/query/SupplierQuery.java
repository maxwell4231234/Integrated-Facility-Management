package com.company.pm.supplier.dto.query;

import lombok.Data;
import lombok.EqualsAndHashCode;

/** 供应商台账查询 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SupplierQuery extends BaseQuery {
    /** SERVICE / ENGINEERING / MATERIAL / LEASE / OTHER */
    private String supplierType;
    /** PENDING / QUALIFIED / SUSPENDED / BLACKLIST */
    private String status;
    /** A/B/C/D */
    private String level;
}
