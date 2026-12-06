package com.company.pm.inventory.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/** 盘点单 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("inv_check")
public class InvCheck extends BaseEntity {
    private String checkNo;
    private Long warehouseId;
    private String scope;
    private String status;
    private LocalDate checkDate;
    private Long checkerId;
    private String remark;
}
