package com.company.pm.common.storage;

/**
 * 落盘后的文件信息，relPath 相对 attachment-root。
 */
public class StoredFile {

    private String relPath;
    private String originalName;
    private String ext;
    private String md5;
    private long size;

    public StoredFile(String relPath, String originalName, String ext, String md5, long size) {
        this.relPath = relPath;
        this.originalName = originalName;
        this.ext = ext;
        this.md5 = md5;
        this.size = size;
    }

    public String getRelPath() {
        return relPath;
    }

    public String getOriginalName() {
        return originalName;
    }

    public String getExt() {
        return ext;
    }

    public String getMd5() {
        return md5;
    }

    public long getSize() {
        return size;
    }
}
