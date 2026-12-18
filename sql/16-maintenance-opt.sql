-- =====================================================================
-- 维保模块优化（1.3.11）：作业操作日志 + 维保人用户 id
-- =====================================================================
-- 口径：
--   · mnt_work_log：作业每一次动作（完成/延期/撤销/保存/取消）留一条日志，
--     只增不改，不继承 BaseEntity（无 deleted/version/updated_*）。
--   · mnt_work.inspector_id：维保人 sys_user.id；手填外部人员时为空，
--     姓名仍存 inspector 文本快照（快照字段不移除）。
-- 幂等：
--   · 建表 IF NOT EXISTS；
--   · 加列/加索引先查 information_schema 再动态执行（MariaDB/MySQL 不支持
--     ADD COLUMN IF NOT EXISTS，重复执行会报错中断升级，同 13/14/15 号脚本做法）。
-- 执行者：deploy/debian/upgrade.sh（升级）与 install.sh（全新安装）按
--         sql/migrations.conf 的顺序执行，不要手工执行绕过备份。
-- 回滚：sql/16-maintenance-rollback.sql（人工执行，不进 migrations.conf）。
-- =====================================================================

-- ---------------- 1. 维保作业操作日志（只增不改） ----------------
CREATE TABLE IF NOT EXISTS mnt_work_log (
  id            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  work_id       BIGINT       NOT NULL COMMENT 'mnt_work.id',
  action        VARCHAR(16)  NOT NULL COMMENT 'COMPLETE/DELAY/UNDO/SAVE/CANCEL',
  from_status   VARCHAR(16)  DEFAULT NULL COMMENT '变更前状态 PENDING/DONE/DELAY/CANCEL',
  to_status     VARCHAR(16)  DEFAULT NULL COMMENT '变更后状态',
  note          VARCHAR(500) DEFAULT NULL COMMENT '备注 / 延期原因 / 撤销原因',
  operator_id   BIGINT       DEFAULT NULL COMMENT '操作人 sys_user.id（系统自动动作可为空）',
  operator_name VARCHAR(64)  DEFAULT NULL COMMENT '操作人姓名快照',
  created_at    DATETIME     DEFAULT NULL COMMENT '动作发生时间',
  PRIMARY KEY (id),
  KEY idx_work_log_work (work_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '维保作业操作日志（只增不改）';

-- ---------------- 2. mnt_work 补列：维保人用户 id ----------------
DROP PROCEDURE IF EXISTS pm_add_mnt_work_inspector_id;
DELIMITER $$
CREATE PROCEDURE pm_add_mnt_work_inspector_id()
BEGIN
  IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                 WHERE TABLE_SCHEMA = DATABASE()
                   AND TABLE_NAME = 'mnt_work'
                   AND COLUMN_NAME = 'inspector_id') THEN
    ALTER TABLE mnt_work
      ADD COLUMN inspector_id BIGINT DEFAULT NULL COMMENT '维保人 sys_user.id；手填外部人员为空';
  END IF;
END$$
DELIMITER ;
CALL pm_add_mnt_work_inspector_id();
DROP PROCEDURE IF EXISTS pm_add_mnt_work_inspector_id;
