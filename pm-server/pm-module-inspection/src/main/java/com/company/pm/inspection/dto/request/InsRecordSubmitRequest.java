package com.company.pm.inspection.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 提交点检记录。一次提交把「执行人填的值 + 现场照片」全部带上，服务端一次事务落库。
 *
 * <p>客户端不需要传 {@code judge} —— 判定在服务端算（{@code InsJudgeEngine}）；
 * 真传了也只作参考、不落库，避免客户端把不合格改成合格。
 */
@Data
public class InsRecordSubmitRequest {

    @NotNull(message = "请指定任务")
    private Long taskId;

    /**
     * 客户端幂等键。离线队列重发、网络重试都带同一个值，
     * 服务端命中 {@code uk_ins_record_client} 时直接返回首次那条记录。
     */
    @Size(max = 64, message = "幂等键不能超过 64 字")
    private String clientRecordId;

    /** 客户端开始执行时间，留空按服务端时间 */
    private LocalDateTime startedAt;

    /** 客户端提交时间（本地时钟），用于算时差 */
    private LocalDateTime clientTime;

    private BigDecimal latitude;
    private BigDecimal longitude;
    /** 定位精度（米） */
    private BigDecimal accuracy;

    /** UA / 机型，排查现场问题用 */
    @Size(max = 255, message = "设备信息不能超过 255 字")
    private String deviceInfo;

    @Size(max = 500, message = "整单备注不能超过 500 字")
    private String remark;

    /** 明细：模板版本的项必须全部覆盖，不能多传也不能少传 */
    @Valid
    @NotEmpty(message = "点检明细不能为空")
    private List<ItemAnswer> items;

    /** 整单附加照片（不挂具体项目的现场环境照） */
    private List<Long> photoIds;

    /** 单个项目的填写内容 */
    @Data
    public static class ItemAnswer {

        @NotNull(message = "明细缺少项目 id")
        private Long tplItemId;

        /** CHECK 存 OK / ABNORMAL；TEXT 存文本 */
        @Size(max = 500, message = "文本值不能超过 500 字")
        private String valueText;

        /** NUMBER 的数值 */
        private BigDecimal valueNum;

        /** SINGLE / MULTI 的选项值：["A","B"]，单选也接受裸字符串 "A" */
        @Size(max = 1000, message = "选项值过长")
        private String valueJson;

        /** 仅作参考，服务端不落库 */
        private String judge;

        /** NG 必填，说明哪里不对 */
        @Size(max = 500, message = "异常说明不能超过 500 字")
        private String remark;

        /** 该项的照片 id，必须是当前用户本次上传的暂存照片 */
        private List<Long> photoIds;
    }
}
