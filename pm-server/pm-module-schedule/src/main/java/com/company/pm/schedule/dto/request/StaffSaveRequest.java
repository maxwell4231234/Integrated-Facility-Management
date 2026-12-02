package com.company.pm.schedule.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class StaffSaveRequest {

    private Long id;

    @NotBlank(message = "姓名不能为空")
    @Size(max = 64, message = "姓名最多 64 字")
    private String name;

    @NotNull(message = "所属岗位不能为空")
    private Long postId;

    @Size(max = 32)
    private String phone;

    @Size(max = 200, message = "技能最多 200 字")
    private String skills;

    @Size(max = 200, message = "可排时间最多 200 字")
    private String availableTime;

    /** 请假日期，逗号分隔 yyyy-MM-dd */
    @Size(max = 2000, message = "请假日期过多")
    private String leaveDates;

    private Integer sortNo;
    private Integer active;

    @Size(max = 500)
    private String remark;
}
