-- =====================================================================
-- 综合设施管理（IFM） · 生产库建库脚本（MySQL 8.x）
-- 执行：mysql -uroot -p < 01-schema-mysql.sql
-- 约定：单库；表前缀分模块 sys_ / mnt_ / trn_ / ctr_ / prj_ / sch_ / doc_
--       公共字段 id / created_by / created_at / updated_by / updated_at / deleted / version
--
-- ⚠️ 工程任务（tsk_）本文件已含；仓库管理（inv_）在 11-inventory.sql 里，
--    建库后要补跑：mysql -uroot -p pm_portal < 11-inventory.sql
--    12-task.sql 与本文的 tsk_ 定义重复，跑一遍也无害（全是 IF NOT EXISTS）。
--    点检（ins_）已并入本文件（14 张表 + eqp_asset 两列）；装库后按
--    sql/migrations.conf 再跑一遍 14-inspection.sql 也无害（全 IF NOT EXISTS）。
-- =====================================================================

CREATE DATABASE IF NOT EXISTS pm_portal DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE pm_portal;

-- ---------------------------------------------------------------- 系统 sys_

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

CREATE TABLE IF NOT EXISTS sys_user (
  id              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  username        VARCHAR(64)  NOT NULL COMMENT '登录账号',
  password_hash   VARCHAR(100) NOT NULL COMMENT 'BCrypt 密码哈希',
  real_name       VARCHAR(64)  DEFAULT NULL COMMENT '姓名',
  post            VARCHAR(64)  DEFAULT NULL COMMENT '岗位',
  phone           VARCHAR(32)  DEFAULT NULL COMMENT '联系电话',
  dept_id         BIGINT       DEFAULT NULL COMMENT '所属部门',
  status          TINYINT      DEFAULT 1 COMMENT '1 启用 0 停用',
  must_change_pwd TINYINT      DEFAULT 0 COMMENT '首次登录强制改密',
  last_login_at   DATETIME     DEFAULT NULL COMMENT '最后登录时间',
  created_by      BIGINT       DEFAULT NULL,
  created_at      DATETIME     DEFAULT NULL,
  updated_by      BIGINT       DEFAULT NULL,
  updated_at      DATETIME     DEFAULT NULL,
  deleted         TINYINT      DEFAULT 0 COMMENT '软删除标记',
  version         INT          DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (id),
  UNIQUE KEY uk_sys_user_username (username)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '系统用户';

CREATE TABLE IF NOT EXISTS sys_role (
  id         BIGINT      NOT NULL AUTO_INCREMENT,
  code       VARCHAR(32) NOT NULL COMMENT '角色编码',
  name       VARCHAR(64) NOT NULL COMMENT '角色名称',
  remark     VARCHAR(255) DEFAULT NULL,
  data_scope VARCHAR(16)  DEFAULT 'ALL' COMMENT '数据范围 ALL/DEPT/SELF',
  created_by BIGINT      DEFAULT NULL,
  created_at DATETIME    DEFAULT NULL,
  updated_by BIGINT      DEFAULT NULL,
  updated_at DATETIME    DEFAULT NULL,
  deleted    TINYINT     DEFAULT 0,
  version    INT         DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_sys_role_code (code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '角色';

CREATE TABLE IF NOT EXISTS sys_user_role (
  id      BIGINT NOT NULL AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  role_id BIGINT NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_sys_user_role (user_id, role_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '用户角色关联';

CREATE TABLE IF NOT EXISTS sys_permission (
  id          BIGINT      NOT NULL AUTO_INCREMENT,
  role_id     BIGINT      NOT NULL,
  module_code VARCHAR(32) NOT NULL COMMENT '模块编码：maintenance/training/... 或 *',
  action      VARCHAR(32) NOT NULL COMMENT 'view/manage/import/export/audit 或 *',
  PRIMARY KEY (id),
  UNIQUE KEY uk_sys_permission (role_id, module_code, action)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '功能权限';

CREATE TABLE IF NOT EXISTS sys_dict (
  id         BIGINT      NOT NULL AUTO_INCREMENT,
  dict_type  VARCHAR(64) NOT NULL COMMENT '字典类型，如 mnt_category',
  dict_code  VARCHAR(64) NOT NULL COMMENT '字典编码',
  dict_label VARCHAR(64) NOT NULL COMMENT '显示名称',
  sort       INT         DEFAULT 0,
  created_by BIGINT      DEFAULT NULL,
  created_at DATETIME    DEFAULT NULL,
  updated_by BIGINT      DEFAULT NULL,
  updated_at DATETIME    DEFAULT NULL,
  deleted    TINYINT     DEFAULT 0,
  version    INT         DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_sys_dict (dict_type, dict_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '数据字典';

CREATE TABLE IF NOT EXISTS sys_audit_log (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  user_id     BIGINT       DEFAULT NULL,
  user_name   VARCHAR(64)  DEFAULT NULL,
  module      VARCHAR(32)  DEFAULT NULL COMMENT '模块编码',
  action      VARCHAR(64)  DEFAULT NULL COMMENT '动作，失败追加 [FAILED]',
  target_type VARCHAR(64)  DEFAULT NULL COMMENT '对象类型',
  target_id   BIGINT       DEFAULT NULL,
  before_json TEXT         COMMENT '变更前实体快照',
  after_json  TEXT         COMMENT '本次请求/变更后快照',
  ip          VARCHAR(64)  DEFAULT NULL,
  created_at  DATETIME     DEFAULT NULL,
  PRIMARY KEY (id),
  KEY idx_audit_module (module),
  KEY idx_audit_created (created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '审计日志（只增不删）';

CREATE TABLE IF NOT EXISTS sys_manage_pwd (
  id            BIGINT       NOT NULL COMMENT '固定为 1',
  password_hash VARCHAR(100) NOT NULL COMMENT '管理密码 BCrypt 哈希',
  fail_count    INT          DEFAULT 0 COMMENT '连续错误次数',
  lock_until    DATETIME     DEFAULT NULL COMMENT '锁定截止时间',
  updated_at    DATETIME     DEFAULT NULL,
  PRIMARY KEY (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '全局管理密码（单行）';

CREATE TABLE IF NOT EXISTS sys_archive_record (
  id           BIGINT       NOT NULL AUTO_INCREMENT,
  module       VARCHAR(32)  NOT NULL COMMENT '模块编码',
  object_type  VARCHAR(64)  DEFAULT NULL COMMENT '归档对象类型，如 annual_plan',
  object_id    BIGINT       DEFAULT NULL,
  version_no   INT          DEFAULT 1,
  file_name    VARCHAR(255) NOT NULL COMMENT '模块名称_文件名称_YYYYMMDD_流水号.扩展名',
  file_path    VARCHAR(500) NOT NULL COMMENT '相对 archive-root',
  md5          VARCHAR(64)  DEFAULT NULL,
  size         BIGINT       DEFAULT NULL,
  trigger_type VARCHAR(32)  DEFAULT NULL COMMENT 'publish/close/confirm/manual',
  created_by   BIGINT       DEFAULT NULL,
  created_at   DATETIME     DEFAULT NULL,
  updated_by   BIGINT       DEFAULT NULL,
  updated_at   DATETIME     DEFAULT NULL,
  deleted      TINYINT      DEFAULT 0,
  version      INT          DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_archive_obj (module, object_type, object_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '版本归档台账';

CREATE TABLE IF NOT EXISTS sys_seq (
  id       BIGINT       NOT NULL AUTO_INCREMENT,
  seq_key  VARCHAR(128) NOT NULL COMMENT '序列键，如 archive:维保管理',
  seq_date DATE         NOT NULL COMMENT '归零日期',
  cur_val  BIGINT       NOT NULL COMMENT '当前值',
  PRIMARY KEY (id),
  UNIQUE KEY uk_sys_seq (seq_key)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '业务流水号（行锁取号，跨日重置）';

CREATE TABLE IF NOT EXISTS sys_job_log (
  id           BIGINT        NOT NULL AUTO_INCREMENT,
  job_name     VARCHAR(128)  DEFAULT NULL,
  trigger_type VARCHAR(32)   DEFAULT NULL COMMENT 'cron/startup/manual',
  status       VARCHAR(16)   DEFAULT NULL COMMENT 'RUNNING/SUCCESS/FAILED',
  message      VARCHAR(4000) DEFAULT NULL COMMENT '含跳过原因',
  started_at   DATETIME      DEFAULT NULL,
  finished_at  DATETIME      DEFAULT NULL,
  PRIMARY KEY (id),
  KEY idx_job_log_name (job_name)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '定时任务日志';

CREATE TABLE IF NOT EXISTS sys_job_lock (
  id           BIGINT       NOT NULL AUTO_INCREMENT,
  job_name     VARCHAR(128) NOT NULL,
  locked_until DATETIME     DEFAULT NULL,
  locked_by    VARCHAR(64)  DEFAULT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_sys_job_lock (job_name)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '数据库任务锁';

CREATE TABLE IF NOT EXISTS sys_maintenance_mode (
  id         BIGINT       NOT NULL COMMENT '固定为 1',
  enabled    TINYINT      DEFAULT 0,
  reason     VARCHAR(255) DEFAULT NULL,
  started_at DATETIME     DEFAULT NULL,
  PRIMARY KEY (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '维护模式（一键恢复期间使用）';

-- ---------------------------------------------------------------- 维保 mnt_

CREATE TABLE IF NOT EXISTS mnt_item (
  id             BIGINT        NOT NULL AUTO_INCREMENT,
  name           VARCHAR(200)  NOT NULL COMMENT '维保名称',
  system         VARCHAR(32)   NOT NULL COMMENT '所属系统 HVAC/PLUMBING/ELECTRIC/FIRE/ELEVATOR/WEAK_CURRENT/BUILDING/GAS/KITCHEN/SPECIAL/OTHER',
  mode           VARCHAR(16)   NOT NULL COMMENT '执行方式 SELF 自维保 / OUT 委外维保',
  cycle          VARCHAR(16)   NOT NULL COMMENT '周期 HALF/MONTH/QUARTER/HALF_YEAR/YEAR',
  content        VARCHAR(2000) DEFAULT NULL COMMENT '维保内容描述',
  owner          VARCHAR(64)   DEFAULT NULL COMMENT '执行责任方（班组/人）',
  vendor         VARCHAR(100)  DEFAULT NULL COMMENT '维保单位',
  contract_no    VARCHAR(64)   DEFAULT NULL COMMENT '合同编号',
  contract_start DATE          DEFAULT NULL,
  contract_end   DATE          DEFAULT NULL COMMENT '合同到期，用于到期提醒',
  start_month    INT           DEFAULT 1 COMMENT '起始月 1-12，排程推算输入',
  anchor_day     INT           DEFAULT 12 COMMENT '每月基准日 1-28，排程推算输入',
  eqp_id         BIGINT        DEFAULT NULL COMMENT '关联设备 eqp_asset.id，可空',
  active         TINYINT       DEFAULT 1 COMMENT '1 启用 / 0 停用',
  remark         VARCHAR(500)  DEFAULT NULL,
  created_by     BIGINT        DEFAULT NULL,
  created_at     DATETIME      DEFAULT NULL,
  updated_by     BIGINT        DEFAULT NULL,
  updated_at     DATETIME      DEFAULT NULL,
  deleted        TINYINT       DEFAULT 0,
  version        INT           DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_mnt_item_name (name),
  KEY idx_item_system (system),
  KEY idx_item_active (active)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '维保项目库';

CREATE TABLE IF NOT EXISTS mnt_work (
  id         BIGINT       NOT NULL AUTO_INCREMENT,
  year       INT          NOT NULL COMMENT '计划年度',
  item_id    BIGINT       NOT NULL COMMENT 'mnt_item.id',
  month      INT          NOT NULL COMMENT '1-12',
  seq        INT          NOT NULL DEFAULT 1 COMMENT '同月第几次',
  half       VARCHAR(8)   DEFAULT '' COMMENT '上/中/下，单次为空',
  cycle_code VARCHAR(16)  NOT NULL COMMENT '该次作业的周期代码，可单格改写',
  plan_date  DATE         NOT NULL COMMENT '计划日期',
  status     VARCHAR(16)  DEFAULT 'PENDING' COMMENT 'PENDING/DONE/DELAY/CANCEL',
  done_date  DATE         DEFAULT NULL,
  inspector  VARCHAR(64)  DEFAULT NULL COMMENT '维保人',
  inspector_id BIGINT     DEFAULT NULL COMMENT '维保人 sys_user.id；手填外部人员为空',
  work_order VARCHAR(64)  DEFAULT NULL COMMENT '工单号',
  note       VARCHAR(1000) DEFAULT NULL,
  created_by BIGINT       DEFAULT NULL,
  created_at DATETIME     DEFAULT NULL,
  updated_by BIGINT       DEFAULT NULL,
  updated_at DATETIME     DEFAULT NULL,
  deleted    TINYINT      DEFAULT 0,
  version    INT          DEFAULT 0,
  PRIMARY KEY (id),
  -- 幂等键：同一项目同月第 N 次。重排时同槽位就地 UPDATE，登记状态与附件不丢
  UNIQUE KEY uk_mnt_work_slot (year, item_id, month, seq),
  KEY idx_work_ym (year, month),
  KEY idx_work_yi (year, item_id),
  KEY idx_work_status (status),
  KEY idx_work_date (plan_date)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '维保作业（一条=一次）';

CREATE TABLE IF NOT EXISTS mnt_work_attach (
  id         BIGINT       NOT NULL AUTO_INCREMENT,
  work_id    BIGINT       NOT NULL,
  item_id    BIGINT       DEFAULT NULL,
  file_name  VARCHAR(255) NOT NULL COMMENT '原始文件名',
  file_path  VARCHAR(500) NOT NULL COMMENT '相对 attachment-root',
  file_type  VARCHAR(32)  DEFAULT NULL,
  file_size  BIGINT       DEFAULT NULL,
  md5        VARCHAR(64)  DEFAULT NULL COMMENT '预览缓存键',
  kind       VARCHAR(16)  DEFAULT 'photo' COMMENT 'photo/report/other',
  created_by BIGINT       DEFAULT NULL,
  created_at DATETIME     DEFAULT NULL,
  updated_by BIGINT       DEFAULT NULL,
  updated_at DATETIME     DEFAULT NULL,
  deleted    TINYINT      DEFAULT 0,
  version    INT          DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_attach_work (work_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '作业附件';

CREATE TABLE IF NOT EXISTS mnt_work_log (
  id            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  work_id       BIGINT       NOT NULL COMMENT 'mnt_work.id',
  action        VARCHAR(16)  NOT NULL COMMENT 'COMPLETE/DELAY/UNDO/SAVE/CANCEL',
  from_status   VARCHAR(16)  DEFAULT NULL,
  to_status     VARCHAR(16)  DEFAULT NULL,
  note          VARCHAR(500) DEFAULT NULL,
  operator_id   BIGINT       DEFAULT NULL,
  operator_name VARCHAR(64)  DEFAULT NULL,
  created_at    DATETIME     DEFAULT NULL,
  PRIMARY KEY (id),
  KEY idx_work_log_work (work_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '维保作业操作日志（只增不改）';

-- ---------------------------------------------------------------- 培训 trn_

CREATE TABLE IF NOT EXISTS trn_plan (
  id           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  plan_no      VARCHAR(32)  NOT NULL COMMENT '培训编号 TRN-2026-001，年度内唯一',
  year         INT          NOT NULL COMMENT '计划年度',
  topic        VARCHAR(200) NOT NULL COMMENT '培训主题',
  content      VARCHAR(2000) DEFAULT NULL COMMENT '培训内容',
  trainer      VARCHAR(64)  DEFAULT NULL COMMENT '讲师',
  target       VARCHAR(200) DEFAULT NULL COMMENT '培训对象',
  plan_month   INT          DEFAULT 1 COMMENT '计划起始月 1-12',
  months       VARCHAR(64) DEFAULT NULL COMMENT '培训月份，逗号分隔如 3,9；排期以它为准',
  cycle        VARCHAR(16)  DEFAULT 'YEAR' COMMENT '培训周期 MONTH 月度 / QUARTER 季度 / HALF 半年 / YEAR 年度',
  hours        DECIMAL(5,1) DEFAULT 1.0 COMMENT '计划课时',
  form         VARCHAR(16)  DEFAULT 'CENTER' COMMENT 'CENTER 集中授课 / ONSITE 现场实操 / ONLINE 线上学习',
  status       VARCHAR(16)  DEFAULT 'DRAFT' COMMENT 'DRAFT 草稿 / PUBLISHED 已发布 / CLOSED 已关闭',
  published_at DATETIME     DEFAULT NULL COMMENT '发布时间',
  published_by BIGINT       DEFAULT NULL COMMENT '发布人',
  remark       VARCHAR(500) DEFAULT NULL COMMENT '备注',
  created_by   BIGINT       DEFAULT NULL,
  created_at   DATETIME     DEFAULT NULL,
  updated_by   BIGINT       DEFAULT NULL,
  updated_at   DATETIME     DEFAULT NULL,
  deleted      TINYINT      DEFAULT 0 COMMENT '软删除标记',
  version      INT          DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (id),
  UNIQUE KEY uk_trn_plan_no (plan_no),
  KEY idx_trn_plan_year (year),
  KEY idx_trn_plan_month (year, plan_month),
  KEY idx_trn_plan_status (status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '年度培训计划';

CREATE TABLE IF NOT EXISTS trn_record (
  id             BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  plan_id        BIGINT        NOT NULL COMMENT '所属计划',
  actual_date    DATE          NOT NULL COMMENT '实际执行日期',
  attendee_json  TEXT          COMMENT '参训人员 JSON：[{name,dept,signed}]',
  attendee_count INT           DEFAULT 0 COMMENT '参训人数',
  summary        VARCHAR(2000) DEFAULT NULL COMMENT '培训小结',
  created_by     BIGINT        DEFAULT NULL,
  created_at     DATETIME      DEFAULT NULL,
  updated_by     BIGINT        DEFAULT NULL,
  updated_at     DATETIME      DEFAULT NULL,
  deleted        TINYINT       DEFAULT 0,
  version        INT           DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_trn_record_plan (plan_id),
  KEY idx_trn_record_date (actual_date)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '培训实施记录（一个计划可多条）';

-- 培训计划逐月状态（矩阵三色）。靠物理删除维护 UNIQUE (plan_id, month)，
-- 软删的行会一直占着唯一键，业务代码不要对它做逻辑删除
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

CREATE TABLE IF NOT EXISTS trn_attach (
  id         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  owner_type VARCHAR(16)  NOT NULL DEFAULT 'PLAN' COMMENT 'PLAN 计划课件 / RECORD 记录材料',
  owner_id   BIGINT       NOT NULL COMMENT '归属 id（计划 id 或记录 id）',
  plan_id    BIGINT       DEFAULT NULL COMMENT '所属计划，冗余便于一次取全部材料',
  kind       VARCHAR(16)  DEFAULT 'other' COMMENT 'material 课件 / sign 签到表 / photo 照片 / other 其他',
  file_name  VARCHAR(255) NOT NULL COMMENT '原始文件名',
  file_path  VARCHAR(500) NOT NULL COMMENT '相对存储路径',
  file_type  VARCHAR(32)  DEFAULT NULL COMMENT '扩展名',
  file_size  BIGINT       DEFAULT NULL COMMENT '字节数',
  md5        VARCHAR(64)  DEFAULT NULL COMMENT 'MD5，预览缓存键与去重依据',
  created_by BIGINT       DEFAULT NULL,
  created_at DATETIME     DEFAULT NULL,
  updated_by BIGINT       DEFAULT NULL,
  updated_at DATETIME     DEFAULT NULL,
  deleted    TINYINT      DEFAULT 0,
  version    INT          DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_trn_attach_owner (owner_type, owner_id),
  KEY idx_trn_attach_plan (plan_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '培训材料（课件/签到表/照片）';


CREATE TABLE IF NOT EXISTS sch_post (
  id             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  name           VARCHAR(64)  NOT NULL COMMENT '岗位名称',
  required_count INT          DEFAULT 1 COMMENT '编制人数（仅参考，实际按 sch_demand）',
  schedulable    TINYINT      DEFAULT 1 COMMENT '1 参与排班 / 0 不参与',
  rule_type      VARCHAR(16)  DEFAULT 'MONTH_REST' COMMENT 'CYCLE 上X休Y / MONTH_REST 月休N天 / WEEKEND 固定星期休',
  cycle_work     INT          DEFAULT 5 COMMENT 'CYCLE：连上几天',
  cycle_rest     INT          DEFAULT 2 COMMENT 'CYCLE：再休几天',
  month_rest     INT          DEFAULT 4 COMMENT 'MONTH_REST：每月休几天',
  rest_weekdays  VARCHAR(16)  DEFAULT '6,7' COMMENT 'WEEKEND：休息星期，1=周一…7=周日',
  sort_no        INT          DEFAULT 0,
  active         TINYINT      DEFAULT 1,
  remark         VARCHAR(500) DEFAULT NULL,
  created_by     BIGINT       DEFAULT NULL,
  created_at     DATETIME     DEFAULT NULL,
  updated_by     BIGINT       DEFAULT NULL,
  updated_at     DATETIME     DEFAULT NULL,
  deleted        TINYINT      DEFAULT 0,
  version        INT          DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_sch_post_name (name)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '排班岗位';

CREATE TABLE IF NOT EXISTS sch_staff (
  id             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  name           VARCHAR(64)  NOT NULL COMMENT '姓名',
  post_id        BIGINT       NOT NULL COMMENT '所属岗位',
  phone          VARCHAR(32)  DEFAULT NULL,
  skills         VARCHAR(200) DEFAULT NULL COMMENT '技能，逗号分隔',
  available_time VARCHAR(200) DEFAULT NULL COMMENT '可排时间说明，如 08:00-18:00',
  leave_dates    VARCHAR(2000) DEFAULT NULL COMMENT '请假日期，逗号分隔 yyyy-MM-dd',
  sort_no        INT          DEFAULT 0,
  active         TINYINT      DEFAULT 1,
  remark         VARCHAR(500) DEFAULT NULL,
  created_by     BIGINT       DEFAULT NULL,
  created_at     DATETIME     DEFAULT NULL,
  updated_by     BIGINT       DEFAULT NULL,
  updated_at     DATETIME     DEFAULT NULL,
  deleted        TINYINT      DEFAULT 0,
  version        INT          DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_sch_staff_post (post_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '排班人员';

CREATE TABLE IF NOT EXISTS sch_shift (
  id             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  name           VARCHAR(32)  NOT NULL COMMENT '班次名称',
  short_name     VARCHAR(8)   DEFAULT NULL COMMENT '格内简写，如 白/夜',
  start_time     VARCHAR(8)   DEFAULT NULL COMMENT '开始 HH:mm',
  end_time       VARCHAR(8)   DEFAULT NULL COMMENT '结束 HH:mm',
  cross_day      TINYINT      DEFAULT 0 COMMENT '是否跨天',
  color          VARCHAR(16)  DEFAULT NULL COMMENT '格内色值',
  required_count INT          DEFAULT 1 COMMENT '每班需求人数',
  sort_no        INT          DEFAULT 0,
  active         TINYINT      DEFAULT 1,
  remark         VARCHAR(500) DEFAULT NULL,
  created_by     BIGINT       DEFAULT NULL,
  created_at     DATETIME     DEFAULT NULL,
  updated_by     BIGINT       DEFAULT NULL,
  updated_at     DATETIME     DEFAULT NULL,
  deleted        TINYINT      DEFAULT 0,
  version        INT          DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_sch_shift_name (name)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '班次';

CREATE TABLE IF NOT EXISTS sch_schedule (
  id         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  year       INT          NOT NULL COMMENT '年度',
  month      INT          NOT NULL COMMENT '月份',
  day        INT          NOT NULL COMMENT '日',
  staff_id   BIGINT       NOT NULL COMMENT '人员',
  post_id    BIGINT       DEFAULT NULL COMMENT '岗位（冗余，便于按岗位统计）',
  shift_id   BIGINT       NOT NULL COMMENT '班次',
  status         VARCHAR(8)   DEFAULT 'WORK' COMMENT 'WORK / REST / LEAVE',
  source         VARCHAR(8)   DEFAULT 'AUTO' COMMENT 'AUTO 自动生成 / MANUAL 手工调整',
  substitute_for BIGINT       DEFAULT NULL COMMENT '替岗：被替人 staff_id，空表示正常出勤',
  is_substitute  TINYINT      DEFAULT 0 COMMENT '1 替岗 / 0 正常',
  remark     VARCHAR(255) DEFAULT NULL,
  created_by BIGINT       DEFAULT NULL,
  created_at DATETIME     DEFAULT NULL,
  updated_by BIGINT       DEFAULT NULL,
  updated_at DATETIME     DEFAULT NULL,
  deleted    TINYINT      DEFAULT 0,
  version    INT          DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_sch_schedule (year, month, day, staff_id),
  KEY idx_sch_schedule_ym (year, month),
  KEY idx_sch_schedule_staff (staff_id, year, month)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '排班明细（一天一人一条）';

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

CREATE TABLE IF NOT EXISTS sch_version (
  id             BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  year           INT           NOT NULL,
  month          INT           NOT NULL,
  version_no     INT           NOT NULL COMMENT '月份内递增',
  action         VARCHAR(16)   DEFAULT 'SAVE' COMMENT 'SAVE / CONFIRM / ROLLBACK',
  cell_count     INT           DEFAULT 0 COMMENT '快照内排班格数',
  change_summary VARCHAR(1000) DEFAULT NULL COMMENT '变更摘要',
  snapshot_json  TEXT          COMMENT '快照 [{staffId,staffName,day,shiftId,shiftName}]',
  created_by     BIGINT        DEFAULT NULL,
  created_at     DATETIME      DEFAULT NULL,
  updated_by     BIGINT        DEFAULT NULL,
  updated_at     DATETIME      DEFAULT NULL,
  deleted        TINYINT       DEFAULT 0,
  version        INT           DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_sch_version (year, month, version_no),
  KEY idx_sch_version_ym (year, month)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '排班版本快照';

-- ============================================================ 合同管理 ctr_
-- 合同台账：合同号唯一。status 存 ACTIVE/EXPIRED/TERMINATED；
-- 展示状态按 effective_end 与今天实时计算，刷新接口（refresh-status）负责批量落库。
CREATE TABLE IF NOT EXISTS ctr_contract (
  id               BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  contract_no      VARCHAR(64)   NOT NULL COMMENT '合同编号，唯一',
  name             VARCHAR(200)  NOT NULL COMMENT '合同名称',
  party_b          VARCHAR(200)  DEFAULT NULL COMMENT '乙方（服务/施工单位）',
  supplier_id      BIGINT        DEFAULT NULL COMMENT 'sup_supplier.id（可空，兼容历史合同）',
  contract_type    VARCHAR(16)   DEFAULT 'SERVICE' COMMENT '类型：SERVICE 服务 / ENGINEERING 工程 / PURCHASE 采购',
  sign_date        DATE          DEFAULT NULL COMMENT '签订日期',
  effective_start  DATE          DEFAULT NULL COMMENT '生效日期',
  effective_end    DATE          DEFAULT NULL COMMENT '到期日期',
  amount           DECIMAL(14,2) DEFAULT 0 COMMENT '合同金额（元）',
  pay_method       VARCHAR(32)   DEFAULT NULL COMMENT '付款方式',
  contact          VARCHAR(64)   DEFAULT NULL COMMENT '乙方联系人',
  phone            VARCHAR(32)   DEFAULT NULL COMMENT '联系电话',
  file_path        VARCHAR(500)  DEFAULT NULL COMMENT '扫描件相对路径',
  file_name        VARCHAR(255)  DEFAULT NULL COMMENT '扫描件原始文件名',
  status           VARCHAR(16)   DEFAULT 'ACTIVE' COMMENT 'ACTIVE 生效中 / EXPIRED 已到期 / TERMINATED 已终止',
  terminate_date   DATE          DEFAULT NULL COMMENT '终止日期',
  terminate_reason VARCHAR(500)  DEFAULT NULL COMMENT '终止原因',
  remark           VARCHAR(500)  DEFAULT NULL COMMENT '备注',
  created_by BIGINT DEFAULT NULL,
  created_at DATETIME DEFAULT NULL,
  updated_by BIGINT DEFAULT NULL,
  updated_at DATETIME DEFAULT NULL,
  deleted    TINYINT DEFAULT 0,
  version    INT DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ctr_contract_no (contract_no),
  KEY idx_ctr_contract_status (status),
  KEY idx_ctr_contract_end (effective_end),
  KEY idx_ctr_contract_type (contract_type),
  KEY idx_ctr_sup (supplier_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '合同台账';

-- 合同 ↔ 维保项目（委外维保）。一个项目同一时间只允许一份有效合同，由 Service 校验
CREATE TABLE IF NOT EXISTS ctr_item_rel (
  id          BIGINT NOT NULL AUTO_INCREMENT,
  contract_id BIGINT NOT NULL COMMENT '合同',
  item_id     BIGINT NOT NULL COMMENT '维保项目 mnt_item.id',
  created_by BIGINT DEFAULT NULL,
  created_at DATETIME DEFAULT NULL,
  updated_by BIGINT DEFAULT NULL,
  updated_at DATETIME DEFAULT NULL,
  deleted    TINYINT DEFAULT 0,
  version    INT DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_ctr_item_rel (contract_id, item_id),
  KEY idx_ctr_item_rel_item (item_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '合同与维保项目关联';

-- 种子数据（角色/管理员/权限/字典/管理密码）由应用启动时 DataSeeder 幂等写入，
-- 默认账号 admin / Admin@123，默认管理密码 Manage@123，上线后请立即修改。

-- ---------------------------------------------------------------- 工程施工

-- 工程台账。progress 是冗余的「当前进度」，由最近一次 prj_progress 回写；
-- 状态 PLANNING 规划中 / BIDDING 招标中 / PREPARING 准备中 / DOING 施工中 / DONE 已完工 / ACCEPTED 已验收，
-- 终态 DONE+ACCEPTED；逾期由 plan_end_date 与 today 实时算，不落库（旧 PAUSED 已取消，见 04-*.sql）
CREATE TABLE IF NOT EXISTS prj_project (
  id               BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  project_no       VARCHAR(64)   NOT NULL COMMENT '工程编号，唯一',
  name             VARCHAR(200)  NOT NULL COMMENT '工程名称',
  project_type     VARCHAR(16)   DEFAULT 'RENOVATE' COMMENT '类型：RENOVATE 改造 / REPAIR 维修 / NEWBUILD 新建 / SUPPORT 配套',
  contractor       VARCHAR(200)  DEFAULT NULL COMMENT '施工单位',
  owner            VARCHAR(64)   DEFAULT NULL COMMENT '项目负责人',
  owner_phone      VARCHAR(32)   DEFAULT NULL COMMENT '负责人电话',
  amount           DECIMAL(14,2) DEFAULT 0 COMMENT '合同/预算金额（元）',
  start_date       DATE          DEFAULT NULL COMMENT '实际开工日期',
  plan_end_date    DATE          DEFAULT NULL COMMENT '计划完工日期',
  actual_end_date  DATE          DEFAULT NULL COMMENT '实际完工日期',
  progress         INT           DEFAULT 0 COMMENT '当前进度 0-100（最近一次上报回写）',
  status           VARCHAR(16)   DEFAULT 'PLANNING' COMMENT 'PLANNING 规划中 / BIDDING 招标中 / PREPARING 准备中 / DOING 施工中 / DONE 已完工 / ACCEPTED 已验收',
  last_report_date DATE          DEFAULT NULL COMMENT '最近一次进度上报日期',
  remark           VARCHAR(500)  DEFAULT NULL COMMENT '备注',
  created_by BIGINT DEFAULT NULL,
  created_at DATETIME DEFAULT NULL,
  updated_by BIGINT DEFAULT NULL,
  updated_at DATETIME DEFAULT NULL,
  deleted    TINYINT DEFAULT 0,
  version    INT DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_prj_project_no (project_no),
  KEY idx_prj_project_status (status),
  KEY idx_prj_project_plan_end (plan_end_date),
  KEY idx_prj_project_type (project_type)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '工程台账';

-- 进度上报。进度只增不减：普通上报必须 >= 当前进度，回退走「调整」并记 rollback_flag + 原因
CREATE TABLE IF NOT EXISTS prj_progress (
  id              BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  project_id      BIGINT        NOT NULL COMMENT '工程',
  report_date     DATE          NOT NULL COMMENT '上报日期',
  progress        INT           NOT NULL COMMENT '上报后进度 0-100',
  note            VARCHAR(1000) DEFAULT NULL COMMENT '进度说明',
  photo_paths     TEXT          DEFAULT NULL COMMENT '现场照片相对路径，英文逗号分隔',
  submitted_by    VARCHAR(64)   DEFAULT NULL COMMENT '上报人',
  rollback_flag   TINYINT       DEFAULT 0 COMMENT '1=进度回退（需管理密码，留痕）',
  rollback_reason VARCHAR(500)  DEFAULT NULL COMMENT '回退原因',
  created_by BIGINT DEFAULT NULL,
  created_at DATETIME DEFAULT NULL,
  updated_by BIGINT DEFAULT NULL,
  updated_at DATETIME DEFAULT NULL,
  deleted    TINYINT DEFAULT 0,
  version    INT DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_prj_progress_project (project_id),
  KEY idx_prj_progress_date (report_date)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '工程进度上报';

-- 施工资料（注意：与 sys_archive_record 的「版本归档」不是一回事，这里存的是资料文件本身）
CREATE TABLE IF NOT EXISTS prj_archive (
  id            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  project_id    BIGINT       NOT NULL COMMENT '工程',
  category      VARCHAR(32)  NOT NULL COMMENT '资料类别：SCHEME 施工方案 / HIDDEN 隐蔽验收 / COMPLETION 竣工资料 / DRAWING 图纸 / OTHER 其他',
  file_name     VARCHAR(255) NOT NULL COMMENT '原始文件名',
  file_path     VARCHAR(500) NOT NULL COMMENT '存储相对路径',
  file_size     BIGINT       DEFAULT 0 COMMENT '文件大小（字节）',
  required_flag TINYINT      DEFAULT 0 COMMENT '1=必备资料类别（由类别自动判定），缺口校验用',
  remark        VARCHAR(500) DEFAULT NULL COMMENT '备注',
  created_by BIGINT DEFAULT NULL,
  created_at DATETIME DEFAULT NULL,
  updated_by BIGINT DEFAULT NULL,
  updated_at DATETIME DEFAULT NULL,
  deleted    TINYINT DEFAULT 0,
  version    INT DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_prj_archive_project (project_id),
  KEY idx_prj_archive_category (project_id, category)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '工程施工资料';

-- ---------------------------------------------------------------- 作业文件（doc_）
-- 一份文件一行台账；版本单独存 doc_version，version_no 递增，当前版本 = doc_file.version_no
CREATE TABLE IF NOT EXISTS doc_file (
  id             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  file_no        VARCHAR(64)  NOT NULL COMMENT '文件编号 ZY-年-三位序号',
  name           VARCHAR(200) NOT NULL COMMENT '文件名称',
  category       VARCHAR(32)  NOT NULL COMMENT '类别：GUIDE 作业指导书 / RULE 操作规程 / EMERGENCY 应急预案',
  apply_post     VARCHAR(200) DEFAULT NULL COMMENT '适用岗位（多个用顿号分隔）',
  version_no     INT          DEFAULT 0 COMMENT '当前版本号，0 表示尚未上传文件',
  publish_date   DATE         DEFAULT NULL COMMENT '最近一次发布日期',
  effective_date DATE         DEFAULT NULL COMMENT '最近一次生效日期',
  author         VARCHAR(64)  DEFAULT NULL COMMENT '编制人',
  reviewer       VARCHAR(64)  DEFAULT NULL COMMENT '审核人',
  status         VARCHAR(16)  DEFAULT 'DRAFT' COMMENT 'DRAFT 待发布 / ACTIVE 已发布 / OBSOLETE 已作废',
  ver_path       VARCHAR(500) DEFAULT NULL COMMENT '当前版本存储相对路径',
  ver_name       VARCHAR(255) DEFAULT NULL COMMENT '当前版本原始文件名',
  ver_size       BIGINT       DEFAULT 0 COMMENT '当前版本大小（字节）',
  remark         VARCHAR(500) DEFAULT NULL COMMENT '备注',
  created_by BIGINT DEFAULT NULL,
  created_at DATETIME DEFAULT NULL,
  updated_by BIGINT DEFAULT NULL,
  updated_at DATETIME DEFAULT NULL,
  deleted    TINYINT DEFAULT 0,
  version    INT DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_doc_file_no (file_no),
  KEY idx_doc_file_category (category),
  KEY idx_doc_file_status (status),
  KEY idx_doc_file_post (apply_post)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '作业文件台账';

CREATE TABLE IF NOT EXISTS doc_version (
  id          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  file_id     BIGINT       NOT NULL COMMENT '作业文件',
  version_no  INT          NOT NULL COMMENT '版本号，从 1 递增',
  file_name   VARCHAR(255) NOT NULL COMMENT '原始文件名',
  file_path   VARCHAR(500) NOT NULL COMMENT '存储相对路径',
  file_size   BIGINT       DEFAULT 0 COMMENT '文件大小（字节）',
  md5         VARCHAR(64)  DEFAULT NULL COMMENT '文件 MD5，预览缓存键',
  change_note VARCHAR(500) DEFAULT NULL COMMENT '版本变更说明',
  uploaded_by VARCHAR(64)  DEFAULT NULL COMMENT '上传人',
  uploaded_at DATETIME     DEFAULT NULL COMMENT '上传时间',
  created_by BIGINT DEFAULT NULL,
  created_at DATETIME DEFAULT NULL,
  updated_by BIGINT DEFAULT NULL,
  updated_at DATETIME DEFAULT NULL,
  deleted    TINYINT DEFAULT 0,
  version    INT DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_doc_version_no (file_id, version_no),
  KEY idx_doc_version_file (file_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '作业文件版本';

-- =====================================================================
-- 设备台账（eqp_）
-- =====================================================================

CREATE TABLE IF NOT EXISTS eqp_location (
  id         BIGINT       NOT NULL AUTO_INCREMENT,
  code       VARCHAR(32)  NOT NULL COMMENT '位置编码，唯一，如 A-B1-PUMP',
  name       VARCHAR(100) NOT NULL COMMENT '位置名称，如 A 栋 B1 水泵房',
  parent_id  BIGINT       DEFAULT 0 COMMENT '上级 id，根为 0',
  level      VARCHAR(16)  DEFAULT 'AREA' COMMENT 'PARK/BUILDING/FLOOR/ROOM/AREA',
  path       VARCHAR(500) DEFAULT NULL COMMENT '物化路径 1/4/9',
  manager    VARCHAR(64)  DEFAULT NULL COMMENT '区域负责人',
  sort       INT          DEFAULT 100,
  active     TINYINT      DEFAULT 1 COMMENT '1 启用 / 0 停用（停用不删，历史设备仍引用）',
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

CREATE TABLE IF NOT EXISTS eqp_category (
  id             BIGINT       NOT NULL AUTO_INCREMENT,
  code           VARCHAR(32)  NOT NULL COMMENT '分类编码，唯一，如 HVAC-CHILLER',
  name           VARCHAR(100) NOT NULL,
  parent_id      BIGINT       DEFAULT 0,
  system         VARCHAR(32)  DEFAULT NULL COMMENT '默认所属系统，取 mnt_item.system 同一套枚举',
  default_cycle  VARCHAR(16)  DEFAULT NULL COMMENT '建议维保周期',
  default_mode   VARCHAR(16)  DEFAULT NULL COMMENT '建议执行方式 SELF/OUT',
  param_template TEXT         COMMENT '参数模板 JSON',
  abbr           VARCHAR(12)  DEFAULT NULL COMMENT '编号前缀，留空按系统缩写',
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

CREATE TABLE IF NOT EXISTS eqp_asset (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  eqp_no        VARCHAR(64)  NOT NULL COMMENT '设备编号，唯一，如 HVAC-B1-012',
  asset_no      VARCHAR(64)  DEFAULT NULL COMMENT '财务资产编号',
  name          VARCHAR(200) NOT NULL,
  category_id   BIGINT       DEFAULT NULL,
  system        VARCHAR(32)  DEFAULT NULL,
  location_id   BIGINT       DEFAULT NULL,
  install_place VARCHAR(200) DEFAULT NULL COMMENT '位置补充说明',
  brand         VARCHAR(64)  DEFAULT NULL,
  model         VARCHAR(100) DEFAULT NULL,
  serial_no     VARCHAR(64)  DEFAULT NULL,
  power         VARCHAR(32)  DEFAULT NULL,
  spec          VARCHAR(200) DEFAULT NULL,
  keeper        VARCHAR(64)  DEFAULT NULL COMMENT '责任人/班组',
  vendor        VARCHAR(100) DEFAULT NULL,
  contract_id   BIGINT       DEFAULT NULL,
  install_date  DATE         DEFAULT NULL,
  accept_date   DATE         DEFAULT NULL,
  warranty_end  DATE         DEFAULT NULL COMMENT '质保到期',
  design_life   INT          DEFAULT NULL COMMENT '设计寿命（年）',
  scrap_date    DATE         DEFAULT NULL,
  status        VARCHAR(16)  DEFAULT 'IN_USE' COMMENT 'STOCK/IN_USE/REPAIR/IDLE/STOPPED/SCRAPPED',
  critical      VARCHAR(2)   DEFAULT 'B' COMMENT 'A/B/C',
  active        TINYINT      DEFAULT 1 COMMENT '1 在账 / 0 已报废',
  qty           INT          DEFAULT 1 COMMENT '一期固定 1（一物一码）',
  remark        VARCHAR(500) DEFAULT NULL,
  qr_printed_at DATETIME     DEFAULT NULL,
  keeper_id     BIGINT       DEFAULT NULL COMMENT '责任人用户 id，点检派单用',
  qr_ver        INT          NOT NULL DEFAULT 1 COMMENT '二维码版本，+1 即旧码失效',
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
  KEY idx_eqp_asset_active (active),
  KEY idx_eqp_asset_keeper (keeper_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '设备台账';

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

CREATE TABLE IF NOT EXISTS eqp_log (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  asset_id    BIGINT       NOT NULL,
  type        VARCHAR(16)  NOT NULL COMMENT 'CREATE/UPDATE/STATUS/MOVE/REPAIR/SCRAP/CHECK',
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

CREATE TABLE IF NOT EXISTS eqp_attach (
  id           BIGINT       NOT NULL AUTO_INCREMENT,
  asset_id     BIGINT       NOT NULL,
  kind         VARCHAR(16)  DEFAULT 'OTHER' COMMENT 'PLATE/CERT/MANUAL/ACCEPT/OTHER',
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

-- ================================================================
-- 维保报告 mnt_report_*
-- ================================================================

CREATE TABLE IF NOT EXISTS mnt_report_tpl (
  id          BIGINT       NOT NULL AUTO_INCREMENT,
  sys_code    VARCHAR(32)  NOT NULL,
  sys_name    VARCHAR(64)  NOT NULL,
  short_name  VARCHAR(32)  DEFAULT '',
  mnt_system  VARCHAR(32)  DEFAULT 'OTHER',
  doc_no      VARCHAR(64)  DEFAULT '',
  doc_version VARCHAR(16)  DEFAULT '',
  eff_date    VARCHAR(32)  DEFAULT '',
  sort_no     INT          DEFAULT 0,
  active      TINYINT      DEFAULT 1,
  created_by  BIGINT       DEFAULT NULL,
  created_at  DATETIME     DEFAULT NULL,
  updated_by  BIGINT       DEFAULT NULL,
  updated_at  DATETIME     DEFAULT NULL,
  deleted     TINYINT      DEFAULT 0,
  version     INT          DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_report_tpl_code (sys_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '维保报告设备模板';

CREATE TABLE IF NOT EXISTS mnt_report_tpl_cat (
  id         BIGINT        NOT NULL AUTO_INCREMENT,
  tpl_id     BIGINT        NOT NULL,
  cat_code   VARCHAR(32)   NOT NULL,
  cat_name   VARCHAR(64)   NOT NULL,
  items      TEXT,
  materials  TEXT,
  items_json TEXT,
  sort_no    INT           DEFAULT 0,
  created_by BIGINT        DEFAULT NULL,
  created_at DATETIME      DEFAULT NULL,
  updated_by BIGINT        DEFAULT NULL,
  updated_at DATETIME      DEFAULT NULL,
  deleted    TINYINT       DEFAULT 0,
  version    INT           DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_report_tpl_cat (tpl_id, cat_code),
  KEY idx_report_cat_tpl (tpl_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '维保报告保养类别';

CREATE TABLE IF NOT EXISTS mnt_report (
  id            BIGINT        NOT NULL AUTO_INCREMENT,
  sys_code      VARCHAR(32)   NOT NULL,
  sys_name      VARCHAR(64)   DEFAULT '',
  tpl_code      VARCHAR(32)   NOT NULL,
  tpl_name      VARCHAR(64)   DEFAULT '',
  title_prefix  VARCHAR(64)   DEFAULT '',
  report_year   INT           DEFAULT NULL,
  report_month  INT           DEFAULT 1,
  status        VARCHAR(16)   DEFAULT 'DRAFT',
  doc_no        VARCHAR(64)   DEFAULT '',
  doc_version   VARCHAR(16)   DEFAULT '',
  eff_date      VARCHAR(32)   DEFAULT '',
  seq           VARCHAR(32)   DEFAULT '',
  dev_no        VARCHAR(64)   DEFAULT '',
  dev_name      VARCHAR(128)  DEFAULT '',
  dev_model     VARCHAR(128)  DEFAULT '',
  dev_loc       VARCHAR(128)  DEFAULT '',
  care_type     VARCHAR(64)   DEFAULT '',
  care_time     VARCHAR(64)   DEFAULT '',
  owner         VARCHAR(64)   DEFAULT '',
  vendor        VARCHAR(128)  DEFAULT '',
  worker        VARCHAR(64)   DEFAULT '',
  materials     TEXT,
  test_run      TEXT,
  remark        TEXT,
  extra_items   TEXT,
  items_text    TEXT,
  items_json    TEXT,
  care_start_at DATETIME      DEFAULT NULL,
  care_end_at   DATETIME      DEFAULT NULL,
  worker_id     BIGINT        DEFAULT NULL,
  archive_dept  VARCHAR(64)   DEFAULT '',
  archive_date  DATE          DEFAULT NULL,
  archiver      VARCHAR(64)   DEFAULT '',
  reviewer      VARCHAR(64)   DEFAULT '',
  oppo          TINYINT       DEFAULT 0,
  oppo_reviewer VARCHAR(64)   DEFAULT '',
  review_date   DATE          DEFAULT NULL,
  photo_pages   TEXT,
  work_id       BIGINT        DEFAULT NULL,
  item_id       BIGINT        DEFAULT NULL,
  eqp_id        BIGINT        DEFAULT NULL,
  created_by    BIGINT        DEFAULT NULL,
  created_at    DATETIME      DEFAULT NULL,
  updated_by    BIGINT        DEFAULT NULL,
  updated_at    DATETIME      DEFAULT NULL,
  deleted       TINYINT       DEFAULT 0,
  version       INT           DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_report_ym (report_year, report_month),
  KEY idx_report_sys (sys_code),
  KEY idx_report_work (work_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '维保报告';

-- ============================================================ 工程任务管理 tsk_
CREATE TABLE IF NOT EXISTS tsk_task (
  id            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  task_no       VARCHAR(32)  NOT NULL COMMENT '任务编号 RW-2026-001，唯一不可复用',
  name          VARCHAR(200) NOT NULL COMMENT '任务名称',
  description   TEXT         COMMENT '任务描述',
  task_type     VARCHAR(32)  DEFAULT 'OTHER' COMMENT '任务类型，字典 tsk_type',
  priority      VARCHAR(8)   DEFAULT 'P2' COMMENT '优先级 P0-P3',
  owner_user_id BIGINT       DEFAULT NULL COMMENT '责任人（关联 sys_user，可空）',
  owner_name    VARCHAR(64)  NOT NULL COMMENT '责任人姓名/班组',
  collaborators VARCHAR(500) DEFAULT NULL COMMENT '协作人 id 逗号分隔',
  plan_start    DATE         DEFAULT NULL COMMENT '计划开始日期',
  plan_end      DATE         NOT NULL COMMENT '计划结束日期（逾期判定依据）',
  actual_start  DATETIME     DEFAULT NULL COMMENT '实际开始时间',
  actual_end    DATETIME     DEFAULT NULL COMMENT '实际完成时间',
  progress      INT          DEFAULT 0 COMMENT '任务进度 0-100',
  status        VARCHAR(16)  DEFAULT 'TODO' COMMENT 'TODO / DOING / DONE / CANCELLED',
  project_id    BIGINT       DEFAULT NULL COMMENT '关联工程',
  project_name  VARCHAR(200) DEFAULT NULL COMMENT '工程名称冗余',
  eqp_id        BIGINT       DEFAULT NULL COMMENT '关联设备',
  eqp_name      VARCHAR(200) DEFAULT NULL COMMENT '设备名称冗余',
  item_id       BIGINT       DEFAULT NULL COMMENT '关联维保项目',
  item_name     VARCHAR(200) DEFAULT NULL COMMENT '维保项目名称冗余',
  result_summary TEXT        COMMENT '成果小结',
  remark        VARCHAR(500) DEFAULT NULL COMMENT '备注',
  created_by    BIGINT       DEFAULT NULL,
  created_at    DATETIME     DEFAULT NULL,
  updated_by    BIGINT       DEFAULT NULL,
  updated_at    DATETIME     DEFAULT NULL,
  deleted       TINYINT      DEFAULT 0 COMMENT '软删除标记',
  version       INT          DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (id),
  UNIQUE KEY uk_tsk_task_no (task_no),
  KEY idx_tsk_task_status (status),
  KEY idx_tsk_task_owner (owner_user_id),
  KEY idx_tsk_task_plan_end (plan_end),
  KEY idx_tsk_task_project (project_id),
  KEY idx_tsk_task_eqp (eqp_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '工程运维任务';

CREATE TABLE IF NOT EXISTS tsk_deliverable (
  id               BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  task_id          BIGINT       NOT NULL COMMENT '所属任务',
  name             VARCHAR(200) NOT NULL COMMENT '交付物名称',
  deliverable_type VARCHAR(32)  DEFAULT 'OTHER' COMMENT '类型，字典 tsk_deliverable_type',
  required_flag    TINYINT      DEFAULT 0 COMMENT '是否必备（1=必备）',
  status           VARCHAR(16)  DEFAULT 'PENDING' COMMENT 'PENDING / SUBMITTED / ACCEPTED / REJECTED',
  file_name        VARCHAR(255) DEFAULT NULL COMMENT '附件原始文件名',
  file_path        VARCHAR(500) DEFAULT NULL COMMENT '相对存储路径',
  file_size        BIGINT       DEFAULT NULL COMMENT '字节数',
  md5              VARCHAR(64)  DEFAULT NULL COMMENT 'MD5',
  submitted_by     VARCHAR(64)  DEFAULT NULL COMMENT '提交人',
  submitted_at     DATETIME     DEFAULT NULL COMMENT '提交时间',
  accept_by        VARCHAR(64)  DEFAULT NULL COMMENT '验收人',
  accept_at        DATETIME     DEFAULT NULL COMMENT '验收时间',
  remark           VARCHAR(500) DEFAULT NULL COMMENT '说明',
  created_by       BIGINT       DEFAULT NULL,
  created_at       DATETIME     DEFAULT NULL,
  updated_by       BIGINT       DEFAULT NULL,
  updated_at       DATETIME     DEFAULT NULL,
  deleted          TINYINT      DEFAULT 0,
  version          INT          DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_tsk_deliverable_task (task_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '工程任务交付物';

CREATE TABLE IF NOT EXISTS tsk_progress (
  id              BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  task_id         BIGINT        NOT NULL COMMENT '所属任务',
  progress        INT           NOT NULL COMMENT '上报进度 0-100',
  report_date     DATE          NOT NULL COMMENT '上报日期',
  note            VARCHAR(1000) DEFAULT NULL COMMENT '进度说明',
  photo_paths     TEXT          COMMENT '现场照片相对路径，逗号分隔',
  submitted_by    VARCHAR(64)   DEFAULT NULL COMMENT '提交人',
  rollback_flag   TINYINT       DEFAULT 0 COMMENT '是否回退记录（1=进度调整）',
  rollback_reason VARCHAR(500)  DEFAULT NULL COMMENT '回退原因',
  created_by      BIGINT        DEFAULT NULL,
  created_at      DATETIME      DEFAULT NULL,
  updated_by      BIGINT        DEFAULT NULL,
  updated_at      DATETIME      DEFAULT NULL,
  deleted         TINYINT       DEFAULT 0,
  version         INT           DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_tsk_progress_task (task_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '工程任务进度记录';

-- ============================================================
-- 供应商管理模块（sup_）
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
-- 点检管理模块（ins_）建表基线 —— 2026-12-10
-- 与 sql/14-inspection.sql 的建表部分逐字一致；本文件里的表在建库时一次建出，
-- 升级时由 14-inspection.sql 的 IF NOT EXISTS 兜住（已存在则跳过）。
-- 改字段时三处必须同时改：本文件、sql/14-inspection.sql、db/schema-h2.sql。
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
