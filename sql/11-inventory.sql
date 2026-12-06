-- ============================================================
-- 仓库管理模块（inv_）建表脚本 —— 2026-12-06
-- 口径：库存流水是唯一真相，库存台账是派生聚合；单据只增不改，DONE 后只能红冲。
-- 借用/领用不区分，仅作出库 biz_type 标签；货位可选，无货位按库房聚合。
-- 幂等：全部 IF NOT EXISTS，可重复执行。
-- ============================================================

-- 库房
CREATE TABLE IF NOT EXISTS inv_warehouse (
  id         BIGINT       NOT NULL AUTO_INCREMENT,
  code       VARCHAR(32)  NOT NULL COMMENT '库房编码，如 WH-MAIN',
  name       VARCHAR(64)  NOT NULL COMMENT '库房名称',
  manager    VARCHAR(64)  DEFAULT NULL COMMENT '管理员',
  phone      VARCHAR(32)  DEFAULT NULL COMMENT '联系电话',
  address    VARCHAR(200) DEFAULT NULL COMMENT '地址',
  remark     VARCHAR(500) DEFAULT NULL,
  active     TINYINT      DEFAULT 1 COMMENT '1 启用 / 0 停用',
  created_by BIGINT       DEFAULT NULL,
  created_at DATETIME     DEFAULT NULL,
  updated_by BIGINT       DEFAULT NULL,
  updated_at DATETIME     DEFAULT NULL,
  deleted    TINYINT      DEFAULT 0,
  version    INT          DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_inv_wh_code (code),
  UNIQUE KEY uk_inv_wh_name (name),
  KEY idx_inv_wh_active (active)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '库房';

-- 货位（库房下，可选；code 在库内唯一）
CREATE TABLE IF NOT EXISTS inv_location (
  id           BIGINT      NOT NULL AUTO_INCREMENT,
  warehouse_id BIGINT      NOT NULL COMMENT 'inv_warehouse.id',
  code         VARCHAR(32) NOT NULL COMMENT '货位编码（库内唯一）',
  name         VARCHAR(64) DEFAULT NULL COMMENT '货位名称',
  sort_no      INT         DEFAULT 1,
  active       TINYINT     DEFAULT 1,
  created_by   BIGINT      DEFAULT NULL,
  created_at   DATETIME    DEFAULT NULL,
  updated_by   BIGINT      DEFAULT NULL,
  updated_at   DATETIME    DEFAULT NULL,
  deleted      TINYINT     DEFAULT 0,
  version      INT         DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_inv_loc_code (warehouse_id, code),
  KEY idx_inv_loc_wh (warehouse_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '货位';

-- 物料分类（自关联树）
CREATE TABLE IF NOT EXISTS inv_category (
  id         BIGINT      NOT NULL AUTO_INCREMENT,
  parent_id  BIGINT      DEFAULT 0 COMMENT '父分类 id，0 为根',
  code       VARCHAR(32) NOT NULL COMMENT '分类编码',
  name       VARCHAR(64) NOT NULL COMMENT '分类名称',
  sort_no    INT         DEFAULT 1,
  created_by BIGINT      DEFAULT NULL,
  created_at DATETIME    DEFAULT NULL,
  updated_by BIGINT      DEFAULT NULL,
  updated_at DATETIME    DEFAULT NULL,
  deleted    TINYINT     DEFAULT 0,
  version    INT         DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_inv_cat_code (code),
  KEY idx_inv_cat_parent (parent_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '物料分类';

-- 供应商
CREATE TABLE IF NOT EXISTS inv_supplier (
  id         BIGINT       NOT NULL AUTO_INCREMENT,
  code       VARCHAR(32)  NOT NULL COMMENT '供应商编码',
  name       VARCHAR(128) NOT NULL COMMENT '供应商名称',
  contact    VARCHAR(64)  DEFAULT NULL COMMENT '联系人',
  phone      VARCHAR(32)  DEFAULT NULL COMMENT '联系电话',
  address    VARCHAR(200) DEFAULT NULL COMMENT '地址',
  tax_no     VARCHAR(64)  DEFAULT NULL COMMENT '税号',
  remark     VARCHAR(500) DEFAULT NULL,
  active     TINYINT      DEFAULT 1,
  created_by BIGINT       DEFAULT NULL,
  created_at DATETIME     DEFAULT NULL,
  updated_by BIGINT       DEFAULT NULL,
  updated_at DATETIME     DEFAULT NULL,
  deleted    TINYINT      DEFAULT 0,
  version    INT          DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_inv_sup_code (code),
  KEY idx_inv_sup_active (active)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '供应商';

-- 物料档案（一物一码）
CREATE TABLE IF NOT EXISTS inv_material (
  id                   BIGINT        NOT NULL AUTO_INCREMENT,
  code                 VARCHAR(32)   NOT NULL COMMENT '物料编码，如 MTL-0001',
  name                 VARCHAR(128)  NOT NULL COMMENT '物料名称',
  category_id          BIGINT        DEFAULT NULL COMMENT 'inv_category.id',
  kind                 VARCHAR(16)   DEFAULT 'MATERIAL' COMMENT 'PART 备件 / MATERIAL 物料 / TOOL 工具 / CONSUMABLE 耗材',
  spec                 VARCHAR(128)  DEFAULT NULL COMMENT '规格型号',
  unit                 VARCHAR(16)   DEFAULT '件' COMMENT '计量单位',
  ref_price            DECIMAL(12,2) DEFAULT NULL COMMENT '参考单价',
  min_stock            DECIMAL(12,2) DEFAULT 0 COMMENT '安全库存（低库存预警阈值）',
  max_stock            DECIMAL(12,2) DEFAULT NULL COMMENT '库存上限',
  shelf_life_days      INT           DEFAULT NULL COMMENT '保质期天数（临期预警用，可空）',
  default_warehouse_id BIGINT        DEFAULT NULL COMMENT '默认库房',
  barcode              VARCHAR(64)   DEFAULT NULL COMMENT '条码（预留，本期不扫码）',
  linked_module        VARCHAR(32)   DEFAULT NULL COMMENT '联动预留：来源模块编码',
  linked_object_id     BIGINT        DEFAULT NULL COMMENT '联动预留：来源对象 id',
  remark               VARCHAR(500)  DEFAULT NULL,
  active               TINYINT       DEFAULT 1,
  created_by           BIGINT        DEFAULT NULL,
  created_at           DATETIME      DEFAULT NULL,
  updated_by           BIGINT        DEFAULT NULL,
  updated_at           DATETIME      DEFAULT NULL,
  deleted              TINYINT       DEFAULT 0,
  version              INT           DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_inv_mat_code (code),
  KEY idx_inv_mat_kind (kind),
  KEY idx_inv_mat_cat (category_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '物料档案';

-- 库存台账（派生聚合，qty 由流水回算，不直接手改）
CREATE TABLE IF NOT EXISTS inv_stock (
  id           BIGINT        NOT NULL AUTO_INCREMENT,
  warehouse_id BIGINT        NOT NULL COMMENT 'inv_warehouse.id',
  location_id  BIGINT        DEFAULT NULL COMMENT 'inv_location.id，可空=无货位',
  material_id  BIGINT        NOT NULL COMMENT 'inv_material.id',
  qty          DECIMAL(12,2) DEFAULT 0 COMMENT '即时库存数量',
  last_in_at   DATETIME      DEFAULT NULL COMMENT '最近入库时间',
  last_out_at  DATETIME      DEFAULT NULL COMMENT '最近出库时间',
  created_by   BIGINT        DEFAULT NULL,
  created_at   DATETIME      DEFAULT NULL,
  updated_by   BIGINT        DEFAULT NULL,
  updated_at   DATETIME      DEFAULT NULL,
  deleted      TINYINT       DEFAULT 0,
  version      INT           DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_inv_stock (warehouse_id, location_id, material_id),
  KEY idx_inv_stock_mat (material_id),
  KEY idx_inv_stock_wh (warehouse_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '库存台账（派生）';

-- 出入库单（主表；只增不改，DONE 后只能红冲）
CREATE TABLE IF NOT EXISTS inv_order (
  id               BIGINT      NOT NULL AUTO_INCREMENT,
  order_no         VARCHAR(32) NOT NULL COMMENT '单号 RK/CK-YYYYMM-XXXX',
  type             VARCHAR(8)  NOT NULL COMMENT 'IN 入库 / OUT 出库',
  biz_type         VARCHAR(16) NOT NULL COMMENT '业务类型（见字典）',
  warehouse_id     BIGINT      NOT NULL COMMENT 'inv_warehouse.id',
  related_order_id BIGINT      DEFAULT NULL COMMENT '红冲关联的原单 id',
  supplier_id      BIGINT      DEFAULT NULL COMMENT 'inv_supplier.id（入库可空）',
  operator_id      BIGINT      DEFAULT NULL COMMENT '经办人 sys_user.id',
  occur_date       DATE        NOT NULL COMMENT '发生日期',
  status           VARCHAR(8)  DEFAULT 'DRAFT' COMMENT 'DRAFT 草稿 / DONE 已过账 / VOID 已作废',
  remark           VARCHAR(500) DEFAULT NULL,
  created_by       BIGINT      DEFAULT NULL,
  created_at       DATETIME    DEFAULT NULL,
  updated_by       BIGINT      DEFAULT NULL,
  updated_at       DATETIME    DEFAULT NULL,
  deleted          TINYINT     DEFAULT 0,
  version          INT         DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_inv_order_no (order_no),
  KEY idx_inv_order_wh (warehouse_id),
  KEY idx_inv_order_status (status),
  KEY idx_inv_order_date (occur_date)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '出入库单';

-- 出入库明细行
CREATE TABLE IF NOT EXISTS inv_order_item (
  id          BIGINT        NOT NULL AUTO_INCREMENT,
  order_id    BIGINT        NOT NULL COMMENT 'inv_order.id',
  material_id BIGINT        NOT NULL COMMENT 'inv_material.id',
  location_id BIGINT        DEFAULT NULL COMMENT 'inv_location.id，可空',
  qty         DECIMAL(12,2) NOT NULL COMMENT '数量（正数，方向由主表 type 决定）',
  ref_price   DECIMAL(12,2) DEFAULT NULL COMMENT '本次单价',
  note        VARCHAR(200)  DEFAULT NULL,
  created_by  BIGINT        DEFAULT NULL,
  created_at  DATETIME      DEFAULT NULL,
  updated_by  BIGINT        DEFAULT NULL,
  updated_at  DATETIME      DEFAULT NULL,
  deleted     TINYINT       DEFAULT 0,
  version     INT           DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_inv_order_item_ord (order_id),
  KEY idx_inv_order_item_mat (material_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '出入库明细行';

-- 库存流水（唯一真相，只增不改）
CREATE TABLE IF NOT EXISTS inv_stock_flow (
  id            BIGINT        NOT NULL AUTO_INCREMENT,
  material_id   BIGINT        NOT NULL COMMENT 'inv_material.id',
  warehouse_id  BIGINT        NOT NULL COMMENT 'inv_warehouse.id',
  location_id   BIGINT        DEFAULT NULL,
  direction     VARCHAR(8)    NOT NULL COMMENT 'IN 入 / OUT 出',
  qty           DECIMAL(12,2) NOT NULL COMMENT '本次变动数量（正数）',
  before_qty    DECIMAL(12,2) DEFAULT 0 COMMENT '变动前库存',
  after_qty     DECIMAL(12,2) DEFAULT 0 COMMENT '变动后库存',
  biz_type      VARCHAR(16)   NOT NULL COMMENT '业务类型',
  order_id      BIGINT        DEFAULT NULL COMMENT 'inv_order.id',
  order_item_id BIGINT        DEFAULT NULL COMMENT 'inv_order_item.id',
  occur_date    DATE          DEFAULT NULL COMMENT '发生日期',
  created_by    BIGINT        DEFAULT NULL,
  created_at    DATETIME      DEFAULT NULL,
  updated_by    BIGINT        DEFAULT NULL,
  updated_at    DATETIME      DEFAULT NULL,
  deleted       TINYINT       DEFAULT 0,
  version       INT           DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_inv_flow_mat (material_id),
  KEY idx_inv_flow_order (order_id),
  KEY idx_inv_flow_date (occur_date)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '库存流水（唯一真相）';

-- 盘点单
CREATE TABLE IF NOT EXISTS inv_check (
  id           BIGINT      NOT NULL AUTO_INCREMENT,
  check_no     VARCHAR(32) NOT NULL COMMENT '单号 PD-YYYYMM-XXXX',
  warehouse_id BIGINT      NOT NULL COMMENT 'inv_warehouse.id',
  scope        VARCHAR(8)  DEFAULT 'ALL' COMMENT 'ALL 全盘 / PARTIAL 抽盘',
  status       VARCHAR(8)  DEFAULT 'DRAFT' COMMENT 'DRAFT 草稿 / DONE 已完成',
  check_date   DATE        NOT NULL COMMENT '盘点日期',
  checker_id   BIGINT      DEFAULT NULL COMMENT '盘点人 sys_user.id',
  remark       VARCHAR(500) DEFAULT NULL,
  created_by   BIGINT      DEFAULT NULL,
  created_at   DATETIME    DEFAULT NULL,
  updated_by   BIGINT      DEFAULT NULL,
  updated_at   DATETIME    DEFAULT NULL,
  deleted      TINYINT     DEFAULT 0,
  version      INT         DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_inv_check_no (check_no),
  KEY idx_inv_check_wh (warehouse_id),
  KEY idx_inv_check_status (status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '盘点单';

-- 盘点明细
CREATE TABLE IF NOT EXISTS inv_check_item (
  id          BIGINT        NOT NULL AUTO_INCREMENT,
  check_id    BIGINT        NOT NULL COMMENT 'inv_check.id',
  material_id BIGINT        NOT NULL COMMENT 'inv_material.id',
  location_id BIGINT        DEFAULT NULL,
  book_qty    DECIMAL(12,2) DEFAULT 0 COMMENT '账面数量（快照）',
  actual_qty  DECIMAL(12,2) DEFAULT NULL COMMENT '实盘数量',
  diff_qty    DECIMAL(12,2) DEFAULT 0 COMMENT '差异 = 实盘 - 账面',
  reason      VARCHAR(500)  DEFAULT NULL COMMENT '盘盈/盘亏原因',
  created_by  BIGINT        DEFAULT NULL,
  created_at  DATETIME      DEFAULT NULL,
  updated_by  BIGINT        DEFAULT NULL,
  updated_at  DATETIME      DEFAULT NULL,
  deleted     TINYINT       DEFAULT 0,
  version     INT           DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_inv_check_item_cid (check_id),
  KEY idx_inv_check_item_mat (material_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COMMENT = '盘点明细';
