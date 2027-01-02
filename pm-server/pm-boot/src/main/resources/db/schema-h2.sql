-- =====================================================================
-- 本地开发库（H2 / MySQL 兼容模式）表结构，随应用启动自动执行（幂等）
-- 生产环境请使用 sql/01-schema-mysql.sql
-- =====================================================================

-- ---------------------------- 系统 sys_ ----------------------------
CREATE TABLE IF NOT EXISTS sys_dept (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    parent_id  BIGINT       DEFAULT 0,
    code       VARCHAR(32),
    name       VARCHAR(64)  NOT NULL,
    leader     VARCHAR(64),
    sort_no    INT          DEFAULT 0,
    status     TINYINT      DEFAULT 1,
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT      DEFAULT 0,
    version    INT          DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_sys_dept_parent ON sys_dept (parent_id);

CREATE TABLE IF NOT EXISTS sys_user (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    username        VARCHAR(64)  NOT NULL,
    password_hash   VARCHAR(100) NOT NULL,
    real_name       VARCHAR(64),
    post            VARCHAR(64),
    phone           VARCHAR(32),
    dept_id         BIGINT       DEFAULT NULL,
    status          TINYINT      DEFAULT 1,
    must_change_pwd TINYINT      DEFAULT 0,
    last_login_at   DATETIME,
    created_by      BIGINT,
    created_at      DATETIME,
    updated_by      BIGINT,
    updated_at      DATETIME,
    deleted         TINYINT      DEFAULT 0,
    version         INT          DEFAULT 0,
    CONSTRAINT uk_sys_user_username UNIQUE (username)
);

CREATE TABLE IF NOT EXISTS sys_role (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    code       VARCHAR(32) NOT NULL,
    name       VARCHAR(64) NOT NULL,
    remark     VARCHAR(255),
    data_scope VARCHAR(16) DEFAULT 'ALL',
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0,
    CONSTRAINT uk_sys_role_code UNIQUE (code)
);

CREATE TABLE IF NOT EXISTS sys_user_role (
    id      BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    role_id BIGINT NOT NULL,
    CONSTRAINT uk_sys_user_role UNIQUE (user_id, role_id)
);

-- 老库补列：数据范围（部门 / 角色范围）
ALTER TABLE sys_user ADD COLUMN IF NOT EXISTS dept_id BIGINT DEFAULT NULL;
ALTER TABLE sys_role ADD COLUMN IF NOT EXISTS data_scope VARCHAR(16) DEFAULT 'ALL';

CREATE TABLE IF NOT EXISTS sys_permission (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    role_id     BIGINT      NOT NULL,
    module_code VARCHAR(32) NOT NULL,
    action      VARCHAR(32) NOT NULL,
    CONSTRAINT uk_sys_permission UNIQUE (role_id, module_code, action)
);

CREATE TABLE IF NOT EXISTS sys_dict (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    dict_type  VARCHAR(64) NOT NULL,
    dict_code  VARCHAR(64) NOT NULL,
    dict_label VARCHAR(64) NOT NULL,
    sort       INT DEFAULT 0,
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0,
    CONSTRAINT uk_sys_dict UNIQUE (dict_type, dict_code)
);

-- 只增不删的审计表
CREATE TABLE IF NOT EXISTS sys_audit_log (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id     BIGINT,
    user_name   VARCHAR(64),
    module      VARCHAR(32),
    action      VARCHAR(64),
    target_type VARCHAR(64),
    target_id   BIGINT,
    before_json TEXT,
    after_json  TEXT,
    ip          VARCHAR(64),
    created_at  DATETIME
);
CREATE INDEX IF NOT EXISTS idx_audit_module ON sys_audit_log (module);
CREATE INDEX IF NOT EXISTS idx_audit_created ON sys_audit_log (created_at);

CREATE TABLE IF NOT EXISTS sys_manage_pwd (
    id            BIGINT PRIMARY KEY,
    password_hash VARCHAR(100) NOT NULL,
    fail_count    INT DEFAULT 0,
    lock_until    DATETIME,
    updated_at    DATETIME
);

CREATE TABLE IF NOT EXISTS sys_archive_record (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    module       VARCHAR(32)  NOT NULL,
    object_type  VARCHAR(64),
    object_id    BIGINT,
    version_no   INT DEFAULT 1,
    file_name    VARCHAR(255) NOT NULL,
    file_path    VARCHAR(500) NOT NULL,
    md5          VARCHAR(64),
    size         BIGINT,
    trigger_type VARCHAR(32),
    created_by   BIGINT,
    created_at   DATETIME,
    updated_by   BIGINT,
    updated_at   DATETIME,
    deleted      TINYINT DEFAULT 0,
    version      INT     DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_archive_obj ON sys_archive_record (module, object_type, object_id);

CREATE TABLE IF NOT EXISTS sys_seq (
    id       BIGINT AUTO_INCREMENT PRIMARY KEY,
    seq_key  VARCHAR(128) NOT NULL,
    seq_date DATE         NOT NULL,
    cur_val  BIGINT       NOT NULL,
    CONSTRAINT uk_sys_seq UNIQUE (seq_key)
);

CREATE TABLE IF NOT EXISTS sys_job_log (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    job_name    VARCHAR(128),
    trigger_type VARCHAR(32),
    status      VARCHAR(16),
    message     VARCHAR(4000),
    started_at  DATETIME,
    finished_at DATETIME
);
CREATE INDEX IF NOT EXISTS idx_job_log_name ON sys_job_log (job_name);

CREATE TABLE IF NOT EXISTS sys_job_lock (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    job_name     VARCHAR(128) NOT NULL,
    locked_until DATETIME,
    locked_by    VARCHAR(64),
    CONSTRAINT uk_sys_job_lock UNIQUE (job_name)
);

CREATE TABLE IF NOT EXISTS sys_maintenance_mode (
    id         BIGINT PRIMARY KEY,
    enabled    TINYINT DEFAULT 0,
    reason     VARCHAR(255),
    started_at DATETIME
);

-- ---------------------------- 维保 mnt_ ----------------------------
-- 项目库：周期 + 起始月 + 基准日 是排程推算的三个输入
CREATE TABLE IF NOT EXISTS mnt_item (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    name           VARCHAR(200) NOT NULL,
    system         VARCHAR(32)  NOT NULL,
    mode           VARCHAR(16)  NOT NULL,
    cycle          VARCHAR(16)  NOT NULL,
    content        VARCHAR(2000),
    owner          VARCHAR(64),
    vendor         VARCHAR(100),
    contract_no    VARCHAR(64),
    contract_start DATE,
    contract_end   DATE,
    start_month    INT DEFAULT 1,
    anchor_day     INT DEFAULT 12,
    active         TINYINT DEFAULT 1,
    remark         VARCHAR(500),
    created_by     BIGINT,
    created_at     DATETIME,
    updated_by     BIGINT,
    updated_at     DATETIME,
    deleted        TINYINT DEFAULT 0,
    version        INT     DEFAULT 0,
    CONSTRAINT uk_mnt_item_name UNIQUE (name)
);
CREATE INDEX IF NOT EXISTS idx_item_system ON mnt_item (system);
CREATE INDEX IF NOT EXISTS idx_item_active ON mnt_item (active);

-- 作业：一条 = 一次。年度矩阵 / 月度派工单 / 现场登记读的都是它
CREATE TABLE IF NOT EXISTS mnt_work (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    year       INT  NOT NULL,
    item_id    BIGINT NOT NULL,
    month      INT  NOT NULL,
    seq        INT  NOT NULL DEFAULT 1,
    half       VARCHAR(8) DEFAULT '',
    cycle_code VARCHAR(16) NOT NULL,
    plan_date  DATE NOT NULL,
    status     VARCHAR(16) DEFAULT 'PENDING',
    done_date  DATE,
    inspector  VARCHAR(64),
    inspector_id BIGINT,
    work_order VARCHAR(64),
    note       VARCHAR(1000),
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0,
    -- 幂等键：同一项目同月第 N 次，重排时同槽位就地更新，登记与附件不丢
    CONSTRAINT uk_mnt_work_slot UNIQUE (year, item_id, month, seq)
);
CREATE INDEX IF NOT EXISTS idx_work_ym ON mnt_work (year, month);
CREATE INDEX IF NOT EXISTS idx_work_yi ON mnt_work (year, item_id);
CREATE INDEX IF NOT EXISTS idx_work_status ON mnt_work (status);
CREATE INDEX IF NOT EXISTS idx_work_date ON mnt_work (plan_date);

-- 老库补列：维保人用户 id（手填外部人员为空，姓名仍在 inspector）
ALTER TABLE mnt_work ADD COLUMN IF NOT EXISTS inspector_id BIGINT;

CREATE TABLE IF NOT EXISTS mnt_work_attach (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    work_id    BIGINT       NOT NULL,
    item_id    BIGINT,
    file_name  VARCHAR(255) NOT NULL,
    file_path  VARCHAR(500) NOT NULL,
    file_type  VARCHAR(32),
    file_size  BIGINT,
    md5        VARCHAR(64),
    kind       VARCHAR(16) DEFAULT 'photo',
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_attach_work ON mnt_work_attach (work_id);

-- 作业操作日志（只增不改，不继承 BaseEntity）
CREATE TABLE IF NOT EXISTS mnt_work_log (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    work_id       BIGINT       NOT NULL,
    action        VARCHAR(16)  NOT NULL,
    from_status   VARCHAR(16),
    to_status     VARCHAR(16),
    note          VARCHAR(500),
    operator_id   BIGINT,
    operator_name VARCHAR(64),
    created_at    DATETIME
);
CREATE INDEX IF NOT EXISTS idx_work_log_work ON mnt_work_log (work_id);

-- ================================================================
-- 培训管理 trn_
-- ================================================================

-- 年度培训计划：一个主题一条。是否已实施看 trn_record，不看 status
CREATE TABLE IF NOT EXISTS trn_plan (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    plan_no      VARCHAR(32)  NOT NULL,
    year         INT          NOT NULL,
    topic        VARCHAR(200) NOT NULL,
    content      VARCHAR(2000),
    trainer      VARCHAR(64),
    target       VARCHAR(200),
    plan_month   INT DEFAULT 1,
    months       VARCHAR(64),
    cycle        VARCHAR(16) DEFAULT 'YEAR',
    hours        DECIMAL(5,1) DEFAULT 1.0,
    form         VARCHAR(16) DEFAULT 'CENTER',
    status       VARCHAR(16) DEFAULT 'DRAFT',
    published_at DATETIME,
    published_by BIGINT,
    remark       VARCHAR(500),
    created_by   BIGINT,
    created_at   DATETIME,
    updated_by   BIGINT,
    updated_at   DATETIME,
    deleted      TINYINT DEFAULT 0,
    version      INT     DEFAULT 0,
    CONSTRAINT uk_trn_plan_no UNIQUE (plan_no)
);
CREATE INDEX IF NOT EXISTS idx_trn_plan_year ON trn_plan (year);
CREATE INDEX IF NOT EXISTS idx_trn_plan_month ON trn_plan (year, plan_month);
CREATE INDEX IF NOT EXISTS idx_trn_plan_status ON trn_plan (status);
-- 老库补列（H2 语法，重复执行安全）
ALTER TABLE trn_plan ADD COLUMN IF NOT EXISTS cycle VARCHAR(16) DEFAULT 'YEAR';
ALTER TABLE trn_plan ADD COLUMN IF NOT EXISTS months VARCHAR(64);
-- 老库补数据：没有 months 的先按原来的单个月份填上（周期推出的多月份由应用层兜底）
UPDATE trn_plan SET months = CAST(plan_month AS VARCHAR) WHERE months IS NULL;

-- 实施记录：一个计划允许多条（分批培训、补训）
CREATE TABLE IF NOT EXISTS trn_record (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    plan_id        BIGINT NOT NULL,
    actual_date    DATE   NOT NULL,
    attendee_json  TEXT,
    attendee_count INT DEFAULT 0,
    summary        VARCHAR(2000),
    created_by     BIGINT,
    created_at     DATETIME,
    updated_by     BIGINT,
    updated_at     DATETIME,
    deleted        TINYINT DEFAULT 0,
    version        INT     DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_trn_record_plan ON trn_record (plan_id);
CREATE INDEX IF NOT EXISTS idx_trn_record_date ON trn_record (actual_date);

-- 培训计划逐月状态：矩阵格子的三种颜色，只存人工设置过的格子
-- 培训计划逐月状态（矩阵三色：完成/待开始/逾期）
-- 注意：这张表靠「物理删除」维护 UNIQUE (plan_id, month)，deleted 列只为对齐 BaseEntity，
--       业务代码不要对它做逻辑删除，否则软删的行会一直占着唯一键（见 TrnPlanStatusMapper）
CREATE TABLE IF NOT EXISTS trn_plan_status (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    plan_id    BIGINT      NOT NULL,
    month      INT         NOT NULL,
    status     VARCHAR(16) NOT NULL,
    remark     VARCHAR(200),
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0,
    CONSTRAINT uk_trn_plan_status UNIQUE (plan_id, month)
);
CREATE INDEX IF NOT EXISTS idx_trn_plan_status_plan ON trn_plan_status (plan_id);

-- 培训材料：计划课件与记录材料共用。owner_type=PLAN 时 owner_id 为计划 id，RECORD 时为记录 id
CREATE TABLE IF NOT EXISTS trn_attach (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    owner_type VARCHAR(16)  NOT NULL DEFAULT 'PLAN',
    owner_id   BIGINT       NOT NULL,
    plan_id    BIGINT,
    kind       VARCHAR(16)  DEFAULT 'other',
    file_name  VARCHAR(255) NOT NULL,
    file_path  VARCHAR(500) NOT NULL,
    file_type  VARCHAR(32),
    file_size  BIGINT,
    md5        VARCHAR(64),
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_trn_attach_owner ON trn_attach (owner_type, owner_id);
CREATE INDEX IF NOT EXISTS idx_trn_attach_plan ON trn_attach (plan_id);

-- ============================================================ 排班管理 sch_
-- 岗位：休息规则 + 编制人数。每天要几个人由 sch_demand（岗位 × 班次 × 星期）决定
CREATE TABLE IF NOT EXISTS sch_post (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    name           VARCHAR(64)  NOT NULL,
    required_count INT          DEFAULT 1,
    schedulable    TINYINT      DEFAULT 1,
    -- 休息规则：CYCLE 上X休Y轮转 / MONTH_REST 月休N天 / WEEKEND 固定星期休
    rule_type      VARCHAR(16)  DEFAULT 'MONTH_REST',
    cycle_work     INT          DEFAULT 5,
    cycle_rest     INT          DEFAULT 2,
    month_rest     INT          DEFAULT 4,
    -- 固定休息的星期，1=周一 … 7=周日，逗号分隔，如 6,7
    rest_weekdays  VARCHAR(16)  DEFAULT '6,7',
    sort_no        INT          DEFAULT 0,
    active         TINYINT      DEFAULT 1,
    remark         VARCHAR(500),
    created_by     BIGINT,
    created_at     DATETIME,
    updated_by     BIGINT,
    updated_at     DATETIME,
    deleted        TINYINT      DEFAULT 0,
    version        INT          DEFAULT 0,
    CONSTRAINT uk_sch_post_name UNIQUE (name)
);

-- 老库升级：列已存在时 H2 会跳过（MySQL 生产库见 sql/02-migrate-schedule-demand.sql）
ALTER TABLE sch_post ADD COLUMN IF NOT EXISTS rule_type     VARCHAR(16) DEFAULT 'MONTH_REST';
ALTER TABLE sch_post ADD COLUMN IF NOT EXISTS cycle_work    INT DEFAULT 5;
ALTER TABLE sch_post ADD COLUMN IF NOT EXISTS cycle_rest    INT DEFAULT 2;
ALTER TABLE sch_post ADD COLUMN IF NOT EXISTS month_rest    INT DEFAULT 4;
ALTER TABLE sch_post ADD COLUMN IF NOT EXISTS rest_weekdays VARCHAR(16) DEFAULT '6,7';

-- 需求人数：岗位 × 班次 × 星期（1=周一 … 7=周日）。这是排班的唯一人数口径
CREATE TABLE IF NOT EXISTS sch_demand (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    post_id        BIGINT       NOT NULL,
    shift_id       BIGINT       NOT NULL,
    weekday        INT          NOT NULL,
    required_count INT          DEFAULT 0,
    created_by     BIGINT,
    created_at     DATETIME,
    updated_by     BIGINT,
    updated_at     DATETIME,
    deleted        TINYINT      DEFAULT 0,
    version        INT          DEFAULT 0,
    CONSTRAINT uk_sch_demand UNIQUE (post_id, shift_id, weekday)
);
CREATE INDEX IF NOT EXISTS idx_sch_demand_post ON sch_demand (post_id);

-- 人员：可排时间/技能/请假日期均为文本，请假日期逗号分隔 yyyy-MM-dd
CREATE TABLE IF NOT EXISTS sch_staff (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    name           VARCHAR(64)  NOT NULL,
    post_id        BIGINT       NOT NULL,
    phone          VARCHAR(32),
    skills         VARCHAR(200),
    available_time VARCHAR(200),
    leave_dates    VARCHAR(2000),
    sort_no        INT          DEFAULT 0,
    active         TINYINT      DEFAULT 1,
    remark         VARCHAR(500),
    created_by     BIGINT,
    created_at     DATETIME,
    updated_by     BIGINT,
    updated_at     DATETIME,
    deleted        TINYINT      DEFAULT 0,
    version        INT          DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_sch_staff_post ON sch_staff (post_id);

-- 班次：起止时间存 HH:mm，跨天班（如 20:00-08:00）cross_day=1
CREATE TABLE IF NOT EXISTS sch_shift (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    name           VARCHAR(32)  NOT NULL,
    short_name     VARCHAR(8),
    start_time     VARCHAR(8),
    end_time       VARCHAR(8),
    cross_day      TINYINT      DEFAULT 0,
    color          VARCHAR(16),
    required_count INT          DEFAULT 1,
    sort_no        INT          DEFAULT 0,
    active         TINYINT      DEFAULT 1,
    remark         VARCHAR(500),
    created_by     BIGINT,
    created_at     DATETIME,
    updated_by     BIGINT,
    updated_at     DATETIME,
    deleted        TINYINT      DEFAULT 0,
    version        INT          DEFAULT 0,
    CONSTRAINT uk_sch_shift_name UNIQUE (name)
);

-- 排班明细：一天一人最多一条（唯一键兜底），只存要上班的格
CREATE TABLE IF NOT EXISTS sch_schedule (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    year            INT          NOT NULL,
    month           INT          NOT NULL,
    day             INT          NOT NULL,
    staff_id        BIGINT       NOT NULL,
    post_id         BIGINT,
    shift_id        BIGINT       NOT NULL,
    status          VARCHAR(8)   DEFAULT 'WORK',
    source          VARCHAR(8)   DEFAULT 'AUTO',
    -- 替岗：替谁上的这一班（被替人当天请假/休息），0/NULL 表示正常出勤
    substitute_for  BIGINT,
    is_substitute   TINYINT      DEFAULT 0,
    remark          VARCHAR(255),
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT      DEFAULT 0,
    version    INT          DEFAULT 0,
    CONSTRAINT uk_sch_schedule UNIQUE (year, month, day, staff_id)
);
ALTER TABLE sch_schedule ADD COLUMN IF NOT EXISTS substitute_for BIGINT;
ALTER TABLE sch_schedule ADD COLUMN IF NOT EXISTS is_substitute  TINYINT DEFAULT 0;
CREATE INDEX IF NOT EXISTS idx_sch_schedule_ym ON sch_schedule (year, month);
CREATE INDEX IF NOT EXISTS idx_sch_schedule_staff ON sch_schedule (staff_id, year, month);

-- 版本快照：保存/确认/回滚各生成一条，回滚不改历史
CREATE TABLE IF NOT EXISTS sch_version (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    year           INT           NOT NULL,
    month          INT           NOT NULL,
    version_no     INT           NOT NULL,
    action         VARCHAR(16)   DEFAULT 'SAVE',
    cell_count     INT           DEFAULT 0,
    change_summary VARCHAR(1000),
    snapshot_json  TEXT,
    created_by     BIGINT,
    created_at     DATETIME,
    updated_by     BIGINT,
    updated_at     DATETIME,
    deleted        TINYINT       DEFAULT 0,
    version        INT           DEFAULT 0,
    CONSTRAINT uk_sch_version UNIQUE (year, month, version_no)
);
CREATE INDEX IF NOT EXISTS idx_sch_version_ym ON sch_version (year, month);

-- ============================================================ 排班管理 V2（重做）
-- 旧表（sch_post/sch_staff/sch_shift/sch_schedule/sch_demand/sch_version）保留不再写入，
-- 升级时由 sql/17-schedule-v2.sql 把旧数据搬到下面这套新表。开发库（H2）全新空表即可。

CREATE TABLE IF NOT EXISTS sch_team (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    name            VARCHAR(64)  NOT NULL,
    team_type       VARCHAR(16)  DEFAULT 'OTHER',
    leader_staff_id BIGINT,
    sort_no         INT          DEFAULT 0,
    active          TINYINT      DEFAULT 1,
    remark          VARCHAR(500),
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0,
    CONSTRAINT uk_sch_team_name UNIQUE (name)
);

CREATE TABLE IF NOT EXISTS sch_qualification (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    code         VARCHAR(32)  NOT NULL,
    name         VARCHAR(64)  NOT NULL,
    valid_months INT          DEFAULT 0,
    remark       VARCHAR(500),
    active       TINYINT      DEFAULT 1,
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0,
    CONSTRAINT uk_sch_qual_code UNIQUE (code),
    CONSTRAINT uk_sch_qual_name UNIQUE (name)
);

CREATE TABLE IF NOT EXISTS sch_shift_template (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    name           VARCHAR(32)  NOT NULL,
    short_name     VARCHAR(8),
    start_time     VARCHAR(8),
    end_time       VARCHAR(8),
    cross_day      TINYINT      DEFAULT 0,
    night          TINYINT      DEFAULT 0,
    duration_hours DECIMAL(5,2) DEFAULT 8,
    segments       VARCHAR(200),
    color          VARCHAR(16),
    sort_no        INT          DEFAULT 0,
    active         TINYINT      DEFAULT 1,
    remark         VARCHAR(500),
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0,
    CONSTRAINT uk_sch_shift_tpl_name UNIQUE (name)
);

CREATE TABLE IF NOT EXISTS sch_position (
    id                    BIGINT AUTO_INCREMENT PRIMARY KEY,
    name                  VARCHAR(64)  NOT NULL,
    team_id               BIGINT,
    headcount             INT          DEFAULT 1,
    schedulable           TINYINT      DEFAULT 1,
    require_cert          TINYINT      DEFAULT 0,
    qualification_id      BIGINT,
    allow_multi_position  TINYINT      DEFAULT 1,
    max_night_streak      INT          DEFAULT 3,
    min_rest_hours        INT          DEFAULT 11,
    sort_no               INT          DEFAULT 0,
    active                TINYINT      DEFAULT 1,
    remark                VARCHAR(500),
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0,
    CONSTRAINT uk_sch_position_name UNIQUE (name)
);
CREATE INDEX IF NOT EXISTS idx_sch_position_team ON sch_position (team_id);

CREATE TABLE IF NOT EXISTS sch_person (
    id                   BIGINT AUTO_INCREMENT PRIMARY KEY,
    name                 VARCHAR(64)  NOT NULL,
    staff_no             VARCHAR(32),
    phone                VARCHAR(32),
    team_id              BIGINT,
    primary_position_id  BIGINT,
    employment_status    VARCHAR(16)  DEFAULT 'ACTIVE',
    hire_date            DATE,
    allow_night          TINYINT      DEFAULT 1,
    preferred_shift_id   BIGINT,
    holiday_work         TINYINT      DEFAULT 1,
    max_weekly_hours     INT,
    max_continuous_days  INT,
    min_rest_hours       INT,
    user_id              BIGINT,
    sort_no              INT          DEFAULT 0,
    active               TINYINT      DEFAULT 1,
    remark               VARCHAR(500),
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_sch_person_team ON sch_person (team_id);
CREATE INDEX IF NOT EXISTS idx_sch_person_pos ON sch_person (primary_position_id);
CREATE INDEX IF NOT EXISTS idx_sch_person_user ON sch_person (user_id);

CREATE TABLE IF NOT EXISTS sch_person_position (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    person_id     BIGINT  NOT NULL,
    position_id   BIGINT  NOT NULL,
    primary_flag  TINYINT DEFAULT 0,
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0,
    CONSTRAINT uk_sch_person_position UNIQUE (person_id, position_id)
);

CREATE TABLE IF NOT EXISTS sch_person_qual (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    person_id       BIGINT       NOT NULL,
    qualification_id BIGINT      NOT NULL,
    cert_no         VARCHAR(64),
    valid_from      DATE,
    valid_to        DATE,
    status          VARCHAR(16)  DEFAULT 'VALID',
    remark          VARCHAR(500),
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_sch_person_qual_person ON sch_person_qual (person_id);
CREATE INDEX IF NOT EXISTS idx_sch_person_qual_valid ON sch_person_qual (valid_to);

CREATE TABLE IF NOT EXISTS sch_rest_rule (
    id                   BIGINT AUTO_INCREMENT PRIMARY KEY,
    scope                VARCHAR(16)  NOT NULL,
    scope_id             BIGINT       DEFAULT 0,
    max_shifts_per_day   INT          DEFAULT 1,
    max_weekly_hours     INT          DEFAULT 40,
    max_weekly_days      INT          DEFAULT 6,
    max_continuous_days  INT          DEFAULT 6,
    min_rest_hours       INT          DEFAULT 11,
    night_rest           TINYINT      DEFAULT 1,
    max_night_streak     INT          DEFAULT 3,
    holiday_work_allowed TINYINT      DEFAULT 1,
    fixed_rest_weekdays  VARCHAR(16)  DEFAULT '',
    allow_swap           TINYINT      DEFAULT 1,
    allow_consecutive    TINYINT      DEFAULT 1,
    hard_codes           VARCHAR(500) DEFAULT 'maxShiftsPerDay,maxWeeklyHours,maxWeeklyDays,maxContinuousDays,minRestHours,nightRest,maxNightStreak,holidayWork,fixedRest,leaveBlock',
    remark               VARCHAR(500),
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0,
    CONSTRAINT uk_sch_rest_rule_scope UNIQUE (scope, scope_id)
);

CREATE TABLE IF NOT EXISTS sch_coverage_demand (
    id                BIGINT AUTO_INCREMENT PRIMARY KEY,
    name              VARCHAR(100),
    position_id       BIGINT       NOT NULL,
    shift_template_id BIGINT       NOT NULL,
    start_time        VARCHAR(8),
    end_time          VARCHAR(8),
    min_count         INT          DEFAULT 1,
    max_count         INT          DEFAULT 0,
    priority          INT          DEFAULT 1,
    allow_overstaff   TINYINT      DEFAULT 0,
    template_type     VARCHAR(16)  DEFAULT 'DAILY',
    weekdays          VARCHAR(16),
    date_from         DATE         NOT NULL,
    date_to           DATE,
    active            TINYINT      DEFAULT 1,
    remark            VARCHAR(500),
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_sch_cov_pos ON sch_coverage_demand (position_id);
CREATE INDEX IF NOT EXISTS idx_sch_cov_shift ON sch_coverage_demand (shift_template_id);

CREATE TABLE IF NOT EXISTS sch_leave_request (
    id               BIGINT AUTO_INCREMENT PRIMARY KEY,
    person_id        BIGINT       NOT NULL,
    leave_type       VARCHAR(16)  DEFAULT 'PERSONAL',
    start_date       DATE         NOT NULL,
    end_date         DATE         NOT NULL,
    start_time       VARCHAR(8),
    end_time         VARCHAR(8),
    reason           VARCHAR(500),
    status           VARCHAR(16)  DEFAULT 'PENDING',
    approver_id      BIGINT,
    approved_at      DATETIME,
    approve_remark   VARCHAR(500),
    attachment       VARCHAR(500),
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_sch_leave_person ON sch_leave_request (person_id);
CREATE INDEX IF NOT EXISTS idx_sch_leave_status ON sch_leave_request (status);

CREATE TABLE IF NOT EXISTS sch_swap_request (
    id                    BIGINT AUTO_INCREMENT PRIMARY KEY,
    requester_person_id   BIGINT       NOT NULL,
    origin_assignment_id  BIGINT,
    origin_date           DATE         NOT NULL,
    origin_shift_id       BIGINT,
    origin_position_id    BIGINT,
    target_person_id      BIGINT,
    target_date           DATE,
    target_shift_id       BIGINT,
    swap_type             VARCHAR(16)  DEFAULT 'SWAP',
    reason                VARCHAR(500),
    status                VARCHAR(16)  DEFAULT 'PENDING',
    validation_json       TEXT,
    approver_id           BIGINT,
    approved_at           DATETIME,
    approve_remark        VARCHAR(500),
    plan_id               BIGINT,
    result_plan_id        BIGINT,
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_sch_swap_requester ON sch_swap_request (requester_person_id);
CREATE INDEX IF NOT EXISTS idx_sch_swap_status ON sch_swap_request (status);

CREATE TABLE IF NOT EXISTS sch_plan (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    name          VARCHAR(100),
    year          INT          NOT NULL,
    month         INT          NOT NULL,
    date_from     DATE         NOT NULL,
    date_to       DATE         NOT NULL,
    version_no    INT          NOT NULL DEFAULT 1,
    status        VARCHAR(16)  DEFAULT 'DRAFT',
    parent_id     BIGINT,
    strategy      VARCHAR(16),
    solve_status  VARCHAR(16),
    soft_score    INT,
    summary       VARCHAR(1000),
    generated_at  DATETIME,
    generated_by  BIGINT,
    published_at  DATETIME,
    published_by  BIGINT,
    remark        VARCHAR(500),
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0,
    CONSTRAINT uk_sch_plan_version UNIQUE (year, month, version_no)
);
CREATE INDEX IF NOT EXISTS idx_sch_plan_status ON sch_plan (status);

CREATE TABLE IF NOT EXISTS sch_assignment (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    plan_id      BIGINT       NOT NULL,
    work_date    DATE         NOT NULL,
    position_id  BIGINT       NOT NULL,
    shift_id     BIGINT       NOT NULL,
    person_id    BIGINT       NOT NULL,
    start_time   VARCHAR(8),
    end_time     VARCHAR(8),
    status       VARCHAR(16)  DEFAULT 'NORMAL',
    source       VARCHAR(16)  DEFAULT 'AUTO',
    locked       TINYINT      DEFAULT 0,
    confirmed    TINYINT      DEFAULT 0,
    confirmed_at DATETIME,
    remark       VARCHAR(255),
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_sch_assign_plan_date ON sch_assignment (plan_id, work_date);
CREATE INDEX IF NOT EXISTS idx_sch_assign_person_date ON sch_assignment (person_id, work_date);

CREATE TABLE IF NOT EXISTS sch_change_request (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    change_type    VARCHAR(24)  NOT NULL,
    target_type    VARCHAR(16)  DEFAULT 'PERSON',
    target_id      BIGINT,
    date_from      DATE,
    date_to        DATE,
    description    VARCHAR(1000),
    status         VARCHAR(16)  DEFAULT 'OPEN',
    impact_json    TEXT,
    result_plan_id BIGINT,
    handled_by     BIGINT,
    handled_at     DATETIME,
    remark         VARCHAR(500),
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_sch_change_status ON sch_change_request (status);

CREATE TABLE IF NOT EXISTS sch_notice (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    receiver_type VARCHAR(8)   DEFAULT 'PERSON',
    receiver_id   BIGINT,
    kind          VARCHAR(16),
    title         VARCHAR(200),
    content       VARCHAR(1000),
    ref_type      VARCHAR(24),
    ref_id        BIGINT,
    read_flag     TINYINT      DEFAULT 0,
    read_at       DATETIME,
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_sch_notice_receiver ON sch_notice (receiver_type, receiver_id);

CREATE TABLE IF NOT EXISTS sch_config (
    id        BIGINT AUTO_INCREMENT PRIMARY KEY,
    cfg_key   VARCHAR(64)  NOT NULL,
    cfg_value VARCHAR(500),
    remark    VARCHAR(255),
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0,
    CONSTRAINT uk_sch_config_key UNIQUE (cfg_key)
);

CREATE TABLE IF NOT EXISTS sch_holiday (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    holiday_date DATE         NOT NULL,
    name         VARCHAR(64),
    holiday_type VARCHAR(16)  DEFAULT 'HOLIDAY',
    remark       VARCHAR(255),
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0,
    CONSTRAINT uk_sch_holiday_date UNIQUE (holiday_date)
);

-- ============================================================ 合同管理 ctr_
-- 合同台账：合同号唯一。status 存 ACTIVE/EXPIRED/TERMINATED；
-- 展示状态按 effective_end 与今天实时计算，refresh-status 负责批量落库。
CREATE TABLE IF NOT EXISTS ctr_contract (
    id               BIGINT AUTO_INCREMENT PRIMARY KEY,
    contract_no      VARCHAR(64)  NOT NULL,
    name             VARCHAR(200) NOT NULL,
    party_b          VARCHAR(200),
    supplier_id      BIGINT,
    contract_type    VARCHAR(16)  DEFAULT 'SERVICE',
    sign_date        DATE,
    effective_start  DATE,
    effective_end    DATE,
    amount           DECIMAL(14,2) DEFAULT 0,
    pay_method       VARCHAR(32),
    contact          VARCHAR(64),
    phone            VARCHAR(32),
    file_path        VARCHAR(500),
    file_name        VARCHAR(255),
    status           VARCHAR(16)  DEFAULT 'ACTIVE',
    terminate_date   DATE,
    terminate_reason VARCHAR(500),
    remark           VARCHAR(500),
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0,
    CONSTRAINT uk_ctr_contract_no UNIQUE (contract_no)
);
CREATE INDEX IF NOT EXISTS idx_ctr_contract_status ON ctr_contract (status);
CREATE INDEX IF NOT EXISTS idx_ctr_contract_end ON ctr_contract (effective_end);
CREATE INDEX IF NOT EXISTS idx_ctr_contract_type ON ctr_contract (contract_type);
-- 供应商模块引入：合同关联供应商（存量库补列，H2 支持 IF NOT EXISTS）
ALTER TABLE ctr_contract ADD COLUMN IF NOT EXISTS supplier_id BIGINT;
CREATE INDEX IF NOT EXISTS idx_ctr_sup ON ctr_contract (supplier_id);

-- 合同 ↔ 维保项目关联
CREATE TABLE IF NOT EXISTS ctr_item_rel (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    contract_id BIGINT NOT NULL,
    item_id     BIGINT NOT NULL,
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0,
    CONSTRAINT uk_ctr_item_rel UNIQUE (contract_id, item_id)
);
CREATE INDEX IF NOT EXISTS idx_ctr_item_rel_item ON ctr_item_rel (item_id);

-- ---------------------------------------------------------------- 工程施工
CREATE TABLE IF NOT EXISTS prj_project (
    id               BIGINT AUTO_INCREMENT PRIMARY KEY,
    project_no       VARCHAR(64)   NOT NULL,
    name             VARCHAR(200)  NOT NULL,
    project_type     VARCHAR(16)   DEFAULT 'RENOVATE',
    contractor       VARCHAR(200),
    owner            VARCHAR(64),
    owner_phone      VARCHAR(32),
    amount           DECIMAL(14,2) DEFAULT 0,
    start_date       DATE,
    plan_end_date    DATE,
    actual_end_date  DATE,
    progress         INT           DEFAULT 0,
    status           VARCHAR(16)   DEFAULT 'PLANNING',
    last_report_date DATE,
    remark           VARCHAR(500),
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0,
    CONSTRAINT uk_prj_project_no UNIQUE (project_no)
);
CREATE INDEX IF NOT EXISTS idx_prj_project_status ON prj_project (status);
CREATE INDEX IF NOT EXISTS idx_prj_project_plan_end ON prj_project (plan_end_date);
CREATE INDEX IF NOT EXISTS idx_prj_project_type ON prj_project (project_type);

-- 状态口径调整（2026-12-03）：PLANNING 规划中 / BIDDING 招标中 / PREPARING 准备中 /
-- DOING 施工中 / DONE 已完工 / ACCEPTED 已验收。旧的 PAUSED（暂停）已取消，存量归到施工中。
UPDATE prj_project SET status = 'DOING' WHERE status = 'PAUSED';

CREATE TABLE IF NOT EXISTS prj_progress (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    project_id      BIGINT        NOT NULL,
    report_date     DATE          NOT NULL,
    progress        INT           NOT NULL,
    note            VARCHAR(1000),
    photo_paths     CLOB,
    submitted_by    VARCHAR(64),
    rollback_flag   TINYINT       DEFAULT 0,
    rollback_reason VARCHAR(500),
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_prj_progress_project ON prj_progress (project_id);
CREATE INDEX IF NOT EXISTS idx_prj_progress_date ON prj_progress (report_date);

CREATE TABLE IF NOT EXISTS prj_archive (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    project_id    BIGINT       NOT NULL,
    category      VARCHAR(32)  NOT NULL,
    file_name     VARCHAR(255) NOT NULL,
    file_path     VARCHAR(500) NOT NULL,
    file_size     BIGINT       DEFAULT 0,
    required_flag TINYINT      DEFAULT 0,
    remark        VARCHAR(500),
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_prj_archive_project ON prj_archive (project_id);
CREATE INDEX IF NOT EXISTS idx_prj_archive_category ON prj_archive (project_id, category);

-- ---------------------------------------------------------------- 文件管理（doc_，原作业文件）
-- 一份文件一行台账；版本单独存 doc_version，version_no 递增，当前版本 = doc_file.version_no
CREATE TABLE IF NOT EXISTS doc_file (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    file_no       VARCHAR(64)  NOT NULL,
    name          VARCHAR(200) NOT NULL,
    category      VARCHAR(32)  NOT NULL,
    folder_id     BIGINT       DEFAULT 0,
    apply_post    VARCHAR(200),
    version_no    INT          DEFAULT 0,
    publish_date  DATE,
    effective_date DATE,
    author        VARCHAR(64),
    reviewer      VARCHAR(64),
    status        VARCHAR(16)  DEFAULT 'DRAFT',
    ver_path      VARCHAR(500),
    ver_name      VARCHAR(255),
    ver_size      BIGINT       DEFAULT 0,
    remark        VARCHAR(500),
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0,
    CONSTRAINT uk_doc_file_no UNIQUE (file_no)
);
-- 已存在的本地 H2 库补列（新建表已有则跳过）
ALTER TABLE doc_file ADD COLUMN IF NOT EXISTS folder_id BIGINT DEFAULT 0;
CREATE INDEX IF NOT EXISTS idx_doc_file_category ON doc_file (category);
CREATE INDEX IF NOT EXISTS idx_doc_file_status ON doc_file (status);
CREATE INDEX IF NOT EXISTS idx_doc_file_post ON doc_file (apply_post);
CREATE INDEX IF NOT EXISTS idx_doc_file_folder ON doc_file (folder_id);

CREATE TABLE IF NOT EXISTS doc_version (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    file_id     BIGINT       NOT NULL,
    version_no  INT          NOT NULL,
    file_name   VARCHAR(255) NOT NULL,
    file_path   VARCHAR(500) NOT NULL,
    file_size   BIGINT       DEFAULT 0,
    md5         VARCHAR(64),
    change_note VARCHAR(500),
    uploaded_by VARCHAR(64),
    uploaded_at DATETIME,
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0,
    CONSTRAINT uk_doc_version_no UNIQUE (file_id, version_no)
);
CREATE INDEX IF NOT EXISTS idx_doc_version_file ON doc_version (file_id);

-- 文件管理（1.3.21）：文件夹树 + 自定义类别（与 sql/18-file-manager.sql 同步）
CREATE TABLE IF NOT EXISTS doc_folder (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    parent_id   BIGINT       DEFAULT 0,
    name        VARCHAR(100) NOT NULL,
    path        VARCHAR(500),
    depth       INT          DEFAULT 1,
    sort_no     INT          DEFAULT 0,
    remark      VARCHAR(500),
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_doc_folder_parent ON doc_folder (parent_id);
CREATE INDEX IF NOT EXISTS idx_doc_folder_path ON doc_folder (path);

CREATE TABLE IF NOT EXISTS doc_category (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    code        VARCHAR(32)  NOT NULL,
    name        VARCHAR(64)  NOT NULL,
    sort_no     INT          DEFAULT 100,
    active      TINYINT      DEFAULT 1,
    remark      VARCHAR(500),
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0,
    CONSTRAINT uk_doc_category_code UNIQUE (code)
);
CREATE INDEX IF NOT EXISTS idx_doc_category_sort ON doc_category (sort_no);

-- 内置类别种子（幂等；NOT EXISTS 不带 deleted 过滤，删了不会复活）
INSERT INTO doc_category (code, name, sort_no, active, remark, created_at, updated_at)
SELECT 'GUIDE', '作业指导书', 1, 1, '内置类别（原作业文件模块）', NOW(), NOW() FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM doc_category WHERE code = 'GUIDE');
INSERT INTO doc_category (code, name, sort_no, active, remark, created_at, updated_at)
SELECT 'RULE', '操作规程', 2, 1, '内置类别（原作业文件模块）', NOW(), NOW() FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM doc_category WHERE code = 'RULE');
INSERT INTO doc_category (code, name, sort_no, active, remark, created_at, updated_at)
SELECT 'EMERGENCY', '应急预案', 3, 1, '内置类别（原作业文件模块）', NOW(), NOW() FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM doc_category WHERE code = 'EMERGENCY');

-- ---------------------------- 设备台账 eqp_ ----------------------------
-- 位置树：园区 → 楼栋 → 楼层 → 机房 / 区域
CREATE TABLE IF NOT EXISTS eqp_location (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    code       VARCHAR(32)  NOT NULL,
    name       VARCHAR(100) NOT NULL,
    parent_id  BIGINT       DEFAULT 0,
    level      VARCHAR(16)  DEFAULT 'AREA',
    path       VARCHAR(500),
    manager    VARCHAR(64),
    sort       INT          DEFAULT 100,
    active     TINYINT      DEFAULT 1,
    remark     VARCHAR(500),
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0,
    CONSTRAINT uk_eqp_location_code UNIQUE (code)
);
CREATE INDEX IF NOT EXISTS idx_eqp_location_parent ON eqp_location (parent_id);
CREATE INDEX IF NOT EXISTS idx_eqp_location_path ON eqp_location (path);

-- 设备分类树：分类决定系统、参数模板与编号缩写
CREATE TABLE IF NOT EXISTS eqp_category (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    code           VARCHAR(32)  NOT NULL,
    name           VARCHAR(100) NOT NULL,
    parent_id      BIGINT       DEFAULT 0,
    system         VARCHAR(32),
    default_cycle  VARCHAR(16),
    default_mode   VARCHAR(16),
    param_template TEXT,
    abbr           VARCHAR(12),
    sort           INT          DEFAULT 100,
    active         TINYINT      DEFAULT 1,
    remark         VARCHAR(500),
    created_by     BIGINT,
    created_at     DATETIME,
    updated_by     BIGINT,
    updated_at     DATETIME,
    deleted        TINYINT DEFAULT 0,
    version        INT     DEFAULT 0,
    CONSTRAINT uk_eqp_category_code UNIQUE (code)
);
CREATE INDEX IF NOT EXISTS idx_eqp_category_parent ON eqp_category (parent_id);
CREATE INDEX IF NOT EXISTS idx_eqp_category_system ON eqp_category (system);

-- 设备台账：一物一码
CREATE TABLE IF NOT EXISTS eqp_asset (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    eqp_no        VARCHAR(64)  NOT NULL,
    asset_no      VARCHAR(64),
    name          VARCHAR(200) NOT NULL,
    category_id   BIGINT,
    system        VARCHAR(32),
    location_id   BIGINT,
    install_place VARCHAR(200),
    brand         VARCHAR(64),
    model         VARCHAR(100),
    serial_no     VARCHAR(64),
    power         VARCHAR(32),
    spec          VARCHAR(200),
    keeper        VARCHAR(64),
    vendor        VARCHAR(100),
    contract_id   BIGINT,
    install_date  DATE,
    accept_date   DATE,
    warranty_end  DATE,
    design_life   INT,
    scrap_date    DATE,
    status        VARCHAR(16) DEFAULT 'IN_USE',
    critical      VARCHAR(2)  DEFAULT 'B',
    active        TINYINT     DEFAULT 1,
    qty           INT         DEFAULT 1,
    remark        VARCHAR(500),
    qr_printed_at DATETIME,
    keeper_id     BIGINT,
    qr_ver        INT         NOT NULL DEFAULT 1,
    created_by    BIGINT,
    created_at    DATETIME,
    updated_by    BIGINT,
    updated_at    DATETIME,
    deleted       TINYINT DEFAULT 0,
    version       INT     DEFAULT 0,
    CONSTRAINT uk_eqp_asset_no UNIQUE (eqp_no)
);
CREATE INDEX IF NOT EXISTS idx_eqp_asset_cat ON eqp_asset (category_id);
CREATE INDEX IF NOT EXISTS idx_eqp_asset_loc ON eqp_asset (location_id);
CREATE INDEX IF NOT EXISTS idx_eqp_asset_status ON eqp_asset (status);
CREATE INDEX IF NOT EXISTS idx_eqp_asset_system ON eqp_asset (system);
CREATE INDEX IF NOT EXISTS idx_eqp_asset_active ON eqp_asset (active);

-- 技术参数：按分类模板生成的 KV 行
CREATE TABLE IF NOT EXISTS eqp_param (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    asset_id   BIGINT       NOT NULL,
    code       VARCHAR(32),
    name       VARCHAR(64)  NOT NULL,
    param_value VARCHAR(200),
    unit       VARCHAR(32),
    sort       INT          DEFAULT 100,
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_eqp_param_asset ON eqp_param (asset_id);

-- 异动履历：状态变更 / 调拨 / 维修 / 报废
CREATE TABLE IF NOT EXISTS eqp_log (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    asset_id    BIGINT      NOT NULL,
    type        VARCHAR(16) NOT NULL,
    before_json TEXT,
    after_json  TEXT,
    reason      VARCHAR(500),
    operator    VARCHAR(64),
    created_by  BIGINT,
    created_at  DATETIME,
    updated_by  BIGINT,
    updated_at  DATETIME,
    deleted     TINYINT DEFAULT 0,
    version     INT     DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_eqp_log_asset ON eqp_log (asset_id);

-- 附件：铭牌照 / 合格证 / 说明书 / 验收单
CREATE TABLE IF NOT EXISTS eqp_attach (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    asset_id     BIGINT       NOT NULL,
    kind         VARCHAR(16)  DEFAULT 'OTHER',
    file_name    VARCHAR(255) NOT NULL,
    file_path    VARCHAR(500) NOT NULL,
    file_size    BIGINT       DEFAULT 0,
    content_type VARCHAR(128),
    remark       VARCHAR(500),
    md5          VARCHAR(64),
    created_by   BIGINT,
    created_at   DATETIME,
    updated_by   BIGINT,
    updated_at   DATETIME,
    deleted      TINYINT DEFAULT 0,
    version      INT     DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_eqp_attach_asset ON eqp_attach (asset_id);

-- 老库补列：设备附件补 MD5（预览缓存 key 不再用路径哈希）
ALTER TABLE eqp_attach ADD COLUMN IF NOT EXISTS md5 VARCHAR(64);

-- 老库补列：维保项目挂设备（可空，不挂也能正常排程）
ALTER TABLE mnt_item ADD COLUMN IF NOT EXISTS eqp_id BIGINT;
CREATE INDEX IF NOT EXISTS idx_mnt_item_eqp ON mnt_item (eqp_id);

-- ================================================================
-- 维保报告 mnt_report_*
-- ================================================================

-- 报告设备模板：一类设备系统一条，保养类别放 mnt_report_tpl_cat
CREATE TABLE IF NOT EXISTS mnt_report_tpl (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    sys_code    VARCHAR(32)  NOT NULL,
    sys_name    VARCHAR(64)  NOT NULL,
    short_name  VARCHAR(32)  DEFAULT '',
    mnt_system  VARCHAR(32)  DEFAULT 'OTHER',
    doc_no      VARCHAR(64)  DEFAULT '',
    doc_version VARCHAR(16)  DEFAULT '',
    eff_date    VARCHAR(32)  DEFAULT '',
    sort_no     INT          DEFAULT 0,
    active      TINYINT      DEFAULT 1,
    created_by  BIGINT,
    created_at  DATETIME,
    updated_by  BIGINT,
    updated_at  DATETIME,
    deleted     TINYINT DEFAULT 0,
    version     INT     DEFAULT 0,
    CONSTRAINT uk_report_tpl_code UNIQUE (sys_code)
);

-- 保养类别：检查项一项一行、材料可多行，均以换行分隔存文本
CREATE TABLE IF NOT EXISTS mnt_report_tpl_cat (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    tpl_id     BIGINT        NOT NULL,
    cat_code   VARCHAR(32)   NOT NULL,
    cat_name   VARCHAR(64)   NOT NULL,
    items      TEXT,
    materials  TEXT,
    items_json TEXT,
    sort_no    INT           DEFAULT 0,
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0,
    CONSTRAINT uk_report_tpl_cat UNIQUE (tpl_id, cat_code)
);
CREATE INDEX IF NOT EXISTS idx_report_cat_tpl ON mnt_report_tpl_cat (tpl_id);

-- 维保报告：文本存库、照片只存浏览器本地（photo_pages 仅记录页结构与说明文字）
CREATE TABLE IF NOT EXISTS mnt_report (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    sys_code      VARCHAR(32)  NOT NULL,
    sys_name      VARCHAR(64)  DEFAULT '',
    tpl_code      VARCHAR(32)  NOT NULL,
    tpl_name      VARCHAR(64)  DEFAULT '',
    title_prefix  VARCHAR(64)  DEFAULT '',
    report_year   INT,
    report_month  INT          DEFAULT 1,
    status        VARCHAR(16)  DEFAULT 'DRAFT',
    doc_no        VARCHAR(64)  DEFAULT '',
    doc_version   VARCHAR(16)  DEFAULT '',
    eff_date      VARCHAR(32)  DEFAULT '',
    seq           VARCHAR(32)  DEFAULT '',
    dev_no        VARCHAR(64)  DEFAULT '',
    dev_name      VARCHAR(128) DEFAULT '',
    dev_model     VARCHAR(128) DEFAULT '',
    dev_loc       VARCHAR(128) DEFAULT '',
    care_type     VARCHAR(64)  DEFAULT '',
    care_time     VARCHAR(64)  DEFAULT '',
    owner         VARCHAR(64)  DEFAULT '',
    vendor        VARCHAR(128) DEFAULT '',
    worker        VARCHAR(64)  DEFAULT '',
    materials     TEXT,
    test_run      TEXT,
    remark        TEXT,
    extra_items   TEXT,
    items_text    TEXT,
    items_json    TEXT,
    care_start_at DATETIME,
    care_end_at   DATETIME,
    worker_id     BIGINT,
    archive_dept  VARCHAR(64)  DEFAULT '',
    archive_date  DATE,
    archiver      VARCHAR(64)  DEFAULT '',
    reviewer      VARCHAR(64)  DEFAULT '',
    oppo          TINYINT      DEFAULT 0,
    oppo_reviewer VARCHAR(64)  DEFAULT '',
    review_date   DATE,
    photo_pages   TEXT,
    bundle_path   VARCHAR(300) DEFAULT NULL,
    work_id       BIGINT,
    item_id       BIGINT,
    eqp_id        BIGINT,
    created_by    BIGINT,
    created_at    DATETIME,
    updated_by    BIGINT,
    updated_at    DATETIME,
    deleted       TINYINT DEFAULT 0,
    version       INT     DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_report_ym ON mnt_report (report_year, report_month);
CREATE INDEX IF NOT EXISTS idx_report_sys ON mnt_report (sys_code);

-- 老库补列：报告包目录（照片 / 项目 json / 导出 pdf 同目录）
ALTER TABLE mnt_report ADD COLUMN IF NOT EXISTS bundle_path VARCHAR(300);

-- 老库补列：检查项结构化 / 保养时间 / 作业人（阶段 2 第 1 步）
-- 只加列不做转换，转换交给 ReportStructuredMigrator（启动时幂等执行）
ALTER TABLE mnt_report ADD COLUMN IF NOT EXISTS items_json    TEXT;
ALTER TABLE mnt_report ADD COLUMN IF NOT EXISTS care_start_at DATETIME;
ALTER TABLE mnt_report ADD COLUMN IF NOT EXISTS care_end_at   DATETIME;
ALTER TABLE mnt_report ADD COLUMN IF NOT EXISTS worker_id     BIGINT;
ALTER TABLE mnt_report_tpl_cat ADD COLUMN IF NOT EXISTS items_json TEXT;

-- 报告照片：替代原来的浏览器 localStorage，(report_id, page_no, slot_no) 唯一，
-- 同一格重传就覆盖；照片行物理删除（逻辑删除会一直占唯一键）
CREATE TABLE IF NOT EXISTS mnt_report_photo (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    report_id  BIGINT       NOT NULL,
    page_no    INT          NOT NULL DEFAULT 0,
    slot_no    INT          NOT NULL DEFAULT 0,
    file_name  VARCHAR(255) DEFAULT NULL,
    file_path  VARCHAR(500) NOT NULL,
    file_size  BIGINT       DEFAULT 0,
    md5        VARCHAR(64)  DEFAULT NULL,
    caption    VARCHAR(200) DEFAULT NULL,
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0,
    CONSTRAINT uk_rpt_photo_slot UNIQUE (report_id, page_no, slot_no)
);
CREATE INDEX IF NOT EXISTS idx_rpt_photo_report ON mnt_report_photo (report_id);
CREATE INDEX IF NOT EXISTS idx_report_work ON mnt_report (work_id);

-- ============================================================
-- 仓库管理模块（inv_）—— 2026-12-06 新增
-- 口径：库存流水是唯一真相，库存台账是派生聚合；单据只增不改，DONE 后只能红冲。
-- 借用/领用不区分，仅作出库 biz_type 标签；货位可选，无货位按库房聚合。
-- ============================================================

-- 库房
CREATE TABLE IF NOT EXISTS inv_warehouse (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    code       VARCHAR(32)  NOT NULL,
    name       VARCHAR(64)  NOT NULL,
    manager    VARCHAR(64),
    phone      VARCHAR(32),
    address    VARCHAR(200),
    remark     VARCHAR(500),
    active     TINYINT DEFAULT 1,
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0,
    CONSTRAINT uk_inv_wh_code UNIQUE (code),
    CONSTRAINT uk_inv_wh_name UNIQUE (name)
);
CREATE INDEX IF NOT EXISTS idx_inv_wh_active ON inv_warehouse (active);

-- 货位（库房下，可选；code 在库内唯一）
CREATE TABLE IF NOT EXISTS inv_location (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    warehouse_id BIGINT       NOT NULL,
    code         VARCHAR(32)  NOT NULL,
    name         VARCHAR(64),
    sort_no      INT DEFAULT 1,
    active       TINYINT DEFAULT 1,
    created_by   BIGINT,
    created_at   DATETIME,
    updated_by   BIGINT,
    updated_at   DATETIME,
    deleted      TINYINT DEFAULT 0,
    version      INT     DEFAULT 0,
    CONSTRAINT uk_inv_loc_code UNIQUE (warehouse_id, code)
);
CREATE INDEX IF NOT EXISTS idx_inv_loc_wh ON inv_location (warehouse_id);

-- 物料分类（自关联树）
CREATE TABLE IF NOT EXISTS inv_category (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    parent_id  BIGINT DEFAULT 0,
    code       VARCHAR(32) NOT NULL,
    name       VARCHAR(64) NOT NULL,
    sort_no    INT DEFAULT 1,
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0,
    CONSTRAINT uk_inv_cat_code UNIQUE (code)
);
CREATE INDEX IF NOT EXISTS idx_inv_cat_parent ON inv_category (parent_id);

-- 供应商
CREATE TABLE IF NOT EXISTS inv_supplier (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    code       VARCHAR(32)  NOT NULL,
    name       VARCHAR(128) NOT NULL,
    contact    VARCHAR(64),
    phone      VARCHAR(32),
    address    VARCHAR(200),
    tax_no     VARCHAR(64),
    remark     VARCHAR(500),
    active     TINYINT DEFAULT 1,
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0,
    CONSTRAINT uk_inv_sup_code UNIQUE (code)
);
CREATE INDEX IF NOT EXISTS idx_inv_sup_active ON inv_supplier (active);

-- 物料档案（一物一码）
CREATE TABLE IF NOT EXISTS inv_material (
    id                   BIGINT AUTO_INCREMENT PRIMARY KEY,
    code                 VARCHAR(32)  NOT NULL,
    name                 VARCHAR(128) NOT NULL,
    category_id          BIGINT,
    kind                 VARCHAR(16) DEFAULT 'MATERIAL',
    spec                 VARCHAR(128),
    unit                 VARCHAR(16) DEFAULT '件',
    ref_price            DECIMAL(12,2),
    min_stock            DECIMAL(12,2) DEFAULT 0,
    max_stock            DECIMAL(12,2),
    shelf_life_days      INT,
    default_warehouse_id BIGINT,
    barcode              VARCHAR(64),
    linked_module        VARCHAR(32),
    linked_object_id     BIGINT,
    remark               VARCHAR(500),
    active               TINYINT DEFAULT 1,
    created_by           BIGINT,
    created_at           DATETIME,
    updated_by           BIGINT,
    updated_at           DATETIME,
    deleted              TINYINT DEFAULT 0,
    version              INT     DEFAULT 0,
    CONSTRAINT uk_inv_mat_code UNIQUE (code)
);
CREATE INDEX IF NOT EXISTS idx_inv_mat_kind ON inv_material (kind);
CREATE INDEX IF NOT EXISTS idx_inv_mat_cat ON inv_material (category_id);

-- 库存台账（派生聚合，qty 由流水回算，不直接手改）
CREATE TABLE IF NOT EXISTS inv_stock (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    warehouse_id BIGINT        NOT NULL,
    location_id  BIGINT,
    material_id  BIGINT        NOT NULL,
    qty          DECIMAL(12,2) DEFAULT 0,
    last_in_at   DATETIME,
    last_out_at  DATETIME,
    created_by   BIGINT,
    created_at   DATETIME,
    updated_by   BIGINT,
    updated_at   DATETIME,
    deleted      TINYINT DEFAULT 0,
    version      INT     DEFAULT 0,
    CONSTRAINT uk_inv_stock UNIQUE (warehouse_id, location_id, material_id)
);
CREATE INDEX IF NOT EXISTS idx_inv_stock_mat ON inv_stock (material_id);
CREATE INDEX IF NOT EXISTS idx_inv_stock_wh ON inv_stock (warehouse_id);

-- 出入库单（主表；只增不改，DONE 后只能红冲）
CREATE TABLE IF NOT EXISTS inv_order (
    id               BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_no         VARCHAR(32) NOT NULL,
    type             VARCHAR(8)  NOT NULL,
    biz_type         VARCHAR(16) NOT NULL,
    warehouse_id     BIGINT      NOT NULL,
    related_order_id BIGINT,
    supplier_id      BIGINT,
    operator_id      BIGINT,
    occur_date       DATE        NOT NULL,
    status           VARCHAR(8) DEFAULT 'DRAFT',
    remark           VARCHAR(500),
    created_by       BIGINT,
    created_at       DATETIME,
    updated_by       BIGINT,
    updated_at       DATETIME,
    deleted          TINYINT DEFAULT 0,
    version          INT     DEFAULT 0,
    CONSTRAINT uk_inv_order_no UNIQUE (order_no)
);
CREATE INDEX IF NOT EXISTS idx_inv_order_wh ON inv_order (warehouse_id);
CREATE INDEX IF NOT EXISTS idx_inv_order_status ON inv_order (status);
CREATE INDEX IF NOT EXISTS idx_inv_order_date ON inv_order (occur_date);

-- 出入库明细行
CREATE TABLE IF NOT EXISTS inv_order_item (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    order_id    BIGINT         NOT NULL,
    material_id BIGINT         NOT NULL,
    location_id BIGINT,
    qty         DECIMAL(12,2)  NOT NULL,
    ref_price   DECIMAL(12,2),
    note        VARCHAR(200),
    created_by  BIGINT,
    created_at  DATETIME,
    updated_by  BIGINT,
    updated_at  DATETIME,
    deleted     TINYINT DEFAULT 0,
    version     INT     DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_inv_order_item_ord ON inv_order_item (order_id);
CREATE INDEX IF NOT EXISTS idx_inv_order_item_mat ON inv_order_item (material_id);

-- 库存流水（唯一真相，只增不改）
CREATE TABLE IF NOT EXISTS inv_stock_flow (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    material_id   BIGINT        NOT NULL,
    warehouse_id  BIGINT        NOT NULL,
    location_id   BIGINT,
    direction     VARCHAR(8)    NOT NULL,
    qty           DECIMAL(12,2) NOT NULL,
    before_qty    DECIMAL(12,2) DEFAULT 0,
    after_qty     DECIMAL(12,2) DEFAULT 0,
    biz_type      VARCHAR(16)   NOT NULL,
    order_id      BIGINT,
    order_item_id BIGINT,
    occur_date    DATE,
    created_by    BIGINT,
    created_at    DATETIME,
    updated_by    BIGINT,
    updated_at    DATETIME,
    deleted       TINYINT DEFAULT 0,
    version       INT     DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_inv_flow_mat ON inv_stock_flow (material_id);
CREATE INDEX IF NOT EXISTS idx_inv_flow_order ON inv_stock_flow (order_id);
CREATE INDEX IF NOT EXISTS idx_inv_flow_date ON inv_stock_flow (occur_date);

-- 盘点单
CREATE TABLE IF NOT EXISTS inv_check (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    check_no     VARCHAR(32) NOT NULL,
    warehouse_id BIGINT      NOT NULL,
    scope        VARCHAR(8) DEFAULT 'ALL',
    status       VARCHAR(8) DEFAULT 'DRAFT',
    check_date   DATE        NOT NULL,
    checker_id   BIGINT,
    remark       VARCHAR(500),
    created_by   BIGINT,
    created_at   DATETIME,
    updated_by   BIGINT,
    updated_at   DATETIME,
    deleted      TINYINT DEFAULT 0,
    version      INT     DEFAULT 0,
    CONSTRAINT uk_inv_check_no UNIQUE (check_no)
);
CREATE INDEX IF NOT EXISTS idx_inv_check_wh ON inv_check (warehouse_id);
CREATE INDEX IF NOT EXISTS idx_inv_check_status ON inv_check (status);

-- 盘点明细
CREATE TABLE IF NOT EXISTS inv_check_item (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    check_id    BIGINT         NOT NULL,
    material_id BIGINT         NOT NULL,
    location_id BIGINT,
    book_qty    DECIMAL(12,2) DEFAULT 0,
    actual_qty  DECIMAL(12,2),
    diff_qty    DECIMAL(12,2) DEFAULT 0,
    reason      VARCHAR(500),
    created_by  BIGINT,
    created_at  DATETIME,
    updated_by  BIGINT,
    updated_at  DATETIME,
    deleted     TINYINT DEFAULT 0,
    version     INT     DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_inv_check_item_cid ON inv_check_item (check_id);
CREATE INDEX IF NOT EXISTS idx_inv_check_item_mat ON inv_check_item (material_id);
-- ============================================================ 工程任务管理 tsk_
-- 任务台账：一条任务一张主表。逾期是派生状态（plan_end 已过且非终态），不落库
CREATE TABLE IF NOT EXISTS tsk_task (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    task_no       VARCHAR(32)  NOT NULL,
    name          VARCHAR(200) NOT NULL,
    description   TEXT,
    task_type     VARCHAR(32)  DEFAULT 'OTHER',
    priority      VARCHAR(8)   DEFAULT 'P2',
    owner_user_id BIGINT,
    owner_name    VARCHAR(64)  NOT NULL,
    collaborators VARCHAR(500),
    plan_start    DATE,
    plan_end      DATE         NOT NULL,
    actual_start  DATETIME,
    actual_end    DATETIME,
    progress      INT          DEFAULT 0,
    status        VARCHAR(16)  DEFAULT 'TODO',
    project_id    BIGINT,
    project_name  VARCHAR(200),
    eqp_id        BIGINT,
    eqp_name      VARCHAR(200),
    item_id       BIGINT,
    item_name     VARCHAR(200),
    result_summary TEXT,
    remark        VARCHAR(500),
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0,
    CONSTRAINT uk_tsk_task_no UNIQUE (task_no)
);
CREATE INDEX IF NOT EXISTS idx_tsk_task_status ON tsk_task (status);
CREATE INDEX IF NOT EXISTS idx_tsk_task_owner ON tsk_task (owner_user_id);
CREATE INDEX IF NOT EXISTS idx_tsk_task_plan_end ON tsk_task (plan_end);
CREATE INDEX IF NOT EXISTS idx_tsk_task_project ON tsk_task (project_id);
CREATE INDEX IF NOT EXISTS idx_tsk_task_eqp ON tsk_task (eqp_id);

-- 交付物：一个任务 N 份，一份交付物一份附件
CREATE TABLE IF NOT EXISTS tsk_deliverable (
    id               BIGINT AUTO_INCREMENT PRIMARY KEY,
    task_id          BIGINT       NOT NULL,
    name             VARCHAR(200) NOT NULL,
    deliverable_type VARCHAR(32)  DEFAULT 'OTHER',
    required_flag    TINYINT      DEFAULT 0,
    status           VARCHAR(16)  DEFAULT 'PENDING',
    file_name        VARCHAR(255),
    file_path        VARCHAR(500),
    file_size        BIGINT,
    md5              VARCHAR(64),
    submitted_by     VARCHAR(64),
    submitted_at     DATETIME,
    accept_by        VARCHAR(64),
    accept_at        DATETIME,
    remark           VARCHAR(500),
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_tsk_deliverable_task ON tsk_deliverable (task_id);

-- 进度记录：进度只增不减，回退需管理密码并落 rollback_flag
CREATE TABLE IF NOT EXISTS tsk_progress (
    id              BIGINT AUTO_INCREMENT PRIMARY KEY,
    task_id         BIGINT        NOT NULL,
    progress        INT           NOT NULL,
    report_date     DATE          NOT NULL,
    note            VARCHAR(1000),
    photo_paths     CLOB,
    submitted_by    VARCHAR(64),
    rollback_flag   TINYINT       DEFAULT 0,
    rollback_reason VARCHAR(500),
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_tsk_progress_task ON tsk_progress (task_id);

-- ============================================================
-- 供应商管理模块（sup_）
-- ============================================================

-- 供应商主档（一商一码）
CREATE TABLE IF NOT EXISTS sup_supplier (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    code           VARCHAR(32)  NOT NULL,
    name           VARCHAR(128) NOT NULL,
    short_name     VARCHAR(64),
    credit_code    VARCHAR(32),
    supplier_type  VARCHAR(16)  NOT NULL DEFAULT 'SERVICE',
    status         VARCHAR(16)  NOT NULL DEFAULT 'PENDING',
    level          VARCHAR(8),
    contact        VARCHAR(64),
    phone          VARCHAR(32),
    email          VARCHAR(128),
    address        VARCHAR(200),
    tax_no         VARCHAR(64),
    bank_name      VARCHAR(128),
    bank_account   VARCHAR(64),
    category_scope VARCHAR(500),
    cooperate_start DATE,
    enter_date     DATE,
    active         TINYINT NOT NULL DEFAULT 1,
    remark         VARCHAR(500),
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0,
    CONSTRAINT uk_sup_code UNIQUE (code)
);
CREATE INDEX IF NOT EXISTS idx_sup_status ON sup_supplier (status);
CREATE INDEX IF NOT EXISTS idx_sup_type ON sup_supplier (supplier_type);
CREATE INDEX IF NOT EXISTS idx_sup_name ON sup_supplier (name);
CREATE INDEX IF NOT EXISTS idx_sup_credit ON sup_supplier (credit_code);

-- 资质证照
CREATE TABLE IF NOT EXISTS sup_qualification (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    supplier_id BIGINT       NOT NULL,
    qual_type   VARCHAR(32)  NOT NULL,
    qual_name   VARCHAR(128) NOT NULL,
    qual_no     VARCHAR(64),
    issue_date  DATE,
    expire_date DATE,
    file_path   VARCHAR(300),
    file_name   VARCHAR(200),
    remark      VARCHAR(500),
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_supq_sup ON sup_qualification (supplier_id);
CREATE INDEX IF NOT EXISTS idx_supq_expire ON sup_qualification (expire_date);

-- 联系人
CREATE TABLE IF NOT EXISTS sup_contact (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    supplier_id BIGINT      NOT NULL,
    name        VARCHAR(64) NOT NULL,
    position    VARCHAR(64),
    phone       VARCHAR(32),
    email       VARCHAR(128),
    is_primary  TINYINT     NOT NULL DEFAULT 0,
    remark      VARCHAR(500),
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0,
    CONSTRAINT uk_supc_sup_name UNIQUE (supplier_id, name)
);
CREATE INDEX IF NOT EXISTS idx_supc_sup ON sup_contact (supplier_id);

-- 履约评价（按年度）
CREATE TABLE IF NOT EXISTS sup_evaluation (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    supplier_id    BIGINT      NOT NULL,
    period         VARCHAR(7)  NOT NULL,
    score_quality  DECIMAL(5,2),
    score_delivery DECIMAL(5,2),
    score_service  DECIMAL(5,2),
    score_price    DECIMAL(5,2),
    total_score    DECIMAL(5,2),
    grade          VARCHAR(4),
    eval_date      DATE,
    evaluator_id   BIGINT,
    evaluator_name VARCHAR(64),
    remark         VARCHAR(500),
    created_by BIGINT,
    created_at DATETIME,
    updated_by BIGINT,
    updated_at DATETIME,
    deleted    TINYINT DEFAULT 0,
    version    INT     DEFAULT 0,
    CONSTRAINT uk_supe_sup_period UNIQUE (supplier_id, period)
);

-- 准入状态流转记录（只增不改，无软删除/乐观锁）
CREATE TABLE IF NOT EXISTS sup_status_log (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    supplier_id BIGINT      NOT NULL,
    from_status VARCHAR(16),
    to_status   VARCHAR(16) NOT NULL,
    reason      VARCHAR(500),
    operator_id BIGINT,
    operator_name VARCHAR(64),
    created_at  DATETIME
);
CREATE INDEX IF NOT EXISTS idx_supsl_sup ON sup_status_log (supplier_id);

-- 已有开发库补列（H2 支持 ADD COLUMN IF NOT EXISTS，重复执行无副作用）
ALTER TABLE sup_status_log ADD COLUMN IF NOT EXISTS operator_name VARCHAR(64);
ALTER TABLE sup_evaluation ADD COLUMN IF NOT EXISTS evaluator_name VARCHAR(64);

-- ---------------------------- 点检 ins_ ----------------------------
-- 与 sql/14-inspection.sql 一一对应，只差 H2 语法：注释写在外面、索引单独建。
-- 改结构时两处必须同时改（外加 sql/01-schema-mysql.sql，共三处）。

-- 点检分组
CREATE TABLE IF NOT EXISTS ins_group (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    code        VARCHAR(32)  NOT NULL,
    name        VARCHAR(100) NOT NULL,
    leader_id   BIGINT,
    leader_name VARCHAR(64),
    active      TINYINT      NOT NULL DEFAULT 1,
    remark      VARCHAR(500),
    created_by  BIGINT,
    created_at  DATETIME,
    updated_by  BIGINT,
    updated_at  DATETIME,
    deleted     TINYINT DEFAULT 0,
    version     INT     DEFAULT 0,
    CONSTRAINT uk_ins_group_code UNIQUE (code)
);
CREATE INDEX IF NOT EXISTS idx_ins_group_active ON ins_group (active);

-- 分组成员（一人可多组）
CREATE TABLE IF NOT EXISTS ins_group_user (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    group_id   BIGINT NOT NULL,
    user_id    BIGINT NOT NULL,
    created_by BIGINT,
    created_at DATETIME,
    CONSTRAINT uk_ins_group_user UNIQUE (group_id, user_id)
);
CREATE INDEX IF NOT EXISTS idx_ins_gu_user ON ins_group_user (user_id);

-- 点检项目库
CREATE TABLE IF NOT EXISTS ins_item (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    code           VARCHAR(32)  NOT NULL,
    name           VARCHAR(100) NOT NULL,
    item_type      VARCHAR(16)  NOT NULL,
    judge_type     VARCHAR(16)  NOT NULL DEFAULT 'NORMAL',
    unit           VARCHAR(16),
    num_precision  TINYINT      DEFAULT 0,
    min_val        DECIMAL(12,3),
    max_val        DECIMAL(12,3),
    options_json   TEXT,
    required       TINYINT      NOT NULL DEFAULT 1,
    photo_required TINYINT      NOT NULL DEFAULT 0,
    ref_image      VARCHAR(500),
    sort_no        INT          DEFAULT 100,
    active         TINYINT      NOT NULL DEFAULT 1,
    remark         VARCHAR(500),
    created_by     BIGINT,
    created_at     DATETIME,
    updated_by     BIGINT,
    updated_at     DATETIME,
    deleted        TINYINT DEFAULT 0,
    version        INT     DEFAULT 0,
    CONSTRAINT uk_ins_item_code UNIQUE (code)
);
CREATE INDEX IF NOT EXISTS idx_ins_item_type ON ins_item (item_type, active);

-- 点检模板
CREATE TABLE IF NOT EXISTS ins_tpl (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    code           VARCHAR(32)  NOT NULL,
    name           VARCHAR(100) NOT NULL,
    status         VARCHAR(16)  NOT NULL DEFAULT 'DRAFT',
    current_ver_id BIGINT,
    remark         VARCHAR(500),
    created_by     BIGINT,
    created_at     DATETIME,
    updated_by     BIGINT,
    updated_at     DATETIME,
    deleted        TINYINT DEFAULT 0,
    version        INT     DEFAULT 0,
    CONSTRAINT uk_ins_tpl_code UNIQUE (code)
);

-- 模板版本（发布后只读）
CREATE TABLE IF NOT EXISTS ins_tpl_ver (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    tpl_id         BIGINT       NOT NULL,
    ver_no         INT          NOT NULL,
    status         VARCHAR(16)  NOT NULL DEFAULT 'DRAFT',
    effective_from DATETIME,
    published_by   BIGINT,
    published_at   DATETIME,
    change_note    VARCHAR(500),
    created_by     BIGINT,
    created_at     DATETIME,
    updated_by     BIGINT,
    updated_at     DATETIME,
    deleted        TINYINT DEFAULT 0,
    version        INT     DEFAULT 0,
    CONSTRAINT uk_ins_tpl_ver UNIQUE (tpl_id, ver_no)
);
CREATE INDEX IF NOT EXISTS idx_ins_tpl_ver_status ON ins_tpl_ver (tpl_id, status, effective_from);

-- 版本内项目（快照）
CREATE TABLE IF NOT EXISTS ins_tpl_item (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    ver_id         BIGINT       NOT NULL,
    src_item_id    BIGINT,
    item_name      VARCHAR(100) NOT NULL,
    item_type      VARCHAR(16)  NOT NULL,
    judge_type     VARCHAR(16)  NOT NULL DEFAULT 'NORMAL',
    unit           VARCHAR(16),
    num_precision  TINYINT      DEFAULT 0,
    min_val        DECIMAL(12,3),
    max_val        DECIMAL(12,3),
    options_json   TEXT,
    required       TINYINT      NOT NULL DEFAULT 1,
    photo_required TINYINT      NOT NULL DEFAULT 0,
    ref_image      VARCHAR(500),
    group_name     VARCHAR(64),
    sort_no        INT          DEFAULT 100,
    created_by     BIGINT,
    created_at     DATETIME,
    updated_by     BIGINT,
    updated_at     DATETIME,
    deleted        TINYINT DEFAULT 0,
    version        INT     DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_ins_tpl_item_ver ON ins_tpl_item (ver_id, sort_no);

-- 点检计划
CREATE TABLE IF NOT EXISTS ins_plan (
    id                BIGINT AUTO_INCREMENT PRIMARY KEY,
    name              VARCHAR(100) NOT NULL,
    target_type       VARCHAR(16)  NOT NULL,
    target_id         BIGINT       NOT NULL,
    tpl_id            BIGINT       NOT NULL,
    cycle_type        VARCHAR(16)  NOT NULL,
    cycle_value       VARCHAR(64),
    run_times         VARCHAR(64)  NOT NULL DEFAULT '08:00',
    window_start      VARCHAR(8)   NOT NULL DEFAULT '08:00',
    window_end        VARCHAR(8)   NOT NULL DEFAULT '10:00',
    cross_day         TINYINT      NOT NULL DEFAULT 0,
    advance_days      INT          NOT NULL DEFAULT 0,
    delay_days        INT          NOT NULL DEFAULT 0,
    assignee_type     VARCHAR(16)  NOT NULL DEFAULT 'GROUP',
    assignee_id       BIGINT,
    fallback_group_id BIGINT,
    skip_weekend      TINYINT      NOT NULL DEFAULT 0,
    skip_holiday      TINYINT      NOT NULL DEFAULT 0,
    effective_from    DATE         NOT NULL,
    effective_to      DATE,
    active            TINYINT      NOT NULL DEFAULT 1,
    remark            VARCHAR(500),
    created_by        BIGINT,
    created_at        DATETIME,
    updated_by        BIGINT,
    updated_at        DATETIME,
    deleted           TINYINT DEFAULT 0,
    version           INT     DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_ins_plan_target ON ins_plan (target_type, target_id);
CREATE INDEX IF NOT EXISTS idx_ins_plan_active ON ins_plan (active);

-- 点检任务（plan_id 为空的手工任务不受 uk_ins_task_slot 约束：唯一索引允许多个 NULL）
CREATE TABLE IF NOT EXISTS ins_task (
    id                 BIGINT AUTO_INCREMENT PRIMARY KEY,
    task_no            VARCHAR(32)  NOT NULL,
    plan_id            BIGINT,
    biz_date           DATE         NOT NULL,
    slot               INT          NOT NULL DEFAULT 0,
    target_type        VARCHAR(16)  NOT NULL DEFAULT 'ASSET',
    target_id          BIGINT       NOT NULL,
    target_name        VARCHAR(200),
    tpl_ver_id         BIGINT       NOT NULL,
    window_start_at    DATETIME     NOT NULL,
    window_end_at      DATETIME     NOT NULL,
    assignee_type      VARCHAR(16),
    assignee_id        BIGINT,
    assignee_group_id  BIGINT,
    assignee_name      VARCHAR(64),
    status             VARCHAR(16)  NOT NULL DEFAULT 'PENDING',
    source             VARCHAR(16)  NOT NULL DEFAULT 'AUTO',
    correct_of_task_id BIGINT,
    started_at         DATETIME,
    finished_at        DATETIME,
    late_flag          TINYINT      NOT NULL DEFAULT 0,
    void_reason        VARCHAR(500),
    void_by            BIGINT,
    void_at            DATETIME,
    created_by         BIGINT,
    created_at         DATETIME,
    updated_by         BIGINT,
    updated_at         DATETIME,
    deleted            TINYINT DEFAULT 0,
    version            INT     DEFAULT 0,
    CONSTRAINT uk_ins_task_no UNIQUE (task_no),
    CONSTRAINT uk_ins_task_slot UNIQUE (plan_id, biz_date, slot, target_id)
);
-- 存量开发库修正：旧版唯一键只有 3 列，分类计划展开成多台设备会撞键，放宽到含 target_id。
-- 3 列 → 4 列是放宽约束，已有数据必然满足；每次启动重建这个小索引，代价可忽略。
ALTER TABLE ins_task DROP CONSTRAINT IF EXISTS uk_ins_task_slot;
ALTER TABLE ins_task ADD CONSTRAINT uk_ins_task_slot UNIQUE (plan_id, biz_date, slot, target_id);
CREATE INDEX IF NOT EXISTS idx_ins_task_assignee ON ins_task (assignee_id, status, biz_date);
CREATE INDEX IF NOT EXISTS idx_ins_task_group ON ins_task (assignee_group_id, status, biz_date);
CREATE INDEX IF NOT EXISTS idx_ins_task_target ON ins_task (target_type, target_id, biz_date);
CREATE INDEX IF NOT EXISTS idx_ins_task_deadline ON ins_task (status, window_end_at);

-- 任务操作日志（只增不改）
CREATE TABLE IF NOT EXISTS ins_task_log (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    task_id       BIGINT       NOT NULL,
    action        VARCHAR(16)  NOT NULL,
    from_status   VARCHAR(16),
    to_status     VARCHAR(16),
    note          VARCHAR(500),
    operator_id   BIGINT,
    operator_name VARCHAR(64),
    created_at    DATETIME
);
CREATE INDEX IF NOT EXISTS idx_ins_task_log_task ON ins_task_log (task_id, created_at);

-- 点检记录
CREATE TABLE IF NOT EXISTS ins_record (
    id               BIGINT AUTO_INCREMENT PRIMARY KEY,
    record_no        VARCHAR(32)   NOT NULL,
    task_id          BIGINT        NOT NULL,
    revision         INT           NOT NULL DEFAULT 1,
    target_type      VARCHAR(16)   NOT NULL DEFAULT 'ASSET',
    target_id        BIGINT        NOT NULL,
    tpl_ver_id       BIGINT        NOT NULL,
    executor_id      BIGINT,
    executor_name    VARCHAR(64),
    started_at       DATETIME,
    submitted_at     DATETIME,
    duration_sec     INT,
    client_time      DATETIME,
    server_time      DATETIME,
    result           VARCHAR(16)   NOT NULL,
    abnormal_count   INT           NOT NULL DEFAULT 0,
    photo_count      INT           NOT NULL DEFAULT 0,
    offline_flag     TINYINT       NOT NULL DEFAULT 0,
    time_skew_flag   TINYINT       NOT NULL DEFAULT 0,
    client_record_id VARCHAR(64),
    latitude         DECIMAL(10,6),
    longitude        DECIMAL(10,6),
    accuracy         DECIMAL(10,2),
    device_info      VARCHAR(200),
    superseded       TINYINT       NOT NULL DEFAULT 0,
    superseded_by    BIGINT,
    remark           VARCHAR(500),
    created_by       BIGINT,
    created_at       DATETIME,
    updated_by       BIGINT,
    updated_at       DATETIME,
    deleted          TINYINT DEFAULT 0,
    version          INT     DEFAULT 0,
    CONSTRAINT uk_ins_record_no UNIQUE (record_no),
    CONSTRAINT uk_ins_record_rev UNIQUE (task_id, revision),
    CONSTRAINT uk_ins_record_client UNIQUE (client_record_id)
);
CREATE INDEX IF NOT EXISTS idx_ins_record_target ON ins_record (target_type, target_id, submitted_at);
CREATE INDEX IF NOT EXISTS idx_ins_record_executor ON ins_record (executor_id, submitted_at);

-- 记录明细
CREATE TABLE IF NOT EXISTS ins_record_item (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    record_id   BIGINT        NOT NULL,
    tpl_item_id BIGINT        NOT NULL,
    item_name   VARCHAR(100)  NOT NULL,
    item_type   VARCHAR(16)   NOT NULL,
    value_text  VARCHAR(500),
    value_num   DECIMAL(12,3),
    value_json  TEXT,
    judge       VARCHAR(8)    NOT NULL,
    remark      VARCHAR(500),
    sort_no     INT           DEFAULT 100,
    created_at  DATETIME
);
CREATE INDEX IF NOT EXISTS idx_ins_ri_record ON ins_record_item (record_id, sort_no);

-- 记录照片
CREATE TABLE IF NOT EXISTS ins_record_photo (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    -- 允许为空：移动端先上传照片、提交时才绑定记录（见 sql/15-inspection-photo-stage.sql）
    record_id      BIGINT,
    item_id        BIGINT,
    file_path      VARCHAR(300) NOT NULL,
    file_name      VARCHAR(200),
    md5            VARCHAR(32),
    file_size      BIGINT,
    taken_at       DATETIME,
    watermark_json VARCHAR(500),
    sort_no        INT          DEFAULT 100,
    created_by     BIGINT,
    created_at     DATETIME
);
-- 存量开发库：旧脚本建的是 NOT NULL，这里改成可空（重复执行无副作用）
ALTER TABLE ins_record_photo ALTER COLUMN record_id SET NULL;
CREATE INDEX IF NOT EXISTS idx_ins_rp_record ON ins_record_photo (record_id, sort_no);
CREATE INDEX IF NOT EXISTS idx_ins_rp_md5 ON ins_record_photo (md5);

-- 点检异常单
CREATE TABLE IF NOT EXISTS ins_issue (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    issue_no      VARCHAR(32)   NOT NULL,
    source        VARCHAR(16)   NOT NULL,
    source_id     BIGINT,
    task_id       BIGINT,
    target_type   VARCHAR(16)   NOT NULL DEFAULT 'ASSET',
    target_id     BIGINT,
    target_name   VARCHAR(200),
    title         VARCHAR(200)  NOT NULL,
    description   VARCHAR(1000),
    level         VARCHAR(16)   NOT NULL DEFAULT 'MEDIUM',
    status        VARCHAR(16)   NOT NULL DEFAULT 'OPEN',
    assignee_id   BIGINT,
    assignee_name VARCHAR(64),
    deadline      DATETIME,
    ack_at        DATETIME,
    resolved_at   DATETIME,
    closed_at     DATETIME,
    close_note    VARCHAR(1000),
    escalated_at  DATETIME,
    created_by    BIGINT,
    created_at    DATETIME,
    updated_by    BIGINT,
    updated_at    DATETIME,
    deleted       TINYINT DEFAULT 0,
    version       INT     DEFAULT 0,
    CONSTRAINT uk_ins_issue_no UNIQUE (issue_no)
);
CREATE INDEX IF NOT EXISTS idx_ins_issue_status ON ins_issue (status, level, deadline);
CREATE INDEX IF NOT EXISTS idx_ins_issue_target ON ins_issue (target_type, target_id, created_at);
CREATE INDEX IF NOT EXISTS idx_ins_issue_dedup ON ins_issue (task_id, source, source_id);

-- 异常处理日志（只增不改）
CREATE TABLE IF NOT EXISTS ins_issue_log (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    issue_id      BIGINT        NOT NULL,
    action        VARCHAR(16)   NOT NULL,
    from_status   VARCHAR(16),
    to_status     VARCHAR(16),
    note          VARCHAR(1000),
    operator_id   BIGINT,
    operator_name VARCHAR(64),
    created_at    DATETIME
);
CREATE INDEX IF NOT EXISTS idx_ins_issue_log ON ins_issue_log (issue_id, created_at);

-- 已有开发库补列（H2 支持 ADD COLUMN IF NOT EXISTS，重复执行无副作用）
ALTER TABLE eqp_asset ADD COLUMN IF NOT EXISTS keeper_id BIGINT;
ALTER TABLE eqp_asset ADD COLUMN IF NOT EXISTS qr_ver INT NOT NULL DEFAULT 1;
CREATE INDEX IF NOT EXISTS idx_eqp_asset_keeper ON eqp_asset (keeper_id);

-- ---------------------------- 能源管理 enm_ ----------------------------
-- 月度能耗记录：每（年、月、能源类型）一条公司级汇总；费用 = ROUND(用量×单价,2) 由后端落库
CREATE TABLE IF NOT EXISTS enm_record (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    year        INT           NOT NULL,
    month       TINYINT       NOT NULL,
    energy_type VARCHAR(16)   NOT NULL,
    consumption DECIMAL(18,3) NOT NULL DEFAULT 0,
    unit_price  DECIMAL(18,4) NOT NULL DEFAULT 0,
    amount      DECIMAL(18,2) NOT NULL DEFAULT 0,
    remark      VARCHAR(500),
    created_by  BIGINT,
    created_at  DATETIME,
    updated_by  BIGINT,
    updated_at  DATETIME,
    deleted     TINYINT DEFAULT 0,
    version     INT     DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_enm_record_ym ON enm_record (year, month);
CREATE INDEX IF NOT EXISTS idx_enm_record_type ON enm_record (energy_type);

-- 能源费用预算：每（年、月、能源类型）一条；年预算 = 12 个月之和，0/无记录 = 未编
CREATE TABLE IF NOT EXISTS enm_budget (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    year        INT           NOT NULL,
    month       TINYINT       NOT NULL,
    energy_type VARCHAR(16)   NOT NULL,
    amount      DECIMAL(18,2) NOT NULL DEFAULT 0,
    remark      VARCHAR(500),
    created_by  BIGINT,
    created_at  DATETIME,
    updated_by  BIGINT,
    updated_at  DATETIME,
    deleted     TINYINT DEFAULT 0,
    version     INT     DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_enm_budget_ym ON enm_budget (year, month);
CREATE INDEX IF NOT EXISTS idx_enm_budget_type ON enm_budget (energy_type);
