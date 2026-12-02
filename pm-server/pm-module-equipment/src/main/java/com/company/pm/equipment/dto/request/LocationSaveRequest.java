package com.company.pm.equipment.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class LocationSaveRequest {

    private Long id;

    @NotBlank(message = "位置编码不能为空")
    @Size(max = 32, message = "位置编码不能超过 32 字")
    private String code;

    @NotBlank(message = "位置名称不能为空")
    @Size(max = 100, message = "位置名称不能超过 100 字")
    private String name;

    /** 上级 id，根传 0 或不传 */
    private Long parentId;

    /** PARK / BUILDING / FLOOR / ROOM / AREA */
    private String level;

    @Size(max = 64, message = "负责人不能超过 64 字")
    private String manager;

    private Integer sort;
    private Integer active;
    @Size(max = 500, message = "备注不能超过 500 字")
    private String remark;
}
