package com.company.pm.inspection.dto.vo;

import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.entity.InsRecord;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 点检记录（提交返回 / 记录详情）。
 *
 * <p>提交成功返回的就是这条：移动端结果页直接拿 {@code result} / {@code abnormalCount}
 * 决定显示「全部合格」还是「有 N 项不合格」，拿 {@code recordNo} 做凭证号。
 */
@Data
public class InsRecordVo {

    private Long id;
    /** JL-yyyyMMdd-0001 */
    private String recordNo;
    private Long taskId;
    private String taskNo;
    private Integer revision;
    private String targetType;
    private Long targetId;
    /** 设备名快照（从任务带过来，记录本身不存） */
    private String targetName;
    private Long tplVerId;
    private Long executorId;
    private String executorName;
    private LocalDateTime startedAt;
    private LocalDateTime submittedAt;
    /** 耗时（秒） */
    private Integer durationSec;
    /** NORMAL / ABNORMAL */
    private String result;
    private String resultLabel;
    private Integer abnormalCount;
    private Integer photoCount;
    private Integer offlineFlag;
    private Integer timeSkewFlag;
    private String clientRecordId;
    private BigDecimal latitude;
    private BigDecimal longitude;
    private String remark;
    private Integer superseded;
    /** 被修订后指向替代它的新记录 id */
    private Long supersededBy;

    /** 明细（按 sortNo） */
    private List<InsRecordItemVo> items;
    /** 整单级照片（item_id 为空，如现场全景） */
    private List<InsPhotoVo> photos;

    public static InsRecordVo of(InsRecord r) {
        InsRecordVo v = new InsRecordVo();
        v.id = r.getId();
        v.recordNo = r.getRecordNo();
        v.taskId = r.getTaskId();
        v.revision = r.getRevision();
        v.targetType = r.getTargetType();
        v.targetId = r.getTargetId();
        v.tplVerId = r.getTplVerId();
        v.executorId = r.getExecutorId();
        v.executorName = r.getExecutorName();
        v.startedAt = r.getStartedAt();
        v.submittedAt = r.getSubmittedAt();
        v.durationSec = r.getDurationSec();
        v.result = r.getResult();
        v.resultLabel = InsConstants.recordResultLabel(r.getResult());
        v.abnormalCount = r.getAbnormalCount();
        v.photoCount = r.getPhotoCount();
        v.offlineFlag = r.getOfflineFlag();
        v.timeSkewFlag = r.getTimeSkewFlag();
        v.clientRecordId = r.getClientRecordId();
        v.latitude = r.getLatitude();
        v.longitude = r.getLongitude();
        v.remark = r.getRemark();
        v.superseded = r.getSuperseded();
        v.supersededBy = r.getSupersededBy();
        return v;
    }
}
