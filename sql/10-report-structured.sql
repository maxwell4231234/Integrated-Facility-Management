-- =============================================================================
-- 10-report-structured.sql   维保报告结构化（阶段 2 第 1 步）
-- =============================================================================
-- 适用形态：MariaDB / MySQL
--           H2 开发库不用跑本脚本，schema-h2.sql 里已带上这些列
-- 执行时机：升级到 1.1.0 后、服务启动之前（upgrade.sh 会自动带上）
-- 幂等性  ：可重复执行（加列前查 information_schema，改类型前查 DATA_TYPE）
--
-- 本脚本只做「加列 / 放宽类型」，不做数据转换。
--   items_text → items_json 的转换由 ReportStructuredMigrator 在启动时完成
--   （要按行拆分、生成稳定 id、区分模板项与补充项，SQL 写不动）。
--
-- 回滚：新增列全部 NULL 允许，旧代码不读它们；items_text 继续双写。
--       换回旧 jar 不需要任何数据修复。
-- =============================================================================

-- ---------- 1. mnt_report.items_json ----------
-- 结构化检查项：[{id,name,source,result,note,action}]
SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'mnt_report'
             AND COLUMN_NAME = 'items_json');
SET @s := IF(@c = 0,
  'ALTER TABLE mnt_report ADD COLUMN items_json TEXT NULL COMMENT ''结构化检查项 JSON''',
  'DO 0');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

-- ---------- 2. mnt_report.care_start_at / care_end_at ----------
-- 保养时间结构化；care_time 保留作为展示文本（历史自由文本解析不了也不能丢）
SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'mnt_report'
             AND COLUMN_NAME = 'care_start_at');
SET @s := IF(@c = 0,
  'ALTER TABLE mnt_report ADD COLUMN care_start_at DATETIME NULL COMMENT ''保养开始''',
  'DO 0');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'mnt_report'
             AND COLUMN_NAME = 'care_end_at');
SET @s := IF(@c = 0,
  'ALTER TABLE mnt_report ADD COLUMN care_end_at DATETIME NULL COMMENT ''保养结束''',
  'DO 0');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

-- ---------- 3. mnt_report.worker_id ----------
-- 维保人关联 sys_user；姓名仍存 worker 作为历史快照
SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'mnt_report'
             AND COLUMN_NAME = 'worker_id');
SET @s := IF(@c = 0,
  'ALTER TABLE mnt_report ADD COLUMN worker_id BIGINT NULL COMMENT ''维保人 sys_user.id''',
  'DO 0');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

-- ---------- 4. mnt_report_tpl_cat.items_json ----------
SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'mnt_report_tpl_cat'
             AND COLUMN_NAME = 'items_json');
SET @s := IF(@c = 0,
  'ALTER TABLE mnt_report_tpl_cat ADD COLUMN items_json TEXT NULL COMMENT ''结构化检查项模板''',
  'DO 0');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

-- ---------- 5. 模板检查项与材料放宽为 TEXT ----------
-- 原 items VARCHAR(4000) / materials VARCHAR(2000)，模板检查项多了会溢出
SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'mnt_report_tpl_cat'
             AND COLUMN_NAME = 'items' AND DATA_TYPE IN ('text', 'mediumtext', 'longtext'));
SET @s := IF(@c = 0, 'ALTER TABLE mnt_report_tpl_cat MODIFY COLUMN items TEXT', 'DO 0');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'mnt_report_tpl_cat'
             AND COLUMN_NAME = 'materials' AND DATA_TYPE IN ('text', 'mediumtext', 'longtext'));
SET @s := IF(@c = 0, 'ALTER TABLE mnt_report_tpl_cat MODIFY COLUMN materials TEXT', 'DO 0');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

SELECT '10-report-structured.sql 执行完成：结构化字段已就绪（数据转换由启动迁移器完成）' AS result;
