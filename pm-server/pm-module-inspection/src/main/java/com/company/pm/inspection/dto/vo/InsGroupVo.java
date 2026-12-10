package com.company.pm.inspection.dto.vo;

import com.company.pm.inspection.entity.InsGroup;
import lombok.Data;

import java.util.List;

/** 分组列表行 */
@Data
public class InsGroupVo {

    private Long id;
    private String code;
    private String name;
    private Long leaderId;
    private String leaderName;
    private Integer active;
    private String remark;
    private Integer memberCount;
    /** 展开编辑时才填，列表页不带 */
    private List<Long> memberIds;
    private List<String> memberNames;

    public static InsGroupVo of(InsGroup g) {
        InsGroupVo v = new InsGroupVo();
        v.id = g.getId();
        v.code = g.getCode();
        v.name = g.getName();
        v.leaderId = g.getLeaderId();
        v.leaderName = g.getLeaderName();
        v.active = g.getActive();
        v.remark = g.getRemark();
        return v;
    }
}
