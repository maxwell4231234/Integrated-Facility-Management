package com.company.pm.maintenance.dto.vo;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** 维保报告（列表行 / 编辑器初始数据共用） */
@Data
public class ReportVo {

    private Long id;

    /** 乐观锁版本号：前端编辑期间持有，保存时回传，用来发现「别人已经改过」 */
    private Integer version;

    private String sysCode;
    private String sysName;
    private String tplCode;
    private String tplName;
    private String titlePrefix;
    private Integer reportYear;
    private Integer reportMonth;

    private String status;
    private String statusLabel;

    private String docNo;
    private String docVersion;
    private String effDate;
    private String seq;

    private String devNo;
    private String devName;
    private String devModel;
    private String devLoc;
    private String careType;
    private String careTime;
    private String owner;
    private String vendor;
    private String worker;

    private String materials;
    private String testRun;
    private String remark;
    private String extraItems;
    /** 检查项快照，一项一行 */
    private String itemsText;

    private String archiveDept;
    private LocalDate archiveDate;
    private String archiver;
    private String reviewer;
    private Integer oppo;
    private String oppoReviewer;
    private LocalDate reviewDate;

    private String photoPages;
    /** 报告包相对目录，前端用来显示「照片/pdf 存在哪」 */
    private String bundlePath;

    private Long workId;
    private Long itemId;
    private Long eqpId;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    /** 当前模板的检查项（按模板实时取，保证模板改了报告跟着变） */
    private List<String> items = new ArrayList<>();
}
