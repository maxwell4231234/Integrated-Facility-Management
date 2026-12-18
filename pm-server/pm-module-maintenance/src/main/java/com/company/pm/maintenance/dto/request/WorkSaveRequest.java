package com.company.pm.maintenance.dto.request;

import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

/** 现场登记 / 派工单行内编辑 */
@Data
public class WorkSaveRequest {

    /** PENDING / DONE / DELAY / CANCEL */
    private String status;
    private LocalDate doneDate;
    @Size(max = 64)
    private String inspector;
    /** 维保人系统用户 id；手填外部人员时传 null */
    private Long inspectorId;
    @Size(max = 64)
    private String workOrder;
    @Size(max = 1000)
    private String note;
}
