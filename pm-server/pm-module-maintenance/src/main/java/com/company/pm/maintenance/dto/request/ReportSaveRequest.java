package com.company.pm.maintenance.dto.request;

import com.company.pm.maintenance.dto.ReportItem;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 保存维保报告。字段与 A4 表单一一对应，照片不在其中（只存浏览器本地）。
 */
@Data
public class ReportSaveRequest {

    @NotBlank(message = "设备系统不能为空")
    private String sysCode;

    @NotBlank(message = "保养类别不能为空")
    private String tplCode;

    /**
     * 乐观锁版本号：前端打开报告时从详情接口拿到，保存时原样回传。
     * 后端用它做条件更新（WHERE version=?），不一致说明期间有人保存过，返回 1009 冲突。
     * 不传（老客户端）则退化为「不检查版本」，不会破坏兼容性。
     */
    private Integer version;

    @Size(max = 64)
    private String titlePrefix;

    @Min(value = 2000, message = "年度不合法")
    @Max(value = 2100, message = "年度不合法")
    private Integer reportYear;

    @Min(value = 1, message = "月份不合法")
    @Max(value = 12, message = "月份不合法")
    private Integer reportMonth;

    /** DRAFT / DONE */
    private String status;

    @Size(max = 32)
    private String seq;

    @Size(max = 64)
    private String devNo;
    @Size(max = 128)
    private String devName;
    @Size(max = 128)
    private String devModel;
    @Size(max = 128)
    private String devLoc;
    @Size(max = 64)
    private String careTime;
    @Size(max = 64)
    private String owner;
    @Size(max = 128)
    private String vendor;
    @Size(max = 64)
    private String worker;

    // 以下 6 个长文本字段在库里是 TEXT（约 16K 汉字），这里留 20000 只是防滥用，
    // 不再是「数据库列宽的副本」。早前 DTO 上限是列宽的 2 倍导致 Data too long，已改列类型根治。
    @Size(max = 20000)
    private String materials;
    @Size(max = 20000)
    private String testRun;
    @Size(max = 20000)
    private String remark;
    @Size(max = 20000)
    private String extraItems;

    /**
     * 检查项快照，一项一行；新建时不传则按模板填。
     * <p>传了 {@link #items} 时本字段被忽略（由后端生成，只含模板项名称），
     * 保留它只为旧前端与回滚后的旧界面能继续按原样提交。
     */
    @Size(max = 20000)
    private String itemsText;

    /**
     * 结构化检查项（新前端传）。
     *
     * <p>与 {@link #itemsText} 的关系：<b>items 优先</b>。传了 items 就以它为准，
     * 后端负责生成 items_text / extra_items 两个兼容视图；
     * 只传 itemsText（旧前端 / 回滚后的界面）时，后端按「一行一项」反解成 items。
     * 两者都不传则保持原值（新建时用模板兜底）。
     */
    private List<ReportItem> items;

    /** 保养时间（结构化）。不传则按 careTime 文本解析；传 null 且 careTime 为空表示清空 */
    private LocalDateTime careStartAt;
    private LocalDateTime careEndAt;

    /** 维保人 sys_user.id；手填外部人员时为空，姓名仍走 worker */
    private Long workerId;

    @Size(max = 64)
    private String archiveDept;
    private LocalDate archiveDate;
    @Size(max = 64)
    private String archiver;
    @Size(max = 64)
    private String reviewer;
    private Integer oppo;
    @Size(max = 64)
    private String oppoReviewer;
    private LocalDate reviewDate;

    @Size(max = 20000)
    private String photoPages;

    private Long workId;
    private Long itemId;
    private Long eqpId;
}
