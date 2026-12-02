-- =====================================================================
-- 增量升级：设备台账模块（2026-12-02）
-- 适用：已经在跑的老库（MySQL 8 / MariaDB 10.6+ / H2）
-- 执行：mysql -uroot -p pm_portal < 03-add-equipment.sql
--       或 sudo mariadb pm_portal < 03-add-equipment.sql
-- 幂等：所有建表用 IF NOT EXISTS，加列先查 information_schema，可重复执行
-- =====================================================================

-- ---------- 1. 维保项目挂设备（可空，不挂也能正常排程） ----------
SET @db := DATABASE();

SET @sql := (SELECT IF(
    (SELECT COUNT(*) FROM information_schema.COLUMNS
      WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'mnt_item' AND COLUMN_NAME = 'eqp_id') > 0,
    'SELECT ''mnt_item.eqp_id 已存在，跳过'' AS msg',
    'ALTER TABLE mnt_item ADD COLUMN eqp_id BIGINT DEFAULT NULL COMMENT ''关联设备 eqp_asset.id，可空'' AFTER anchor_day'
));
PREPARE s FROM @sql; EXECUTE s; DEALLOCATE PREPARE s;

SET @sql := (SELECT IF(
    (SELECT COUNT(*) FROM information_schema.STATISTICS
      WHERE TABLE_SCHEMA = @db AND TABLE_NAME = 'mnt_item' AND INDEX_NAME = 'idx_mnt_item_eqp') > 0,
    'SELECT ''idx_mnt_item_eqp 已存在，跳过'' AS msg',
    'CREATE INDEX idx_mnt_item_eqp ON mnt_item (eqp_id)'
));
PREPARE s FROM @sql; EXECUTE s; DEALLOCATE PREPARE s;

-- ---------- 2. 位置树 ----------
CREATE TABLE IF NOT EXISTS eqp_location (
  id         BIGINT       NOT NULL AUTO_INCREMENT,
  code       VARCHAR(32)  NOT NULL COMMENT '位置编码，唯一，如 A-B1-PUMP',
  name       VARCHAR(100) NOT NULL COMMENT '位置名称',
  parent_id  BIGINT       DEFAULT 0,
  level      VARCHAR(16)  DEFAULT 'AREA' COMMENT 'PARK/BUILDING/FLOOR/ROOM/AREA',
  path       VARCHAR(500) DEFAULT NULL COMMENT '物化路径 1/4/9',
  manager    VARCHAR(64)  DEFAULT NULL,
  sort       INT          DEFAULT 100,
  active     TINYINT      DEFAULT 1,
  remark     VARCHAR(500) DEFAULT NULL,
  created_by BIGINT       DEFAULT NULL,
  created_at DATETIME     DEFAULT NULL,
  updated_by BIGINT       DEFAULT NULL,
  updated_at DATETIME     DEFAULT NULL,
  deleted    TINYINT      DEFAULT 0,
  version    INT          DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_eqp_location_code (code),
  KEY idx_eqp_location_parent (parent_id),
  KEY idx_eqp_location_path (path)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '设备位置树';

-- ---------- 3. 分类树 ----------
CREATE TABLE IF NOT EXISTS eqp_category (
  id             BIGINT       NOT NULL AUTO_INCREMENT,
  code           VARCHAR(32)  NOT NULL,
  name           VARCHAR(100) NOT NULL,
  parent_id      BIGINT       DEFAULT 0,
  system         VARCHAR(32)  DEFAULT NULL,
  default_cycle  VARCHAR(16)  DEFAULT NULL,
  default_mode   VARCHAR(16)  DEFAULT NULL,
  param_template TEXT,
  abbr           VARCHAR(12)  DEFAULT NULL,
  sort           INT          DEFAULT 100,
  active         TINYINT      DEFAULT 1,
  remark         VARCHAR(500) DEFAULT NULL,
  created_by     BIGINT       DEFAULT NULL,
  created_at     DATETIME     DEFAULT NULL,
  updated_by     BIGINT       DEFAULT NULL,
  updated_at     DATETIME     DEFAULT NULL,
  deleted        TINYINT      DEFAULT 0,
  version        INT          DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_eqp_category_code (code),
  KEY idx_eqp_category_parent (parent_id),
  KEY idx_eqp_category_system (system)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '设备分类树';

-- ---------- 4. 设备台账 ----------
CREATE TABLE IF NOT EXISTS eqp_asset (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  eqp_no        VARCHAR(64)  NOT NULL,
  asset_no      VARCHAR(64)  DEFAULT NULL,
  name          VARCHAR(200) NOT NULL,
  category_id   BIGINT       DEFAULT NULL,
  system        VARCHAR(32)  DEFAULT NULL,
  location_id   BIGINT       DEFAULT NULL,
  install_place VARCHAR(200) DEFAULT NULL,
  brand         VARCHAR(64)  DEFAULT NULL,
  model         VARCHAR(100) DEFAULT NULL,
  serial_no     VARCHAR(64)  DEFAULT NULL,
  power         VARCHAR(32)  DEFAULT NULL,
  spec          VARCHAR(200) DEFAULT NULL,
  keeper        VARCHAR(64)  DEFAULT NULL,
  vendor        VARCHAR(100) DEFAULT NULL,
  contract_id   BIGINT       DEFAULT NULL,
  install_date  DATE         DEFAULT NULL,
  accept_date   DATE         DEFAULT NULL,
  warranty_end  DATE         DEFAULT NULL,
  design_life   INT          DEFAULT NULL,
  scrap_date    DATE         DEFAULT NULL,
  status        VARCHAR(16)  DEFAULT 'IN_USE',
  critical      VARCHAR(2)   DEFAULT 'B',
  active        TINYINT      DEFAULT 1,
  qty           INT          DEFAULT 1,
  remark        VARCHAR(500) DEFAULT NULL,
  qr_printed_at DATETIME     DEFAULT NULL,
  created_by    BIGINT       DEFAULT NULL,
  created_at    DATETIME     DEFAULT NULL,
  updated_by    BIGINT       DEFAULT NULL,
  updated_at    DATETIME     DEFAULT NULL,
  deleted       TINYINT      DEFAULT 0,
  version       INT          DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_eqp_asset_no (eqp_no),
  KEY idx_eqp_asset_cat (category_id),
  KEY idx_eqp_asset_loc (location_id),
  KEY idx_eqp_asset_status (status),
  KEY idx_eqp_asset_system (system),
  KEY idx_eqp_asset_active (active)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '设备台账';

-- ---------- 5. 技术参数 ----------
CREATE TABLE IF NOT EXISTS eqp_param (
  id         BIGINT       NOT NULL AUTO_INCREMENT,
  asset_id   BIGINT       NOT NULL,
  code       VARCHAR(32)  DEFAULT NULL,
  name       VARCHAR(64)  NOT NULL,
  param_value VARCHAR(200) DEFAULT NULL,
  unit       VARCHAR(32)  DEFAULT NULL,
  sort       INT          DEFAULT 100,
  created_by BIGINT       DEFAULT NULL,
  created_at DATETIME     DEFAULT NULL,
  updated_by BIGINT       DEFAULT NULL,
  updated_at DATETIME     DEFAULT NULL,
  deleted    TINYINT      DEFAULT 0,
  version    INT          DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_eqp_param_asset (asset_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '设备技术参数';

-- ---------- 6. 异动履历 ----------
CREATE TABLE IF NOT EXISTS eqp_log (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  asset_id    BIGINT       NOT NULL,
  type        VARCHAR(16)  NOT NULL,
  before_json TEXT,
  after_json  TEXT,
  reason      VARCHAR(500) DEFAULT NULL,
  operator    VARCHAR(64)  DEFAULT NULL,
  created_by  BIGINT       DEFAULT NULL,
  created_at  DATETIME     DEFAULT NULL,
  updated_by  BIGINT       DEFAULT NULL,
  updated_at  DATETIME     DEFAULT NULL,
  deleted     TINYINT      DEFAULT 0,
  version     INT          DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_eqp_log_asset (asset_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '设备异动履历';

-- ---------- 7. 附件 ----------
CREATE TABLE IF NOT EXISTS eqp_attach (
  id           BIGINT       NOT NULL AUTO_INCREMENT,
  asset_id     BIGINT       NOT NULL,
  kind         VARCHAR(16)  DEFAULT 'OTHER',
  file_name    VARCHAR(255) NOT NULL,
  file_path    VARCHAR(500) NOT NULL,
  file_size    BIGINT       DEFAULT 0,
  content_type VARCHAR(128) DEFAULT NULL,
  remark       VARCHAR(500) DEFAULT NULL,
  created_by   BIGINT       DEFAULT NULL,
  created_at   DATETIME     DEFAULT NULL,
  updated_by   BIGINT       DEFAULT NULL,
  updated_at   DATETIME     DEFAULT NULL,
  deleted      TINYINT      DEFAULT 0,
  version      INT          DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_eqp_attach_asset (asset_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '设备附件';

-- ---------- 8. 权限：给已有角色补设备模块 ----------
-- 工程主管：view/manage/import/export；维保执行人：view/export
-- 角色编码见 sys_role.code；已存在的组合会因唯一键冲突被跳过，故先 NOT EXISTS 判重
INSERT INTO sys_permission (role_id, module_code, action)
SELECT r.id, 'equipment', a.action
FROM sys_role r
JOIN (SELECT 'view' AS action UNION ALL SELECT 'manage' UNION ALL SELECT 'import' UNION ALL SELECT 'export') a
WHERE r.code = 'ENGINEER'
  AND NOT EXISTS (SELECT 1 FROM sys_permission p
                  WHERE p.role_id = r.id AND p.module_code = 'equipment' AND p.action = a.action);

INSERT INTO sys_permission (role_id, module_code, action)
SELECT r.id, 'equipment', a.action
FROM sys_role r
JOIN (SELECT 'view' AS action UNION ALL SELECT 'export') a
WHERE r.code = 'OPERATOR'
  AND NOT EXISTS (SELECT 1 FROM sys_permission p
                  WHERE p.role_id = r.id AND p.module_code = 'equipment' AND p.action = a.action);
