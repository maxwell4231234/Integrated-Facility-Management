package com.company.pm.schedule.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class PostSaveRequest {

    private Long id;

    @NotBlank(message = "岗位名称不能为空")
    @Size(max = 64, message = "岗位名称最多 64 字")
    private String name;

    /** 编制人数，仅参考 */
    private Integer requiredCount;
    /** 1 参与排班 / 0 不参与 */
    private Integer schedulable;
    private Integer sortNo;
    private Integer active;

    @Size(max = 500)
    private String remark;

    // ---------------------------------------------------------------- 休息规则

    /** CYCLE 上X休Y / MONTH_REST 月休N天 / WEEKEND 固定星期休 */
    @Size(max = 16)
    private String ruleType;
    private Integer cycleWork;
    private Integer cycleRest;
    private Integer monthRest;
    /** 固定休息的星期，1=周一 … 7=周日，逗号分隔 */
    @Size(max = 16)
    private String restWeekdays;

    /** 需求人数：班次 × 星期，整岗覆盖保存；不传（null）表示不动已有配置 */
    @Valid
    private List<DemandItem> demands;
}
