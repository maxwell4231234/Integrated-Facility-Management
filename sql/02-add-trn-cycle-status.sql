-- =====================================================================
-- 培训模块增量：年度培训计划加「周期」，新增逐月状态表
--
-- 适用：已上线的 MySQL 8 / MariaDB 库（新库直接用 01-schema-*.sql 即可）
-- 执行：mariadb pm_portal < 02-add-trn-cycle-status.sql
--       或 upgrade.sh 会自动执行包内的 sql/02-*.sql
--
-- 可重复执行：加列前先查 information_schema，建表用 IF NOT EXISTS
-- =====================================================================

-- ---------- 1. trn_plan 加 cycle（幂等）----------
SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
     WHERE TABLE_SCHEMA = DATABASE()
       AND TABLE_NAME   = 'trn_plan'
       AND COLUMN_NAME  = 'cycle'
);
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE trn_plan ADD COLUMN cycle VARCHAR(16) DEFAULT ''YEAR'' COMMENT ''培训周期 MONTH 月度 / QUARTER 季度 / HALF 半年 / YEAR 年度'' AFTER plan_month',
    'SELECT ''trn_plan.cycle 已存在，跳过'' AS msg'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 老数据：一个月一次的按「年度」处理（保持原样，不改变已有计划的展示）
UPDATE trn_plan SET cycle = 'YEAR' WHERE cycle IS NULL OR cycle = '';

-- ---------- 1.2 trn_plan 加 months（培训月份，可多个月，如 3,9）----------
SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
     WHERE TABLE_SCHEMA = DATABASE()
       AND TABLE_NAME   = 'trn_plan'
       AND COLUMN_NAME  = 'months'
);
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE trn_plan ADD COLUMN months VARCHAR(64) DEFAULT NULL COMMENT ''培训月份，逗号分隔如 3,9；排期以它为准'' AFTER plan_month',
    'SELECT ''trn_plan.months 已存在，跳过'' AS msg'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 老数据先按原来的单个月份填，多月份的调整由用户在界面上做
UPDATE trn_plan SET months = CAST(plan_month AS CHAR) WHERE months IS NULL OR months = '';

-- ---------- 2. 逐月状态表 ----------
-- 注意：这张表靠「物理删除」维护 UNIQUE (plan_id, month)，deleted 列只为对齐 BaseEntity，
--       业务代码不要对它做逻辑删除，否则软删的行会一直占着唯一键
CREATE TABLE IF NOT EXISTS trn_plan_status (
  id         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  plan_id    BIGINT      NOT NULL COMMENT '所属培训计划',
  month      INT         NOT NULL COMMENT '月份 1-12',
  status     VARCHAR(16) NOT NULL COMMENT 'DONE 完成 / PENDING 待开始 / OVERDUE 逾期',
  remark     VARCHAR(200) DEFAULT NULL COMMENT '改状态的原因（可空）',
  created_by BIGINT      DEFAULT NULL,
  created_at DATETIME    DEFAULT NULL,
  updated_by BIGINT      DEFAULT NULL,
  updated_at DATETIME    DEFAULT NULL,
  deleted    TINYINT     DEFAULT 0 COMMENT '软删除标记',
  version    INT         DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (id),
  UNIQUE KEY uk_trn_plan_status (plan_id, month),
  KEY idx_trn_plan_status_plan (plan_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '培训计划逐月状态（矩阵三色）';
