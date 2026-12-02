package com.company.pm.common.archive;

public class ArchiveResult {

    private Long recordId;
    private String fileName;
    private String filePath;
    private String md5;

    public ArchiveResult(Long recordId, String fileName, String filePath, String md5) {
        this.recordId = recordId;
        this.fileName = fileName;
        this.filePath = filePath;
        this.md5 = md5;
    }

    public Long getRecordId() {
        return recordId;
    }

    public String getFileName() {
        return fileName;
    }

    public String getFilePath() {
        return filePath;
    }

    public String getMd5() {
        return md5;
    }
}
