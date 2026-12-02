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
    @Size(max = 64)
    private String workOrder;
    @Size(max = 1000)
    private String note;
}
