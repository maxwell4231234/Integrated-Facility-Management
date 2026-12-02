package com.company.pm.training.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;
import java.util.List;

@Data
public class RecordSaveRequest {

    /** 实际执行日期，必填 */
    @NotNull(message = "实际执行日期不能为空")
    private LocalDate actualDate;

    /** 参训人员清单 */
    private List<Attendee> attendees;

    @Size(max = 2000, message = "培训小结不能超过 2000 字")
    private String summary;

    @Data
    public static class Attendee {
        @Size(max = 64, message = "姓名不能超过 64 字")
        private String name;
        @Size(max = 64, message = "部门不能超过 64 字")
        private String dept;
        /** 是否已签到 */
        private Boolean signed;
    }
}
