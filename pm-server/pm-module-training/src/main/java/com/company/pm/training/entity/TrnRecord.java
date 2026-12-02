package com.company.pm.training.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/**
 * 培训实施记录（trn_record）—— 一个计划可以有多条。
 * 例如「消防器材使用」1 月做了一次、6 月补做一次，就是两条记录。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("trn_record")
public class TrnRecord extends BaseEntity {

    private Long planId;
    /** 实际执行日期 */
    private LocalDate actualDate;
    /**
     * 参训人员清单（JSON 数组）：[{"name":"张三","dept":"工程部","signed":true}]
     * 用文本存而不是子表，是因为只用于展示与统计，不参与关联查询。
     */
    private String attendeeJson;
    /** 参训人数（从 attendeeJson 解析后回写，便于列表统计） */
    private Integer attendeeCount;
    /** 培训小结 */
    private String summary;
}
