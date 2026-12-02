package com.company.pm.equipment.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CategorySaveRequest {

    private Long id;

    @NotBlank(message = "分类编码不能为空")
    @Size(max = 32, message = "分类编码不能超过 32 字")
    private String code;

    @NotBlank(message = "分类名称不能为空")
    @Size(max = 100, message = "分类名称不能超过 100 字")
    private String name;

    private Long parentId;

    /** 默认所属系统，取 MntConstants.SYSTEMS 的 key */
    private String system;
    /** 建议维保周期 */
    private String defaultCycle;
    /** 建议执行方式 */
    private String defaultMode;
    /** 参数模板 JSON 文本，形如 [{"code":"cooling","name":"制冷量","unit":"kW"}] */
    private String paramTemplate;
    /** 编号前缀，留空按系统缩写 */
    @Size(max = 12, message = "编号前缀不能超过 12 字")
    private String abbr;

    private Integer sort;
    private Integer active;
    @Size(max = 500, message = "备注不能超过 500 字")
    private String remark;
}
