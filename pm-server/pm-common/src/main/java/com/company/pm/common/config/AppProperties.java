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

    public Jwt getJwt() {
        return jwt;
    }
}
