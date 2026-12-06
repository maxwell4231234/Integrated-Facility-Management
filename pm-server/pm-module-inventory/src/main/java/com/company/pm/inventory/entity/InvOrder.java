package com.company.pm.inventory.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/** 出入库单（主表；只增不改，DONE 后只能红冲） */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("inv_order")
public class InvOrder extends BaseEntity {
    private String orderNo;
    private String type;
    private String bizType;
    private Long warehouseId;
    private Long relatedOrderId;
    private Long supplierId;
    private Long operatorId;
    private LocalDate occurDate;
    private String status;
    private String remark;
}
