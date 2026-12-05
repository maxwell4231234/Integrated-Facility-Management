-- =============================================================================
-- 08-file-storage.sql   文件存储策略调整（批次 6）
-- =============================================================================
-- 适用形态：MariaDB / MySQL
--           H2 开发库不用跑本脚本，schema-h2.sql 里已经带上这些列与表
-- 执行时机：升级到 1.0.3 后，服务启动之前执行一次（upgrade.sh 会自动带上）
-- 幂等性  ：可重复执行（加列前查 information_schema，建表用 IF NOT EXISTS）
--
-- 本脚本做四件事：
--   1. mnt_report.bundle_path —— 报告包目录（照片 / json / pdf 同目录）
--   2. mnt_report_photo      —— 报告照片索引，替代原来的浏览器 localStorage
--   3. eqp_attach.md5        —— 设备附件补 MD5，预览缓存 key 不再用路径哈希
--   4. 索引                  —— 报告包与照片查询
--
-- 执行前请先备份：
--   sudo /opt/pm-portal/deploy/debian/pm-deploy.sh backup
-- =============================================================================

-- ---------- 1. mnt_report.bundle_path ----------
SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'mnt_report'
             AND COLUMN_NAME = 'bundle_path');
SET @s := IF(@c = 0,
  'ALTER TABLE mnt_report ADD COLUMN bundle_path VARCHAR(300) DEFAULT NULL COMMENT ''报告包相对目录''',
  'DO 0');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

-- ---------- 2. mnt_report_photo ----------
-- 一张照片一行。(report_id, page_no, slot_no) 唯一：同一格重传就覆盖。
-- 照片行物理删除（逻辑删除会一直占唯一键），与 doc_version 的处理一致。
CREATE TABLE IF NOT EXISTS mnt_report_photo (
  id         BIGINT       NOT NULL AUTO_INCREMENT,
  report_id  BIGINT       NOT NULL COMMENT '报告 id',
  page_no    INT          NOT NULL DEFAULT 0 COMMENT '照片页序号，从 0 起',
  slot_no    INT          NOT NULL DEFAULT 0 COMMENT '页内格子序号，从 0 起',
  file_name  VARCHAR(255) DEFAULT NULL COMMENT '原始文件名',
  file_path  VARCHAR(500) NOT NULL COMMENT '相对 attachment-root',
  file_size  BIGINT       DEFAULT 0,
  md5        VARCHAR(64)  DEFAULT NULL,
  caption    VARCHAR(200) DEFAULT NULL COMMENT '照片说明',
  created_by BIGINT       DEFAULT NULL,
  created_at DATETIME     DEFAULT NULL,
  updated_by BIGINT       DEFAULT NULL,
  updated_at DATETIME     DEFAULT NULL,
  deleted    TINYINT      DEFAULT 0,
  version    INT          DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_rpt_photo_slot (report_id, page_no, slot_no),
  KEY idx_rpt_photo_report (report_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '维保报告照片';

-- ---------- 3. eqp_attach.md5 ----------
SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'eqp_attach'
             AND COLUMN_NAME = 'md5');
SET @s := IF(@c = 0,
  'ALTER TABLE eqp_attach ADD COLUMN md5 VARCHAR(64) DEFAULT NULL COMMENT ''预览缓存键''',
  'DO 0');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

-- 历史行 md5 为空：预览时按需现算并回写，不用脚本跑全表
