-- =====================================================================
-- 18-file-manager.sql   文件管理（1.3.21）：文件夹树 + 自定义类别 + 文件归属文件夹
-- =====================================================================
-- 适用形态：MariaDB / MySQL（H2 开发库不用跑，schema-h2.sql 已同步）
-- 执行者  ：deploy/debian/upgrade.sh（升级）与 install.sh（全新安装）按
--           sql/migrations.conf 的顺序执行，不要手工执行绕过备份。
--
-- 口径：
--   · doc_folder：文件夹树，parent_id 根为 0，path 物化路径（同 eqp_location，1/4/9），
--     最大 5 级（depth 根=1）。同父同名唯一在服务层校验（逻辑删除行会占唯一键，
--     不建 DB 唯一键）。删除只允许删空文件夹（无子文件夹、无文件）。
--   · doc_category：文件类别，内置 GUIDE/RULE/EMERGENCY 沿用旧编码（旧 doc_file.category
--     零迁移）；新类别编码由后端按 CAT-%04d 自动生成。被文件引用的类别禁止删除（改停用）。
--     name 唯一性在服务层校验；code 有唯一键（自动生成、不复用）。
--   · doc_file.folder_id：所属文件夹，0 = 根目录（旧数据全部挂根，不按旧类别自动建目录）。
--   · 文件的物理存储路径不变（仍按 MD5 落盘在 doc/version/...），folder_id 只是逻辑归属。
--
-- 幂等：CREATE TABLE IF NOT EXISTS / 条件 ALTER（查 information_schema）/
--       INSERT ... WHERE NOT EXISTS（含已逻辑删除行也视为存在，内置类别删了不会复活）。
-- 回滚：走升级前备份（pm-deploy.sh backup）恢复，本脚本不提供 down 脚本。
-- =====================================================================

-- ---------------- 1. 文件夹 ----------------
CREATE TABLE IF NOT EXISTS doc_folder (
  id          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  parent_id   BIGINT       DEFAULT 0 COMMENT '上级文件夹 id，根为 0',
  name        VARCHAR(100) NOT NULL COMMENT '文件夹名称',
  path        VARCHAR(500) DEFAULT NULL COMMENT '物化路径 1/4/9',
  depth       INT          DEFAULT 1 COMMENT '层级，根=1，最大 5',
  sort_no     INT          DEFAULT 0 COMMENT '同级排序',
  remark      VARCHAR(500) DEFAULT NULL COMMENT '备注',
  created_by  BIGINT       DEFAULT NULL,
  created_at  DATETIME     DEFAULT NULL,
  updated_by  BIGINT       DEFAULT NULL,
  updated_at  DATETIME     DEFAULT NULL,
  deleted     TINYINT      DEFAULT 0,
  version     INT          DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_doc_folder_parent (parent_id),
  KEY idx_doc_folder_path (path)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '文件管理-文件夹';

-- ---------------- 2. 文件类别 ----------------
CREATE TABLE IF NOT EXISTS doc_category (
  id          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  code        VARCHAR(32)  NOT NULL COMMENT '类别编码：内置 GUIDE/RULE/EMERGENCY，或自动 CAT-0001',
  name        VARCHAR(64)  NOT NULL COMMENT '类别名称',
  sort_no     INT          DEFAULT 100 COMMENT '排序',
  active      TINYINT      DEFAULT 1 COMMENT '1 启用 / 0 停用（停用不可新选，历史仍显示）',
  remark      VARCHAR(500) DEFAULT NULL COMMENT '备注',
  created_by  BIGINT       DEFAULT NULL,
  created_at  DATETIME     DEFAULT NULL,
  updated_by  BIGINT       DEFAULT NULL,
  updated_at  DATETIME     DEFAULT NULL,
  deleted     TINYINT      DEFAULT 0,
  version     INT          DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_doc_category_code (code),
  KEY idx_doc_category_sort (sort_no)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '文件管理-类别';

-- ---------------- 3. 内置类别（沿用旧编码，旧数据零迁移） ----------------
-- NOT EXISTS 不带 deleted 过滤：管理员删掉内置类别后不会在下次升级/启动时复活
INSERT INTO doc_category (code, name, sort_no, active, remark, created_at, updated_at)
SELECT 'GUIDE', '作业指导书', 1, 1, '内置类别（原作业文件模块）', NOW(), NOW() FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM doc_category WHERE code = 'GUIDE');

INSERT INTO doc_category (code, name, sort_no, active, remark, created_at, updated_at)
SELECT 'RULE', '操作规程', 2, 1, '内置类别（原作业文件模块）', NOW(), NOW() FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM doc_category WHERE code = 'RULE');

INSERT INTO doc_category (code, name, sort_no, active, remark, created_at, updated_at)
SELECT 'EMERGENCY', '应急预案', 3, 1, '内置类别（原作业文件模块）', NOW(), NOW() FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM doc_category WHERE code = 'EMERGENCY');

-- ---------------- 4. doc_file 加列：所属文件夹 ----------------
SET @c := (SELECT COUNT(*) FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'doc_file' AND COLUMN_NAME = 'folder_id');
SET @s := IF(@c = 0,
             'ALTER TABLE doc_file ADD COLUMN folder_id BIGINT DEFAULT 0 COMMENT ''所属文件夹 doc_folder.id，0=根目录''',
             'DO 0');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

SET @c := (SELECT COUNT(*) FROM information_schema.STATISTICS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'doc_file' AND INDEX_NAME = 'idx_doc_file_folder');
SET @s := IF(@c = 0, 'CREATE INDEX idx_doc_file_folder ON doc_file (folder_id)', 'DO 0');
PREPARE st FROM @s; EXECUTE st; DEALLOCATE PREPARE st;

-- ---------------- 5. 旧数据归位：全部挂根目录 ----------------
UPDATE doc_file SET folder_id = 0 WHERE folder_id IS NULL;

SELECT '18-file-manager.sql 执行完成：doc_folder / doc_category 已建，doc_file.folder_id 已补' AS result;
