package com.company.pm.maintenance.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

@Data
public class ItemSaveRequest {

    private Long id;

    @NotBlank(message = "维保名称不能为空")
    @Size(max = 200, message = "维保名称最多 200 字")
    private String name;

    @NotBlank(message = "所属系统不能为空")
    private String system;

    @NotBlank(message = "执行方式不能为空")
    private String mode;

    @NotBlank(message = "维保周期不能为空")
    private String cycle;

    @Size(max = 2000, message = "维保内容最多 2000 字")
    private String content;

    @Size(max = 64)
    private String owner;

    @Size(max = 100)
    private String vendor;

    @Size(max = 64)
    private String contractNo;

    private LocalDate contractStart;
    private LocalDate contractEnd;

    @Min(1)
    @Max(12)
    private Integer startMonth;

    @Min(1)
    @Max(28)
    private Integer anchorDay;

    private Integer active;

    @Size(max = 500)
    private String remark;

    /** 保存后是否顺带重算该年度排程（默认 true） */
    private Boolean reschedule;
    private Integer year;
}
