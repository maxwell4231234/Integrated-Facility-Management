package com.company.pm.contract.dto.request;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Data
public class ContractSaveRequest {

    /** 留空则由后端按「HT-年-三位序号」自动生成 */
    @Size(max = 64, message = "合同编号不能超过 64 个字符")
    private String contractNo;

    @NotBlank(message = "合同名称不能为空")
    @Size(max = 200)
    private String name;

    @Size(max = 200)
    private String partyB;

    /**
     * 乙方供应商主档 id。选了供应商就以后端读到的名称为准回填 partyB（防止前端传错名）；
     * 留空 = 手填乙方，兼容没有主档的历史合同。
     */
    private Long supplierId;

    /** SERVICE / ENGINEERING / PURCHASE */
    private String type;

    private LocalDate signDate;
    private LocalDate effectiveStart;
    private LocalDate effectiveEnd;

    @DecimalMin(value = "0", message = "合同金额不能为负数")
    private BigDecimal amount;

    private String payMethod;
    @Size(max = 64)
    private String contact;
    @Size(max = 32)
    private String phone;

    @Size(max = 500)
    private String remark;

    /** 关联的维保项目 id；null = 不改关联，空数组 = 全部解除 */
    private List<Long> itemIds;
}
