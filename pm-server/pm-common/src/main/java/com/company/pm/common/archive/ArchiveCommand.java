package com.company.pm.common.archive;

/**
 * 归档请求。文件名规则：{模块中文名}_{文件名称}_{yyyyMMdd}_{2位流水号}.{ext}
 */
public class ArchiveCommand {

    /** 模块编码，如 maintenance */
    private String moduleCode;
    /** 归档对象类型，如 annual_plan */
    private String objectType;
    private Long objectId;
    private Integer versionNo = 1;
    /** 文件名称（不含扩展名），如「2026年度维保计划」 */
    private String fileName;
    /** 扩展名，xlsx / pdf */
    private String ext = "xlsx";
    /** 文件内容 */
    private byte[] content;
    /** 触发方式：publish/close/confirm/auto */
    private String triggerType;

    public String getModuleCode() {
        return moduleCode;
    }

    public ArchiveCommand setModuleCode(String moduleCode) {
        this.moduleCode = moduleCode;
        return this;
    }

    public String getObjectType() {
        return objectType;
    }

    public ArchiveCommand setObjectType(String objectType) {
        this.objectType = objectType;
        return this;
    }

    public Long getObjectId() {
        return objectId;
    }

    public ArchiveCommand setObjectId(Long objectId) {
        this.objectId = objectId;
        return this;
    }

    public Integer getVersionNo() {
        return versionNo;
    }

    public ArchiveCommand setVersionNo(Integer versionNo) {
        this.versionNo = versionNo;
        return this;
    }

    public String getFileName() {
        return fileName;
    }

    public ArchiveCommand setFileName(String fileName) {
        this.fileName = fileName;
        return this;
    }

    public String getExt() {
        return ext;
    }

    public ArchiveCommand setExt(String ext) {
        this.ext = ext;
        return this;
    }

    public byte[] getContent() {
        return content;
    }

    public ArchiveCommand setContent(byte[] content) {
        this.content = content;
        return this;
    }

    public String getTriggerType() {
        return triggerType;
    }

    public ArchiveCommand setTriggerType(String triggerType) {
        this.triggerType = triggerType;
        return this;
    }
}
