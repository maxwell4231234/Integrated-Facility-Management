package com.company.pm.equipment.dto.request;

import lombok.Data;

/**
 * 反推：从现有维保项目名解析设备并建档。
 * dryRun=true 只出清单不落库，便于先看解析准不准。
 */
@Data
public class DeriveRequest {

    private Boolean dryRun = Boolean.TRUE;
    /** 只处理未挂设备的项目 */
    private Boolean onlyUnlinked = Boolean.TRUE;
}
