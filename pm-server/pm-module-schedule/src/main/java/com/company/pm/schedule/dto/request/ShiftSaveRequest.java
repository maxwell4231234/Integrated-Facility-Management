package com.company.pm.schedule.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ShiftSaveRequest {

    private Long id;

    @NotBlank(message = "班次名称不能为空")
    @Size(max = 32, message = "班次名称最多 32 字")
    private String name;

    /** 格内简写，如 白 / 夜；不填取名称首字 */
    @Size(max = 8)
    private String shortName;

    @Size(max = 8)
    private String startTime;

    @Size(max = 8)
    private String endTime;

    private Integer crossDay;
    @Size(max = 16)
    private String color;
    private Integer requiredCount;
    private Integer sortNo;
    private Integer active;

    @Size(max = 500)
    private String remark;
}
