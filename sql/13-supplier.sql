-- ============================================================
-- 供应商管理模块（sup_）建表与存量迁移脚本 —— 2026-12-07
-- 口径：supplier 是独立主数据模块；合同与仓库只读引用，不写本模块表。
--       inv_supplier 一次性迁入 sup_supplier，id 原值保留（inv_order.supplier_id 不动）。
-- 幂等：建表全部 IF NOT EXISTS；迁移用 NOT EXISTS 去重；ALTER 需配合 upgrade.sh 的条件判断。
-- ============================================================

-- ---------------- 供应商主档（一商一码） ----------------
CREATE TABLE IF NOT EXISTS sup_supplier (
  id             BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  code           VARCHAR(32)   NOT NULL COMMENT '供应商编码 SUP-0001',
  name           VARCHAR(128)  NOT NULL COMMENT '供应商全称',
  short_name     VARCHAR(64)   DEFAULT NULL COMMENT '简称',
  credit_code    VARCHAR(32)   DEFAULT NULL COMMENT '统一社会信用代码（非空时唯一，由业务校验）',
  supplier_type  VARCHAR(16)   NOT NULL DEFAULT 'SERVICE'
                 COMMENT 'SERVICE 服务 / ENGINEERING 工程 / MATERIAL 物资 / LEASE 租赁 / OTHER 其他',
  status         VARCHAR(16)   NOT NULL DEFAULT 'PENDING'
                 COMMENT 'PENDING 待准入 / QUALIFIED 合格 / SUSPENDED 暂停 / BLACKLIST 黑名单',
  level          VARCHAR(8)    DEFAULT NULL COMMENT 'A/B/C/D，由最近年度评价回写',
  contact        VARCHAR(64)   DEFAULT NULL COMMENT '主联系人（冗余）',
  phone          VARCHAR(32)   DEFAULT NULL,
  email          VARCHAR(128)  DEFAULT NULL,
  address        VARCHAR(200)  DEFAULT NULL,
  tax_no         VARCHAR(64)   DEFAULT NULL COMMENT '税号',
  bank_name      VARCHAR(128)  DEFAULT NULL,
  bank_account   VARCHAR(64)   DEFAULT NULL,
  category_scope VARCHAR(500)  DEFAULT NULL COMMENT '品类范围（预留，本期只存不校验）',
  cooperate_start DATE         DEFAULT NULL COMMENT '合作起始日',
  enter_date     DATE          DEFAULT NULL COMMENT '准入日期',
  active         TINYINT       NOT NULL DEFAULT 1,
  remark         VARCHAR(500)  DEFAULT NULL,
  created_by     BIGINT        DEFAULT NULL,
  created_at     DATETIME      DEFAULT NULL,
  updated_by     BIGINT        DEFAULT NULL,
  updated_at     DATETIME      DEFAULT NULL,
  deleted        TINYINT       DEFAULT 0,
  version        INT           DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_sup_code (code),
  KEY idx_sup_status (status),
  KEY idx_sup_type (supplier_type),
  KEY idx_sup_name (name),
  KEY idx_sup_credit (credit_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '供应商主档';

-- ---------------- 资质证照 ----------------
CREATE TABLE IF NOT EXISTS sup_qualification (
  id          BIGINT        NOT NULL AUTO_INCREMENT,
  supplier_id BIGINT        NOT NULL COMMENT 'sup_supplier.id',
  qual_type   VARCHAR(32)   NOT NULL
              COMMENT 'BUSINESS_LICENSE 营业执照 / QUAL_CERT 资质证书 / SAFETY_CERT 安全生产许可证 / ISO 体系认证 / OTHER',
  qual_name   VARCHAR(128)  NOT NULL COMMENT '证照名称',
  qual_no     VARCHAR(64)   DEFAULT NULL COMMENT '证照编号',
  issue_date  DATE          DEFAULT NULL,
  expire_date DATE          DEFAULT NULL COMMENT 'NULL 视为长期有效',
  file_path   VARCHAR(300)  DEFAULT NULL COMMENT '扫描件相对路径（attachment-root 下）',
  file_name   VARCHAR(200)  DEFAULT NULL,
  remark      VARCHAR(500)  DEFAULT NULL,
  created_by  BIGINT        DEFAULT NULL,
  created_at  DATETIME      DEFAULT NULL,
  updated_by  BIGINT        DEFAULT NULL,
  updated_at  DATETIME      DEFAULT NULL,
  deleted     TINYINT       DEFAULT 0,
  version     INT           DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_supq_sup (supplier_id),
  KEY idx_supq_expire (expire_date)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '供应商资质证照';

-- ---------------- 联系人 ----------------
CREATE TABLE IF NOT EXISTS sup_contact (
  id          BIGINT        NOT NULL AUTO_INCREMENT,
  supplier_id BIGINT        NOT NULL,
  name        VARCHAR(64)   NOT NULL,
  position    VARCHAR(64)   DEFAULT NULL,
  phone       VARCHAR(32)   DEFAULT NULL,
  email       VARCHAR(128)  DEFAULT NULL,
  is_primary  TINYINT       NOT NULL DEFAULT 0 COMMENT '1=主联系人，同一供应商下唯一',
  remark      VARCHAR(500)  DEFAULT NULL,
  created_by  BIGINT        DEFAULT NULL,
  created_at  DATETIME      DEFAULT NULL,
  updated_by  BIGINT        DEFAULT NULL,
  updated_at  DATETIME      DEFAULT NULL,
  deleted     TINYINT       DEFAULT 0,
  version     INT           DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_supc_sup_name (supplier_id, name),
  KEY idx_supc_sup (supplier_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '供应商联系人';

-- ---------------- 履约评价（按年度） ----------------
CREATE TABLE IF NOT EXISTS sup_evaluation (
  id             BIGINT        NOT NULL AUTO_INCREMENT,
  supplier_id    BIGINT        NOT NULL,
  period         VARCHAR(7)    NOT NULL COMMENT 'YYYY',
  score_quality  DECIMAL(5,2)  DEFAULT NULL COMMENT '质量 40%',
  score_delivery DECIMAL(5,2)  DEFAULT NULL COMMENT '交付 30%',
  score_service  DECIMAL(5,2)  DEFAULT NULL COMMENT '服务 20%',
  score_price    DECIMAL(5,2)  DEFAULT NULL COMMENT '价格 10%',
  total_score    DECIMAL(5,2)  DEFAULT NULL COMMENT '加权总分',
  grade          VARCHAR(4)    DEFAULT NULL COMMENT 'A/B/C/D',
  eval_date      DATE          DEFAULT NULL,
  evaluator_id   BIGINT        DEFAULT NULL,
  evaluator_name VARCHAR(64)   DEFAULT NULL COMMENT '评价人姓名快照',
  remark         VARCHAR(500)  DEFAULT NULL,
  created_by     BIGINT        DEFAULT NULL,
  created_at     DATETIME      DEFAULT NULL,
  updated_by     BIGINT        DEFAULT NULL,
  updated_at     DATETIME      DEFAULT NULL,
  deleted        TINYINT       DEFAULT 0,
  version        INT           DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_supe_sup_period (supplier_id, period)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '供应商履约评价';

-- ---------------- 准入状态流转记录（只增不改） ----------------
CREATE TABLE IF NOT EXISTS sup_status_log (
  id          BIGINT        NOT NULL AUTO_INCREMENT,
  supplier_id BIGINT        NOT NULL,
  from_status VARCHAR(16)   DEFAULT NULL,
  to_status   VARCHAR(16)   NOT NULL,
  reason      VARCHAR(500)  DEFAULT NULL,
  operator_id BIGINT        DEFAULT NULL,
  operator_name VARCHAR(64) DEFAULT NULL COMMENT '操作人姓名快照',
  created_at  DATETIME      DEFAULT NULL,
  PRIMARY KEY (id),
  KEY idx_supsl_sup (supplier_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '供应商准入状态流转记录';

-- ============================================================
-- 存量表改动：合同关联供应商
-- MySQL 8 的 ADD COLUMN 不支持 IF NOT EXISTS，用存储过程做幂等。
-- ============================================================
DROP PROCEDURE IF EXISTS pm_add_ctr_supplier_id;
DELIMITER $$
CREATE PROCEDURE pm_add_ctr_supplier_id()
BEGIN
  IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                 WHERE TABLE_SCHEMA = DATABASE()
                   AND TABLE_NAME = 'ctr_contract'
                   AND COLUMN_NAME = 'supplier_id') THEN
    ALTER TABLE ctr_contract
      ADD COLUMN supplier_id BIGINT DEFAULT NULL COMMENT 'sup_supplier.id（可空，兼容历史合同）';
    ALTER TABLE ctr_contract ADD INDEX idx_ctr_sup (supplier_id);
  END IF;
END$$
DELIMITER ;
CALL pm_add_ctr_supplier_id();
DROP PROCEDURE IF EXISTS pm_add_ctr_supplier_id;

-- 日志表补「操作人姓名快照」；旧库该表已存在，CREATE TABLE IF NOT EXISTS 不会补列
DROP PROCEDURE IF EXISTS pm_add_supsl_operator_name;
DELIMITER $$
CREATE PROCEDURE pm_add_supsl_operator_name()
BEGIN
  IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                 WHERE TABLE_SCHEMA = DATABASE()
                   AND TABLE_NAME = 'sup_status_log'
                   AND COLUMN_NAME = 'operator_name') THEN
    ALTER TABLE sup_status_log
      ADD COLUMN operator_name VARCHAR(64) DEFAULT NULL COMMENT '操作人姓名快照';
  END IF;
END$$
DELIMITER ;
CALL pm_add_supsl_operator_name();
DROP PROCEDURE IF EXISTS pm_add_supsl_operator_name;

-- 评价表补「评价人姓名快照」，同样只对旧库生效
DROP PROCEDURE IF EXISTS pm_add_supe_evaluator_name;
DELIMITER $$
CREATE PROCEDURE pm_add_supe_evaluator_name()
BEGIN
  IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                 WHERE TABLE_SCHEMA = DATABASE()
                   AND TABLE_NAME = 'sup_evaluation'
                   AND COLUMN_NAME = 'evaluator_name') THEN
    ALTER TABLE sup_evaluation
      ADD COLUMN evaluator_name VARCHAR(64) DEFAULT NULL COMMENT '评价人姓名快照';
  END IF;
END$$
DELIMITER ;
CALL pm_add_supe_evaluator_name();
DROP PROCEDURE IF EXISTS pm_add_supe_evaluator_name;

-- ============================================================
-- 数据迁移：inv_supplier -> sup_supplier
-- id 原值保留，保证 inv_order.supplier_id / inv_material.supplier_id 无需改写。
-- active=1 的存量迁为 QUALIFIED（它们已在被单据使用，标成 PENDING 会让单据丢名字）。
-- ============================================================
INSERT INTO sup_supplier (id, code, name, contact, phone, address, tax_no, remark, active,
                          status, supplier_type, enter_date,
                          created_by, created_at, updated_by, updated_at, deleted, version)
SELECT s.id, s.code, s.name, s.contact, s.phone, s.address, s.tax_no, s.remark,
       COALESCE(s.active, 1),
       CASE WHEN COALESCE(s.active, 1) = 1 THEN 'QUALIFIED' ELSE 'SUSPENDED' END,
       'OTHER',
       DATE(s.created_at),
       s.created_by, s.created_at, s.updated_by, s.updated_at, COALESCE(s.deleted, 0), 0
FROM inv_supplier s
WHERE NOT EXISTS (SELECT 1 FROM sup_supplier t WHERE t.id = s.id);

-- 同步自增序列，防止新插入 id 与存量撞车
SET @sup_max_id = (SELECT COALESCE(MAX(id), 0) FROM sup_supplier);
SET @sql = CONCAT('ALTER TABLE sup_supplier AUTO_INCREMENT = ', @sup_max_id + 1);
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ============================================================
-- 编码序列播种：sup_supplier_code
-- 供应商编码由后端按 sys_seq 生成（SUP-0001 起），但迁移过来的存量已经把
-- SUP-0001 这类编码占用了。不播种的话，新建第一条就撞 uk_sup_code，
-- 接口直接 500（生产 1.2.2 上线后第一件事就是这个）。
-- 取存量里最大的 SUP-NNNN 作为起点；已存在序列则只升不降，可重复执行。
-- ============================================================
INSERT INTO sys_seq (seq_key, seq_date, cur_val)
SELECT 'sup_supplier_code', DATE '2020-01-01',
       COALESCE(MAX(CAST(SUBSTRING(code, 5) AS UNSIGNED)), 0)
  FROM sup_supplier
 WHERE code REGEXP '^SUP-[0-9]+$'
HAVING COUNT(*) > 0
ON DUPLICATE KEY UPDATE cur_val = GREATEST(sys_seq.cur_val, VALUES(cur_val));

-- ============================================================
-- 迁移后校验（人工执行，三项都要通过）
-- ============================================================
-- ① 行数一致
-- SELECT (SELECT COUNT(*) FROM inv_supplier WHERE deleted = 0) AS old_cnt,
--        (SELECT COUNT(*) FROM sup_supplier WHERE deleted = 0) AS new_cnt;
-- ② 单据引用 100% 命中（应为 0）
-- SELECT COUNT(*) FROM inv_order o WHERE o.supplier_id IS NOT NULL
--   AND NOT EXISTS (SELECT 1 FROM sup_supplier s WHERE s.id = o.supplier_id);
-- ③ 编码未变形（应为空）
-- SELECT code FROM sup_supplier WHERE code NOT LIKE 'SUP-%';
