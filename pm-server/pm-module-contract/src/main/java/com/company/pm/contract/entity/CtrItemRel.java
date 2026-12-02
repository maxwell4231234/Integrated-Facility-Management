package com.company.pm.contract.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 合同 ↔ 维保项目关联（ctr_item_rel）。委外维保场景：一份合同可关联多个项目，
 * 一个项目同一时间只允许一份有效合同（Service 校验，不做数据库约束，因为要按生效区间判断）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("ctr_item_rel")
public class CtrItemRel extends BaseEntity {

    private Long contractId;
    /** mnt_item.id */
    private Long itemId;
}
