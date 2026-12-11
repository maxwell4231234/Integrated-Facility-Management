package com.company.pm.inspection.dto.vo;

import lombok.Data;

/** 二维码取码结果（标签打印用） */
@Data
public class InsQrCodeVo {

    private Long assetId;
    private String eqpNo;
    private String name;
    /** 当前二维码版本；打印出来就固定了，重生成后旧标签失效 */
    private Integer qrVer;
    /** IFM1|A|{assetId}|{hmac16} */
    private String code;
}
