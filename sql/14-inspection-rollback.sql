-- ============================================================
-- 点检管理模块回滚脚本 —— 2026-12-10
-- 用途：把 14-inspection.sql 的结果整体撤掉（14 张表 + eqp_asset 两列）。
-- ！！！
-- 不可逆点：删除 keeper_id / qr_ver 会丢掉「姓名匹配回填结果」和「二维码版本号」。
--   · 回填结果丢了还能重跑 14-inspection.sql 再算一次（前提是 sys_user 没变）
--   · qr_ver 丢了意味着所有设备回到 1，已作废的旧二维码会重新生效
--   · 点检业务数据（任务/记录/异常）删表即消失，没有第二份
-- 执行前必须：① 备份数据库 ② 确认业务已停用点检模块 ③ 保留一份 eqp_asset 全表导出
--   mariadb-dump pm_portal eqp_asset > /var/backups/eqp_asset-$(date +%F).sql
-- ============================================================

-- ---------------- 删表（子表先删，顺序与建表相反） ----------------
DROP TABLE IF EXISTS ins_issue_log;
DROP TABLE IF EXISTS ins_issue;
DROP TABLE IF EXISTS ins_record_photo;
DROP TABLE IF EXISTS ins_record_item;
DROP TABLE IF EXISTS ins_record;
DROP TABLE IF EXISTS ins_task_log;
DROP TABLE IF EXISTS ins_task;
DROP TABLE IF EXISTS ins_plan;
DROP TABLE IF EXISTS ins_tpl_item;
DROP TABLE IF EXISTS ins_tpl_ver;
DROP TABLE IF EXISTS ins_tpl;
DROP TABLE IF EXISTS ins_item;
DROP TABLE IF EXISTS ins_group_user;
DROP TABLE IF EXISTS ins_group;

-- ---------------- 撤 eqp_asset 两列（存在才删，可重复执行） ----------------
DROP PROCEDURE IF EXISTS pm_drop_eqp_asset_keeper;
DELIMITER $$
CREATE PROCEDURE pm_drop_eqp_asset_keeper()
BEGIN
  IF EXISTS (SELECT 1 FROM information_schema.STATISTICS
             WHERE TABLE_SCHEMA = DATABASE()
               AND TABLE_NAME = 'eqp_asset'
               AND INDEX_NAME = 'idx_eqp_asset_keeper') THEN
    ALTER TABLE eqp_asset DROP INDEX idx_eqp_asset_keeper;
  END IF;
  IF EXISTS (SELECT 1 FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE()
               AND TABLE_NAME = 'eqp_asset'
               AND COLUMN_NAME = 'keeper_id') THEN
    ALTER TABLE eqp_asset DROP COLUMN keeper_id;
  END IF;
  IF EXISTS (SELECT 1 FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE()
               AND TABLE_NAME = 'eqp_asset'
               AND COLUMN_NAME = 'qr_ver') THEN
    ALTER TABLE eqp_asset DROP COLUMN qr_ver;
  END IF;
END$$
DELIMITER ;
CALL pm_drop_eqp_asset_keeper();
DROP PROCEDURE IF EXISTS pm_drop_eqp_asset_keeper;

-- 注：本脚本不进 sql/migrations.conf（回滚是人工决策，不能跟着升级自动跑）。
--     执行完记得把 migrations.conf 里的 14-inspection.sql 那一行删掉，
--     否则下一次 upgrade.sh 会把它又建回来。
