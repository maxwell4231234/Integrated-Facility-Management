package com.company.pm.inspection.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;

/** 发布版本：不传生效时间则次日 00:00，避免「今天发布、今天的任务就被改口径」 */
@Data
public class InsTplPublishRequest {

    /** 生效时间；留空 = 次日 00:00 */
    private LocalDateTime effectiveFrom;

    @NotBlank(message = "版本说明必填")
    @Size(max = 500, message = "版本说明不能超过 500 字")
    private String changeNote;
}
