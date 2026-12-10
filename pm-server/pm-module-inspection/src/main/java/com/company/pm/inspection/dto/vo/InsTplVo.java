package com.company.pm.inspection.dto.vo;

import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.entity.InsTpl;
import lombok.Data;

/** 模板列表行 */
@Data
public class InsTplVo {

    private Long id;
    private String code;
    private String name;
    private String status;
    private String statusLabel;
    private Long currentVerId;
    private Integer currentVerNo;
    private Integer verCount;
    /** 最近一个已发布版本的版本号；没有发布过则为空 */
    private Integer publishedVerNo;
    private String remark;

    public static InsTplVo of(InsTpl t) {
        InsTplVo v = new InsTplVo();
        v.id = t.getId();
        v.code = t.getCode();
        v.name = t.getName();
        v.status = t.getStatus();
        v.statusLabel = InsConstants.tplStatusLabel(t.getStatus());
        v.currentVerId = t.getCurrentVerId();
        v.remark = t.getRemark();
        return v;
    }
}
