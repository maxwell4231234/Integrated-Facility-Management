-- 排班模块迁移：需求按「岗位 × 班次 × 星期」配置 + 岗位休息规则 + 替岗字段
-- 适用：已经按旧版 01-schema-mysql.sql 建过库的环境（新装库直接用 01 脚本，本脚本是空跑）
-- 执行：mariadb pm_portal < 02-migrate-schedule-demand.sql
--
-- 幂等：本脚本可重复执行。加列前先查 information_schema，已存在就打印「已存在，跳过」。
--       （首版是裸 ALTER TABLE，列已存在时报 1060，upgrade.sh 会当成失败中断升级——
--         2026-12-05 在 192.168.1.63 上就踩了这一次，所以改成下面这种写法。）

-- 1) sch_post.rule_type
SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
     WHERE TABLE_SCHEMA = DATABASE()
       AND TABLE_NAME   = 'sch_post'
       AND COLUMN_NAME  = 'rule_type'
);
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE sch_post ADD COLUMN rule_type VARCHAR(16) DEFAULT ''MONTH_REST'' COMMENT ''CYCLE 上X休Y / MONTH_REST 月休N天 / WEEKEND 固定星期休'' AFTER schedulable',
    'SELECT ''sch_post.rule_type 已存在，跳过'' AS msg'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 2) sch_post.cycle_work
SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
     WHERE TABLE_SCHEMA = DATABASE()
       AND TABLE_NAME   = 'sch_post'
       AND COLUMN_NAME  = 'cycle_work'
);
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE sch_post ADD COLUMN cycle_work INT DEFAULT 5 COMMENT ''CYCLE：连上几天''',
    'SELECT ''sch_post.cycle_work 已存在，跳过'' AS msg'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 3) sch_post.cycle_rest
SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
     WHERE TABLE_SCHEMA = DATABASE()
       AND TABLE_NAME   = 'sch_post'
       AND COLUMN_NAME  = 'cycle_rest'
);
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE sch_post ADD COLUMN cycle_rest INT DEFAULT 2 COMMENT ''CYCLE：再休几天''',
    'SELECT ''sch_post.cycle_rest 已存在，跳过'' AS msg'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 4) sch_post.month_rest
SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
     WHERE TABLE_SCHEMA = DATABASE()
       AND TABLE_NAME   = 'sch_post'
       AND COLUMN_NAME  = 'month_rest'
);
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE sch_post ADD COLUMN month_rest INT DEFAULT 4 COMMENT ''MONTH_REST：每月休几天''',
    'SELECT ''sch_post.month_rest 已存在，跳过'' AS msg'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 5) sch_post.rest_weekdays
SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
     WHERE TABLE_SCHEMA = DATABASE()
       AND TABLE_NAME   = 'sch_post'
       AND COLUMN_NAME  = 'rest_weekdays'
);
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE sch_post ADD COLUMN rest_weekdays VARCHAR(16) DEFAULT ''6,7'' COMMENT ''WEEKEND：休息星期，1=周一…7=周日''',
    'SELECT ''sch_post.rest_weekdays 已存在，跳过'' AS msg'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 6) sch_schedule.substitute_for
SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
     WHERE TABLE_SCHEMA = DATABASE()
       AND TABLE_NAME   = 'sch_schedule'
       AND COLUMN_NAME  = 'substitute_for'
);
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE sch_schedule ADD COLUMN substitute_for BIGINT DEFAULT NULL COMMENT ''替岗：被替人 staff_id''',
    'SELECT ''sch_schedule.substitute_for 已存在，跳过'' AS msg'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 7) sch_schedule.is_substitute
SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
     WHERE TABLE_SCHEMA = DATABASE()
       AND TABLE_NAME   = 'sch_schedule'
       AND COLUMN_NAME  = 'is_substitute'
);
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE sch_schedule ADD COLUMN is_substitute TINYINT DEFAULT 0 COMMENT ''1 替岗 / 0 正常''',
    'SELECT ''sch_schedule.is_substitute 已存在，跳过'' AS msg'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- 8) 需求表（已存在则跳过）
CREATE TABLE IF NOT EXISTS sch_demand (
  id             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  post_id        BIGINT       NOT NULL COMMENT '岗位',
  shift_id       BIGINT       NOT NULL COMMENT '班次',
  weekday        INT          NOT NULL COMMENT '星期，1=周一 … 7=周日',
  required_count INT          DEFAULT 0 COMMENT '当天该班次需要几人',
  created_by     BIGINT       DEFAULT NULL,
  created_at     DATETIME     DEFAULT NULL,
  updated_by     BIGINT       DEFAULT NULL,
  updated_at     DATETIME     DEFAULT NULL,
  deleted        TINYINT      DEFAULT 0,
  version        INT          DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_sch_demand (post_id, shift_id, weekday),
  KEY idx_sch_demand_post (post_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '排班需求（岗位 × 班次 × 星期）';

-- 9) 老数据兜底：把班次上原来的「每班需求人数」搬成「岗位 × 班次 × 星期」全周同一人数
--    （只对还没配过需求的岗位生效，配过的不会被覆盖）
INSERT INTO sch_demand (post_id, shift_id, weekday, required_count)
SELECT p.id, s.id, w.weekday, s.required_count
FROM sch_post p
         CROSS JOIN sch_shift s
         CROSS JOIN (SELECT 1 AS weekday UNION SELECT 2 UNION SELECT 3 UNION SELECT 4
                     UNION SELECT 5 UNION SELECT 6 UNION SELECT 7) w
WHERE p.schedulable = 1
  AND NOT EXISTS (SELECT 1 FROM sch_demand d WHERE d.post_id = p.id);
