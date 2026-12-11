package com.company.pm.inspection.dto.vo;

import com.company.pm.inspection.constant.InsConstants;
import com.company.pm.inspection.entity.InsTplVer;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 模板版本包：版本头 + 项目列表。
 *
 * <p>移动端执行页要一次拿全「这是哪个模板的第几版、有哪些项、每项的阈值和是否必填/必拍」，
 * 分三次请求（版本、模板、项目）在现场弱网下很容易半途失败，所以这里合成一个包。
 *
 * <p>{@code source} 说明这个版本是怎么选出来的：
 * <ul>
 *   <li>{@code TASK}：任务自带的 {@code tpl_ver_id} —— <b>历史任务必须按当时的版本填</b></li>
 *   <li>{@code CURRENT}：今天无任务，按计划/历史推断出模板后取当前生效版本</li>
 * </ul>
 */
@Data
public class InsTplBundleVo {

    private Long tplId;
    private String tplName;
    private Long verId;
    private Integer verNo;
    private LocalDateTime effectiveFrom;
    private String changeNote;
    private Integer itemCount;
    /** TASK / CURRENT */
    private String source;
    private String sourceLabel;
    private List<InsTplItemVo> items;

    public static InsTplBundleVo of(Long tplId, String tplName, InsTplVer ver,
                                    String source, List<InsTplItemVo> items) {
        InsTplBundleVo v = new InsTplBundleVo();
        v.tplId = tplId;
        v.tplName = tplName;
        v.verId = ver.getId();
        v.verNo = ver.getVerNo();
        v.effectiveFrom = ver.getEffectiveFrom();
        v.changeNote = ver.getChangeNote();
        v.items = items;
        v.itemCount = items == null ? 0 : items.size();
        v.source = source;
        v.sourceLabel = InsConstants.tplSourceLabel(source);
        return v;
    }
}
