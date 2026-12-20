# 综合设施管理（IFM）

按《综合设施管理 — 编程 Agent 实施描述文档》搭建的单体模块化系统，并以 `2026-11-23-22-02-22`（Flask 参照项目）的维保业务模型为蓝本重做了维保模块。

当前交付：**P0 骨架 + P1 公共能力 + 维保管理完整闭环**（项目库 → 排程推算 → 年度矩阵 → 月度派工单 → 现场登记 → 附件/导出/归档）+ **培训管理完整闭环**（年度计划 → 发布归档 → 实施记录 → 签到表/照片/小结）+ **排班管理完整闭环**（岗位休息规则 + 岗位×班次×星期需求 → 自动排班 → 请假缺口/人工替岗 → 手工换班 → 版本对比回滚 → 排班表导出）。其余三个业务模块按同一框架预留，未开发。

> 维保模块的核心口径：**一条记录 = 一次作业**。年度矩阵、月度派工单、现场登记读的是同一批 `mnt_work` 数据，不存在“计划一套、任务一套”的两份数据打架。

## 一、技术栈

| 层 | 选型 |
| --- | --- |
| 后端 | Java 17 · Spring Boot 3.3.5 · MyBatis-Plus 3.5.7 · Spring Security(JWT) · EasyExcel 3.3.4 |
| 数据库 | 生产 MySQL 8.x；本地开发 H2（MySQL 兼容模式），免安装 |
| 前端 | Vue 3 · Vite 5 · Element Plus · Pinia · Vue Router |
| 部署 | Nginx + systemd（WSL2 / Linux） |

## 二、目录结构

```
物业工程维保计划系统/
├── pm-server/                        Spring Boot 多模块
│   ├── pm-common/                    响应体/异常/审计AOP/管理密码/文件存储/Excel/归档/序号
│   ├── pm-system/                    用户·角色·权限·字典·审计·归档台账·任务日志
│   ├── pm-module-maintenance/        维保管理 mnt_
│   ├── pm-module-training/           培训管理 trn_
│   ├── pm-module-schedule/           排班管理 sch_
│   ├── pm-module-contract/           合同管理 ctr_
│   ├── pm-module-project/            工程施工 prj_
│   ├── pm-module-doc/                作业文件 doc_
│   ├── pm-module-equipment/          设备台账 eqp_
│   └── pm-boot/                      启动模块（聚合全部模块，打包 pm-server.jar）
├── pm-web/                           Vue 3 前端
│   └── src/views/
│       ├── maintenance/              维保概览 / 年度矩阵 / 月度派工 / 项目库 / 作业详情
│       ├── training/plan/            年度培训计划（含计划弹窗、实施记录抽屉）
│       ├── schedule/                 月度排班（岗位分组网格 + 缺口/替岗 + 版本抽屉）/ 基础资料（岗位需求矩阵·人员·班次）
│       ├── contract/                 合同台账（到期提醒、终止、关联项目、扫描件）
│       ├── project/                  工程台账（进度上报与历史、施工资料、逾期提醒）
│       ├── doc/                      作业文件（台账 + 版本 + 发布归档 + 在线预览）
│       └── equipment/assets/         设备台账（位置/分类管理 + 一物一码建档 + 技术参数 + 履历 + 状态调拨）
├── sql/01-schema-mysql.sql           基础建库脚本（MySQL 8）；后加模块在 sql/NN-*.sql，
│                                     **该跑哪些由 sql/migrations.conf 唯一决定**
├── tools/                            打包 tools/package-release.sh · 迁移自检 tools/check-migrations.sh
│                                     · 钩子安装 tools/install-hooks.sh
├── deploy/                           部署套件（详见 deploy/README-Win10部署.md）
│   ├── windows/                      .wslconfig / 环境体检 / 端口转发 / 开机任务 / 压缩磁盘
│   ├── wsl/                          依赖安装 / 发布 / 启停 / nginx / systemd / 环境变量
│   └── dev/                          本地开发一键启停 · 接口回归脚本 smoke-training.mjs / smoke-schedule.mjs / smoke-contract.mjs / smoke-project.mjs
└── docs/                             系统功能描述（Agent 开发输入）、交付说明、模块扩展指南、
                                    **双机协作约定**、页面截图
```

## 三、数据模型（维保）

| 表 | 说明 | 关键字段 |
| --- | --- | --- |
| `mnt_item` | 维保项目库 = 排程源头 | `name`(唯一)、`system`(11 类)、`mode`(自维保/委外)、`cycle`、`start_month`、`anchor_day`、`owner`、`vendor`、`contract_no`、`contract_start/end`、`active` |
| `mnt_work` | 一次作业一条记录 | `year`、`item_id`、`month`、`seq`、`half`(上/下)、`plan_date`、`status`、`done_date`、`inspector`、`work_order`、`note`；唯一键 `(year,item_id,month,seq)` |
| `mnt_work_attach` | 现场照片 / 维保报告 / 其他资料 | `work_id`、`item_id`、`file_name`、`file_path`、`md5`、`kind` |
| `mnt_report` | 维保报告（A4 记录表） | `sys_code`、`tpl_code`、`report_year/month`、`status`(DRAFT/DONE)、`dev_no/name/model/loc`、`items_text`(检查项快照)、`extra_items`、`materials`、`photo_pages`(照片页结构 JSON，不含图片)、`work_id/item_id/eqp_id` |
| `mnt_report_tpl` / `mnt_report_tpl_cat` | 报告设备模板与保养类别 | `sys_code`(唯一)、`sys_name`、`short_name`、`mnt_system`(对应维保系统)、`doc_no/doc_version/eff_date`；类别含 `cat_code`、`cat_name`、`items`(一项一行)、`materials` |

**排程推算规则**（`MntScheduleService.generateDates`）

| 周期 | 每年次数 | 推算方式 |
| --- | --- | --- |
| 半月 `HALF` | 24 | 按 15 天递推，同月两条分别落「上」「下」 |
| 月度 `MONTH` | 12 | 起始月起按月 +1 |
| 季度 `QUARTER` | 4 | 起始月起按 +3 月 |
| 半年度 `HALF_YEAR` | 2 | 起始月起按 +6 月 |
| 年度 `YEAR` | 1 | 起始月一次 |

- 基准日默认每月 12 号，遇大小月/闰年**钳制到月末**（31 号自动落到 30/28/29）。
- 项目改周期/起始月/基准日后**自动重排当年**：同槽位就地更新，作业 id、完成状态、登记信息、附件全部保留；多余槽位物理删除（逻辑删除会撞唯一键）。
- 单格改写 `syncCell`：半月固定拆 2 次（上=基准日、下=+15 天），其余周期只落 1 次。

### 培训模型（`trn_`）

| 表 | 说明 | 关键字段 |
| --- | --- | --- |
| `trn_plan` | 一个年度培训主题一条 | `plan_no`(`TRN-2026-001` 唯一)、`year`、`topic`、`content`、`trainer`、`target`、`plan_month`、`hours`、`form`(集中/现场/线上)、`status`(草稿/已发布/已关闭)、`published_at/by`、`remark` |
| `trn_record` | 该主题的一次实际实施，一个计划可多条 | `plan_id`、`actual_date`、`attendee_json`(`[{name,dept,signed}]`)、`attendee_count`、`summary` |
| `trn_attach` | 课件与实施材料共用 | `owner_type`(`PLAN`/`RECORD`)、`owner_id`、`plan_id`(冗余)、`kind`(`material`/`sign`/`photo`/`other`)、`file_path`、`md5` |

- **「已实施」看记录不看状态**：`status` 只表达流程态，完成率 = 有实施记录的计划数 / 计划总数。
- 发布触发归档 `培训管理_<年度>年度培训计划_YYYYMMDD_01.xlsx`；有实施记录的计划不能删除、不能撤回草稿。
- 导入按「年度 + 主题」判重，可选覆盖；月份/课时按字符串正则取数，容忍「3月」「1.5 小时」这类写法。

### 排班模型（`sch_`）

| 表 | 说明 | 关键字段 |
| --- | --- | --- |
| `sch_post` | 岗位（可增删，代码不硬编码岗位名） | `name`(唯一)、`required_count`(编制人数，仅参考)、`schedulable`、`rule_type` / `cycle_work` / `cycle_rest` / `month_rest` / `rest_weekdays`、`sort_no`、`active` |
| `sch_demand` | **需求人数：岗位 × 班次 × 星期** | `post_id`、`shift_id`、`weekday`(1=周一…7=周日)、`required_count`，**唯一键 `(post_id,shift_id,weekday)`**，0 不落行 |
| `sch_staff` | 人员 | `name`、`post_id`、`phone`、`skills`、`available_time`、`leave_dates`(逗号分隔日期)、`active` |
| `sch_shift` | 班次 | `name`(唯一)、`short_name`、`start_time`/`end_time`、`cross_day`、`color`、`required_count`(默认人数，仅新建岗位预填用) |
| `sch_schedule` | 某人某天上一个班次 | `year`、`month`、`day`、`staff_id`、`post_id`(被顶岗位)、`shift_id`、`source`(`AUTO`/`MANUAL`)、`substitute_for` / `is_substitute`，**唯一键 `(year,month,day,staff_id)`** |
| `sch_version` | 版本快照 | `version_no`、`action`(`SAVE`/`CONFIRM`/`ROLLBACK`)、`cell_count`、`change_summary`、`snapshot_json`(含替岗字段) |

- **不排就是休息**：休息与请假不落行，一天一人最多一班由唯一键兜底。
- **需求人数由 `sch_demand` 唯一决定**，按「岗位 × 班次 × 周一~周日」配置。例：维修岗工作日 5 人、周六 3 人、周日 2 人；弱电岗上五休二（周末需求 0）。班次 `required_count` 已降级为「默认人数」，仅用于新建岗位时预填需求表。
- **每个岗位自带休息规则**：`MONTH_REST` 月休 N 天 / `CYCLE` 上 X 休 Y 轮转 / `WEEKEND` 固定星期休。规则只影响候选人的**优先顺序**（该休的人优先休，人不够时才顶上），不作绝对硬过滤，否则「编制 5 人 + 月休 4 天 + 工作日需求 5 人」会永远显示缺口。
- 自动排班按「天 → 岗位 → 班次」三层推进；硬约束：一天一班、请假避让、连续上班 ≤ 6 天、每个完整自然周至少休 1 天、休息额度兜底。
- **运行岗轮转优化**：`POST /api/schedule/schedules/generate` 新增 `balanceShifts`（默认 `true`）、`shiftBlockSize`（默认 `5`）、`carryOverDays`（默认 `7`）。同一人连续上同一班次、累计满 5 天才轮到下一班，让白 / 中 / 夜月度次数尽量均等且倒班次数最少；生成时读取上月最后 7 天，延续连续上班天数、跨月周休、上次班次与轮转相位（`CYCLE` 相位以 `2024-01-01` 为全局锚点，不再月初重置）。返回 `rotation{ switchCount, avgSwitch, shiftStdDev, shiftDistribution, carryOverApplied, carryOverCells, ... }`；`GET /api/schedule/schedules` 的 `stats` 同样回带四个轮转字段。关闭 `balanceShifts` 且 `carryOverDays=0` 即回到旧相位算法。
- 实测（隔离 A/B：12 人 / 白中夜各 2 人每天 / 2027-03 → 2027-04）：倒班 `60 → 7`、`58 → 8`；班次标准差 `2.39 → 0.60`；3 月三班各 62 格；次月 `carryOverCells=42`，跨月首日 3 名连续上班人员全部延续原班次；缺口均为 0。
- **请假不自动顶班**：只生成 `gaps[]`（带请假人名）与 `pendingSubstitutes[]`；人工 `POST /api/schedule/schedules/substitute` 指定替岗人后，缺口 / 待替岗 / 替班次数 / 岗位在岗行**自动重算**。跨岗位替岗的行归属「被顶岗位」。
- 版本只增不改：生成/清空记 `SAVE`，确认记 `CONFIRM`，回滚 = 覆盖当月 + 再记 `ROLLBACK`；快照保存 `postId` / `source` / `status` / `isSubstitute` / `substituteFor` / `substituteForName`，回滚不丢替岗，版本对比显示 `白班（替王磊）`。`sch_schedule` / `sch_demand` / `sch_post` / `sch_shift` 的删除**全部走物理删除**（逻辑删除会撞唯一键或名称唯一索引）。
- 旧库迁移执行 `sql/02-migrate-schedule-demand.sql`（补列 + 建 `sch_demand` + 旧班次人数兜底）；H2 开发库由 `schema-h2.sql` 自动升级。
- 回归脚本：`PM_API=http://127.0.0.1:18183/api node deploy/dev/smoke-schedule.mjs`（**108 项断言**，含运行岗轮转 A/B；主场景 `PM_SCH_MONTH` 默认 2027-06，轮转 `PM_SCH_ROT_MONTH` 默认 2027-03 并自动取次月；自带唯一后缀、跑完自清，可重复执行）。

### 合同模型（`ctr_`）

| 表 | 说明 | 关键字段 |
| --- | --- | --- |
| `ctr_contract` | 合同台账 | `contract_no`(`HT-2026-001`，唯一且**不可复用**)、`name`、`party_b`、`contract_type`(`SERVICE`/`ENGINEERING`/`PURCHASE`)、`sign_date`、`effective_start`、`effective_end`(空=长期)、`amount`、`pay_method`、`contact`、`phone`、`file_path`/`file_name`、`status`(`ACTIVE`/`EXPIRED`/`TERMINATED`)、`terminate_date`/`terminate_reason`、`remark` |
| `ctr_item_rel` | 合同 ↔ 维保项目 | `contract_id`、`item_id`，唯一键 `(contract_id,item_id)`；整单重挂走**物理删除**后重插 |

- **状态只存终态，展示状态实时算**：`CtrConstants.calcStatus(status, effective_end, today)` 现算「已到期」，不点刷新也能看到；`POST /api/contract/contracts/refresh-status` 幂等落库（`changed=0` 表示已最新），到期日改回将来时 `update` 顺手把库内状态归一。
- **一个维保项目同一时间只允许一份有效合同**：关联时按生效区间重叠判定（`null` 端点视为无限），重叠即拒并在提示里给出占用方合同号；跨年度接续（2027 合同接 2026 合同）允许。
- **台账是合同号/区间的唯一写入口**，反写 `mnt_item.contract_no/contract_start/contract_end` 走 `MntItemService.syncContract/clearContract`；解除或删除只清「当前挂的正是这份合同号」的项目。
- **终止不可逆**：原因必填、记终止日期、清空项目反写；终止后不能编辑 / 关联 / 重复终止，刷新也不会复活。
- **到期提醒三档 90 / 30 / 7**：`expiring` 只含 `0 ≤ 剩余 ≤ N`（不含已过期），概览 `bucket`、列表筛选、门户待办同源；维保概览的「合同即将到期」已与之对齐（同为 7 条），过期合同不再混入。
- 归档五个触发点：生效 / 变更 / 终止 / 关联变更 / 导出，文件名 `合同管理_<合同号>_<合同名>_<日期>_<序号>.xlsx`。
- 回归脚本：`PM_API=http://127.0.0.1:18183/api node deploy/dev/smoke-contract.mjs`（**101 项断言**；自建自清，关联用例用 3 个 `reschedule=false` 的临时维保项目，跑完连反写一起复原，可在已灌演示数据的库上重复执行）。

### 工程模型（`prj_`）

| 表 | 说明 | 关键字段 |
| --- | --- | --- |
| `prj_project` | 工程台账 | `project_no`(`GC-2026-001`，唯一且**不可复用**)、`name`、`project_type`(`RENOVATE`/`REPAIR`/`NEWBUILD`/`SUPPORT`)、`contractor`、`owner`/`owner_phone`、`amount`、`start_date`/`plan_end_date`/`actual_end_date`、`progress`(0-100)、`status`(`PLANNING`/`BIDDING`/`PREPARING`/`DOING`/`DONE`/`ACCEPTED`)、`last_report_date`、`remark` |
| `prj_progress` | 进度上报流水 | `project_id`、`report_date`、`progress`、`note`、`photo_paths`(逗号分隔)、`submitted_by`、`rollback_flag`/`rollback_reason` |
| `prj_archive` | 施工资料 | `project_id`、`category`(`SCHEME`/`HIDDEN`/`COMPLETION`/`DRAWING`/`OTHER`/`BOQ`)、`file_name`/`file_path`/`file_size`、`required_flag`、`remark` |

- **状态六态**：规划中 / 招标中 / 准备中 / 施工中 / 已完工 / 已验收，终态 = `CLOSED_STATUSES`(`DONE`+`ACCEPTED`)。进度到 100% 自动置「已完工」，回退到 100% 以下自动回「施工中」并清空实际完工日；手工改成终态时**自动补一条 100% 进度记录**，不会出现「已验收 20%」；终态不能直接改回前置态，提示走「进度回退（管理密码）」。（旧 `PAUSED` 已取消，存量归到 `DOING`，见 `sql/04-project-status-and-boq.sql`）
- **进度只能递增**：小于当前值返回 `1009` 并提示改走「进度调整」；调整落 `rollback_flag=1` 与原因，历史时间线标黄。
- **每次上报都归档，`version_no` = 上报次数**，天然连续 1..N；归档 `object_id` 用工程 id，可按工程回看历史版本（`/api/system/archives?module=project&objectType=prj_project&objectId=<id>`）。
- **逾期 / 超期未上报都是实时算的派生字段**：`plan_end_date` 已过且未结项 = 逾期；距上次上报（从未上报按开工日 / 创建日）超过 15 天 = 超期未上报。两者进概览与门户工程预警。
- **资料完整性四处同源**：列表「缺 N 项」、缺口清单、概览 `docGap`、列表 `docGap=1` 筛选，全部按「已具备的必备类别数 < 4」计算。
- **工程清单（`BOQ`）单独一档**：不参与资料完整性判定，在工程详情里可多选上传、预览、下载、删除。
- **照片挂进度、资料挂工程**：照片读取校验归属（跨工程 `1006`），资料跨工程读取 `1008`。
- 归档五个触发点：新建 / 变更 / 进度上报 / 进度回退 / 导出，文件名 `工程施工_<编号>_<名称>_<日期>_<序号>.xlsx`。
- 回归脚本：`PM_API=http://127.0.0.1:18183/api node deploy/dev/smoke-project.mjs`（**114 项断言**，含六状态流转与工程清单上传下载；自建自清，脚本自带极简 docx 生成器用于验证 Office 预览链路）。

## 四、本地运行

前置：JDK 17、Node 18+（本地开发不需要安装 MySQL，默认走 H2 文件库 `~/pm-data/db/pmdb`）。

**不需要手装 Maven**：仓库自带 Maven Wrapper（`pm-server/mvnw`，锁定 Maven 3.9.9），首次执行会自动下载到 `~/.m2/wrapper/dists`，之后离线可用。只有想用本机 Maven 时才需要 3.9+。

```bash
# 后端
cd pm-server && ./mvnw -DskipTests package
java -jar pm-boot/target/pm-server.jar          # http://127.0.0.1:8080

# 前端（另开终端）
cd pm-web && npm install && npm run dev         # http://127.0.0.1:5173
```

也可以直接执行 `deploy/dev/start-dev.sh`。前端代理目标可用 `VITE_API_TARGET` 覆盖（默认 `http://127.0.0.1:8080`），换端口调试时不需要改代码：

```bash
VITE_API_TARGET=http://127.0.0.1:8081 npm run dev -- --port 5175
```

**默认账号**（三档权限，详见 `docs/权限管控方案.md`）：

| 账号 | 密码 | 档位 | 能做什么 |
| --- | --- | --- | --- |
| `admin` | `Admin@123` | A 系统管理员 | 全部；删除/导入/配置/账号，删除类操作另需管理密码 |
| `engineer` | `Test@123` | B 日常操作 | 录单、改单、导出；**不能删、不能批量导入、不能改配置** |
| `viewer` | `View@123` | C 仅查看 | 只看不改，导出也不给 |

**默认全局管理密码**：`Manage@123`（首次上线请立即修改）

## 四之二、生产部署（Debian 13）

发布包在 `release/IFM-1.0.0/`，打包产物 `release/IFM-1.0.0-debian13.tar.gz`。
完整的安装、升级、备份、排障步骤见 **`deploy/debian/README-安装说明.md`**；
日常部署操作用引导程序 **`deploy/debian/README-部署引导.md`**。

```bash
# 服务器上
tar -xzf IFM-1.0.0-debian13.tar.gz && cd IFM-1.0.0

# 推荐：引导程序（菜单式，含环境检测/路径设置/升级/备份/恢复/巡检/nginx）
sudo ./deploy/debian/pm-deploy.sh

# 或者一条命令（发布包默认 MariaDB）
sudo ./deploy/debian/pm-deploy.sh install --profile prod --port 8080 --yes

# 本机测试用 H2（不装服务、不碰生产库）
./deploy/debian/pm-deploy.sh dev

# 也可以继续直接调旧脚本
sudo ./deploy/debian/install.sh --db mariadb --with-nginx --server-name pm.example.com
```

要点：

- **形态**：本机测试用 `dev`（H2 前台运行），部署发布包用 `prod`（**MariaDB + systemd**，默认）；另有 `prod-h2`（内置 H2 + systemd，单机小规模）。
- **单进程部署**：`pm-server.jar` 同时提供接口与前端页面，不需要 nginx，也不需要单独放 dist。
- **目录约定**（1.3.17 起统一收在 `/opt/ifm` 下）：程序 `/opt/ifm`，配置 `/opt/ifm/conf/pm.env`，数据 `/opt/ifm/data/{db,archive,backup,attachments,cache}`，日志 `/opt/ifm/logs`，部署备份 `/opt/ifm/backups`。权限：程序/数据/日志归 `pm:pm`，`conf/` 归 `root:pm 750`，`backups/` 归 `root:root 750`。`pm-deploy paths` 可把数据目录整体挪到独立数据盘。旧布局（1.3.16 及以前）用新包内 `migrate-home.sh` 迁移。
- **运维脚本**：`pm-deploy.sh`（引导程序，编排下面这些）+ `install.sh` / `upgrade.sh`（失败自动回滚）/ `rollback.sh` / `backup.sh` / `uninstall.sh` / `run.sh`（无 systemd 时前台运行）。两者可混用。

## 四之三、容器部署（可选）

同一份程序也支持单容器部署，适合多现场批量交付或宿主机环境不可控的场景。
说明见 **`deploy/docker/README-Docker部署.md`**。

```bash
./deploy/docker/build.sh --save        # 打镜像并导出 tar（离线服务器用）
# 服务器上
gunzip -c IFM-1.0.0.docker.tar.gz | docker load
cd /opt/ifm && cp .env.example .env && sed -i "s|^JWT_SECRET=.*|JWT_SECRET=$(openssl rand -hex 32)|" .env
docker compose up -d
```

- **基础镜像用 `debian:trixie-slim`**（不是 `eclipse-temurin`），保证镜像里的 JDK / LibreOffice / 字体版本与裸机安装一致，PDF 渲染无差异。
- **数据全在命名卷 `ifm-data`**（`/data` 下含 db / archive / attachments / cache / logs），备份脚本用镜像自带的 tar 打包，离线可用。
- **环境变量优先级**：`docker -e` / compose `environment` > 镜像内 `pm.env`，调端口和内存不用重建镜像。
- 两个形态的取舍：容器约 1 GB 镜像、需要宿主机有 docker；裸机省空间但每台要装依赖。

## 四之四、换台电脑接手（clone 之后要补什么）

代码本身 `git clone` 下来就能编译、能改，但有 **4 类东西不在仓库里**（`.gitignore` 排除），新机器要自己补：

| 类别 | 是否在仓库 | 新机器怎么补 |
| --- | --- | --- |
| 后端构建产物 `pm-server/*/target` | ❌ | `cd pm-server && ./mvnw -DskipTests package`（首次会下载 Maven 本体 + 约 100 MB 依赖） |
| 前端依赖与产物 `pm-web/node_modules`、`pm-web/dist` | ❌ | `cd pm-web && npm install && npm run build`（`package-lock.json` 已入库，版本可复现） |
| 发布包 `release/`（jar + `*.tar.gz`） | ❌ | 按上文「四之二」用 `./mvnw package` + `npm run build` 自己组装，详见 `deploy/debian/README-安装说明.md` |
| **本地数据库 `pm-data/`（含演示数据）** | ❌ | 见下面「带演示数据」两条 |

**环境要求**：JDK 17、Node 18+（推荐 20 LTS）；Maven 不用装，用仓库自带 `pm-server/mvnw`。国内网络建议先配镜像，否则首次构建会卡在下载（wrapper 下 Maven 本体也要下载，可用 `MAVEN_USER_HOME` 指到已缓存的目录）：

```bash
# Maven：~/.m2/settings.xml 里加阿里云镜像
<mirror><id>aliyun</id><mirrorOf>central</mirrorOf>
  <url>https://maven.aliyun.com/repository/public</url></mirror>

# npm
npm config set registry https://registry.npmmirror.com
```

**演示数据怎么办（两条路，二选一）**

1. **直接用仓库里的演示包**（推荐）：`deploy/demo-data/pm-data-demo.tar.gz`（约 14 MB，含 H2 库 + 175 份归档 + 85 个附件实体，2026-12-05 打包）
   ```bash
   tar xzf deploy/demo-data/pm-data-demo.tar.gz
   mkdir -p ~/pm-data && cp -r pm-data-demo/db pm-data-demo/archive pm-data-demo/attachments ~/pm-data/
   ```
   启动即带全部演示数据——10 个工程、20 台设备、8 份作业文件（另有 1 份已作废）、15 份合同、11 个培训计划、17 条维保项目；账号 `admin / Admin@123`、`engineer / Test@123`、`operator / Test@123`（三档权限，`viewer / View@123` 由种子自动补）。详见 `deploy/demo-data/README.md`。
   > 演示包里的授权是旧口径（`ENGINEER` 带 `manage`）。升级到三档版本后请依次执行 `sql/06-permission-3tier.sql`（收回超配授权）与 `sql/07-data-scope-mask.sql`（部门表 + 数据范围列，存量角色一律置 `ALL`），否则 `ENGINEER` 仍是「什么都能干」、数据范围与脱敏也用不上。
   > ✅ 附件与归档**都是完整的**：76 条附件引用 76/76 命中、175 条归档 175/175 命中，下载与预览可直接走通。可用 `./deploy/demo-data/check-attachments.sh ~/pm-data` 自查。
2. **从空库开始**：直接启动即可，`schema-h2.sql` 会自动建表并写入 `admin / Admin@123`（管理密码 `Manage@123`），只是没有演示数据，页面是空的。

> 覆盖前务必先停服（H2 是单文件库）；只拷 `db` 不拷 `archive`/`attachments` 的话，页面能打开但下载与预览会 404。目录名是 `attachments`（复数），与 `app.attachment-root` 默认值一致，不要改成单数。

**环境变量（这次已入库）**：仓库根有 `.env`（本地开发默认值：`BACK_PORT` / `WEB_PORT` / `JAVA_OPTS`，**不含任何密钥**）与 `.env.example`（完整模板，含直跑 jar 与生产部署用到的 `PM_*` 变量说明），前端另有 `pm-web/.env.example`。`deploy/dev/start-dev.sh` 会自动加载 `.env`，所以改端口不用改代码：

```bash
cp .env.example .env      # 首次；改 BACK_PORT=8081 之类
./deploy/dev/start-dev.sh # 会打印「已加载 .env」
```

真实口令一律写 `.env.local`（已被 `.gitignore` 忽略），不要写进 `.env`。

**克隆后自检（3 条命令）**

```bash
cd pm-server && ./mvnw -q -DskipTests package && ls -l pm-boot/target/pm-server.jar   # ≈ 62 MB
cd ../pm-web && npm install && npm run build && ls dist/index.html
node deploy/dev/smoke-project.mjs   # 业务回归，默认打 http://127.0.0.1:18183/api
```

**权限与协作**：仓库是 public，`clone` / `pull` 不需要授权；**要 push 得先被加成 Collaborator**（Settings → Collaborators），并在自己机器上配 SSH key（`git remote set-url origin git@github.com:maxwell4231234/Integrated-Facility-Management.git`；凭据不对时 `ssh -T git@github.com` 会给出提示）。多人同时开发时注意：`pm-boot/src/main/resources/db/schema-h2.sql` 是所有模块的建表与增量脚本集合，改动前先 `git pull`，避免并行改同一段。

## 五、功能清单

**框架与公共能力（P0/P1）**

- 统一响应体 `{code,message,data}`、分页 `{list,total,page,size}`、全局异常处理、错误码分段（1xxx 通用 / 2xxx 维保 …）。
- 登录（JWT 无状态）+ 功能权限（`@RequirePermission(module, action)`）。**三档模型**把原 `manage` 拆成 `write`（新增/修改）与 `delete`（删除/作废/撤回/回滚/批量重算），`manage` 保留为两者并集以兼容老数据；动作常量见 `pm-common/base/PermissionAction.java`，判定在 `LoginUser.hasPerm`。另有 `view` / `export` / `import` / `template` / `audit`，以及 `system` 模块细分的 `archive`（版本归档）/ `job`（任务日志）/ `user`（用户与权限）。
- **数据范围**（`sys_role.data_scope`）：`ALL`（默认）/ `DEPT`（本部门及下级）/ `SELF`（仅本人）。实现是 `DataPermissionInterceptor` + `DataScopeHandler`，按 `created_by` 反查 `sys_user.dept_id`，**不改业务表结构**；只拦 7 张单据表，设备台账、维保项目等「被别的模块当选项源」的表一律放行。放行条件：无登录态 / `*:*` / `ALL`，所以默认配置下等于不存在。
- **字段脱敏**（`@Masked` + `MaskedSerializer`）：合同与工程的金额（`amount`）、联系人电话（`contact`）按权限决定是否打码。金额无权限返回 `null`（前端渲染 `***`），电话返回 `139****2222`。**导出走 EasyExcel 不经过 Jackson，`buildRows()` 里单独判了一次**，避免「列表打码、导出全明文」。
- `template` 是维保报告模板配置的专用动作：填报页读模板只要求 `view`，改模板要求 `maintenance:template`，**只授予系统管理员**——日常操作档看不到「模板配置」按钮，直连 `/maintenance/reports/templates` 会被路由守卫挡回首页，接口侧返回 `1006`。
- 全局管理密码：`@RequireManagePassword` + 拦截器，按登录会话隔离、30 分钟有效、连错 5 次锁 10 分钟（计数与锁时间落库）。
- 审计 AOP：`@AuditLog(module, action)`，记录操作人/模块/动作/目标/前后快照/IP，密码字段脱敏，审计表无删除接口。
- 归档：`模块中文名_文件名称_YYYYMMDD_流水号.扩展名`，流水号走 `sys_seq` 行锁；失败写 `sys_job_log` 不阻断主业务。
- 文件存储 + LibreOffice 转 PDF 预览（按 MD5 缓存，未装 soffice 时返回“暂不支持预览”）。
- 软删除、乐观锁、公共字段自动填充。

**维保管理（业务闭环）**

| 能力 | 说明 |
| --- | --- |
| 维保项目库 | 分页/筛选（系统·方式·周期·启用状态·关键字）、新增编辑、停用、删除、排程预览、导出（含 12 个月格与年完成率）、模板下载、归档 |
| 年度维保计划 | 项目 × 12 月网格，列含编号/项目/系统/维保频次/维保内容（点「详情」看内容与备注）/责任方（只分**自维保 / 委外维保**）/12 个月/计划完成；频次描述统一为 **半月·月度·季度·半年·年度**，一格两次时按次显示 **半月/半月、半月/季度、半月/半年、半月/年度**（电梯维保常见，格内上下两行），已完成显示绿色；点格改写该月排程，可直接选这 4 种组合 |
| 月度维保计划 | 按年月列出每次作业，带**编号**列；**计划时间**列是下拉，可把某次作业挪到第 1–4 周（后端按「保持星期偏移」重算日期，改完自动重排）；维保内容后带备注列（点单元格即可编辑）；行内完成/延期/撤销，打印视图按周合并；导出只含计划信息（序号/计划时间/项目/系统/方式/内容/责任方/备注，不含完成情况与签字栏） |
| 现场登记 | 作业详情页：状态、完成日期、维保人、工单号、备注；附件（现场照片/维保报告/其他资料）上传、缩略图、在线预览、下载、删除 |
| 维保报告 | 独立子功能：按设备系统套模板填 A4 维保检查记录表（封面 → 记录表 → 照片页），内容行自动拉伸占满整页；照片本机压缩（长边 1600 / JPEG 0.85）后存浏览器，报告文本存库；支持预览翻页、保存时自动生成 PDF 存档并查看（不提供浏览器打印）、存/开项目文件（.json 含照片）、复制、定稿/撤回；可从月度维保计划某条作业直接进入，设备编号/名称/型号/位置/责任人/维保单位自动带出；**设备模板在线编辑**（10 类系统、保养类别、检查项、材料、编号/版本/生效日期，可恢复内置），已保存报告保留自己的检查项快照。**模板配置独立授权**：`maintenance:template`，无此权限看不到入口、进不去页面、接口也拒绝写入 |
| 维保概览 | 全年作业数/已完成/延期/逾期未完成/委外项目、逐月完成柱状、按系统进度、近 7 天到期与逾期清单、合同 90 天到期提醒 |
| Excel 导入 | 三步向导：选择文件与年度 → 预览（项目数/作业数/冲突项）→ 提交；支持严格模式跳过冲突、可清空该年度旧排程 |
| 定时任务 | 每月 1 日 01:00 补齐当年排程；每日 00:30 统计逾期；均走 `sys_job_log.tryLock` 防重入 |
| 导出/归档 | 年度计划、月度派工单导出 xlsx，导出即自动归档并可下载 |

**合同管理（业务闭环）**

| 能力 | 说明 |
| --- | --- |
| 合同台账 | 5 张统计卡（总数 / 生效中 / 90 天内到期（附 30·7 天档）/ 已到期 / 已终止）；筛选（关键字、类型、状态、到期档位、生效区间）；行内显示剩余天数（已过期 N 天 / 长期有效），快到期与已过期行底色区分；新增 / 编辑（编号可留空自动生成）、删除（软删并解除反写） |
| 状态与到期 | 展示状态按到期日实时算；「刷新到期状态」幂等落库；到期日改回将来立刻恢复「生效中」 |
| 到期提醒 | 90 / 30 / 7 三档，`/contracts/expiring?days=` 与概览 `bucket`、维保概览同一口径 |
| 终止 | 警示弹窗 + 终止日期 + 原因必填（计数 500）；终止后清空项目反写、退出提醒、不可编辑 / 关联 / 重复终止 |
| 项目关联 | 抽屉多选（按名称 / 系统中文名搜索），同一项目同期互斥校验；反写维保项目的合同号与区间 |
| 扫描件 | 上传 / 替换 / 下载（原文件名）/ 预览（图片与 PDF 内联、Office 走 soffice 转 PDF）/ 删除 |
| 归档与导出 | 生效 / 变更 / 终止 / 关联 / 导出五处归档；台账导出 16 列 xlsx |

**工程施工（业务闭环）**

| 能力 | 说明 |
| --- | --- |
| 工程台账 | 5 张统计卡（工程总数 / 施工中 / 已完工·已验收 / 逾期未完工 / 资料不全）+ 状态分布条（六态计数，点一下按该状态筛选）；筛选（关键字、类型、状态、计划完工区间、只看逾期、只看资料不全）；行内显示施工区间 + 逾期或剩余天数、进度条、资料「齐全 / 缺 N 项」、最近上报距今天数；新增 / 编辑 / 删除 |
| 进度上报 | 日期 + 进度 + 说明 + 多张现场照片；进度只能递增，100% 自动结项并写实际完工日；提交即刷新台账与概览 |
| 进度回退 | 管理密码 + 原因必填；已完工回退自动回到「施工中」并清空完工日；历史时间线标黄并展示原因 |
| 进度历史 | 时间线按上报日倒序，带照片缩略图与上报人，点图可放大预览 |
| 施工资料 | 按 5 类归档上传（其中 4 类必备），缺口提示可定位到具体类别；图片 / PDF 内联预览，Office 走 soffice 转 PDF；下载、删除 |
| 工程清单 | 工程详情底部独立区块，可一次选多个文件上传（Excel / PDF / Word / 压缩包）、预览、下载、删除；不参与资料完整性判定 |
| 逾期提醒 | 逾期与超期未上报实时算，进概览计数与「工程预警」清单，门户可直接「去处理」 |
| 归档与导出 | 新建 / 变更 / 每次上报 / 回退 / 导出五类归档，版本号连续；台账导出 16 列 xlsx |

**作业文件（doc_）**

| 能力 | 说明 |
| --- | --- |
| 文件台账 | 编号 `ZY-年-三位序号`（不可复用）、名称、类别（作业指导书 / 操作规程 / 应急预案）、适用岗位、编制人 / 审核人；5 张统计卡（总数 / 已发布 / 待发布 / 缺文件 / 已作废）；筛选（关键字、类别、状态、生效区间、只看缺文件）；导入导出 13 列 xlsx |
| 版本管理 | 同一文件多版本，`version_no` 连续递增；抽屉内拖拽上传、填写变更说明、逐版预览与下载；台账冗余字段始终指向最新版，当前版本唯一 |
| 发布与归档 | 管理密码 + 发布日期 / 生效日期；发布即把当前版本转 PDF 归档 `作业文件_<编号>_<名称>_V<版本>_<日期>_<流水>.pdf`；上传新版自动打回「待发布」，必须重新发布 |
| 作废 | 管理密码 + 原因必填；作废只改状态不删数据，默认列表不展示，按状态可查历史 |
| 在线预览 | PDF / 图片内联；Office（Word / Excel / PPT / WPS）走 soffice 转 PDF；转换失败提示下载 |
| 维保联动（预留） | `GET /api/doc/match?category=&post=` 按类别 + 岗位返回已发布文件，维保侧尚未接入 |

**设备台账（eqp_）**

| 能力 | 说明 |
| --- | --- |
| 位置 / 分类树 | 位置五级（园区→楼栋→楼层→机房→区域）+ 分类树（系统→设备类），节点显示设备数，可增删改 |
| 一物一码 | 设备编号 `{分类缩写}-{位置简码}-{三位流水}`（如 `CHILL-001`），留空自动生成，重号拒绝；资产号 / 铭牌（品牌/型号/出厂编号/功率）/ 责任人与供应商 |
| 技术参数 | 分类配置参数模板（JSON），建档自动展开空行，录入后存 `eqp_param` |
| 状态机 | 库存 / 在用 / 维修中 / 闲置 / 停用 / 报废；报废需管理密码 + 原因，自动停用关联维保项目 |
| 维保履历 | 建档 / 编辑 / 状态变更 / 调拨 / 报废 / 删除写履历，字段级快照 + 人读摘要 |
| 维保联动 | 设备详情反查关联维保项目与实施情况（后端保留 `POST /assets/derive` 反推接口，页面入口已按需求移除） |
| 导入导出 | 模板带示例行，按编号判重可覆盖，分类 / 位置不存在自动创建；台账导出 xlsx |
| 二维码标签 | 打印标签（名称+编号+二维码+位置），打印后回写时间（仅身份标签，不做扫码巡检） |

**前端**

- 布局/门户（七模块卡片 + 六项统计 + 近期待办）、路由守卫按权限拦截、管理密码弹窗（被 1002 拦截后原请求自动重放）。
- 页面：`/maintenance/dashboard`、`/maintenance/matrix`（年度维保计划）、`/maintenance/dispatch?ym=YYYY-M`（月度维保计划）、`/maintenance/items`、`/maintenance/works/:id`、`/contract/list`（合同台账）、`/project/list`（工程台账）、`/doc/list`（作业文件台账）、`/equipment/assets`（设备台账）；系统页：用户与权限、部门管理、角色与权限、审计日志、版本归档、任务日志。

## 六、Excel 导入规则

真实计划表（如《2027年物业工程年度维保计划》）不需要改格式即可导入：

1. **表头不要求在第一行**：前 25 行内按中文关键字定位表头行（含「维保名称」的那一行）。
2. **列按关键字认**：维保项目（名称/内容）、系统、执行方式（自维保/委外）、周期、责任方、合同号、备注。
3. **月份列按 `1月…12月` 正则识别**；格内只要有内容即视为该月有排程（`○`、`√`、`半月`、`半月×2` 都行）。
4. **冲突识别**：周期是季/半年/年，但月份只标在非锚点月份（如季度却标了 2 月、5 月），会给出冲突提示；严格模式下跳过冲突项。
5. **两段式提交**：预览生成一次性令牌（内存缓存 30 分钟、按用户隔离），提交时按令牌取回解析结果，避免前端二次上传。
6. **可选清空年度**：`clearYear=true` 先清掉该年度 `mnt_work`，再按导入结果重建（会连同完成记录一起清掉，界面有二次确认）。

## 七、页面截图

| 页面 | 截图 |
| --- | --- |
| 维保概览 | `docs/screenshot-dashboard.png` |
| 年度维保计划（矩阵） | `docs/screenshot-matrix.png` |
| 年度维保计划 · 维保内容详情 | `docs/screenshot-matrix-detail.png` |
| 年度维保计划 · 点格改排程（含频次组合） | `docs/screenshot-matrix-cell.png` |
| 月度维保计划（按周下达） | `docs/screenshot-dispatch.png` |
| 月度维保计划 · 打印 / 导出视图 | `docs/screenshot-dispatch-print.png` |
| 维保项目库 | `docs/screenshot-items.png` |
| 作业详情（现场登记 + 照片） | `docs/screenshot-work-detail.png` |
| 合同台账 | `docs/screenshot-contract-list.png` |
| 合同 · 新增 / 编辑弹窗 | `docs/screenshot-contract-form.png` |
| 合同 · 终止（原因必填） | `docs/screenshot-contract-terminate.png` |
| 合同 · 关联维保项目抽屉 | `docs/screenshot-contract-relate.png` |
| 合同 · 详情抽屉 | `docs/screenshot-contract-detail.png` |
| 工程台账（六状态 + 状态分布条） | `docs/screenshot-project-list.png` |
| 工程 · 新增弹窗 | `docs/screenshot-project-form.png` |
| 工程 · 上报进度（含现场照片） | `docs/screenshot-project-progress.png` |
| 工程 · 进度历史时间线 | `docs/screenshot-project-history.png` |
| 工程 · 施工资料抽屉 | `docs/screenshot-project-docs.png` |
| 工程 · 详情抽屉（含工程清单上传下载） | `docs/screenshot-project-detail.png` |
| 门户 · 工程预警（逾期 / 长期未上报） | `docs/screenshot-project-portal.png` |
| 作业文件台账 | `docs/screenshot-doc-list.png` |
| 作业文件 · 新增弹窗 | `docs/screenshot-doc-form.png` |
| 作业文件 · 版本抽屉（上传新版本） | `docs/screenshot-doc-versions.png` |
| 作业文件 · 在线预览（PDF） | `docs/screenshot-doc-preview.png` |
| 作业文件 · 发布（管理密码） | `docs/screenshot-doc-publish.png` |
| 门户 · 作业文件入口 | `docs/screenshot-doc-portal.png` |
| 设备台账 | `docs/screenshot-equipment-assets.png` |
| 设备 · 详情抽屉 | `docs/screenshot-equipment-detail.png` |
| 设备 · 新增 / 编辑弹窗 | `docs/screenshot-equipment-form.png` |
| 设备 · 位置管理（增删改） | `docs/screenshot-equipment-location.png` |
| 设备 · 分类管理（增删改） | `docs/screenshot-equipment-category.png` |
| 总门户 | `docs/screenshot-portal.png` |

## 八、与实施文档的偏差说明（均为有意决策）

| 项 | 文档 | 实现 | 原因 |
| --- | --- | --- | --- |
| 维保数据模型 | `mnt_annual_plan` + `mnt_monthly_task` 两层 | `mnt_item`（项目库）→ `mnt_work`（一次一条） | 参照项目口径更细：项目库持有周期与基准日，作业按排程推算生成，矩阵/派工单/登记同源，避免两份计划打架 |
| 周期粒度 | 按天/周/月/季/半年/年/一次性 | 半月/月度/季度/半年度/年度 | 物业维保实际排班只到「半月」，按天/周由半月与基准日覆盖；一次性改由「停用项目」处理 |
| 唯一键 | `(annual_plan_id, plan_month)` | `(year, item_id, month, seq)` | 半月同月 2 次，必须靠 `seq` 区分；同时保留幂等能力 |
| 月度计划的日期口径 | 文档按计划日期逐条 | 额外出「计划时间」列，固定 4 周：1-7 / 8-14 / 15-21 / 22-月末，可直接下拉改周 | 现场按周下达与验收；改周时保持原来的星期偏移，日期仍存 `plan_date` 便于追溯 |
| 管理密码会话 | session/Redis 30 分钟 | 按 JWT token 的内存态，30 分钟 | 无 Redis；按 token 隔离避免同账号多终端互相继承管理态 |
| 本地数据库 | MySQL 8 | 开发用 H2(MySQL 模式)，生产仍 MySQL | 开发机无需装 MySQL；两套 DDL 保持同构 |
| `year` 列名 | 文档字段名 | 保持 `year`，H2 连接加 `NON_KEYWORDS=YEAR` | H2 把 YEAR 当保留字，MySQL 不是 |

## 八之二、六模块优化（1.3.12）关键口径

> 完整清单与逐项实施记录见 `docs/六模块-优化清单.md`，详细说明见 `docs/交付说明.md`「十一之十二」。

- **D-A 归档**：单对象归档 `objectId`=业务主键、导出归档 `objectId=0`，`versionNo` 按 `(module, objectType, objectId)` 递增；归档失败写 `sys_job_log`，接口返回 `archived=null`/`archiveError`；合同导出归档复用响应 xlsx 字节。
- **D-B 任务门禁**：报 100% 与完成任务共用「必备交付物已验收」校验（未验收 `1009`）；`SUBMITTED/ACCEPTED` 交付物不可改删；交付物删除需管理密码；回退进度最高 99。
- **D-C 工程状态机**：`DONE/ACCEPTED` 为终态不可逆，验收走独立 `POST /project/projects/{id}/accept`；`ACCEPTED` 不可回退；规划/招标/准备阶段不可直接 100%；上报/调整日期不晚于今天、不早于开工日。
- **D-D 作业文件**：仅 `DRAFT` 可编辑，`ACTIVE` 改内容靠上传新版本回到 `DRAFT` 重新发布，`OBSOLETE` 只读，发布需管理密码；上传白名单统一含 `wps/et/dps`，大小上限走 `app.upload-max-mb`（默认 50MB）。
- **D-E 培训计划**：`DRAFT/PUBLISHED/CLOSED` 状态矩阵，`close` 仅 `PUBLISHED→CLOSED`，导入只覆盖 `DRAFT`，年度 1900-2999、月份严格 1-12。
- **D-F 排班**：有当月及以后排班的人员不可删（`1009`）；停用岗位/人员不参与排班与统计；调岗只同步当前及以后月份。
- **D-G 数据范围**：白名单 7 张单据表（含 `tsk_task`）；`doc_file` 维持 `created_by` 过滤（受限角色查他人发布文件需授 ALL）；合同互斥校验用忽略范围的专用查询且提示不泄露他方编号。
- **D-H 编号复用**：任务/合同/作业文件编号含已删记录不可复用（`countByNo` 不过滤 `deleted`，`1009`）；并发唯一键统一映射 `1009`。
- **查询/导出/前端**：四张看板均为 SQL 聚合；导出超 2000 条用 `X-Export-Truncated`/`X-Export-Total` 响应头 + 前端提示；作业文件 `/doc/match` 岗位精确 token 匹配；合同 `expiring` 天数 0~3650（超界 `1001`）；默认日期统一本地 `YYYY-MM-DD`；按钮权限与后端注解一致。
- **审计与门禁**：六模块全部写动作写 `sys_audit_log`（`targetId` + before/after 快照，密码字段脱敏）；作业文件 `publish`、工程进度调整、合同终止/删附件、任务回退/删除/取消/导入、排班等破坏性或影响生效口径的动作保留管理密码（`1002`）；只读角色写接口一律 `1006`、未登录 `1005`；删除/清空等破坏性操作先做校验或快照（排班清空先拍 `CLEAR` 版本可回滚）。
- **为什么**：删除资料不删物理文件（内容寻址共享 + GC）、任务 100% 必过交付物验收、排班清空先快照、publish/adjust 要管理密码——四条设计取舍的完整说明见 `docs/交付说明.md`「十一之十二 · 为什么这么做」。
- **回归**：副本库 8086 九个冒烟全 PASS（inventory 21、schedule 195、contract 143、training 102、project 163、task 105、doc 121、maintenance 17、inspection 20）；`verify-role-perm.py` 53/0、`verify-perm-matrix.py` exit 0、`verify-data-scope.py` 43/0、`verify-file-storage.py` 17/0。

## 九、尚未实现（后续阶段）

- 培训模块的独立概览页与逐月图表（统计卡与「本月应培训」现挂在计划列表页顶部，`/api/training/dashboard` 已返回逐月分布）。
- 回收站恢复接口与页面（软删除已就绪，缺「已删除列表 + 恢复」与 30 天清理任务）。
- 整站备份与一键恢复（`sys_backup_config/record`、维护模式表已建，调度与恢复流程未实现）。
- 合同到期续签（一键生成新年度合同并继承关联）、付款计划与付款记录、字段级变更 diff、多附件与 OCR。
- 工程施工的变更单（设计变更 / 签证）、工程量清单与结算、横道图视角；进度只按百分比，不按分项工程量加权。
- 移动端适配（按 PC 1366×768 设计）。
