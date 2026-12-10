package com.company.pm.inspection.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 点检模板（ins_tpl）。模板本身只是壳，内容全在版本里（ins_tpl_ver + ins_tpl_item）。
 * current_ver_id 仅供页面展示「当前版本」；任务取版本按 effective_from 查，不读这个字段，
 * 否则「明天生效」的新版本今天就把任务带偏。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("ins_tpl")
public class InsTpl extends BaseEntity {

    /** 模板编码 TPL-001，全局唯一 */
    private String code;
    private String name;
    /** DRAFT / PUBLISHED / ARCHIVED */
    private String status;
    /** 当前发布版本，仅展示用 */
    private Long currentVerId;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String remark;
}
