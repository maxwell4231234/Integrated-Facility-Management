package com.company.pm.maintenance.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.company.pm.common.base.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 维保报告（mnt_report）。
 *
 * 与「维保作业」的关系：work_id 可空。从月度计划点进来填的会带上 work_id，
 * 报告列表里独立新建的不带，两种都允许。
 *
 * 照片策略：照片、项目 json、导出 pdf 都落在报告包目录里（bundle_path），
 * 按报告的业务年月分年/月组织，见 ReportBundleService。photo_pages 只存页结构与
 * 照片说明文字，照片文件本身由 mnt_report_photo 索引。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("mnt_report")
public class MntReport extends BaseEntity {

    /** 设备模板代码，如 elevator */
    private String sysCode;
    private String sysName;
    /** 保养类别代码，如 halfMonth */
    private String tplCode;
    private String tplName;

    /** 标题前缀，默认取模板 shortName，可改可清空 */
    private String titlePrefix;
    private Integer reportYear;
    private Integer reportMonth;

    /** DRAFT 草稿 / DONE 已定稿 */
    private String status;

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
    /** 补充检查项，一项一行（已合并进 items_json，此处只读兼容） */
    private String extraItems;
    /** 检查项快照（纯文本，一行一个名称）：双写保留，供旧版本读取、LIKE 检索、导出 */
    private String itemsText;
    /**
     * 结构化检查项 JSON：[{id,name,source,result,note,action}]。
     * 与 items_text 的关系：items_text 是「只存名称」的纯文本视图，本字段是真源。
     */
    private String itemsJson;

    /**
     * 保养时间（结构化）。care_time 保留作为展示文本，解析不了的历史数据不能丢。
     * <p>{@code IGNORED} 策略：默认的 NOT_NULL 会跳过 null 字段，导致「清空日期」存不进去。
     */
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private LocalDateTime careStartAt;
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private LocalDateTime careEndAt;
    /**
     * 维保人 sys_user.id；外部维保单位人员为空，姓名仍在 worker 字段。
     * <p>同样要允许被清空（改成手填外部人员时）。
     */
    @TableField(updateStrategy = FieldStrategy.IGNORED)
    private Long workerId;

    private String archiveDept;
    private LocalDate archiveDate;
    private String archiver;
    private String reviewer;
    private Integer oppo;
    private String oppoReviewer;
    private LocalDate reviewDate;

    /** 照片页结构 JSON：[{type:'grid6'|'single', slots:[{cap:''}]}]，不含图片数据 */
    private String photoPages;

    /**
     * 报告包相对目录：maintenance/report/{yyyy}/{MM}/R{id}_{设备编号}/
     * 照片、项目 json、导出 pdf 都在这个目录里。首次上传时落定，之后不再变。
     */
    private String bundlePath;

    /** 关联维保作业 / 维保项目 / 设备台账，均可空 */
    private Long workId;
    private Long itemId;
    private Long eqpId;
}
