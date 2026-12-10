package com.company.pm.inspection.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 点检分组（ins_group）。一个分组对应一个班组，成员可以交叉挂多个组。
 * leader_id 是「人员离职时任务转给谁」的兜底，不参与日常派单。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("ins_group")
public class InsGroup extends BaseEntity {

    /** 分组编码 GRP-001，全局唯一 */
    private String code;
    /** 分组名称，如「强电班」 */
    private String name;
    /** 组长用户 id；离职转派兜底 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long leaderId;
    /** 组长姓名快照，改名不影响历史 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String leaderName;
    /** 1 启用 / 0 停用；停用后不再纳入新任务，已有任务不动 */
    private Integer active;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String remark;
}
