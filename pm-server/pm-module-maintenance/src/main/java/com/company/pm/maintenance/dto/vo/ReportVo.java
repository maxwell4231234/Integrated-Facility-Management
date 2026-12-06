package com.company.pm.maintenance.dto.vo;

import com.company.pm.maintenance.dto.ReportItem;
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
    /** 补充检查项（只读兼容视图，由 items 里的 extra 项生成） */
    private String extraItems;
    /** 检查项纯文本视图（只含模板项名称，一行一个），打印与旧版本读取用 */
    private String itemsText;

    /** 保养时间（结构化）；careTime 是展示文本，两者由后端保持一致 */
    private LocalDateTime careStartAt;
    private LocalDateTime careEndAt;
    /** 维保人 sys_user.id；外部人员为空 */
    private Long workerId;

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

    /** 结构化检查项：填报与渲染的真源，照片通过 item.id 关联 */
    private List<ReportItem> items = new ArrayList<>();
}
