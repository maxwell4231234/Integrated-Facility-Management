package com.company.pm.inspection.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/** 项目库保存。options 只在 SINGLE / MULTI 时有意义，其它类型忽略 */
@Data
public class InsItemSaveRequest {

    /** 留空自动生成 IP-0001 */
    @Size(max = 32, message = "项目编码不能超过 32 字")
    private String code;

    @NotBlank(message = "项目名称不能为空")
    @Size(max = 100, message = "项目名称不能超过 100 字")
    private String name;

    @NotBlank(message = "项目类型不能为空")
    private String itemType;

    private String judgeType;
    private String unit;
    private Integer numPrecision;
    private BigDecimal minVal;
    private BigDecimal maxVal;

    /** 选项：SINGLE/MULTI 用；ok=true 表示该项算合格 */
    private List<InsOption> options;

    private Integer required;
    private Integer photoRequired;
    private String refImage;
    private Integer sortNo;
    private Integer active;
    private String remark;

    /** 选项项 */
    @Data
    public static class InsOption {
        private String v;
        private Boolean ok;
    }
}
