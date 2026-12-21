package com.company.pm.schedule.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sch_person_qual")
public class SchPersonQual extends BaseEntity {
    private Long personId;
    private Long qualificationId;
    private String certNo;
    private LocalDate validFrom;
    private LocalDate validTo;
    private String status;
    private String remark;
}
