package com.company.pm.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * application.yml 中 app.* 配置映射，对应实施文档第 9 章。
 */
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private String archiveRoot = "/data/archive";
    private String backupRoot = "/data/backup";
    private String attachmentRoot = "/data/attachments";
    private String previewCache = "/data/preview_cache";
    private String soffice = "soffice";

    /** 孤儿文件保护期：早于这么多天没被引用的文件才回收，避免刚上传还没落库就被扫走 */
    private int fileGcProtectDays = 7;
    /** 单次回收上限，防止第一次跑就把整个盘搬空（0 表示不限制） */
    private int fileGcMaxFiles = 5000;
    /** 预览缓存保留天数，超期的转换 PDF 会被清掉，下次预览自动重建 */
    private int previewCacheDays = 30;
    /** 单个上传文件大小上限（MB），与 spring.servlet.multipart.max-file-size 共用同一配置 */
    private int uploadMaxMb = 50;

    private final ManagePassword managePassword = new ManagePassword();
    private final Jwt jwt = new Jwt();

    public static class ManagePassword {
        private int sessionMinutes = 30;
        private int maxFail = 5;
        private int lockMinutes = 10;

        public int getSessionMinutes() {
            return sessionMinutes;
        }

        public void setSessionMinutes(int sessionMinutes) {
            this.sessionMinutes = sessionMinutes;
        }

        public int getMaxFail() {
            return maxFail;
        }

        public void setMaxFail(int maxFail) {
            this.maxFail = maxFail;
        }

        public int getLockMinutes() {
            return lockMinutes;
        }

        public void setLockMinutes(int lockMinutes) {
            this.lockMinutes = lockMinutes;
        }
    }

    public static class Jwt {
        private String secret = "pm-default-secret-change-me-0123456789abcdef";
        private int expireMinutes = 480;

        public String getSecret() {
            return secret;
        }

        public void setSecret(String secret) {
            this.secret = secret;
        }

        public int getExpireMinutes() {
            return expireMinutes;
        }

        public void setExpireMinutes(int expireMinutes) {
            this.expireMinutes = expireMinutes;
        }
    }

    public String getArchiveRoot() {
        return archiveRoot;
    }

    public void setArchiveRoot(String archiveRoot) {
        this.archiveRoot = archiveRoot;
    }

    public String getBackupRoot() {
        return backupRoot;
    }

    public void setBackupRoot(String backupRoot) {
        this.backupRoot = backupRoot;
    }

    public String getAttachmentRoot() {
        return attachmentRoot;
    }

    public void setAttachmentRoot(String attachmentRoot) {
        this.attachmentRoot = attachmentRoot;
    }

    public String getPreviewCache() {
        return previewCache;
    }

    public void setPreviewCache(String previewCache) {
        this.previewCache = previewCache;
    }

    public String getSoffice() {
        return soffice;
    }

    public void setSoffice(String soffice) {
        this.soffice = soffice;
    }

    public ManagePassword getManagePassword() {
        return managePassword;
    }

    public int getFileGcProtectDays() {
        return fileGcProtectDays;
    }

    public void setFileGcProtectDays(int fileGcProtectDays) {
        this.fileGcProtectDays = fileGcProtectDays;
    }

    public int getFileGcMaxFiles() {
        return fileGcMaxFiles;
    }

    public void setFileGcMaxFiles(int fileGcMaxFiles) {
        this.fileGcMaxFiles = fileGcMaxFiles;
    }

    public int getPreviewCacheDays() {
        return previewCacheDays;
    }

    public void setPreviewCacheDays(int previewCacheDays) {
        this.previewCacheDays = previewCacheDays;
    }

    public int getUploadMaxMb() {
        return uploadMaxMb;
    }

    public void setUploadMaxMb(int uploadMaxMb) {
        this.uploadMaxMb = uploadMaxMb;
    }

    public Jwt getJwt() {
        return jwt;
    }
}
