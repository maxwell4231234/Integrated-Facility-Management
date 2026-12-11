package com.company.pm.inspection.dto.vo;

import lombok.Data;

/** 扫码解析结果：拿到设备，后续由移动端取当天任务 */
@Data
public class InsQrResolvedVo {

    private Long assetId;
    private String eqpNo;
    private String name;
    private Long categoryId;
    private String status;
    private String statusLabel;
    /** SIGNED 签名标签 / EQP_NO 旧标签按编号命中 / ID 按 id 命中 */
    private String via;
}
