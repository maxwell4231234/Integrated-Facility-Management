package com.company.pm.contract.dto.query;

import com.company.pm.common.api.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

@Data
@EqualsAndHashCode(callSuper = true)
public class ContractQuery extends PageQuery {

    /** 合同号 / 名称 / 乙方 / 联系人 模糊匹配 */
    private String keyword;
    /** SERVICE / ENGINEERING / PURCHASE */
    private String type;
    /** ACTIVE / EXPIRED / TERMINATED（按展示状态过滤，不等于库里的 status） */
    private String status;
    /** >0 时只看 N 天内到期（未终止、未过期） */
    private Integer expiringDays;
    /** 按乙方供应商筛选（历史合同无 supplier_id，不会被选中） */
    private Long supplierId;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate startFrom;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate startTo;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate endFrom;
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate endTo;
}
