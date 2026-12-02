package com.company.pm.equipment.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 位置树（eqp_location）：园区 → 楼栋 → 楼层 → 机房 / 区域。
 * path 存物化路径（如 1/4/9），按子树查询不必递归。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("eqp_location")
public class EqpLocation extends BaseEntity {

    /** 位置编码，唯一，如 A-B1-PUMP */
    private String code;
    private String name;
    /** 上级 id，根为 0 */
    private Long parentId;
    /** PARK / BUILDING / FLOOR / ROOM / AREA */
    private String level;
    /** 物化路径 1/4/9，前后不带斜杠 */
    private String path;
    /** 区域负责人 */
    private String manager;
    private Integer sort;
    /** 1 启用 / 0 停用；停用不删，历史设备仍引用 */
    private Integer active;
    private String remark;
}
