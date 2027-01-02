## 1.3.23 · 新增能源管理模块（水 / 电 / 燃气 / 燃油）

新增一级模块「能源管理」（模块编码 `energy`，表前缀 `enm_`，接口 `/api/energy`），覆盖月度能耗录入、费用预算、能效看板与 Excel 导入导出。

### 数据与迁移

- 新增 `sql/19-energy.sql`（已登记 `sql/migrations.conf`，幂等 `CREATE TABLE IF NOT EXISTS`）：
  - `enm_record`：月度能耗（`year, month, energy_type, consumption, unit_price, amount, remark` + 审计列/逻辑删/乐观锁）；
  - `enm_budget`：月度费用预算（`year, month, energy_type, amount, remark` + 审计列）。
- H2 `schema-h2.sql` 同步；表数基线 **96 → 98**。旧表零改动，升级自动跑迁移。

### 核心口径

- 能源类型固定 4 类：水 `WATER`(m³)、电 `ELECTRIC`(kWh)、燃气 `GAS`(m³)、燃油 `FUEL`(L)。
- 每（年、月、类型）一条公司级汇总：录入**用量 + 单价**，**费用 = ROUND(用量×单价, 2)** 由后端算好落库（用量 3 位、单价 4 位、金额/预算 2 位 HALF_UP）。
- 单价逐月录入（每月不同），录入弹窗自动带出**上月单价**（1 月取上年 12 月）可改；年平均单价 = YTD 费用 ÷ YTD 用量（4 位）。
- 预算只做**费用预算**（4×12 矩阵）：年预算 = 12 月之和，`0` = 未编；支持「按年总额均摊」（12 月补余数，不落库只预填）与「复制上年预算」。
- 达成率/环比/同比全部服务端算好、保留 1 位小数，基期为 0 或缺数据返回 `null`（前端显示「—」）：
  - 月达成率 = 月费用 ÷ 月预算；月环比对上一月（1 月对上年 12 月）、同比对上年同月；
  - 「年度预算执行率（YTD）」= YTD 实际 ÷ YTD 预算；「全年预算完成度」= YTD 实际 ÷ 全年预算；
  - 未来年 YTD 月数 = 0，比率类指标一律为空；用量不跨类型合计，只合计金额。

### 页面

- **能源看板** `/energy/dashboard`：年份/月份/能源类型筛选；4 张 KPI 卡（年累计费用+同比、YTD 执行率进度条+全年完成度、本月费用+环比/同比、本月预算达成率+较上月 pp）；4 张能源小卡；3 张 ECharts 图（月度费用堆叠柱 + 预算虚线、消耗量趋势、达成率趋势带 100% 基准线）；月度明细表（全部能源 / 具体类型两种视图）；年度汇总表。
- **月度能耗** `/energy/records`：12 个月 × 4 类台账；录入弹窗（4 行：用量/单价/自动费用预览/备注，带「已录」标记与上月单价提示）；清空当月（需管理密码）；导入弹窗（拖拽上传、下载模板、覆盖开关、结果统计 + 逐行错误）。
- **预算管理** `/energy/budgets`：4×12 矩阵（合计行/列自动汇总、未保存提示）；预算执行速览卡；复制上年 / 按年总额均摊 / 保存 / 清空本年 / 导出。

### 接口与权限

- 接口：`/api/energy/meta`、`records`（`/month`、`/export`、`/template`、`/import`）、`budgets`（`/fill`、`/export`、DELETE 清空）、`analysis`（`/export`）。
- 权限树：`energy.records`（view/write/delete/export/import）、`energy.budgets`（view/write/delete/export）、`energy.analysis`（view/export）。
  - `ADMIN` 全量；`ENGINEER` 默认 view/write/export（**不默认给** `delete` 与 `import`）；`OPERATOR` 三子模块 view（金额可见）。
  - **ENGINEER 要用 Excel 导入**：管理员在「角色与权限」里勾选 `月度能耗 → 批量导入`（`energy.records:import`）。
- 清空当月 / 清空本年 / 导入需先进管理态（管理密码 `1002`）。
- 审计动作：`record_save`、`record_delete`、`budget_save`、`budget_clear`、`export`、`import`、`download_template`（含修改前后快照）；审计页模块筛选新增「能源管理」。

### 验证与升级

- `deploy/dev/smoke-energy.mjs`：**136/136 通过**（计算/upsert/清除/舍入/校验、预算矩阵/0 清除/均摊/复制、分析 KPI/序列/跨年环比/同比/无预算年/未来年、三导出+模板+导入 9 场景、三类临时角色权限、管理密码 1002、审计，自建自清）。
- `tools/check-migrations.sh` 通过；`mvn -o -q -DskipTests package`、`npm run build` 通过。
- 升级：用 `IFM-1.3.23.tar.gz` 包内 `deploy/debian/upgrade.sh` 升级（自动执行 `sql/19-energy.sql` 并补种能源权限）。
- 文档：`docs/能源管理模块-需求方案.md`（含 §12 实施记录与差异）。
