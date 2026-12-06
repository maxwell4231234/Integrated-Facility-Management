-- ============================================================
-- 工程任务管理模块（tsk_）建表脚本 —— 2026-12-06
-- 口径：任务台账是唯一真相；进度记录只增不改（回退也是一条新记录）；
--       交付物挂在任务下，必备项未交齐不允许置 DONE。
-- 幂等：全部 IF NOT EXISTS，可重复执行。
-- ============================================================

-- 任务
CREATE TABLE IF NOT EXISTS tsk_task (
  id             BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  task_no        VARCHAR(32)   NOT NULL COMMENT '任务编号 RW-2026-001，唯一不可复用',
  name           VARCHAR(200)  NOT NULL COMMENT '任务名称',
  description    TEXT          COMMENT '任务描述',
  task_type      VARCHAR(32)   DEFAULT 'OTHER' COMMENT '任务类型，字典 tsk_type',
  priority       VARCHAR(8)    DEFAULT 'P2' COMMENT '优先级 P0-P3',
  owner_user_id  BIGINT        DEFAULT NULL COMMENT '责任人（关联 sys_user，可空）',
  owner_name     VARCHAR(64)   NOT NULL COMMENT '责任人姓名/班组',
  collaborators  VARCHAR(500)  DEFAULT NULL COMMENT '协作人 id 逗号分隔',
  plan_start     DATE          DEFAULT NULL COMMENT '计划开始日期',
  plan_end       DATE          NOT NULL COMMENT '计划结束日期（逾期判定依据）',
  actual_start   DATETIME      DEFAULT NULL COMMENT '实际开始时间',
  actual_end     DATETIME      DEFAULT NULL COMMENT '实际完成时间',
  progress       INT           DEFAULT 0 COMMENT '任务进度 0-100',
  status         VARCHAR(16)   DEFAULT 'TODO' COMMENT 'TODO / DOING / DONE / CANCELLED',
  project_id     BIGINT        DEFAULT NULL COMMENT '关联工程',
  project_name   VARCHAR(200)  DEFAULT NULL COMMENT '工程名称冗余',
  eqp_id         BIGINT        DEFAULT NULL COMMENT '关联设备',
  eqp_name       VARCHAR(200)  DEFAULT NULL COMMENT '设备名称冗余',
  item_id        BIGINT        DEFAULT NULL COMMENT '关联维保项目',
  item_name      VARCHAR(200)  DEFAULT NULL COMMENT '维保项目名称冗余',
  result_summary TEXT          COMMENT '成果小结',
  remark         VARCHAR(500)  DEFAULT NULL COMMENT '备注',
  created_by     BIGINT        DEFAULT NULL,
  created_at     DATETIME      DEFAULT NULL,
  updated_by     BIGINT        DEFAULT NULL,
  updated_at     DATETIME      DEFAULT NULL,
  deleted        TINYINT       DEFAULT 0 COMMENT '软删除标记',
  version        INT           DEFAULT 0 COMMENT '乐观锁版本',
  PRIMARY KEY (id),
  UNIQUE KEY uk_tsk_task_no (task_no),
  KEY idx_tsk_task_status (status),
  KEY idx_tsk_task_owner (owner_user_id),
  KEY idx_tsk_task_plan_end (plan_end),
  KEY idx_tsk_task_project (project_id),
  KEY idx_tsk_task_eqp (eqp_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '工程运维任务';

-- 交付物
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

-- 进度记录（只增不改，回退也落一条新记录）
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
