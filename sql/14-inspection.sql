-- ============================================================
-- 点检管理模块（ins_）建表与存量设备补列脚本 —— 2026-12-10
-- 口径：独立模块 pm-module-inspection；设备主数据复用 eqp_asset（不建 ins_asset），
--       只补 keeper_id（责任人用户 id）与 qr_ver（二维码版本）两列。
-- 幂等：建表全部 IF NOT EXISTS；ALTER 用 information_schema 判断后动态执行；
--       回填只动 keeper_id IS NULL 的行，重复执行不会覆盖人工指定。
-- 执行者：deploy/debian/upgrade.sh（升级）与 install.sh（全新安装）都按
--       sql/migrations.conf 里的顺序跑本脚本，不要手工执行绕过备份。
-- 表序：按外键依赖排列（分组 → 项目 → 模板 → 计划 → 任务 → 记录 → 异常）
-- ============================================================

-- ---------------- 1. 点检分组 ----------------
CREATE TABLE IF NOT EXISTS ins_group (
  id          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  code        VARCHAR(32)  NOT NULL COMMENT '分组编码 GRP-001',
  name        VARCHAR(100) NOT NULL COMMENT '分组名称，如「强电班」',
  leader_id   BIGINT       DEFAULT NULL COMMENT '组长用户 id，人员离职时任务转派给它',
  leader_name VARCHAR(64)  DEFAULT NULL COMMENT '组长姓名快照',
  active      TINYINT      NOT NULL DEFAULT 1 COMMENT '1 启用 / 0 停用',
  remark      VARCHAR(500) DEFAULT NULL,
  created_by  BIGINT       DEFAULT NULL,
  created_at  DATETIME     DEFAULT NULL,
  updated_by  BIGINT       DEFAULT NULL,
  updated_at  DATETIME     DEFAULT NULL,
  deleted     TINYINT      DEFAULT 0,
  version     INT          DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ins_group_code (code),
  KEY idx_ins_group_active (active)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '点检分组';

-- ---------------- 2. 分组成员（一人可多组） ----------------
CREATE TABLE IF NOT EXISTS ins_group_user (
  id         BIGINT   NOT NULL AUTO_INCREMENT COMMENT '主键',
  group_id   BIGINT   NOT NULL COMMENT 'ins_group.id',
  user_id    BIGINT   NOT NULL COMMENT 'sys_user.id',
  created_by BIGINT   DEFAULT NULL,
  created_at DATETIME DEFAULT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ins_group_user (group_id, user_id),
  KEY idx_ins_gu_user (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '点检分组成员';

-- ---------------- 3. 点检项目库（跨模板复用） ----------------
CREATE TABLE IF NOT EXISTS ins_item (
  id             BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  code           VARCHAR(32)   NOT NULL COMMENT '项目编码 IP-0001',
  name           VARCHAR(100)  NOT NULL COMMENT '项目名称，如「配电柜指示灯」',
  item_type      VARCHAR(16)   NOT NULL COMMENT 'CHECK/NUMBER/TEXT/PHOTO/SINGLE/MULTI',
  judge_type     VARCHAR(16)   NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL/RANGE/OPTION/NONE',
  unit           VARCHAR(16)   DEFAULT NULL COMMENT '单位，如 ℃ / MPa / A',
  num_precision  TINYINT       DEFAULT 0 COMMENT '小数位数，NUMBER 用（原 precision，MariaDB 保留字）',
  min_val        DECIMAL(12,3) DEFAULT NULL COMMENT '下限（含）',
  max_val        DECIMAL(12,3) DEFAULT NULL COMMENT '上限（含）',
  options_json   TEXT          COMMENT '[{"v":"正常","ok":true}]',
  required       TINYINT       NOT NULL DEFAULT 1 COMMENT '1 必填',
  photo_required TINYINT       NOT NULL DEFAULT 0 COMMENT '1 必须拍照',
  ref_image      VARCHAR(500)  DEFAULT NULL COMMENT '参考图示相对路径',
  sort_no        INT           DEFAULT 100,
  active         TINYINT       NOT NULL DEFAULT 1 COMMENT '0 停用后不再可选，已发布模板快照不受影响',
  remark         VARCHAR(500)  DEFAULT NULL,
  created_by     BIGINT        DEFAULT NULL,
  created_at     DATETIME      DEFAULT NULL,
  updated_by     BIGINT        DEFAULT NULL,
  updated_at     DATETIME      DEFAULT NULL,
  deleted        TINYINT       DEFAULT 0,
  version        INT           DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ins_item_code (code),
  KEY idx_ins_item_type (item_type, active)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '点检项目库';

-- ---------------- 4. 点检模板 ----------------
CREATE TABLE IF NOT EXISTS ins_tpl (
  id             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  code           VARCHAR(32)  NOT NULL COMMENT '模板编码 TPL-001',
  name           VARCHAR(100) NOT NULL,
  status         VARCHAR(16)  NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/PUBLISHED/ARCHIVED',
  current_ver_id BIGINT       DEFAULT NULL COMMENT '当前发布版本，仅展示用；任务取版本不读它',
  remark         VARCHAR(500) DEFAULT NULL,
  created_by     BIGINT       DEFAULT NULL,
  created_at     DATETIME     DEFAULT NULL,
  updated_by     BIGINT       DEFAULT NULL,
  updated_at     DATETIME     DEFAULT NULL,
  deleted        TINYINT      DEFAULT 0,
  version        INT          DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ins_tpl_code (code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '点检模板';

-- ---------------- 5. 模板版本（发布后只读） ----------------
CREATE TABLE IF NOT EXISTS ins_tpl_ver (
  id             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  tpl_id         BIGINT       NOT NULL,
  ver_no         INT          NOT NULL COMMENT '从 1 递增',
  status         VARCHAR(16)  NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/PUBLISHED/ARCHIVED',
  effective_from DATETIME     DEFAULT NULL COMMENT '生效时间，默认发布后次日 00:00',
  published_by   BIGINT       DEFAULT NULL,
  published_at   DATETIME     DEFAULT NULL,
  change_note    VARCHAR(500) DEFAULT NULL COMMENT '版本说明，发布必填',
  created_by     BIGINT       DEFAULT NULL,
  created_at     DATETIME     DEFAULT NULL,
  updated_by     BIGINT       DEFAULT NULL,
  updated_at     DATETIME     DEFAULT NULL,
  deleted        TINYINT      DEFAULT 0,
  version        INT          DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ins_tpl_ver (tpl_id, ver_no),
  KEY idx_ins_tpl_ver_status (tpl_id, status, effective_from)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '点检模板版本';

-- ---------------- 6. 版本内项目（快照，只增不改） ----------------
CREATE TABLE IF NOT EXISTS ins_tpl_item (
  id             BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  ver_id         BIGINT        NOT NULL COMMENT 'ins_tpl_ver.id',
  src_item_id    BIGINT        DEFAULT NULL COMMENT '来源 ins_item.id，仅追溯',
  item_name      VARCHAR(100)  NOT NULL COMMENT '项目名称快照（项目改名不影响历史模板）',
  item_type      VARCHAR(16)   NOT NULL COMMENT 'CHECK/NUMBER/TEXT/PHOTO/SINGLE/MULTI',
  judge_type     VARCHAR(16)   NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL/RANGE/OPTION/NONE',
  unit           VARCHAR(16)   DEFAULT NULL,
  num_precision  TINYINT       DEFAULT 0,
  min_val        DECIMAL(12,3) DEFAULT NULL,
  max_val        DECIMAL(12,3) DEFAULT NULL,
  options_json   TEXT          COMMENT '[{"v":"A","ok":true}]',
  required       TINYINT       NOT NULL DEFAULT 1,
  photo_required TINYINT       NOT NULL DEFAULT 0,
  ref_image      VARCHAR(500)  DEFAULT NULL,
  group_name     VARCHAR(64)   DEFAULT NULL COMMENT '分组标题，如「电气部分」',
  sort_no        INT           DEFAULT 100,
  created_by     BIGINT        DEFAULT NULL,
  created_at     DATETIME      DEFAULT NULL,
  updated_by     BIGINT        DEFAULT NULL,
  updated_at     DATETIME      DEFAULT NULL,
  deleted        TINYINT       DEFAULT 0,
  version        INT           DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_ins_tpl_item_ver (ver_id, sort_no)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '模板版本内项目（快照）';

-- ---------------- 7. 点检计划 ----------------
CREATE TABLE IF NOT EXISTS ins_plan (
  id                BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  name              VARCHAR(100) NOT NULL,
  target_type       VARCHAR(16)  NOT NULL COMMENT 'ASSET/CATEGORY',
  target_id         BIGINT       NOT NULL COMMENT '设备 id 或分类 id',
  tpl_id            BIGINT       NOT NULL,
  cycle_type        VARCHAR(16)  NOT NULL COMMENT 'DAY/WEEK/HALF_MONTH/MONTH/QUARTER/CUSTOM_DAYS',
  cycle_value       VARCHAR(64)  DEFAULT NULL COMMENT '周几 1,3,5 / 几号 15 / 每N天 3 / 季度 1,4,7,10@10',
  run_times         VARCHAR(64)  NOT NULL DEFAULT '08:00' COMMENT '逗号分隔，序号即 slot',
  window_start      VARCHAR(8)   NOT NULL DEFAULT '08:00',
  window_end        VARCHAR(8)   NOT NULL DEFAULT '10:00',
  cross_day         TINYINT      NOT NULL DEFAULT 0 COMMENT '窗口跨天，任务归班次开始日',
  advance_days      INT          NOT NULL DEFAULT 0 COMMENT '提前生成天数',
  delay_days        INT          NOT NULL DEFAULT 0 COMMENT '允许延后天数，超时判定与补录共用',
  assignee_type     VARCHAR(16)  NOT NULL DEFAULT 'GROUP' COMMENT 'KEEPER/USER/GROUP',
  assignee_id       BIGINT       DEFAULT NULL COMMENT 'USER=用户 / GROUP=分组 / KEEPER 为空',
  fallback_group_id BIGINT       DEFAULT NULL COMMENT 'KEEPER 模式下责任人缺失时的兜底分组',
  skip_weekend      TINYINT      NOT NULL DEFAULT 0,
  skip_holiday      TINYINT      NOT NULL DEFAULT 0 COMMENT 'P1 节假日，本期逻辑恒 false',
  effective_from    DATE         NOT NULL,
  effective_to      DATE         DEFAULT NULL,
  active            TINYINT      NOT NULL DEFAULT 1,
  remark            VARCHAR(500) DEFAULT NULL,
  created_by        BIGINT       DEFAULT NULL,
  created_at        DATETIME     DEFAULT NULL,
  updated_by        BIGINT       DEFAULT NULL,
  updated_at        DATETIME     DEFAULT NULL,
  deleted           TINYINT      DEFAULT 0,
  version           INT          DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_ins_plan_target (target_type, target_id),
  KEY idx_ins_plan_active (active)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '点检计划';

-- ---------------- 8. 点检任务 ----------------
CREATE TABLE IF NOT EXISTS ins_task (
  id                 BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  task_no            VARCHAR(32)  NOT NULL COMMENT 'DJ-yyyyMMdd-0001',
  plan_id            BIGINT       DEFAULT NULL COMMENT '手工任务为空；plan_id 为 NULL 时唯一索引不生效，故手工任务不受 uk_ins_task_slot 约束',
  biz_date           DATE         NOT NULL COMMENT '业务日（跨天班取开始日）',
  slot               INT          NOT NULL DEFAULT 0 COMMENT 'run_times 下标',
  target_type        VARCHAR(16)  NOT NULL DEFAULT 'ASSET',
  target_id          BIGINT       NOT NULL COMMENT '具体设备 id；分类计划展开成多台，故它是幂等键的一部分',
  target_name        VARCHAR(200) DEFAULT NULL COMMENT '设备名快照',
  tpl_ver_id         BIGINT       NOT NULL COMMENT '模板版本写死，模板改版不影响已有任务',
  window_start_at    DATETIME     NOT NULL,
  window_end_at      DATETIME     NOT NULL,
  assignee_type      VARCHAR(16)  DEFAULT NULL,
  assignee_id        BIGINT       DEFAULT NULL,
  assignee_group_id  BIGINT       DEFAULT NULL,
  assignee_name      VARCHAR(64)  DEFAULT NULL,
  status             VARCHAR(16)  NOT NULL DEFAULT 'PENDING'
                     COMMENT 'PENDING/IN_PROGRESS/DONE/TIMEOUT/VOID',
  source             VARCHAR(16)  NOT NULL DEFAULT 'AUTO'
                     COMMENT 'AUTO/MANUAL/SUPPLEMENT/CORRECT',
  correct_of_task_id BIGINT       DEFAULT NULL COMMENT '纠错任务指向被纠正的任务',
  started_at         DATETIME     DEFAULT NULL,
  finished_at        DATETIME     DEFAULT NULL,
  late_flag          TINYINT      NOT NULL DEFAULT 0 COMMENT '1 超出窗口但仍在延后期内完成',
  void_reason        VARCHAR(500) DEFAULT NULL,
  void_by            BIGINT       DEFAULT NULL,
  void_at            DATETIME     DEFAULT NULL,
  created_by         BIGINT       DEFAULT NULL,
  created_at         DATETIME     DEFAULT NULL,
  updated_by         BIGINT       DEFAULT NULL,
  updated_at         DATETIME     DEFAULT NULL,
  deleted            TINYINT      DEFAULT 0,
  version            INT          DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ins_task_no (task_no),
  UNIQUE KEY uk_ins_task_slot (plan_id, biz_date, slot, target_id),
  KEY idx_ins_task_assignee (assignee_id, status, biz_date),
  KEY idx_ins_task_group (assignee_group_id, status, biz_date),
  KEY idx_ins_task_target (target_type, target_id, biz_date),
  KEY idx_ins_task_deadline (status, window_end_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '点检任务';

-- ---------------- 9. 任务操作日志（只增不改） ----------------
CREATE TABLE IF NOT EXISTS ins_task_log (
  id            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  task_id       BIGINT       NOT NULL,
  action        VARCHAR(16)  NOT NULL
                COMMENT 'CREATE/CLAIM/TRANSFER/VOID/START/SUBMIT/TIMEOUT/RELEASE',
  from_status   VARCHAR(16)  DEFAULT NULL,
  to_status     VARCHAR(16)  DEFAULT NULL,
  note          VARCHAR(500) DEFAULT NULL,
  operator_id   BIGINT       DEFAULT NULL,
  operator_name VARCHAR(64)  DEFAULT NULL,
  created_at    DATETIME     DEFAULT NULL COMMENT '即方案里的 at',
  PRIMARY KEY (id),
  KEY idx_ins_task_log_task (task_id, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '点检任务操作日志';

-- ---------------- 10. 点检记录 ----------------
CREATE TABLE IF NOT EXISTS ins_record (
  id               BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  record_no        VARCHAR(32)   NOT NULL COMMENT 'JL-yyyyMMdd-0001',
  task_id          BIGINT        NOT NULL,
  revision         INT           NOT NULL DEFAULT 1 COMMENT '修订号，同任务内递增',
  target_type      VARCHAR(16)   NOT NULL DEFAULT 'ASSET',
  target_id        BIGINT        NOT NULL,
  tpl_ver_id       BIGINT        NOT NULL,
  executor_id      BIGINT        DEFAULT NULL,
  executor_name    VARCHAR(64)   DEFAULT NULL,
  started_at       DATETIME      DEFAULT NULL,
  submitted_at     DATETIME      DEFAULT NULL,
  duration_sec     INT           DEFAULT NULL,
  client_time      DATETIME      DEFAULT NULL COMMENT '客户端提交时间，用于时差标记',
  server_time      DATETIME      DEFAULT NULL,
  result           VARCHAR(16)   NOT NULL COMMENT 'NORMAL/ABNORMAL',
  abnormal_count   INT           NOT NULL DEFAULT 0,
  photo_count      INT           NOT NULL DEFAULT 0,
  offline_flag     TINYINT       NOT NULL DEFAULT 0 COMMENT '1 离线补传',
  time_skew_flag   TINYINT       NOT NULL DEFAULT 0 COMMENT '1 客户端与服务器时差超阈值',
  client_record_id VARCHAR(64)   DEFAULT NULL COMMENT '客户端幂等键，P1 离线队列依赖它',
  latitude         DECIMAL(10,6) DEFAULT NULL,
  longitude        DECIMAL(10,6) DEFAULT NULL,
  accuracy         DECIMAL(10,2) DEFAULT NULL,
  device_info      VARCHAR(200)  DEFAULT NULL,
  superseded       TINYINT       NOT NULL DEFAULT 0 COMMENT '被修订后置 1，报表不算',
  superseded_by    BIGINT        DEFAULT NULL COMMENT '替代它的新记录 id',
  remark           VARCHAR(500)  DEFAULT NULL,
  created_by       BIGINT        DEFAULT NULL,
  created_at       DATETIME      DEFAULT NULL,
  updated_by       BIGINT        DEFAULT NULL,
  updated_at       DATETIME      DEFAULT NULL,
  deleted          TINYINT       DEFAULT 0,
  version          INT           DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ins_record_no (record_no),
  UNIQUE KEY uk_ins_record_rev (task_id, revision),
  UNIQUE KEY uk_ins_record_client (client_record_id),
  KEY idx_ins_record_target (target_type, target_id, submitted_at),
  KEY idx_ins_record_executor (executor_id, submitted_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '点检记录';

-- ---------------- 11. 记录明细 ----------------
CREATE TABLE IF NOT EXISTS ins_record_item (
  id          BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  record_id   BIGINT        NOT NULL COMMENT 'ins_record.id',
  tpl_item_id BIGINT        NOT NULL COMMENT 'ins_tpl_item.id',
  item_name   VARCHAR(100)  NOT NULL COMMENT '名称快照',
  item_type   VARCHAR(16)   NOT NULL,
  value_text  VARCHAR(500)  DEFAULT NULL COMMENT 'CHECK/TEXT 值，CHECK 存 OK/ABNORMAL',
  value_num   DECIMAL(12,3) DEFAULT NULL COMMENT 'NUMBER 值',
  value_json  TEXT          COMMENT 'SINGLE/MULTI 值 ["A","B"]',
  judge       VARCHAR(8)    NOT NULL COMMENT 'OK/NG/NA，服务端判定，客户端传的不落库',
  remark      VARCHAR(500)  DEFAULT NULL COMMENT 'NG 必填说明',
  sort_no     INT           DEFAULT 100,
  created_at  DATETIME      DEFAULT NULL,
  PRIMARY KEY (id),
  KEY idx_ins_ri_record (record_id, sort_no)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '点检记录明细';

-- ---------------- 12. 记录照片 ----------------
CREATE TABLE IF NOT EXISTS ins_record_photo (
  id             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  record_id      BIGINT       NOT NULL COMMENT 'ins_record.id',
  item_id        BIGINT       DEFAULT NULL COMMENT 'ins_record_item.id；为空表示任务级照片',
  file_path      VARCHAR(300) NOT NULL COMMENT '相对路径（attachment-root 下）',
  file_name      VARCHAR(200) DEFAULT NULL COMMENT '原文件名',
  md5            VARCHAR(32)  DEFAULT NULL COMMENT '去重与完整性校验',
  file_size      BIGINT       DEFAULT NULL,
  taken_at       DATETIME     DEFAULT NULL COMMENT '拍摄时间（客户端）',
  watermark_json VARCHAR(500) DEFAULT NULL COMMENT '水印信息（时间/地点/设备）',
  sort_no        INT          DEFAULT 100,
  created_by     BIGINT       DEFAULT NULL,
  created_at     DATETIME     DEFAULT NULL,
  PRIMARY KEY (id),
  KEY idx_ins_rp_record (record_id, sort_no),
  KEY idx_ins_rp_md5 (md5)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '点检记录照片';

-- ---------------- 13. 点检异常单 ----------------
CREATE TABLE IF NOT EXISTS ins_issue (
  id            BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  issue_no      VARCHAR(32)   NOT NULL COMMENT 'YC-yyyyMMdd-0001',
  source        VARCHAR(16)   NOT NULL COMMENT 'RECORD/TIMEOUT/CONSECUTIVE/MANUAL',
  source_id     BIGINT        DEFAULT NULL COMMENT '记录明细 id 等来源主键，与 task_id 组合去重',
  task_id       BIGINT        DEFAULT NULL,
  target_type   VARCHAR(16)   NOT NULL DEFAULT 'ASSET',
  target_id     BIGINT        DEFAULT NULL,
  target_name   VARCHAR(200)  DEFAULT NULL,
  title         VARCHAR(200)  NOT NULL,
  description   VARCHAR(1000) DEFAULT NULL,
  level         VARCHAR(16)   NOT NULL DEFAULT 'MEDIUM' COMMENT 'LOW/MEDIUM/HIGH/URGENT',
  status        VARCHAR(16)   NOT NULL DEFAULT 'OPEN'
                COMMENT 'OPEN/ACK/PROCESSING/RESOLVED/CLOSED/CANCELLED',
  assignee_id   BIGINT        DEFAULT NULL,
  assignee_name VARCHAR(64)   DEFAULT NULL,
  deadline      DATETIME      DEFAULT NULL,
  ack_at        DATETIME      DEFAULT NULL,
  resolved_at   DATETIME      DEFAULT NULL,
  closed_at     DATETIME      DEFAULT NULL,
  close_note    VARCHAR(1000) DEFAULT NULL,
  escalated_at  DATETIME      DEFAULT NULL COMMENT 'P1 升级通知打标，P0 只打标不发',
  created_by    BIGINT        DEFAULT NULL,
  created_at    DATETIME      DEFAULT NULL,
  updated_by    BIGINT        DEFAULT NULL,
  updated_at    DATETIME      DEFAULT NULL,
  deleted       TINYINT       DEFAULT 0,
  version       INT           DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ins_issue_no (issue_no),
  KEY idx_ins_issue_status (status, level, deadline),
  KEY idx_ins_issue_target (target_type, target_id, created_at),
  KEY idx_ins_issue_dedup (task_id, source, source_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '点检异常单';

-- ---------------- 14. 异常处理日志（只增不改） ----------------
CREATE TABLE IF NOT EXISTS ins_issue_log (
  id            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  issue_id      BIGINT       NOT NULL,
  action        VARCHAR(16)  NOT NULL COMMENT 'ACK/START/RESOLVE/CLOSE/REJECT/CANCEL',
  from_status   VARCHAR(16)  DEFAULT NULL,
  to_status     VARCHAR(16)  DEFAULT NULL,
  note          VARCHAR(1000) DEFAULT NULL,
  operator_id   BIGINT       DEFAULT NULL,
  operator_name VARCHAR(64)  DEFAULT NULL,
  created_at    DATETIME     DEFAULT NULL COMMENT '即方案里的 at',
  PRIMARY KEY (id),
  KEY idx_ins_issue_log (issue_id, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '点检异常处理日志';

-- ============================================================
-- 存量表：eqp_asset 补责任人 id 与二维码版本
-- 为什么不用 ALTER ... IF NOT EXISTS：MariaDB / MySQL 都不支持 ADD COLUMN IF NOT EXISTS，
-- 重复执行会直接报错中断升级，所以查 information_schema 后动态执行（同 13-supplier.sql）。
-- ============================================================

DROP PROCEDURE IF EXISTS pm_add_eqp_asset_keeper_id;
DELIMITER $$
CREATE PROCEDURE pm_add_eqp_asset_keeper_id()
BEGIN
  IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                 WHERE TABLE_SCHEMA = DATABASE()
                   AND TABLE_NAME = 'eqp_asset'
                   AND COLUMN_NAME = 'keeper_id') THEN
    ALTER TABLE eqp_asset
      ADD COLUMN keeper_id BIGINT DEFAULT NULL COMMENT '责任人用户 id，点检派单用';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                 WHERE TABLE_SCHEMA = DATABASE()
                   AND TABLE_NAME = 'eqp_asset'
                   AND COLUMN_NAME = 'qr_ver') THEN
    ALTER TABLE eqp_asset
      ADD COLUMN qr_ver INT NOT NULL DEFAULT 1 COMMENT '二维码版本，+1 即旧码失效';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM information_schema.STATISTICS
                 WHERE TABLE_SCHEMA = DATABASE()
                   AND TABLE_NAME = 'eqp_asset'
                   AND INDEX_NAME = 'idx_eqp_asset_keeper') THEN
    ALTER TABLE eqp_asset ADD INDEX idx_eqp_asset_keeper (keeper_id);
  END IF;
END$$
DELIMITER ;
CALL pm_add_eqp_asset_keeper_id();
DROP PROCEDURE IF EXISTS pm_add_eqp_asset_keeper_id;

-- ---------------- keeper_id 回填（口径 D-A） ----------------
-- 只回填「姓名在 sys_user 里唯一匹配」的行；同名、查不到的一律留空。
-- 不在 SQL 里猜：猜错等于把点检责任派给错的人，比留空更危险。
-- 留空的行由业务在设备台账页人工指定（一次保存即写入，之后本脚本不会再覆盖）。
UPDATE eqp_asset a
   SET a.keeper_id = (
         SELECT u.id FROM sys_user u
          WHERE u.real_name = a.keeper AND u.deleted = 0 AND u.status = 1
          LIMIT 1)
 WHERE a.keeper_id IS NULL
   AND a.keeper IS NOT NULL AND a.keeper <> ''
   AND (SELECT COUNT(*) FROM sys_user u
         WHERE u.real_name = a.keeper AND u.deleted = 0 AND u.status = 1) = 1;

-- 待核清单（不落库）：上线前人工跑一遍，把结果交业务确认后逐个指定。
-- SELECT id, eqp_no, name, keeper FROM eqp_asset
--  WHERE keeper IS NOT NULL AND keeper <> '' AND keeper_id IS NULL;

-- ---------------- 幂等键补 target_id（S3 修正） ----------------
-- 原 uk_ins_task_slot(plan_id, biz_date, slot) 只够支撑「一条计划一台设备」。
-- 分类计划在生成时会展开成多台设备，同一天同一 slot 有多条任务，3 列唯一键必然撞车。
-- 幂等键补上 target_id 才是「同计划 + 同业务日 + 同班次 + 同设备唯一」。
-- 手工任务 plan_id 为 NULL，唯一索引对 NULL 不生效，因此不受影响（与原来一致）。
-- 建表语句已是 4 列；这里只处理「已经跑过旧版脚本」的库。
DROP PROCEDURE IF EXISTS pm_fix_ins_task_slot_uk;
DELIMITER $$
CREATE PROCEDURE pm_fix_ins_task_slot_uk()
BEGIN
  DECLARE col_cnt INT DEFAULT 0;
  SELECT COUNT(*) INTO col_cnt
    FROM information_schema.STATISTICS
   WHERE TABLE_SCHEMA = DATABASE()
     AND TABLE_NAME = 'ins_task'
     AND INDEX_NAME = 'uk_ins_task_slot';
  IF col_cnt = 3 THEN
    ALTER TABLE ins_task DROP INDEX uk_ins_task_slot;
    ALTER TABLE ins_task ADD UNIQUE KEY uk_ins_task_slot (plan_id, biz_date, slot, target_id);
  END IF;
END$$
DELIMITER ;
CALL pm_fix_ins_task_slot_uk();
DROP PROCEDURE IF EXISTS pm_fix_ins_task_slot_uk;
