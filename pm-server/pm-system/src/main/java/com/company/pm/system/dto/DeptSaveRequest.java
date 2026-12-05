package com.company.pm.system.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class DeptSaveRequest {

    private Long id;
    /** 上级部门，null 或 0 表示根 */
    private Long parentId;
    private String code;

    @NotBlank(message = "请输入部门名称")
    private String name;

    private String leader;
    private Integer sortNo = 0;
    private Integer status = 1;
}
