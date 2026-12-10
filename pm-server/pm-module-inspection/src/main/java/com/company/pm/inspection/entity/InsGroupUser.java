package com.company.pm.inspection.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 点检分组成员（ins_group_user）。一人可挂多组，(group_id, user_id) 唯一。
 * 纯关联表：没有软删除与乐观锁，移出成员即物理 delete。
 */
@Data
@TableName("ins_group_user")
public class InsGroupUser {

    @TableId(type = IdType.AUTO)
    private Long id;
    /** ins_group.id */
    private Long groupId;
    /** sys_user.id */
    private Long userId;
    private Long createdBy;
    private LocalDateTime createdAt;
}
