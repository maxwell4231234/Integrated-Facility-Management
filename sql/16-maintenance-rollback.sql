-- =====================================================================
-- 维保模块优化（1.3.11）回滚脚本 —— 对应 sql/16-maintenance-opt.sql
-- =====================================================================
-- 用途：整体撤掉 16-maintenance-opt.sql 的结构变更：
--   ① DROP TABLE mnt_work_log（作业操作日志）
--   ② DROP COLUMN mnt_work.inspector_id（维保人用户 id）
-- ！！！
-- 不可逆点：
--   · mnt_work_log 只有一份，删表即丢全部作业动作轨迹，没有第二份；
--   · inspector_id 删掉后「按人汇总」口径失效，需要重跑 16 脚本且旧数据无法恢复
--     （旧行 inspector_id 全为 NULL，姓名快照 inspector 文本仍在）。
-- 执行前必须：① 备份数据库 ② 确认业务已停用维保模块 ③ 保留 mnt_work_log 导出
--   mariadb-dump pm_portal mnt_work_log > /var/backups/mnt_work_log-$(date +%F).sql
-- 注：本脚本不进 sql/migrations.conf（回滚是人工决策，不能跟着升级自动跑）；
--     执行完把 migrations.conf 里的 16-maintenance-opt.sql 那一行删掉，
--     否则下一次 upgrade.sh 会把它又建回来。
-- =====================================================================

DROP TABLE IF EXISTS mnt_work_log;

DROP PROCEDURE IF EXISTS pm_drop_mnt_work_inspector_id;
DELIMITER $$
CREATE PROCEDURE pm_drop_mnt_work_inspector_id()
BEGIN
  IF EXISTS (SELECT 1 FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE()
               AND TABLE_NAME = 'mnt_work'
               AND COLUMN_NAME = 'inspector_id') THEN
    ALTER TABLE mnt_work DROP COLUMN inspector_id;
  END IF;
END$$
DELIMITER ;
CALL pm_drop_mnt_work_inspector_id();
DROP PROCEDURE IF EXISTS pm_drop_mnt_work_inspector_id;
