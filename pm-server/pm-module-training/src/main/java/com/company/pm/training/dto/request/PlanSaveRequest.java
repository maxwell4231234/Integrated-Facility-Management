package com.company.pm.training.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class PlanSaveRequest {

    /** 新增不传；编辑时忽略（以路径参数为准） */
    private Long id;

    private Integer year;

    @NotBlank(message = "培训主题不能为空")
    @Size(max = 200, message = "培训主题不能超过 200 字")
    private String topic;

    @Size(max = 2000, message = "培训内容不能超过 2000 字")
    private String content;

    @Size(max = 64, message = "讲师不能超过 64 字")
    private String trainer;

    @Size(max = 200, message = "培训对象不能超过 200 字")
    private String target;

    /** 计划起始月 1-12 */
    private Integer planMonth;

    /** 培训月份，可多选，如 [3, 9]；给了就以它为准 */
    private java.util.List<Integer> months;

    /** MONTH 月度 / QUARTER 季度 / HALF 半年 / YEAR 年度，不传按年度处理 */
    private String cycle;

    /** 计划课时，0.5 起 */
    private BigDecimal hours;

    /** CENTER / ONSITE / ONLINE */
    private String form;

    @Size(max = 500, message = "备注不能超过 500 字")
    private String remark;

    /** 导入时用于区分是否覆盖同名计划，前端不传 */
    private Boolean overwrite;
}
