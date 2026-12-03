package com.company.pm.project.dto.request;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
public class ProjectSaveRequest {

    /** 留空则由后端按「GC-年-三位序号」自动生成 */
    @Size(max = 64, message = "工程编号不能超过 64 个字符")
    private String projectNo;

    @NotBlank(message = "工程名称不能为空")
    @Size(max = 200, message = "工程名称最多 200 字")
    private String name;

    /** RENOVATE / REPAIR / NEWBUILD / SUPPORT */
    private String type;

    @Size(max = 200)
    private String contractor;

    @Size(max = 64)
    private String owner;

    @Size(max = 32)
    private String ownerPhone;

    @DecimalMin(value = "0", message = "工程金额不能为负数")
    private BigDecimal amount;

    private LocalDate startDate;
    private LocalDate planEndDate;

    /** 新增时可带初始进度（0-100），一般留空 */
    @Min(value = 0, message = "进度不能小于 0")
    @Max(value = 100, message = "进度不能大于 100")
    private Integer progress;

    /** 状态：PLANNING 规划中 / BIDDING 招标中 / PREPARING 准备中 / DOING 施工中 / DONE 已完工 / ACCEPTED 已验收 */
    private String status;

    @Size(max = 500)
    private String remark;
}
