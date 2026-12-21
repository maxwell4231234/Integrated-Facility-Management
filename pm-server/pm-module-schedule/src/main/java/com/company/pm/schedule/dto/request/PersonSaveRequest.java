package com.company.pm.schedule.dto.request;

import lombok.Data;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** 人员新增/编辑：基本信息 + 可任岗位 + 资质证书（整单保存）。 */
@Data
public class PersonSaveRequest {
    private String name;
    private String staffNo;
    private String phone;
    private Long teamId;
    private Long primaryPositionId;
    private String employmentStatus = "ACTIVE";
    private LocalDate hireDate;
    private Integer allowNight = 1;
    private Long preferredShiftId;
    private Integer holidayWork = 1;
    private Integer maxWeeklyHours;
    private Integer maxContinuousDays;
    private Integer minRestHours;
    private Long userId;
    private Integer sortNo = 0;
    private Integer active = 1;
    private String remark;
    /** 可任岗位（含主岗）；不传则只用主岗 */
    private List<Long> positionIds = new ArrayList<>();
    /** 资质证书清单（整单覆盖） */
    private List<QualItem> quals = new ArrayList<>();

    @Data
    public static class QualItem {
        private Long qualificationId;
        private String certNo;
        private LocalDate validFrom;
        private LocalDate validTo;
        private String status = "VALID";
        private String remark;
    }
}
