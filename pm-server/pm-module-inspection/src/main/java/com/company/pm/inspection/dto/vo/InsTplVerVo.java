package com.company.pm.inspection.dto.vo;

import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.entity.InsTplVer;
import lombok.Data;

import java.time.LocalDateTime;

/** 模板版本行 */
@Data
public class InsTplVerVo {

    private Long id;
    private Long tplId;
    private Integer verNo;
    private String status;
    private String statusLabel;
    private LocalDateTime effectiveFrom;
    private String changeNote;
    private LocalDateTime publishedAt;
    private Integer itemCount;
    /** true 表示可编辑（草稿）；已发布与已归档一律只读 */
    private Boolean editable;

    public static InsTplVerVo of(InsTplVer v) {
        InsTplVerVo vo = new InsTplVerVo();
        vo.id = v.getId();
        vo.tplId = v.getTplId();
        vo.verNo = v.getVerNo();
        vo.status = v.getStatus();
        vo.statusLabel = InsConstants.tplStatusLabel(v.getStatus());
        vo.effectiveFrom = v.getEffectiveFrom();
        vo.changeNote = v.getChangeNote();
        vo.publishedAt = v.getPublishedAt();
        vo.editable = InsConstants.TPL_DRAFT.equals(v.getStatus());
        return vo;
    }
}
