package com.company.pm.contract.dto.vo;

import com.company.pm.common.mask.MaskType;
import com.company.pm.common.mask.Masked;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Data
public class ContractVo {

    private Long id;
    private String contractNo;
    private String name;
    private String partyB;
    /** 乙方对应的供应商（历史合同为空） */
    private Long supplierId;
    private String supplierCode;
    private String supplierName;
    private String type;
    private String typeLabel;
    private LocalDate signDate;
    private LocalDate effectiveStart;
    private LocalDate effectiveEnd;
    /** 「2026-01-01 ~ 2026-12-31」 */
    private String effectiveLabel;
    @Masked(module = "contract", type = MaskType.AMOUNT)
    private BigDecimal amount;
    private String payMethod;
    private String payMethodLabel;
    @Masked(module = "contract", type = MaskType.NAME)
    private String contact;
    @Masked(module = "contract", type = MaskType.PHONE)
    private String phone;

    /** 展示状态（按到期日实时计算） */
    private String status;
    private String statusLabel;
    /** 剩余天数：正数=还剩几天，负数=已过期几天，null=长期有效 */
    private Integer daysLeft;
    /** 是否 N 天内到期（默认 90 天口径） */
    private Boolean expiring;

    private LocalDate terminateDate;
    private String terminateReason;
    private String remark;
    private LocalDateTime createdAt;

    /** 扫描件 */
    private String fileName;
    private Boolean hasFile;

    /** 关联维保项目 */
    private List<Long> itemIds = new ArrayList<>();
    private List<String> itemNames = new ArrayList<>();
    private Integer itemCount;
}
