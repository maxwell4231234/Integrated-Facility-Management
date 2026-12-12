package com.company.pm.inspection.dto.request;

import com.company.pm.inspection.dto.request.InsRecordSubmitRequest.ItemAnswer;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 修订点检记录（管理态）。
 *
 * <p>修订<b>不覆盖原记录</b>：新建一条 {@code revision + 1} 的记录，旧记录置
 * {@code superseded = 1} 并把 {@code superseded_by} 指向新记录。这样「谁在什么时候改了什么」
 * 永远查得到，报表只统计最新一版。
 *
 * <p>照片默认<b>继承</b>旧记录同一项目的照片（取证材料不该因为改个数值就消失）；
 * 如果某项传了新的 {@code photoIds}（暂存照片），会在继承之外再绑上去。
 */
@Data
public class InsRecordReviseRequest {

    /** 修订原因，必填 —— 没有原因就不该动已有记录 */
    @NotBlank(message = "请填写修订原因")
    @Size(max = 200, message = "修订原因不能超过 200 字")
    private String reason;

    /** 记录备注，留空则沿用原记录的备注 */
    @Size(max = 500, message = "备注不能超过 500 字")
    private String remark;

    /** 修订后的明细：同样必须覆盖模板版本的全部项目 */
    @Valid
    @NotEmpty(message = "点检明细不能为空")
    private List<ItemAnswer> items;
}
