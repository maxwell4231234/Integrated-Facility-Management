-- =============================================================================
-- 09-report-text-columns.sql   维保报告长文本字段改 TEXT
-- =============================================================================
-- 适用形态：MariaDB / MySQL
--           H2 开发库不用跑本脚本，schema-h2.sql 里已改成 TEXT
-- 执行时机：升级到 1.0.6 后，服务启动之前执行一次（upgrade.sh 会自动带上）
-- 幂等性  ：可重复执行（已 TEXT 的列跳过）
--
-- 背景：
--   1. mnt_report 的 6 个长文本字段原为 VARCHAR(500~2000)，但 ReportSaveRequest 的
--      @Size 上限是它的 2 倍（2000/2000/1000/4000/4000/4000），用户填长内容时
--      校验通过、落库报 Data too long for column。
--   2. VARCHAR 占用 InnoDB 行内空间，6 个字段合计逼近 65535 行上限（之前为此收窄过
--      一次，正是收窄 DDL 没同步改 DTO 才埋下这个坑）。
--   3. TEXT 不占行内空间，上限约 16K 汉字，检查项快照随模板增长也不会溢出。
--
-- 注意：MODIFY 会丢原有 DEFAULT ''。实体字段是 String，读出来是 null，
--       前端各处已有 `|| ''` 兜底，不影响展示。
--
-- 执行前请先备份：
--   sudo /opt/pm-portal/deploy/debian/pm-deploy.sh backup
-- =============================================================================

-- materials：维修（保养）材料
SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'mnt_report'
             AND COLUMN_NAME = 'materials' AND DATA_TYPE IN ('text', 'mediumtext', 'longtext'));
SET @s := IF(@c = 0, 'ALTER TABLE mnt_report MODIFY COLUMN materials TEXT', 'DO 0');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

-- test_run：试运行（检查）记录
SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'mnt_report'
             AND COLUMN_NAME = 'test_run' AND DATA_TYPE IN ('text', 'mediumtext', 'longtext'));
SET @s := IF(@c = 0, 'ALTER TABLE mnt_report MODIFY COLUMN test_run TEXT', 'DO 0');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

-- remark：备注
SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'mnt_report'
             AND COLUMN_NAME = 'remark' AND DATA_TYPE IN ('text', 'mediumtext', 'longtext'));
SET @s := IF(@c = 0, 'ALTER TABLE mnt_report MODIFY COLUMN remark TEXT', 'DO 0');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

-- extra_items：补充检查项（一项一行）
SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'mnt_report'
             AND COLUMN_NAME = 'extra_items' AND DATA_TYPE IN ('text', 'mediumtext', 'longtext'));
SET @s := IF(@c = 0, 'ALTER TABLE mnt_report MODIFY COLUMN extra_items TEXT', 'DO 0');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

-- items_text：检查项快照（一项一行），随模板增长最可能溢出
SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'mnt_report'
             AND COLUMN_NAME = 'items_text' AND DATA_TYPE IN ('text', 'mediumtext', 'longtext'));
SET @s := IF(@c = 0, 'ALTER TABLE mnt_report MODIFY COLUMN items_text TEXT', 'DO 0');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

-- photo_pages：照片页结构 JSON（页数多时可达数 KB）
SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'mnt_report'
             AND COLUMN_NAME = 'photo_pages' AND DATA_TYPE IN ('text', 'mediumtext', 'longtext'));
SET @s := IF(@c = 0, 'ALTER TABLE mnt_report MODIFY COLUMN photo_pages TEXT', 'DO 0');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

SELECT '09-report-text-columns.sql 执行完成：mnt_report 六个长文本字段已改为 TEXT' AS result;
