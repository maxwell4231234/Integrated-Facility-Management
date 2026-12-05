-- =============================================================================
-- 07-data-scope-mask.sql   数据范围与字段脱敏（批次 5）
-- =============================================================================
-- 适用形态：MariaDB / MySQL
--           H2 开发库不用跑本脚本，schema-h2.sql 里已经带上这些列
-- 执行时机：升级到带数据范围版本后，服务启动之前执行一次
-- 幂等性  ：可重复执行（加列前查 information_schema，建表用 IF NOT EXISTS）
--
-- 本脚本只做「结构 + 默认值」，不做授权：
--   · 角色数据范围一律先置 ALL，升级后行为与升级前完全一致（全量可见）
--   · 合同/工程新增的 amount、contact 两个敏感字段权限由 DataSeeder 启动时补，
--     ADMIN 是 *:* 天然拥有，ENGINEER 会被补上，OPERATOR 不补（默认脱敏）
--
-- 执行前请先备份：
--   mysqldump -u root -p pm_portal > pm_portal-before-datascope.sql
-- 或在部署机上执行：
--   sudo /opt/pm-portal/deploy/debian/pm-deploy.sh backup
-- =============================================================================

-- ---------- 1. 部门表 ----------
CREATE TABLE IF NOT EXISTS sys_dept (
  id         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  parent_id  BIGINT      DEFAULT 0 COMMENT '上级部门，0 为根',
  code       VARCHAR(32) DEFAULT NULL COMMENT '部门编码',
  name       VARCHAR(64) NOT NULL COMMENT '部门名称',
  leader     VARCHAR(64) DEFAULT NULL COMMENT '负责人',
  sort_no    INT         DEFAULT 0 COMMENT '排序号',
  status     TINYINT     DEFAULT 1 COMMENT '1 启用 0 停用',
  created_by BIGINT      DEFAULT NULL,
  created_at DATETIME    DEFAULT NULL,
  updated_by BIGINT      DEFAULT NULL,
  updated_at DATETIME    DEFAULT NULL,
  deleted    TINYINT     DEFAULT 0 COMMENT '软删除标记',
  version    INT         DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (id),
  KEY idx_sys_dept_parent (parent_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '部门';

-- ---------- 2. sys_user.dept_id ----------
SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
     WHERE TABLE_SCHEMA = DATABASE()
       AND TABLE_NAME   = 'sys_user'
       AND COLUMN_NAME  = 'dept_id'
);
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE sys_user ADD COLUMN dept_id BIGINT DEFAULT NULL COMMENT ''所属部门'' AFTER phone',
    'SELECT ''sys_user.dept_id 已存在，跳过'' AS msg'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ---------- 3. sys_role.data_scope ----------
SET @col_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
     WHERE TABLE_SCHEMA = DATABASE()
       AND TABLE_NAME   = 'sys_role'
       AND COLUMN_NAME  = 'data_scope'
);
SET @ddl := IF(@col_exists = 0,
    'ALTER TABLE sys_role ADD COLUMN data_scope VARCHAR(16) DEFAULT ''ALL'' COMMENT ''数据范围 ALL/DEPT/SELF'' AFTER remark',
    'SELECT ''sys_role.data_scope 已存在，跳过'' AS msg'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ---------- 4. 存量角色统一置 ALL（升级后行为不变）----------
-- 只有空值才回填，不动现场已经配过的范围
UPDATE sys_role SET data_scope = 'ALL' WHERE data_scope IS NULL OR data_scope = '';

-- ---------- 5. 部门索引（用户按部门取子树时用）----------
SET @idx_exists := (
    SELECT COUNT(*) FROM information_schema.STATISTICS
     WHERE TABLE_SCHEMA = DATABASE()
       AND TABLE_NAME   = 'sys_user'
       AND INDEX_NAME   = 'idx_sys_user_dept'
);
SET @ddl := IF(@idx_exists = 0,
    'ALTER TABLE sys_user ADD KEY idx_sys_user_dept (dept_id)',
    'SELECT ''idx_sys_user_dept 已存在，跳过'' AS msg'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SELECT '07-data-scope-mask.sql 执行完成：sys_dept 就绪，sys_user.dept_id / sys_role.data_scope 就绪，存量角色数据范围 = ALL' AS result;
