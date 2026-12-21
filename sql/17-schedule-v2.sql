-- =====================================================================
-- 排班管理 V2（重做）：新表 + 旧排班数据迁移
-- 适用：已装库升级（MariaDB / MySQL 8）；全新安装时旧表为空，迁移部分自动空跑
-- 幂等：CREATE TABLE IF NOT EXISTS / INSERT IGNORE / NOT EXISTS
-- 依赖：无（旧表 sch_post / sch_staff / sch_shift / sch_schedule / sch_demand 由 01 建好）
-- =====================================================================

-- 1) 班组
CREATE TABLE IF NOT EXISTS sch_team (
  id              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  name            VARCHAR(64)  NOT NULL COMMENT '班组名称',
  team_type       VARCHAR(16)  DEFAULT 'OTHER' COMMENT 'MAINT 维修 / RUN 运行 / ELEVATOR 电梯 / WEAK 弱电 / OTHER 其他',
  leader_staff_id BIGINT       DEFAULT NULL COMMENT '负责人（人员 id）',
  sort_no         INT          DEFAULT 0,
  active          TINYINT      DEFAULT 1,
  remark          VARCHAR(500) DEFAULT NULL,
  created_by      BIGINT       DEFAULT NULL,
  created_at      DATETIME     DEFAULT NULL,
  updated_by      BIGINT       DEFAULT NULL,
  updated_at      DATETIME     DEFAULT NULL,
  deleted         TINYINT      DEFAULT 0,
  version         INT          DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_sch_team_name (name)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '排班班组';

-- 2) 资质类型
CREATE TABLE IF NOT EXISTS sch_qualification (
  id           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  code         VARCHAR(32)  NOT NULL COMMENT '资质编码，如 elevator_cert',
  name         VARCHAR(64)  NOT NULL COMMENT '资质名称，如 电梯管理员证',
  valid_months INT          DEFAULT 0 COMMENT '默认有效期（月），0=长期',
  remark       VARCHAR(500) DEFAULT NULL,
  active       TINYINT      DEFAULT 1,
  created_by   BIGINT       DEFAULT NULL,
  created_at   DATETIME     DEFAULT NULL,
  updated_by   BIGINT       DEFAULT NULL,
  updated_at   DATETIME     DEFAULT NULL,
  deleted      TINYINT      DEFAULT 0,
  version      INT          DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_sch_qual_code (code),
  UNIQUE KEY uk_sch_qual_name (name)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '排班资质类型';

-- 3) 班次模板（支持多段班）
CREATE TABLE IF NOT EXISTS sch_shift_template (
  id             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  name           VARCHAR(32)  NOT NULL COMMENT '班次名称，如 早班/中班/夜班/行政班',
  short_name     VARCHAR(8)   DEFAULT NULL COMMENT '格内简写',
  start_time     VARCHAR(8)   DEFAULT NULL COMMENT '首段开始 HH:mm',
  end_time       VARCHAR(8)   DEFAULT NULL COMMENT '末段结束 HH:mm',
  cross_day      TINYINT      DEFAULT 0 COMMENT '是否跨天',
  night          TINYINT      DEFAULT 0 COMMENT '是否夜班',
  duration_hours DECIMAL(5,2) DEFAULT 8.00 COMMENT '班次总时长（小时）',
  segments       VARCHAR(200) DEFAULT NULL COMMENT '多段班：08:00-12:00,13:00-17:00；单段可空',
  color          VARCHAR(16)  DEFAULT NULL COMMENT '展示色值',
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
  UNIQUE KEY uk_sch_shift_tpl_name (name)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '排班班次模板';

-- 4) 岗位
CREATE TABLE IF NOT EXISTS sch_position (
  id                   BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  name                 VARCHAR(64)  NOT NULL COMMENT '岗位名称',
  team_id              BIGINT       DEFAULT NULL COMMENT '所属班组',
  headcount            INT          DEFAULT 1 COMMENT '编制人数（参考）',
  schedulable          TINYINT      DEFAULT 1 COMMENT '1 参与排班 / 0 不参与',
  require_cert         TINYINT      DEFAULT 0 COMMENT '1 必须持证上岗',
  qualification_id     BIGINT       DEFAULT NULL COMMENT '要求的资质类型',
  allow_multi_position TINYINT      DEFAULT 1 COMMENT '1 允许兼岗（其他岗位人员可排本岗）/ 0 仅本岗主岗人员',
  max_night_streak     INT          DEFAULT 3 COMMENT '最大连续夜班',
  min_rest_hours       INT          DEFAULT 11 COMMENT '班次间最小休息小时',
  sort_no              INT          DEFAULT 0,
  active               TINYINT      DEFAULT 1,
  remark               VARCHAR(500) DEFAULT NULL,
  created_by           BIGINT       DEFAULT NULL,
  created_at           DATETIME     DEFAULT NULL,
  updated_by           BIGINT       DEFAULT NULL,
  updated_at           DATETIME     DEFAULT NULL,
  deleted              TINYINT      DEFAULT 0,
  version              INT          DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_sch_position_name (name),
  KEY idx_sch_position_team (team_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '排班岗位';

-- 5) 人员
CREATE TABLE IF NOT EXISTS sch_person (
  id                  BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  name                VARCHAR(64)  NOT NULL COMMENT '姓名',
  staff_no            VARCHAR(32)  DEFAULT NULL COMMENT '工号',
  phone               VARCHAR(32)  DEFAULT NULL COMMENT '手机号',
  team_id             BIGINT       DEFAULT NULL COMMENT '所属班组',
  primary_position_id BIGINT       DEFAULT NULL COMMENT '主岗',
  employment_status   VARCHAR(16)  DEFAULT 'ACTIVE' COMMENT 'ACTIVE 在职 / LEFT 离职 / SECONDED 借调 / DISABLED 停用',
  hire_date           DATE         DEFAULT NULL,
  allow_night         TINYINT      DEFAULT 1 COMMENT '是否可上夜班',
  preferred_shift_id  BIGINT       DEFAULT NULL COMMENT '偏好班次',
  holiday_work        TINYINT      DEFAULT 1 COMMENT '节假日/周末是否可排',
  max_weekly_hours    INT          DEFAULT NULL COMMENT '个人周最大工时（空=继承规则）',
  max_continuous_days INT          DEFAULT NULL COMMENT '个人最大连续上班天数（空=继承）',
  min_rest_hours      INT          DEFAULT NULL COMMENT '个人最小休息小时（空=继承）',
  user_id             BIGINT       DEFAULT NULL COMMENT '关联登录账号（员工自助）',
  sort_no             INT          DEFAULT 0,
  active              TINYINT      DEFAULT 1,
  remark              VARCHAR(500) DEFAULT NULL,
  created_by          BIGINT       DEFAULT NULL,
  created_at          DATETIME     DEFAULT NULL,
  updated_by          BIGINT       DEFAULT NULL,
  updated_at          DATETIME     DEFAULT NULL,
  deleted             TINYINT      DEFAULT 0,
  version             INT          DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_sch_person_team (team_id),
  KEY idx_sch_person_pos (primary_position_id),
  KEY idx_sch_person_user (user_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '排班人员';

-- 6) 人员-岗位（兼岗）
CREATE TABLE IF NOT EXISTS sch_person_position (
  id           BIGINT   NOT NULL AUTO_INCREMENT COMMENT '主键',
  person_id    BIGINT   NOT NULL,
  position_id  BIGINT   NOT NULL,
  primary_flag TINYINT  DEFAULT 0 COMMENT '1 主岗 / 0 兼岗',
  created_by   BIGINT   DEFAULT NULL,
  created_at   DATETIME DEFAULT NULL,
  updated_by   BIGINT   DEFAULT NULL,
  updated_at   DATETIME DEFAULT NULL,
  deleted      TINYINT  DEFAULT 0,
  version      INT      DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_sch_person_position (person_id, position_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '人员可任岗位';

-- 7) 人员资质证书
CREATE TABLE IF NOT EXISTS sch_person_qual (
  id               BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  person_id        BIGINT       NOT NULL,
  qualification_id BIGINT       NOT NULL,
  cert_no          VARCHAR(64)  DEFAULT NULL COMMENT '证书编号',
  valid_from       DATE         DEFAULT NULL,
  valid_to         DATE         DEFAULT NULL COMMENT '有效期至；过期自动不可排对应岗位',
  status           VARCHAR(16)  DEFAULT 'VALID' COMMENT 'VALID 有效 / REVOKED 吊销',
  remark           VARCHAR(500) DEFAULT NULL,
  created_by       BIGINT       DEFAULT NULL,
  created_at       DATETIME     DEFAULT NULL,
  updated_by       BIGINT       DEFAULT NULL,
  updated_at       DATETIME     DEFAULT NULL,
  deleted          TINYINT      DEFAULT 0,
  version          INT          DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_sch_person_qual_person (person_id),
  KEY idx_sch_person_qual_valid (valid_to)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '人员资质证书';

-- 8) 工作休息规则（四级：GLOBAL / TEAM / POSITION / PERSON，优先级人员>岗位>班组>全局）
CREATE TABLE IF NOT EXISTS sch_rest_rule (
  id                   BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  scope                VARCHAR(16)   NOT NULL COMMENT 'GLOBAL / TEAM / POSITION / PERSON',
  scope_id             BIGINT        DEFAULT 0 COMMENT '对应班组/岗位/人员 id，GLOBAL 为 0',
  max_shifts_per_day   INT           DEFAULT 1 COMMENT '每日最多班次数',
  max_weekly_hours     INT           DEFAULT 40 COMMENT '每周最大工时',
  max_weekly_days      INT           DEFAULT 6 COMMENT '每周最大工作天数',
  max_continuous_days  INT           DEFAULT 6 COMMENT '最大连续工作天数',
  min_rest_hours       INT           DEFAULT 11 COMMENT '班次间最小休息小时',
  night_rest           TINYINT       DEFAULT 1 COMMENT '夜班后强制休息',
  max_night_streak     INT           DEFAULT 3 COMMENT '连续夜班上限',
  holiday_work_allowed TINYINT       DEFAULT 1 COMMENT '节假日/周末是否可排',
  fixed_rest_weekdays  VARCHAR(16)   DEFAULT '' COMMENT '固定休息星期，1=周一…7=周日，逗号分隔',
  allow_swap           TINYINT       DEFAULT 1 COMMENT '是否允许调班',
  allow_consecutive    TINYINT       DEFAULT 1 COMMENT '是否允许连班',
  hard_codes           VARCHAR(500)  DEFAULT 'maxShiftsPerDay,maxWeeklyHours,maxWeeklyDays,maxContinuousDays,minRestHours,nightRest,maxNightStreak,holidayWork,fixedRest,leaveBlock' COMMENT '标记为硬约束的项，其余为软约束',
  remark               VARCHAR(500)  DEFAULT NULL,
  created_by           BIGINT        DEFAULT NULL,
  created_at           DATETIME      DEFAULT NULL,
  updated_by           BIGINT        DEFAULT NULL,
  updated_at           DATETIME      DEFAULT NULL,
  deleted              TINYINT       DEFAULT 0,
  version              INT           DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_sch_rest_rule_scope (scope, scope_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '排班工作休息规则';

-- 9) 岗位人数覆盖需求（支持日期范围 + 周期模板）
CREATE TABLE IF NOT EXISTS sch_coverage_demand (
  id                BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  name              VARCHAR(100) DEFAULT NULL COMMENT '需求名称',
  position_id       BIGINT       NOT NULL COMMENT '岗位',
  shift_template_id BIGINT       NOT NULL COMMENT '班次模板',
  start_time        VARCHAR(8)   DEFAULT NULL COMMENT '时间段起 HH:mm',
  end_time          VARCHAR(8)   DEFAULT NULL COMMENT '时间段止 HH:mm',
  min_count         INT          DEFAULT 1 COMMENT '最少人数',
  max_count         INT          DEFAULT 0 COMMENT '最多人数，0=不限',
  priority          INT          DEFAULT 1 COMMENT '优先级（大者先满足）',
  allow_overstaff   TINYINT      DEFAULT 0 COMMENT '是否允许超配',
  template_type     VARCHAR(16)  DEFAULT 'DAILY' COMMENT 'DAILY/WEEKDAY/WEEKEND/HOLIDAY/CUSTOM',
  weekdays          VARCHAR(16)  DEFAULT NULL COMMENT 'CUSTOM 时生效的星期：1=周一…7=周日',
  date_from         DATE         NOT NULL COMMENT '生效开始日期',
  date_to           DATE         DEFAULT NULL COMMENT '生效结束日期，空=长期',
  active            TINYINT      DEFAULT 1,
  remark            VARCHAR(500) DEFAULT NULL,
  created_by        BIGINT       DEFAULT NULL,
  created_at        DATETIME     DEFAULT NULL,
  updated_by        BIGINT       DEFAULT NULL,
  updated_at        DATETIME     DEFAULT NULL,
  deleted           TINYINT      DEFAULT 0,
  version           INT          DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_sch_cov_pos (position_id),
  KEY idx_sch_cov_shift (shift_template_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '排班岗位覆盖需求';

-- 10) 请假申请
CREATE TABLE IF NOT EXISTS sch_leave_request (
  id             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  person_id      BIGINT       NOT NULL COMMENT '请假人',
  leave_type     VARCHAR(16)  DEFAULT 'PERSONAL' COMMENT 'PERSONAL 事假/SICK 病假/ANNUAL 年假/COMP 调休/OFF 公休/OTHER 其他',
  start_date     DATE         NOT NULL,
  end_date       DATE         NOT NULL,
  start_time     VARCHAR(8)   DEFAULT NULL COMMENT '非全天请假开始时间',
  end_time       VARCHAR(8)   DEFAULT NULL COMMENT '非全天请假结束时间',
  reason         VARCHAR(500) DEFAULT NULL,
  status         VARCHAR(16)  DEFAULT 'PENDING' COMMENT 'PENDING 待审批/APPROVED 已批准/REJECTED 已驳回/CANCELLED 已取消',
  approver_id    BIGINT       DEFAULT NULL COMMENT '审批人（系统用户）',
  approved_at    DATETIME     DEFAULT NULL,
  approve_remark VARCHAR(500) DEFAULT NULL,
  attachment     VARCHAR(500) DEFAULT NULL,
  created_by     BIGINT       DEFAULT NULL,
  created_at     DATETIME     DEFAULT NULL,
  updated_by     BIGINT       DEFAULT NULL,
  updated_at     DATETIME     DEFAULT NULL,
  deleted        TINYINT      DEFAULT 0,
  version        INT          DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_sch_leave_person (person_id),
  KEY idx_sch_leave_status (status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '排班请假申请';

-- 11) 调班/替班申请
CREATE TABLE IF NOT EXISTS sch_swap_request (
  id                   BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  requester_person_id  BIGINT       NOT NULL COMMENT '发起人（原班次持有人）',
  origin_assignment_id BIGINT       DEFAULT NULL COMMENT '原班次分配 id',
  origin_date          DATE         NOT NULL COMMENT '原班次日期',
  origin_shift_id      BIGINT       DEFAULT NULL COMMENT '原班次',
  origin_position_id   BIGINT       DEFAULT NULL COMMENT '原岗位',
  target_person_id     BIGINT       DEFAULT NULL COMMENT '目标人员',
  target_date          DATE         DEFAULT NULL COMMENT '目标班次日期（互换时）',
  target_shift_id      BIGINT       DEFAULT NULL COMMENT '目标班次/调整后班次',
  swap_type            VARCHAR(16)  DEFAULT 'SWAP' COMMENT 'SWAP 互换 / COVER 替班 / ADJUST 单向调整',
  reason               VARCHAR(500) DEFAULT NULL,
  status               VARCHAR(16)  DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/REJECTED/CANCELLED',
  validation_json      TEXT         COMMENT '校验结果明细 JSON',
  approver_id          BIGINT       DEFAULT NULL,
  approved_at          DATETIME     DEFAULT NULL,
  approve_remark       VARCHAR(500) DEFAULT NULL,
  plan_id              BIGINT       DEFAULT NULL COMMENT '原班次所在排班版本',
  result_plan_id       BIGINT       DEFAULT NULL COMMENT '审批后生成的新版本',
  created_by           BIGINT       DEFAULT NULL,
  created_at           DATETIME     DEFAULT NULL,
  updated_by           BIGINT       DEFAULT NULL,
  updated_at           DATETIME     DEFAULT NULL,
  deleted              TINYINT      DEFAULT 0,
  version              INT          DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_sch_swap_requester (requester_person_id),
  KEY idx_sch_swap_status (status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '排班调班申请';

-- 12) 排班版本（草稿 / 待审核 / 已发布 / 已归档）
CREATE TABLE IF NOT EXISTS sch_plan (
  id           BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  name         VARCHAR(100)  DEFAULT NULL COMMENT '计划名称',
  year         INT           NOT NULL,
  month        INT           NOT NULL,
  date_from    DATE          NOT NULL,
  date_to      DATE          NOT NULL,
  version_no   INT           NOT NULL DEFAULT 1 COMMENT '同月递增版本号',
  status       VARCHAR(16)   DEFAULT 'DRAFT' COMMENT 'DRAFT 草稿 / PENDING 待审核 / PUBLISHED 已发布 / ARCHIVED 已归档',
  parent_id    BIGINT        DEFAULT NULL COMMENT '来源版本（重排/调班派生）',
  strategy     VARCHAR(16)   DEFAULT NULL COMMENT '生成策略',
  solve_status VARCHAR(16)   DEFAULT NULL COMMENT 'FEASIBLE / PARTIAL / INFEASIBLE',
  soft_score   INT           DEFAULT NULL,
  summary      VARCHAR(1000) DEFAULT NULL COMMENT '求解摘要（缺口/解释）',
  generated_at DATETIME      DEFAULT NULL,
  generated_by BIGINT        DEFAULT NULL,
  published_at DATETIME      DEFAULT NULL,
  published_by BIGINT        DEFAULT NULL,
  remark       VARCHAR(500)  DEFAULT NULL,
  created_by   BIGINT        DEFAULT NULL,
  created_at   DATETIME      DEFAULT NULL,
  updated_by   BIGINT        DEFAULT NULL,
  updated_at   DATETIME      DEFAULT NULL,
  deleted      TINYINT       DEFAULT 0,
  version      INT           DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_sch_plan_version (year, month, version_no),
  KEY idx_sch_plan_status (status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '排班版本';

-- 13) 排班分配（一条 = 某人某天上一班）
CREATE TABLE IF NOT EXISTS sch_assignment (
  id           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  plan_id      BIGINT       NOT NULL COMMENT '排班版本',
  work_date    DATE         NOT NULL,
  position_id  BIGINT       NOT NULL COMMENT '岗位',
  shift_id     BIGINT       NOT NULL COMMENT '班次模板',
  person_id    BIGINT       NOT NULL COMMENT '人员',
  start_time   VARCHAR(8)   DEFAULT NULL COMMENT '冗余开始时间',
  end_time     VARCHAR(8)   DEFAULT NULL COMMENT '冗余结束时间',
  status       VARCHAR(16)  DEFAULT 'NORMAL' COMMENT 'NORMAL/LOCKED/SWAP/LEAVE_CONFLICT/PENDING_CONFIRM',
  source       VARCHAR(16)  DEFAULT 'AUTO' COMMENT 'AUTO/MANUAL/SWAP/RESCHEDULE',
  locked       TINYINT      DEFAULT 0 COMMENT '1 锁定，重排不得修改',
  confirmed    TINYINT      DEFAULT 0 COMMENT '员工已确认',
  confirmed_at DATETIME     DEFAULT NULL,
  remark       VARCHAR(255) DEFAULT NULL,
  created_by   BIGINT       DEFAULT NULL,
  created_at   DATETIME     DEFAULT NULL,
  updated_by   BIGINT       DEFAULT NULL,
  updated_at   DATETIME     DEFAULT NULL,
  deleted      TINYINT      DEFAULT 0,
  version      INT          DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_sch_assign_plan_date (plan_id, work_date),
  KEY idx_sch_assign_person_date (person_id, work_date)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '排班分配';

-- 14) 变更请求（离职/借调/资质过期/请假变更/需求变更 → 影响分析 → 重排）
CREATE TABLE IF NOT EXISTS sch_change_request (
  id             BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  change_type    VARCHAR(24)   NOT NULL COMMENT 'STAFF_ADD/STAFF_LEFT/STAFF_SECONDMENT/STAFF_DISABLE/QUAL_EXPIRE/LEAVE_CHANGE/DEMAND_CHANGE/OTHER',
  target_type    VARCHAR(16)   DEFAULT 'PERSON' COMMENT 'PERSON/POSITION/DEMAND/OTHER',
  target_id      BIGINT        DEFAULT NULL,
  date_from      DATE          DEFAULT NULL,
  date_to        DATE          DEFAULT NULL,
  description    VARCHAR(1000) DEFAULT NULL,
  status         VARCHAR(16)   DEFAULT 'OPEN' COMMENT 'OPEN/ANALYZED/RESOLVED/CLOSED',
  impact_json    TEXT          COMMENT '影响分析结果 JSON',
  result_plan_id BIGINT        DEFAULT NULL COMMENT '重排生成的新版本',
  handled_by     BIGINT        DEFAULT NULL,
  handled_at     DATETIME      DEFAULT NULL,
  remark         VARCHAR(500)  DEFAULT NULL,
  created_by     BIGINT        DEFAULT NULL,
  created_at     DATETIME      DEFAULT NULL,
  updated_by     BIGINT        DEFAULT NULL,
  updated_at     DATETIME      DEFAULT NULL,
  deleted        TINYINT       DEFAULT 0,
  version        INT           DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_sch_change_status (status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '排班变更请求';

-- 15) 站内信通知
CREATE TABLE IF NOT EXISTS sch_notice (
  id            BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  receiver_type VARCHAR(8)    DEFAULT 'PERSON' COMMENT 'PERSON 员工 / USER 系统用户',
  receiver_id   BIGINT        DEFAULT NULL,
  kind          VARCHAR(16)   DEFAULT NULL COMMENT 'PUBLISH/LEAVE/SWAP/CHANGE/QUAL/CONFIRM/SYSTEM',
  title         VARCHAR(200)  DEFAULT NULL,
  content       VARCHAR(1000) DEFAULT NULL,
  ref_type      VARCHAR(24)   DEFAULT NULL,
  ref_id        BIGINT        DEFAULT NULL,
  read_flag     TINYINT       DEFAULT 0,
  read_at       DATETIME      DEFAULT NULL,
  created_by    BIGINT        DEFAULT NULL,
  created_at    DATETIME      DEFAULT NULL,
  updated_by    BIGINT        DEFAULT NULL,
  updated_at    DATETIME      DEFAULT NULL,
  deleted       TINYINT       DEFAULT 0,
  version       INT           DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_sch_notice_receiver (receiver_type, receiver_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '排班站内信';

-- 16) 排班参数（软约束权重、求解时限、随机种子）
CREATE TABLE IF NOT EXISTS sch_config (
  id         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  cfg_key    VARCHAR(64)  NOT NULL,
  cfg_value  VARCHAR(500) DEFAULT NULL,
  remark     VARCHAR(255) DEFAULT NULL,
  created_by BIGINT       DEFAULT NULL,
  created_at DATETIME     DEFAULT NULL,
  updated_by BIGINT       DEFAULT NULL,
  updated_at DATETIME     DEFAULT NULL,
  deleted    TINYINT      DEFAULT 0,
  version    INT          DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_sch_config_key (cfg_key)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '排班参数';

-- 17) 节假日/调休日
CREATE TABLE IF NOT EXISTS sch_holiday (
  id           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  holiday_date DATE         NOT NULL,
  name         VARCHAR(64)  DEFAULT NULL,
  holiday_type VARCHAR(16)  DEFAULT 'HOLIDAY' COMMENT 'HOLIDAY 节假日 / WORKDAY 调休上班日',
  remark       VARCHAR(255) DEFAULT NULL,
  created_by   BIGINT       DEFAULT NULL,
  created_at   DATETIME     DEFAULT NULL,
  updated_by   BIGINT       DEFAULT NULL,
  updated_at   DATETIME     DEFAULT NULL,
  deleted      TINYINT      DEFAULT 0,
  version      INT          DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_sch_holiday_date (holiday_date)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '排班节假日';

-- =====================================================================
-- 旧数据迁移（可重复执行；旧表为空时自动空跑）
-- =====================================================================

-- 班次模板（保留旧 id，后续 mapped 字段不变）
INSERT IGNORE INTO sch_shift_template
  (id, name, short_name, start_time, end_time, cross_day, night, duration_hours, color, sort_no, active, remark, created_at, updated_at)
SELECT s.id, s.name, s.short_name, s.start_time, s.end_time, COALESCE(s.cross_day, 0),
       CASE WHEN COALESCE(s.cross_day, 0) = 1 OR COALESCE(s.start_time, '') >= '20:00' OR COALESCE(s.start_time, '') < '06:00' THEN 1 ELSE 0 END,
       CASE
         WHEN s.start_time IS NULL OR s.end_time IS NULL OR s.start_time = '' OR s.end_time = '' THEN 8
         WHEN COALESCE(s.cross_day, 0) = 0 AND s.end_time > s.start_time THEN
           ROUND(TIMESTAMPDIFF(MINUTE,
             STR_TO_DATE(CONCAT('2000-01-01 ', s.start_time), '%Y-%m-%d %H:%i'),
             STR_TO_DATE(CONCAT('2000-01-01 ', s.end_time), '%Y-%m-%d %H:%i')) / 60, 2)
         ELSE
           ROUND(TIMESTAMPDIFF(MINUTE,
             STR_TO_DATE(CONCAT('2000-01-01 ', s.start_time), '%Y-%m-%d %H:%i'),
             STR_TO_DATE(CONCAT('2000-01-02 ', s.end_time), '%Y-%m-%d %H:%i')) / 60, 2)
       END,
       s.color, COALESCE(s.sort_no, 0), COALESCE(s.active, 1), s.remark, s.created_at, s.updated_at
FROM sch_shift s
WHERE s.deleted = 0;

-- 岗位
INSERT IGNORE INTO sch_position
  (id, name, headcount, schedulable, require_cert, allow_multi_position, max_night_streak, min_rest_hours,
   sort_no, active, remark, created_at, updated_at)
SELECT p.id, p.name, COALESCE(p.required_count, 1), COALESCE(p.schedulable, 1), 0, 1, 3, 11,
       COALESCE(p.sort_no, 0), COALESCE(p.active, 1), p.remark, p.created_at, p.updated_at
FROM sch_post p
WHERE p.deleted = 0;

-- 人员
INSERT IGNORE INTO sch_person
  (id, name, staff_no, phone, primary_position_id, employment_status, allow_night, holiday_work,
   sort_no, active, remark, created_at, updated_at)
SELECT s.id, s.name, NULL, s.phone, s.post_id,
       CASE WHEN COALESCE(s.active, 1) = 1 THEN 'ACTIVE' ELSE 'DISABLED' END,
       1, 1, COALESCE(s.sort_no, 0), COALESCE(s.active, 1),
       LEFT(CONCAT(COALESCE(s.remark, ''), CASE WHEN s.leave_dates IS NOT NULL AND s.leave_dates <> '' THEN CONCAT(' 旧版请假日期：', s.leave_dates) ELSE '' END), 500),
       s.created_at, s.updated_at
FROM sch_staff s
WHERE s.deleted = 0;

-- 人员-主岗
INSERT INTO sch_person_position (person_id, position_id, primary_flag)
SELECT s.id, s.post_id, 1
FROM sch_staff s
WHERE s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM sch_person_position pp WHERE pp.person_id = s.id AND pp.position_id = s.post_id);

-- 覆盖需求：旧「岗位 × 班次 × 星期」→ 自 2000-01-01 起长期每周重复
INSERT INTO sch_coverage_demand
  (name, position_id, shift_template_id, start_time, end_time, min_count, max_count, priority, allow_overstaff,
   template_type, weekdays, date_from, date_to, active, created_at, updated_at)
SELECT CONCAT(p.name, '-', sh.name, '-周', d.weekday),
       d.post_id, d.shift_id, sh.start_time, sh.end_time, COALESCE(d.required_count, 0), 0, 1, 0,
       'CUSTOM', CAST(d.weekday AS CHAR), '2000-01-01', '2099-12-31', 1, d.created_at, d.updated_at
FROM sch_demand d
JOIN sch_post p ON p.id = d.post_id
JOIN sch_shift sh ON sh.id = d.shift_id
WHERE d.deleted = 0
  AND NOT EXISTS (
    SELECT 1 FROM sch_coverage_demand c
    WHERE c.position_id = d.post_id
      AND c.shift_template_id = d.shift_id
      AND c.template_type = 'CUSTOM'
      AND c.weekdays = CAST(d.weekday AS CHAR)
      AND c.date_from = '2000-01-01'
  );

-- 旧排班 → 已发布计划（每个年月一个 v1）+ 分配
INSERT INTO sch_plan
  (name, year, month, date_from, date_to, version_no, status, solve_status, summary,
   generated_at, published_at, created_at, updated_at)
SELECT CONCAT(s.year, '年', s.month, '月排班表（旧版迁移）'), s.year, s.month,
       MAKEDATE(s.year, 1) + INTERVAL (s.month - 1) MONTH,
       LAST_DAY(MAKEDATE(s.year, 1) + INTERVAL (s.month - 1) MONTH),
       1, 'PUBLISHED', 'FEASIBLE', CONCAT('由旧排班表迁移，共 ', COUNT(*), ' 条'),
       MIN(COALESCE(s.created_at, NOW())), MAX(COALESCE(s.updated_at, s.created_at, NOW())), NOW(), NOW()
FROM sch_schedule s
WHERE s.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM sch_plan p WHERE p.year = s.year AND p.month = s.month AND p.version_no = 1)
GROUP BY s.year, s.month;

INSERT INTO sch_assignment
  (plan_id, work_date, position_id, shift_id, person_id, start_time, end_time, status, source, locked, confirmed, created_at, updated_at)
SELECT p.id,
       MAKEDATE(s.year, 1) + INTERVAL (s.month - 1) MONTH + INTERVAL (s.day - 1) DAY,
       COALESCE(NULLIF(s.post_id, 0), st.post_id), s.shift_id, s.staff_id,
       sh.start_time, sh.end_time, 'NORMAL',
       CASE WHEN s.source = 'MANUAL' THEN 'MANUAL' ELSE 'AUTO' END,
       0, 1, COALESCE(s.created_at, NOW()), COALESCE(s.updated_at, NOW())
FROM sch_schedule s
JOIN sch_plan p ON p.year = s.year AND p.month = s.month AND p.version_no = 1
JOIN sch_staff st ON st.id = s.staff_id
LEFT JOIN sch_shift sh ON sh.id = s.shift_id
WHERE s.deleted = 0
  AND s.shift_id IS NOT NULL
  AND NOT EXISTS (
    SELECT 1 FROM sch_assignment a
    WHERE a.plan_id = p.id
      AND a.person_id = s.staff_id
      AND a.work_date = MAKEDATE(s.year, 1) + INTERVAL (s.month - 1) MONTH + INTERVAL (s.day - 1) DAY
      AND a.shift_id = s.shift_id
  );
