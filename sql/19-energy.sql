-- =====================================================================
-- 19-energy.sql   能源管理：月度能耗记录 + 月度费用预算
-- =====================================================================
-- 适用形态：MariaDB / MySQL（H2 开发库不用跑，schema-h2.sql 已同步）
-- 执行者  ：deploy/debian/upgrade.sh（升级）与 install.sh（全新安装）按
--           sql/migrations.conf 的顺序执行，不要手工执行绕过备份。
--
-- 口径：
--   · 能源类型固定四类编码 WATER / ELECTRIC / GAS / FUEL（水 m³ / 电 kWh /
--     燃气 m³ / 燃油 L），写在 EnmConstants；库只存编码字符串，不建类型表。
--   · enm_record：每（年、月、能源类型）一条公司级汇总记录，录入「用量 + 单价」，
--     费用 = ROUND(用量 × 单价, 2) 由后端算好落库（不用生成列，MariaDB/H2 行为一致）。
--   · enm_budget：每（年、月、能源类型）一条费用预算（元），0 或没有记录 = 未编；
--     年预算 = 1..12 月之和，不单独建年度预算表。
--   · (year, month, energy_type) 唯一性在服务层按未删除行校验 + upsert，
--     不建 DB 唯一键（逻辑删除行会占唯一键，同 doc_folder 的处理）。
--
-- 幂等：CREATE TABLE IF NOT EXISTS。
-- 回滚：走升级前备份（pm-deploy.sh backup）恢复，本脚本不提供 down 脚本。
-- =====================================================================

-- ---------------- 1. 月度能耗记录 ----------------
CREATE TABLE IF NOT EXISTS enm_record (
  id          BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  year        INT           NOT NULL COMMENT '年份，如 2027',
  month       TINYINT       NOT NULL COMMENT '月份 1-12',
  energy_type VARCHAR(16)   NOT NULL COMMENT 'WATER/ELECTRIC/GAS/FUEL',
  consumption DECIMAL(18,3) NOT NULL DEFAULT 0 COMMENT '用量（单位见类型）',
  unit_price  DECIMAL(18,4) NOT NULL DEFAULT 0 COMMENT '当月实际单价（元/单位）',
  amount      DECIMAL(18,2) NOT NULL DEFAULT 0 COMMENT '费用（元）= ROUND(用量×单价,2)，后端计算',
  remark      VARCHAR(500)  DEFAULT NULL COMMENT '备注',
  created_by  BIGINT        DEFAULT NULL,
  created_at  DATETIME      DEFAULT NULL,
  updated_by  BIGINT        DEFAULT NULL,
  updated_at  DATETIME      DEFAULT NULL,
  deleted     TINYINT       DEFAULT 0,
  version     INT           DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_enm_record_ym (year, month),
  KEY idx_enm_record_type (energy_type)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '能源管理-月度能耗记录';

-- ---------------- 2. 能源费用预算 ----------------
CREATE TABLE IF NOT EXISTS enm_budget (
  id          BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  year        INT           NOT NULL COMMENT '年份',
  month       TINYINT       NOT NULL COMMENT '月份 1-12',
  energy_type VARCHAR(16)   NOT NULL COMMENT 'WATER/ELECTRIC/GAS/FUEL',
  amount      DECIMAL(18,2) NOT NULL DEFAULT 0 COMMENT '当月费用预算（元），0=未编',
  remark      VARCHAR(500)  DEFAULT NULL COMMENT '备注',
  created_by  BIGINT        DEFAULT NULL,
  created_at  DATETIME      DEFAULT NULL,
  updated_by  BIGINT        DEFAULT NULL,
  updated_at  DATETIME      DEFAULT NULL,
  deleted     TINYINT       DEFAULT 0,
  version     INT           DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_enm_budget_ym (year, month),
  KEY idx_enm_budget_type (energy_type)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '能源管理-能源费用预算（月度）';
