package com.company.pm.maintenance.dto.vo;

import lombok.Data;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** 首页概览 */
@Data
public class DashboardVo {

    private Integer year;
    private Integer total;
    private Integer done;
    private Integer delayed;
    private Integer overdue;
    private String rateLabel;

    private Integer itemTotal;
    private Integer itemActive;
    private Integer itemOutsource;
    private Integer itemExpiring;

    private List<MatrixVo.MonthVo> months = new ArrayList<>();
    private List<MatrixVo.GroupVo> systemStats = new ArrayList<>();
    private List<MatrixVo.GroupVo> modeStats = new ArrayList<>();
    /** 近 7 天内到期 + 已逾期未完成 */
    private List<Due> dueSoon = new ArrayList<>();
    /** 90 天内到期或已过期的委外合同 */
    private List<Contract> expiringContracts = new ArrayList<>();

    @Data
    public static class Due {
        private Long id;
        private String itemName;
        private String system;
        private String systemLabel;
        private LocalDate planDate;
        private String status;
        private String statusLabel;
        private Integer month;
        private String seqLabel;
        private Boolean overdue;
    }

    @Data
    public static class Contract {
        private Long itemId;
        private String name;
        private String vendor;
        private String contractNo;
        private LocalDate contractEnd;
        private Long daysLeft;
    }
}
