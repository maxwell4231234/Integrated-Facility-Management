package com.company.pm.inspection.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 点检模板版本（ins_tpl_ver）。(tpl_id, ver_no) 唯一。
 * 发布后只读：任何修改走「另存 vN+1」，保证已生成的任务指向的快照不会被改。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("ins_tpl_ver")
public class InsTplVer extends BaseEntity {

    private Long tplId;
    /** 从 1 递增，同模板内唯一 */
    private Integer verNo;
    /** DRAFT / PUBLISHED / ARCHIVED */
    private String status;
    /** 生效时间，默认发布后次日 00:00 */
    private LocalDateTime effectiveFrom;
    private Long publishedBy;
    private LocalDateTime publishedAt;
    /** 版本说明，发布必填 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String changeNote;
}
