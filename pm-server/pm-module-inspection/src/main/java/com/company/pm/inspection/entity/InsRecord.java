package com.company.pm.inspection.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 点检记录（ins_record）。一条任务可以有多个 revision，只有
 * superseded=0 的那条参与统计；修订不覆盖原记录，保留完整痕迹。
 * client_record_id 是客户端幂等键：离线队列重发、网络重试都不会落两条。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("ins_record")
public class InsRecord extends BaseEntity {

    /** JL-yyyyMMdd-0001 */
    private String recordNo;
    private Long taskId;
    /** 修订号，同任务内从 1 递增 */
    private Integer revision;
    private String targetType;
    private Long targetId;
    private Long tplVerId;
    private Long executorId;
    /** 执行人姓名快照 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String executorName;
    private LocalDateTime startedAt;
    private LocalDateTime submittedAt;
    /** 耗时（秒） */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Integer durationSec;
    /** 客户端提交时间，用于算时差 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDateTime clientTime;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDateTime serverTime;
    /** NORMAL / ABNORMAL */
    private String result;
    /** NG 项数 */
    private Integer abnormalCount;
    private Integer photoCount;
    /** 1 离线补传 */
    private Integer offlineFlag;
    /** 1 客户端与服务器时差超阈值 */
    private Integer timeSkewFlag;
    /** 客户端幂等键 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String clientRecordId;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private BigDecimal latitude;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private BigDecimal longitude;
    /** 定位精度（米） */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private BigDecimal accuracy;
    /** UA / 机型，排查现场问题用 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String deviceInfo;
    /** 被修订后置 1，报表不算 */
    private Integer superseded;
    /** 替代它的新记录 id */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long supersededBy;
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String remark;
}
