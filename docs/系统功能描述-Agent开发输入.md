# 综合设施管理（IFM）— 功能描述（Agent 开发输入）

> **文档用途**：作为新 Agent / 开发团队的开发输入。全系统七个业务模块的功能口径统一在这份文档里，其中：
>
> - **模块一「维保计划管理」、模块二「培训管理」、模块三「合同管理」、模块四「工程施工」、模块五「排班管理」、模块六「作业文件」、模块七「设备台账」= 已实现系统的现状快照**，字段、规则、接口、页面均与代码一致，可直接据此做二次开发或对照验收；
> - 模块六在落地时按用户要求把模块名由「作业指导文件」改为**「作业文件」**（菜单、`ModuleCode.DOC.label`、归档目录与归档文件名前缀统一为「作业文件」），数据表、接口前缀、错误码段沿用原设计。
> - 模块七「设备台账」按「一物一码」粒度落地（位置树 + 分类树 + 设备本体三层，`eqp_` 表前缀、`/api/equipment` 接口前缀），完整口径见 `docs/设备台账模块-需求框架.md` 与《交付说明》第十一之一节。
>
> 与《综合设施管理 — 编程 Agent 实施描述文档》的差异有四处：① 维保模块的模型由「年度计划 + 月度任务」两层，改为「项目库 + 一次一条作业」，详见 4.1 与第 11 章对照表；② 部署运行形态已按实际交付环境定稿（Windows 10 LTSC + WSL2 + nginx，32 GB 单机），详见 1.1 与 1.2；③ 培训模块落地时把「计划 + 实施记录」拆成 `trn_plan` / `trn_record` 两张表，附件统一到 `trn_attach`，详见 5.1 与 5.2；④ 排班模块按现场业务规则重构为「岗位 × 班次 × 星期」需求表 + 岗位休息规则 + 请假只标缺口、人工替岗后重算，详见 8.1。其余约束、技术栈、验收口径完全沿用。

---

## 1. 系统定位与总体约束

| 项目   | 内容                                                                                        |
| ---- | ----------------------------------------------------------------------------------------- |
| 系统名称 | 综合设施管理（Integrated Facility Management，简称 IFM） |
| 使用对象 | 物业工程部（工程主管、维保执行人、系统管理员），≤50 人同时在线                                                         |
| 部署环境 | Windows 10 LTSC 21H2 宿主机（32 GB 内存）+ WSL2(Debian) + nginx + MySQL 8.x + LibreOffice（开发环境用 H2 MySQL 兼容模式） |
| 访问方式 | 局域网 PC 浏览器（Chrome / Edge ≥ 88），按 1366×768 起版，不做移动端 |
| 架构   | 单体模块化：Spring Boot 单应用 + 七模块包隔离 + 单一数据库（表前缀分模块）                                            |
| 后端   | Java 17 · Spring Boot 3.3.5 · MyBatis-Plus 3.5.7 · Spring Security(JWT) · EasyExcel 3.3.4 |
| 前端   | Vue 3 · Vite 5 · Element Plus · Pinia · Vue Router                                        |
| 预览   | LibreOffice headless 转 PDF（部署环境已安装；转换失败或超时降级提示下载）                                          |
| 端口   | `80` nginx（对外唯一入口）· `8080` 后端（仅 WSL 内回环）· `3306` MySQL（仅 WSL 内回环）                |
| 调度   | Spring `@Scheduled` + 数据库任务锁（`sys_job_log.tryLock`）                                       |

**强制约束（所有模块一致）**

1. **单一数据库**，表名必须带模块前缀：`mnt_` / `trn_` / `ctr_` / `prj_` / `sch_` / `doc_` / `sys_`。
2. **模块隔离**：Controller 路径前缀固定 `/api/{module}`；模块之间禁止直接写对方表，跨模块只读通过 Service 接口。
3. **全局管理密码**：全系统一套，与登录密码分离；管理类接口标 `@RequireManagePassword`，会话内 30 分钟有效，连错 5 次锁 10 分钟（计数与锁时间落库）。
4. **审计全覆盖**：所有写操作必须 `@AuditLog`，`sys_audit_log` 只增不删。
5. **停机不补执行**：定时任务不补跑历史；开机初始化只处理当前及未来。
6. **归档命名**：`模块中文名_文件名称_YYYYMMDD_2位流水号.扩展名`，流水号走 `sys_seq` 行锁，并发安全、跨日重置。
7. **备份命名**：`站点备份YYYYMMDD_01`，同日递增、跨日重置，30 天 / 30 份双条件先到先清理。
8. **软删除**：台账类数据统一软删除 + 回收站（30 天可恢复）。
9. **导入部分成功**：有效行入库、失败行不入库、错误明细可导出（行号 + 字段 + 原因）。
10. **不做移动端**，界面按 1920×1080 设计，1366×768 不出现横向滚动。

### 1.1 部署形态（已确定，改代码时不得违反）

```
局域网 PC（Chrome / Edge ≥ 88）
        │  http://<机器名>/                     80
        ▼
Windows 10 LTSC 21H2 宿主机                 32 GB
        │  netsh portproxy  0.0.0.0:80  →  <WSL IP>:80
        ▼
WSL2 · Debian                               内存上限 8 GB
        ├─ nginx  :80          /var/www/pm 静态资源 + /api 反向代理
        ├─ 后端   :8080        /opt/pm/pm-server.jar（Spring Boot）
        ├─ MySQL 8 :3306       库 pm_portal，15 张表
        └─ soffice             Office 附件转 PDF 预览
```

**启动链路**：Windows 用户登录 → 计划任务（延迟 30 秒）→ 拉起 WSL 发行版 → `/etc/wsl.conf` 的 `[boot] command`（无 systemd 时）或 systemd unit → nginx + 后端 → 重建端口转发。

**四条硬性前提，新模块开发不得违反：**

1. **对外只暴露 80 端口**。后端与数据库只监听 WSL 内回环；新模块不得自行开放端口、不得起独立守护进程。
2. **不写死 WSL 的 IP**。Windows 10 不具备 `networkingMode=mirrored`（Win11 22H2+ 才有），WSL2 每次重启 IP 都变，局域网可达性由 `netsh portproxy` 在开机时重建。
3. **WSL2 无法作为无人登录的系统服务运行**，必须有用户登录会话。因此部署机要设自动登录 + 屏幕锁定，不能用「注销」。
4. **单机资源口径**：WSL 上限 8 GB；JVM 堆固定 `-Xms256m -Xmx512m -XX:MaxMetaspaceSize=256m`。新增常驻进程都在这个池子里算，不得突破。

### 1.2 部署产物（`deploy/`，已交付可用）

| 位置 | 职责 |
| --- | --- |
| `deploy/README-Win10部署.md` | 完整部署手册：7 个步骤、运维、故障排查表、Win10 与 Win11 差异清单 |
| `deploy/windows/.wslconfig.example` | WSL2 资源上限（8 GB / 8 核 / 4 GB swap）。**故意不含 `networkingMode` 与 `autoMemoryReclaim`**，这两项在 Win10 上无效 |
| `deploy/windows/check-env.ps1` | 环境体检（只读）：WSL 版本、发行版、systemd、端口监听、转发规则、防火墙、端到端访问、vhdx 体积 |
| `deploy/windows/start-stack.ps1` | 拉起 WSL → 等 IP → 重建 portproxy → 防火墙放行 → 用局域网 IP 自检 |
| `deploy/windows/register-tasks.ps1` | 注册「登录后 30 秒启动」与「每周日 3:00 检查磁盘」两个计划任务 |
| `deploy/windows/compact-vhdx.ps1` | 压缩 `ext4.vhdx`（Win10 无稀疏文件支持，只能 `diskpart compact vdisk`） |
| `deploy/wsl/install.sh` | 装 nginx / OpenJDK 17 / LibreOffice 三件套 / **中文字体**；建 `pm` 用户与 `/opt/pm` `/var/www/pm` `/data/{archive,backup,attachments,preview_cache}` |
| `deploy/wsl/deploy.sh` | 发布：构建 → 备份旧 jar（留 3 个）→ 替换 jar 与 dist → 重载 nginx → 重启后端 |
| `deploy/wsl/bootstrap.sh` | 无 systemd 环境下的 `start/stop/restart/status`，等 MySQL 就绪后起后端 |
| `deploy/wsl/pm-server.service` | systemd unit（systemd 可用时二选一，**不得与 `[boot] command` 同时启用**，否则会起两个进程） |
| `deploy/wsl/pm.env.example` | 环境变量：`DB_HOST/PORT/NAME/USER/PASSWORD`、`JWT_SECRET`、`SERVER_PORT`、`JAVA_OPTS`（**含空格必须带双引号**） |
| `deploy/wsl/nginx-pm.conf` | 站点配置：SPA 回退、`/assets` 长缓存、`index.html` 不缓存、`/api` 反代超时 600 秒、上传 100 MB |

**三个 Win10 特有的运维点（Win11 上不需要）：**

| 问题 | 原因 | 处理 |
| --- | --- | --- |
| 端口转发加了不生效 | `IP Helper`（`iphlpsvc`）服务停着时 portproxy 静默失效 | `start-stack.ps1` 会检查并置为自动启动 |
| vhdx 只涨不缩 | Win10 无 `wsl --manage --set-sparse` | `compact-vhdx.ps1` + 每周日计划任务，增长不足 2 GB 自动跳过 |
| 重启后要人工介入 | WSL2 依赖登录会话 | 自动登录 + 登录触发任务；`check-env.ps1` 会明确报出这一项 |

> 本机若装了 MariaDB 而非 MySQL 8，建库会失败：`sql/01-schema-mysql.sql` 用了 MySQL 8 专有的 `utf8mb4_0900_ai_ci` 排序规则。Debian 源里的 `default-mysql-server` 实际是 MariaDB，`install.sh` 会识别并报错。

---

## 2. 用户、角色与权限

**角色（已实现，`sys_role`）**

| 角色码        | 名称    | 权限现状                                           |
| ---------- | ----- | ---------------------------------------------- |
| `ADMIN`    | 系统管理员 | `*` / `*`（全模块全动作）                              |
| `ENGINEER` | 工程主管  | `maintenance`: view / manage / import / export |
| `OPERATOR` | 维保执行人 | `maintenance`: view / export                   |

**权限模型（已实现）**

- 权限粒度：`module_code + action`，action 取值 `view` / `manage` / `import` / `export` / `audit`。
- 后端用 `@RequirePermission(module, action)` 拦截；前端用 `userStore.hasPerm(module, action)` 控制按钮显隐与路由守卫。
- 管理密码（`@RequireManagePassword`）与权限是**两道独立闸门**：有 manage 权限仍可能需要管理密码（例如改排程、导入提交）。

**账号**

- 默认管理员 `admin / Admin@123`；默认全局管理密码 `Manage@123`（首次上线必须改）。
- `sys_user.must_change_pwd` 支持首次登录强制改密。

---

## 3. 公共能力（已实现，各模块直接复用）

| 能力           | 说明                                                                              | 代码位置                                    |
| ------------ | ------------------------------------------------------------------------------- | --------------------------------------- |
| 统一响应体        | `{code, message, data}`；分页 `data = {list, total, page, size}`                   | `pm-common/api/R`、`PageResult`          |
| 错误码分段        | 1xxx 通用 / 2xxx 维保 / 3xxx 培训 / 4xxx 合同 / 5xxx 工程 / 6xxx 排班 / 7xxx 文件 / 8xxx 系统   | `BizException`                          |
| 登录鉴权         | JWT 无状态，`Authorization: Bearer <token>`；同秒同 claims 会加 `jti` 区分                  | `JwtService`、`JwtAuthFilter`            |
| 管理密码         | 注解 + 拦截器；验证接口 `POST /api/system/manage-auth/verify`；前端口令弹窗被 1002 拦截后**自动重放原请求** | `ManageAuthService`、`ManageAuthModal`   |
| 审计           | AOP 记录操作人/模块/动作/目标/前后快照/IP，密码字段脱敏                                               | `@AuditLog`、`AuditAspect`               |
| 文件存储         | 落盘 + MD5 去重；图片/PDF 直接回源，Office 走 `soffice` 转 PDF 预览（失败提示下载）。**转 PDF 的临时目录必须建在预览缓存目录下**，跨挂载点 `Files.move` 会抛「不允许的操作」导致预览静默失败 | `FileStorageService`                    |
| Excel        | EasyExcel 导入/导出；模板下载带示例行；导入支持部分成功与失败明细                                          | `ExcelHelper`、各模块 `excel/`              |
| 归档           | `ArchiveService.archive(ArchiveCommand)`，命名规则见约束 6；失败写 `sys_job_log` 不阻断主业务     | `pm-common/archive`                     |
| 序号           | `SeqService`，`sys_seq` 行锁分配，同日递增                                                | `pm-common`                             |
| 软删除/乐观锁/公共字段 | MyBatis-Plus 逻辑删除、`@Version`、`created_*`/`updated_*` 自动填充                       | `MybatisPlusConfig`                     |
| 定时任务日志       | `JobLogService.tryLock(job, minutes, owner)` 防重入，结果写 `sys_job_log`              | `pm-system`                             |
| 前端公共件        | `ImportWizard`（三步导入）、`ManageAuthModal`、`request`（含下载与错误码处理）、`meta` store（枚举）    | `pm-web/src/components`、`utils`、`store` |

**系统管理页（已实现）**：用户与权限、审计日志、版本归档、任务日志。

---

## 4. 模块一：维保计划管理（已实现）

### 4.1 模块定位与核心口径

**一条记录 = 一次作业。** 项目库负责「多久做一次、从几月开始、每月几号」，系统按排程规则推算出全年的每一次作业，落成具体日期；**年度维保计划（矩阵）、月度维保计划、现场登记读的是同一批作业数据**，不存在「计划一套、任务一套」。

数据流：

```
mnt_item（项目库：周期 + 起始月 + 基准日）
   │  排程推算 generateDates
   ▼
mnt_work（一次作业一条，唯一键 year+item_id+month+seq）
   ├── 年度维保计划矩阵（项目 × 12 月，格内显示频次与完成状态）
   ├── 月度维保计划（按周下达，行内完成/延期/撤销）
   └── 作业详情（现场登记 + 附件）
            └── mnt_work_attach（现场照片 / 维保报告 / 其他资料）
```

### 4.2 数据表

**`mnt_item` 维保项目库（排程源头）**

| 字段                                                           | 说明                                                       |
| ------------------------------------------------------------ | -------------------------------------------------------- |
| `name`                                                       | 维保名称，**唯一**（唯一索引），≤200 字                                 |
| `system`                                                     | 所属系统，11 类枚举                                              |
| `mode`                                                       | 执行方式：`SELF` 自维保 / `OUT` 委外维保                             |
| `cycle`                                                      | 维保周期：`HALF` / `MONTH` / `QUARTER` / `HALF_YEAR` / `YEAR` |
| `content`                                                    | 维保内容（标准作业描述，≤2000 字），会带进月度计划与导出                          |
| `owner`                                                      | 执行责任方（如「工程部电气班」「电梯维保单位」）                                 |
| `vendor` / `contract_no` / `contract_start` / `contract_end` | 维保单位、合同号、合同区间（委外项目用）                                     |
| `start_month`                                                | 起始月（1-12），默认 1                                           |
| `anchor_day`                                                 | 基准日（1-28），默认 12                                          |
| `active`                                                     | 1 启用 / 0 停用                                              |
| `remark`                                                     | 备注                                                       |
| 公共字段                                                         | `id`、`created_*`、`updated_*`、`deleted`、`version`         |

**`mnt_work` 作业（一次一条）**

| 字段                                                | 说明                                                    |
| ------------------------------------------------- | ----------------------------------------------------- |
| `year` / `month`                                  | 计划年度 / 月份                                             |
| `item_id`                                         | 所属项目                                                  |
| `seq`                                             | 该月第几次（1 起）；半月为 1/2                                    |
| `half`                                            | `上` / `下`（仅半月填写），其余为空                                 |
| `cycle_code`                                      | 本次作业的周期代码（可与项目周期不同，见 4.11 组合频次）                       |
| `plan_date`                                       | 计划日期（推算得到，可被「改周」调整）                                   |
| `status`                                          | `PENDING` 未完成 / `DONE` 已完成 / `DELAY` 延期 / `CANCEL` 取消 |
| `done_date` / `inspector` / `work_order` / `note` | 完成日期、维保人、工单号、备注                                       |
| 唯一键                                               | `(year, item_id, month, seq)`                         |

**`mnt_work_attach` 作业附件**

| 字段                                                            | 说明                                          |
| ------------------------------------------------------------- | ------------------------------------------- |
| `work_id` / `item_id`                                         | 归属作业 / 项目                                   |
| `file_name` / `file_path` / `file_type` / `file_size` / `md5` | 文件信息（MD5 去重）                                |
| `kind`                                                        | `photo` 现场照片 / `report` 维保报告 / `other` 其他资料 |

### 4.3 基础字典（`GET /api/maintenance/meta`）

| 字典       | 取值                                                                                                                                                                 |
| -------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| 所属系统（11） | 暖通空调 `HVAC`、给排水系统 `PLUMBING`、电气系统 `ELECTRIC`、消防系统 `FIRE`、电梯系统 `ELEVATOR`、弱电智能化 `WEAK_CURRENT`、建筑本体 `BUILDING`、燃气系统 `GAS`、厨房排油烟 `KITCHEN`、特种设备 `SPECIAL`、其他 `OTHER` |
| 执行方式（2）  | 自维保 `SELF`、委外维保 `OUT`                                                                                                                                              |
| 维保周期（5）  | 半月 `HALF`（2 次/月）、月度 `MONTH`（12 次/年）、季度 `QUARTER`（4 次/年）、半年 `HALF_YEAR`（2 次/年）、年度 `YEAR`（1 次/年）                                                                     |
| 作业状态（4）  | 未完成 `PENDING`、已完成 `DONE`、延期 `DELAY`、取消 `CANCEL`                                                                                                                    |
| 附件类型（3）  | 现场照片 `photo`、维保报告 `report`、其他资料 `other`                                                                                                                            |
| 其他       | `defaultAnchor = 12`                                                                                                                                               |

> 前端所有下拉、筛选、图例都从该接口取，禁止前后端各写一份中文标签。

### 4.4 维保项目库

**功能**

- 列表：分页 + 多条件筛选（关键字（名称/内容/责任方）、系统、方式、周期、启用状态、统计年度），列出「维保项目（含停用标记）/ 所属系统 / 执行方式 / 周期 / 排程规则（起始月 + 基准日）/ 责任方 / 合同（号 + 到期状态 + 剩余天数）/ 本年计划与完成（含完成率）/ 启用状态 / 操作（编辑、停用、删除）」。
- 新增 / 编辑：名称唯一校验；周期 + 起始月 + 基准日必填；可填维保单位、合同号、合同区间、备注。
- **排程预览**：表单内改周期/起始月/基准日时，实时调 `GET /items/schedule-preview` 显示「本年度会排几次、分别落在哪几天」，保存前就能看清。
- 保存后**自动重排当年排程**（`reschedule` 默认 true），同槽位就地更新，历史登记与照片不丢。
- 停用 / 启用：停用后不参与重算与新增排程（已有作业保留，可正常登记）。
- 删除：软删除；已产生作业的项目删除时按业务约定保留历史作业（作业不再展示于矩阵，但月份明细仍可追溯）。
- 导出 / 模板下载：见 4.9。

**业务规则**

- 名称全局唯一（含停用项目），重名直接报错。
- `anchor_day` 限定 1-28，避免 2 月钳制造成同项目日期漂移。
- 合同到期状态：`未签` / `生效中` / `即将到期（≤90 天）` / `已到期`，由 `contract_end` 与当天比较得出。
- 项目库的增删改、停用需要**管理密码**。

### 4.5 年度维保计划（矩阵）

**功能**

- 视图：项目 × 12 个月矩阵，一行一个项目，一格代表「该项目该月要做的作业」。
- 列：编号、维保项目（含停用标记）、系统、维保频次、维保内容（「详情」链接）、责任方、1-12 月、计划/完成。
- 筛选：年度、系统、执行方式、启用状态、关键字（名称/内容/责任方）；顶部统计：全年作业、已完成、延期、逾期、完成率 + 图例。
- 格内显示：
  - **频次文字**：半月 / 月度 / 季度 / 半年 / 年度；
  - **一格两次时按次显示组合**：`半月/半月`、`半月/季度`、`半月/半年`、`半月/年度`（上下两行显示；电梯维保最常见）；
  - 颜色表达状态：绿=已完成、蓝=部分完成、橙=有延期、红=已逾期、白=待执行、灰=未排程；
  - 已完成的格子填实心绿底白字，一眼能看出进度。
- 维保内容「详情」弹窗：项目名 + 系统/方式/频次标签 + 完整维保内容 + 备注。
- 点格改排程（需管理密码）：
  - 选项：不排（清空该月）/ 半月/半月 / 半月/季度 / 半月/半年 / 半月/年度 / 月度 / 季度 / 半年 / 年度；
  - 单频次只排 1 次（半月拆上/下 2 次）；组合选项按「上=基准日、下=基准日+15 天」落 2 次，两次的周期代码分别记为该组合的两个值；
  - 可勾选「同时把项目周期改为所选值」（组合选项下不可用，避免项目周期与格内组合矛盾）。
- 重算排程（需管理密码）：按所有启用项目的「周期 + 起始月 + 基准日」重算全年，已完成的作业保留，未登记的空槽位重新生成。
- Excel 导入 / 导出：见 4.8、4.9。

### 4.6 月度维保计划（按周下达）

**功能**

- 顶部：年月选择、系统 / 状态筛选、关键字、查询、打印、导出；统计条：本月作业 / 已完成 / 待完成 / 完成率 + 进度条。
- 列表列：**编号**、**计划时间**（下表可选第 1-4 周，下方小字显示该周区间）、维保项目（含「上/下」标签）、维保内容、**备注**、状态、完成日期、维保人、附件数、操作（完成 / 延期 / 撤销 / 详情）。
- **计划时间可改**：每行下拉可选第 1/2/3/4 周，改完调 `POST /works/{id}/week`，后端按「保持原来的星期偏移」重算日期（如 12 号 → 第 3 周 = 19 号），保存后整表按日期重排。
- **备注可直接编辑**：点备注单元格弹框输入，落 `mnt_work.note`，会带进月度导出与打印。
- 完成登记：弹框填完成日期（默认当天）、维保人、工单号、备注；提交后状态置 `DONE`，行变浅绿。
- 延期：填写延期原因（写 `note`），状态置 `DELAY`。
- 撤销完成：回到 `PENDING`，完成日期与维保人保留供修改。
- 打印视图（`@media print`）：标题「YYYY 年 M 月维保计划」，列 = 序号 / 计划时间 / 维保项目 / 系统 / 维保内容 / 责任方 / 备注，**计划时间按周合并单元格**，**不含完成情况、签字列，底部无派单/审核/日期签字栏**。

### 4.7 现场登记与附件

- 作业详情页：显示项目、系统、方式、频次、计划日期、计划周、状态、完成信息、一次/上下的标识。
- 可编辑：状态、完成日期、维保人、工单号、备注。
- 附件：上传（多选，按类型区分现场照片/维保报告/其他资料）、缩略图、在线预览（图片直接显示，Office 转 PDF，失败提示下载）、下载、删除。
- 附件受限校验：单文件大小与后缀按系统配置；同名同 MD5 去重。

### 4.8 Excel 导入（两步式）

**第一步 预览** `POST /api/maintenance/items/import/preview`（需管理密码，`multipart` 字段名 `file`）

解析规则（面向现场真实计划表，不要求改格式）：

1. 表头不要求在第一行：前 25 行内按「维保名称」定位表头行；列按中文关键字识别（维保名称 / 所属系统 / 执行方式 / 周期 / 维保内容 / 责任方 / 合同号 / 备注）。
2. 月份列按 `1月…12月` 正则识别；格内只要有内容就视为该月有排程（`○`、`√`、`●`、`半月`、`半月×2` 都可）。
3. 格内周期识别顺序（长词优先）：半月 > 半年 > 季度 > 年度 > 季 > 年 > 月；写了「×2 / 2 次 / 两次」按半月；只有符号则跟随项目周期。
4. **冲突识别**（幽灵月份）：项目周期是季/半年/年度，却把月度/半月标在非锚点月份时给出冲突项（行号、项目名、月份、原因）。
5. 返回：`{ token, fileName, sheetName, headerRow, year, itemCount, newCount, updateCount, workCount, conflictCount, skippedCount, noSchedule[], warnings[], conflicts[], items[] }`。
6. `token` 为一次性预览令牌（内存缓存 30 分钟、按登录用户隔离），提交时回传，避免重复上传。
7. 严格模式（`strict=true`，默认）：周期与落月不一致的格子直接跳过并计入 `skipped`；关闭则按格内周期照排。

**第二步 提交** `POST /api/maintenance/items/import/commit`（需管理密码）

- 入参：`{ token, year, strict, clearYear }`，其中 `strict`（默认 true，严格模式=跳过冲突格）、`clearYear`（默认 true，提交前清空该年度排程）。
- 结果：`{ items, newItems, updateItems, works, skipped, conflicts, year }`。
- 同名项目按「更新」处理（不改 id，保留历史作业与附件）；`clearYear=true` 先物理清空该年度 `mnt_work`（**连完成记录一起清掉**，界面需二次确认）。

### 4.9 导出与归档

| 导出                                      | 列                                                                                                                 | 归档                                                          |
| --------------------------------------- | ----------------------------------------------------------------------------------------------------------------- | ----------------------------------------------------------- |
| 项目库 / 年度维保计划 `GET /items/export`        | 序号、维保名称、所属系统、执行方式、维保周期、维保内容描述、执行责任方、1-12 月（`月度○/季度○/半年○/年度○/半月○`）、全年计划次数、已完成次数、完成率、年度状态、备注、起始月、基准日、维保单位、合同编号、合同到期 | **自动归档**，文件名 `维保管理_YYYY年度维保计划_YYYYMMDD_01.xlsx`，可在「版本归档」页下载 |
| 月度维保计划 `GET /works/export?year=&month=` | 序号、计划时间（第 N 周（MM.DD–MM.DD））、维保项目、所属系统、执行方式、维保内容、执行责任方、备注                                                          | 当前不归档（按需可接）                                                 |
| 导入模板 `GET /items/template`              | 含一行示例数据（示例行提示删除）                                                                                                  | —                                                           |

> 导出列口径：月度计划只输出「下达给执行方」的信息，**不含完成情况、完成日期、维保人、工单号、附件数、签字**。

### 4.10 定时任务

| 任务     | 频率                                                | 逻辑                                                                     |
| ------ | ------------------------------------------------- | ---------------------------------------------------------------------- |
| 年度排程补齐 | 每月 1 日 01:00（可配 `app.jobs.monthly-generate-cron`） | 遍历启用项目，按周期规则补齐**当年**尚未生成的作业；已存在的槽位不动；结果写 `sys_job_log`，用 `tryLock` 防重入 |
| 逾期统计   | 每日 00:30（可配 `app.jobs.overdue-cron`）              | 统计当日逾期未完成数量写任务日志（逾期状态本身在查询时按 `plan_date < today 且未完成/未取消` 实时判定）        |

> 均不补跑历史月份。

### 4.11 排程算法（必须按此实现）

**基准参数**：`start_month`（默认 1）、`anchor_day`（默认 12，限 1-28）。

| 周期             | 全年次数 | 推算规则                                                      |
| -------------- | ---- | --------------------------------------------------------- |
| 半月 `HALF`      | 24   | 从起始月起每月两次：`基准日` 与 `基准日 + 15 天`；同月两次分别标 `上`、`下`（`seq`=1/2） |
| 月度 `MONTH`     | 12   | 从起始月起按月 +1，每月一次，日期 = 基准日                                  |
| 季度 `QUARTER`   | 4    | 从起始月起按 +3 月                                               |
| 半年 `HALF_YEAR` | 2    | 从起始月起按 +6 月                                               |
| 年度 `YEAR`      | 1    | 起始月一次                                                     |


**日期规则**：所有日期都钳制到月末（基准日 31 号在 2 月自动落到 28/29 号，30 天月落到 30 号）。

**落库与重排规则**

1. 唯一键 `(year, item_id, month, seq)`，同一项目同一月最多 2 次（半月）。
2. 重排（改周期/起始月/基准日、手动重算）时：
   - 同槽位（同 month + seq）**就地更新** `plan_date` / `cycle_code`，**保留作业 id、状态、完成信息、附件**；
   - 新增槽位插入；多余槽位**物理删除**（逻辑删除会与唯一键冲突）。
3. 单格改写只影响该月：清空 = 删除该月所有槽位；单频次 = 1 次（半月为 2 次）；组合 = 固定 2 次（上/下）。

**计划周规则（月度维度）**

- 固定 4 周：第 1 周 1-7 日、第 2 周 8-14 日、第 3 周 15-21 日、第 4 周 22 日-月末。
- 改周：保持原日期的「星期偏移」在目标周内取同日偏移（`weekStart + (原日-1) % 7`），超出月末或周界则钳制。
- 打印/导出显示：`第 N 周（MM.DD–MM.DD）`。

**频次显示**

- 单次：直接显示周期短词（半月/月度/季度/半年/年度）。
- 一格两次：按 `seq` 顺序拼接，如 `半月/半月`、`半月/季度`。

### 4.12 接口清单（全部已实现）

**元数据与概览**

| 方法 | 路径 | 说明 | 权限 |
| --- | --- | --- | --- |
| GET | `/api/maintenance/meta` | 枚举字典（系统/方式/周期/状态/附件类型/默认基准日） | 登录即可 |
| GET | `/api/maintenance/dashboard?year=` | 概览：总量、完成、延期、逾期、完成率、项目数（总/启用/委外/合同将到期）、逐月、按系统、按方式、近 7 天待办、90 天合同到期 | view |

**项目库** `/api/maintenance/items`

| 方法 | 路径 | 说明 | 权限 / 管理密码 |
| --- | --- | --- | --- |
| GET | `/items?page=&size=&keyword=&system=&mode=&cycle=&active=&year=` | 分页 | view |
| GET | `/items/options` | 下拉选项（id + 名称） | 登录 |
| GET | `/items/{id}?year=` | 详情（含年度统计） | view |
| POST | `/items` | 新增（保存后重排） | manage + 管理密码 |
| PUT | `/items/{id}` | 修改（保存后重排） | manage + 管理密码 |
| DELETE | `/items/{id}` | 软删除 | manage + 管理密码 |
| POST | `/items/{id}/toggle` | 停用 / 启用 | manage + 管理密码 |
| GET | `/items/schedule-preview?year=&cycle=&startMonth=&anchorDay=` | 排程预览（不落库） | view |
| GET | `/items/export` | 导出 xlsx（自动归档） | export |
| GET | `/items/template` | 导入模板 | import |
| POST | `/items/import/preview` | 导入第一步（解析 + 冲突） | import + 管理密码 |
| POST | `/items/import/commit` | 导入第二步（提交） | import + 管理密码 |

**排程 / 矩阵** `/api/maintenance/schedule`

| 方法 | 路径 | 说明 | 权限 / 管理密码 |
| --- | --- | --- | --- |
| GET | `/schedule/matrix?year=&system=&mode=&active=&keyword=` | 年度维保计划数据（行 + 12 格 + 汇总） | view |
| POST | `/schedule/cell` | 单格改排程：`{year,itemId,month,code?,codes?,syncItemCycle?}` | manage + 管理密码 |
| POST | `/schedule/auto` | 重算排程：`{year,itemIds?}` | manage + 管理密码 |

**作业 / 月度计划** `/api/maintenance/works`

| 方法 | 路径 | 说明 | 权限 |
| --- | --- | --- | --- |
| GET | `/works/month?year=&month=&system=&mode=&status=&keyword=` | 月度维保计划（含统计与标题） | view |
| GET | `/works/month/grouped?year=&month=` | 按月分组（打印/汇总用） | view |
| GET | `/works/due?year=&days=` | 近 N 天到期 + 逾期 | view |
| GET | `/works/{id}` | 作业详情 | view |
| PUT | `/works/{id}` | 登记（状态/完成日期/维保人/工单号/备注） | manage |
| POST | `/works/{id}/complete` | 完成 | manage |
| POST | `/works/{id}/delay` | 延期（原因写备注） | manage |
| POST | `/works/{id}/undo` | 撤销完成 | manage |
| POST | `/works/{id}/week?week=1..4` | 改计划周 | manage |
| GET | `/works/{id}/attachments` | 附件列表 | view |
| POST | `/works/{id}/attachments` | 上传（`files` 多文件 + `kind`） | manage |
| GET | `/works/export?year=&month=` | 导出月度计划 xlsx | export |

**附件** `/api/maintenance/work-attachments`

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/{id}/download` | 下载 |
| GET | `/{id}/preview` | 在线预览（Office 转 PDF） |
| DELETE | `/{id}` | 删除 |

### 4.13 页面清单与交互

| 路由 | 页面 | 关键交互 |
| --- | --- | --- |
| `/maintenance/dashboard` | 维保概览 | 5 张统计卡、12 根月度柱、按系统进度、近 7 天待办（可点进作业）、90 天合同到期提醒 |
| `/maintenance/matrix` | 年度维保计划 | 矩阵、筛选、点格改排程、内容详情弹窗、重算排程、Excel 导入向导、导出 |
| `/maintenance/dispatch?ym=YYYY-M` | 月度维保计划 | 切月、计划时间下拉改周、备注点改、完成登记、延期、撤销、打印、导出 |
| `/maintenance/items` | 维保项目库 | 列表分页、新增/编辑弹窗（含排程预览）、停用、删除、导入、导出、模板 |
| `/maintenance/works/:id` | 作业详情 | 现场登记、附件上传/预览/下载/删除 |
| `/` | 总门户 | 六模块卡片（按权限显隐）、本月统计、近期待办 |

### 4.14 验收要点（已实现部分的回归口径）

1. 项目库保存后当年排程即时重排，**已完成作业的 id、状态、附件不丢**。
2. 半月项目每月恰好 2 条作业，日期为基准日与基准日+15（月末钳制），`seq`/`half` 正确。
3. 矩阵格子频次文字与项目周期一致；组合格显示 `半月/季度` 这类文字；已完成格为绿色。
4. 矩阵点格改「不排」后该月作业清零；改组合后该月恰好 2 条且周期代码不同。
5. 月度计划改周后日期落在目标周区间内，可改回原周且日期还原。
6. 月度导出列 = 序号/计划时间/维保项目/所属系统/执行方式/维保内容/执行责任方/备注，无完成情况与签字。
7. 打印视图计划时间按周合并，无底部签字栏。
8. 导入真实计划表能识别项目数、作业数与冲突项；严格模式跳过冲突格；提交后矩阵与月度计划数量一致。
9. 所有写操作在审计日志中有记录；管理密码未通过时接口返回 1002。
10. 1366×768 下矩阵 12 个月列与月度计划操作列均不横向溢出。

---

## 5. 模块二：培训管理（已实现）

> 模块前缀 `/api/training`，表前缀 `trn_`，错误码段 `3xxx`，前端目录 `views/training/`，后端模块 `pm-module-training`。

### 5.1 模块定位与核心口径

**一条 `trn_plan` = 一个年度培训主题；一条 `trn_record` = 该主题的一次实际实施。** 与维保模块「项目库 + 一次一条作业」同构：计划是「要做什么」，记录是「实际做了几次」。

关键口径：

1. **「是否已实施」不看 `status`，看有没有实施记录。** `status` 只表达流程态（草稿 / 已发布 / 已关闭），实施与否由 `trn_record` 存在性判定。
2. **一个计划允许多次实施**（分两批培训、年中补训），因此参训人次、最近实施日期都从记录聚合，不存在「一次只能登记一次」的限制。
3. **参训人员存 JSON 不建子表**：只用于展示与人数统计，不参与关联查询，避免为一个纯展示清单多开一张表。
4. **附件一张表两种归属**：`owner_type = PLAN` 是计划课件，`owner_type = RECORD` 是签到表与现场照片；`plan_id` 冗余一份，便于一次取全某计划的全部材料。

数据流：

```
trn_plan（年度培训主题一条，编号 TRN-2026-001）
   ├── 发布 → 状态 PUBLISHED + 归档当年全部计划为 xlsx
   └── trn_record（一次实施一条：日期 / 参训人员 JSON / 小结）
            └── trn_attach（kind = sign 签到表 / photo 照片）
   └── trn_attach（kind = material 课件）
```

### 5.2 数据表

| 表 | 关键字段 | 说明 |
| --- | --- | --- |
| `trn_plan` | `plan_no`（`TRN-2026-001`，唯一键）、`year`、`topic`、`content`、`trainer`、`target`（培训对象）、`plan_month`（1-12）、`hours`（DECIMAL(5,1)，允许 0.5）、`form`（`CENTER`/`ONSITE`/`ONLINE`）、`status`（`DRAFT`/`PUBLISHED`/`CLOSED`）、`published_at`、`published_by`、`remark` | 年度培训计划 |
| `trn_record` | `plan_id`、`actual_date`、`attendee_json`（`[{name,dept,signed}]`）、`attendee_count`（回写人数，列表统计不解析 JSON）、`summary` | 实施记录，一个计划多条 |
| `trn_attach` | `owner_type`（`PLAN`/`RECORD`）、`owner_id`、`plan_id`（冗余）、`kind`（`material`/`sign`/`photo`/`other`）、`file_name`、`file_path`、`file_type`、`file_size`、`md5` | 课件与实施材料共用 |

索引：`idx_trn_plan_year`、`idx_trn_plan_month(year, plan_month)`、`idx_trn_plan_status`、`idx_trn_record_plan`、`idx_trn_record_date`、`idx_trn_attach_owner(owner_type, owner_id)`、`idx_trn_attach_plan`。

**编码实现注意（踩过的坑）**：自定义 `@Select` 的列别名**必须写成下划线**（`AS plan_id` 而不是 `AS planId`）。H2 开了 `DATABASE_TO_LOWER=TRUE`，驼峰别名会被降成全小写，与 `mapUnderscoreToCamelCase` 对不上，字段静默为 `null` 且不报错。

### 5.3 基础字典（`GET /api/training/meta`）

| 键 | 取值 |
| --- | --- |
| `forms` | `CENTER` 集中授课 / `ONSITE` 现场实操 / `ONLINE` 线上学习 |
| `statuses` | `DRAFT` 草稿 / `PUBLISHED` 已发布 / `CLOSED` 已关闭 |
| `attachKinds` | `material` 培训课件 / `sign` 签到表 / `photo` 现场照片 / `other` 其他资料 |

前端下拉与图例统一从该接口取，不在前端另写一份中文；`DataSeeder` 同时写入 `trn_form`、`trn_plan_status`、`trn_attach_kind` 三个字典，供系统管理页统一维护。

### 5.4 年度培训计划

- 列表字段：编号、计划月份、培训主题（副行显示内容）、形式、培训对象、讲师、课时、实施情况（`已实施 N 次` / `未实施` + 最近日期）、状态。
- 筛选：年度、月份、形式、状态、实施情况（已实施 / 未实施）、关键字（主题 / 内容 / 讲师 / 对象 / 编号）。**「实施情况」用子查询 `plan_id IN (SELECT plan_id FROM trn_record WHERE deleted = 0)` 下推到 SQL**，保证分页 `total` 与筛选一致。
- 编号规则：`TRN-{year}-{3 位流水}`，走 `SeqService.next("trn_plan_no:{year}", 当年 1 月 1 日)`，固定基准日期保证**按年递增不跨日重置**。
- 概览统计（`/api/training/dashboard`）：计划总数、已发布、草稿、已关闭、已实施、未实施、完成率、累计课时、累计参训人次、逐月计划数与实施数、本月应培训清单（已发布 + 计划在本月 + 尚无记录）。
- **完成率 = 有实施记录的计划数 / 计划总数**。

### 5.5 状态机与归档

| 动作 | 前置条件 | 结果 |
| --- | --- | --- |
| 发布 `POST /plans/{id}/publish` | 非「已关闭」 | 状态置 `PUBLISHED`、写 `published_at/by`，并**归档当年全部计划**为 xlsx |
| 关闭 `POST /plans/{id}/close` | 无 | 状态置 `CLOSED`，此后不能登记实施记录 |
| 撤回 `POST /plans/{id}/unpublish` | **无实施记录** | 状态回 `DRAFT`，清空 `published_at/by` |
| 删除 `DELETE /plans/{id}` | **无实施记录** | 逻辑删除计划与其计划级附件 |

归档命名：`培训管理_2026年度培训计划_20260815_01.xlsx`，走 `ArchiveService.archive(ArchiveCommand)`。**归档失败只记 `warn` 日志，不回滚发布**——现场不因为磁盘问题发不出去计划。

### 5.6 实施记录

- 入口在计划行「记录」按钮拉开的抽屉里，上半部分是计划信息与课件，下半部分是实施记录表。
- 每条记录：实施日期（必填）、参训人员（姓名 + 部门 + 签到开关，可逐行加、可批量粘贴「姓名 部门」多行）、培训小结。
- 登记时前端把姓名去空后提交；后端再过滤一次空姓名、`trim`、写 `attendee_json` 并回写 `attendee_count`。**单次上限 500 人**，超出提示「请检查是否粘贴时串行」。
- 已关闭的计划禁止新增记录；有记录的计划禁止删除与撤回（前端会提示原因）。

### 5.7 材料（课件 / 签到表 / 照片）

- 课件挂 `owner_type=PLAN`，签到表与照片挂 `owner_type=RECORD`，都走公共 `FileStorageService`（MD5 去重、Office 转 PDF 预览、失败降级）。
- 上传不合法 `kind` 时归到 `other` 而不是报错——现场不希望因为选错分类被挡住。
- 删除只删记录不删物理文件：同一 MD5 可能被多条记录引用，且便于事后追溯。

### 5.8 Excel 导入 / 导出 / 模板

- **列顺序（与现场在用表一致）**：序号、培训编号、月份、培训主题、培训形式、培训对象、讲师、课时、培训内容、实施状态、实施次数、参训人次、最近实施、计划状态、备注。
- **导入只声明可填列**（月份 / 主题 / 形式 / 对象 / 讲师 / 课时 / 内容 / 备注），按表头中文匹配，所以导出文件可以**直接改完再导回去**，多出来的计算列有值也不影响。
- 数字列一律用 `String` 接收再正则取数（用数字类型会直接抛转换异常）。月份按「数字+月 → 独立数字 → 中文数字」三级降级：「3月」「第 5 月」「2026年12月」→ 3 / 5 / 12，「三月」→ 3；课时取第一个数字，「1.5」「1.5 小时」「2h」→ 1.5 / 1.5 / 2。实测通过，见《交付说明》第五节。
- 形式写法归一：「集中」「集中授课」「课堂」→ `CENTER`；含「线上 / 网络 / 视频」→ `ONLINE`；含「现场 / 实操 / 演练」→ `ONSITE`；识别不到按 `CENTER`。
- **导入一次上传直接落库**（不做维保那种两步式）：按「年度 + 主题」判重，`overwrite=false` 跳过并记失败明细，`true` 覆盖业务字段（**保留编号与发布状态**）。返回 `{total, created, updated, skipped, errors[{row, field, message}]}`，最多带回 200 条错误明细。
- 模板自带的那条示例行（主题含「示例行」）会被静默跳过，所以直接导入模板不会生成「示例」计划。

### 5.9 接口清单（全部已实现）

**元数据与概览**

| 方法 | 路径 | 说明 | 权限 |
| --- | --- | --- | --- |
| GET | `/api/training/meta` | 枚举字典（形式 / 状态 / 附件类型） | 登录即可 |
| GET | `/api/training/dashboard?year=` | 概览：总数、发布 / 草稿 / 关闭、已实施 / 未实施、完成率、累计课时与人次、逐月分布、本月应培训 | view |

**年度培训计划** `/api/training/plans`

| 方法 | 路径 | 说明 | 权限 / 管理密码 |
| --- | --- | --- | --- |
| GET | `/plans?page=&size=&year=&month=&status=&form=&keyword=&implemented=` | 分页 | view |
| GET | `/plans/{id}` | 详情 | view |
| POST | `/plans` | 新增 | manage + 管理密码 |
| PUT | `/plans/{id}` | 修改 | manage + 管理密码 |
| DELETE | `/plans/{id}` | 删除（有记录拒删） | manage + 管理密码 |
| POST | `/plans/{id}/publish` | 发布 + 归档当年计划 | manage + 管理密码 |
| POST | `/plans/{id}/close` | 关闭 | manage + 管理密码 |
| POST | `/plans/{id}/unpublish` | 撤回草稿（有记录拒撤回） | manage + 管理密码 |
| GET | `/plans/export?year=&month=&form=&status=&keyword=` | 导出 xlsx（同时归档） | export |
| GET | `/plans/template` | 导入模板（含示例行） | import |
| POST | `/plans/import?year=&overwrite=` | 导入（`file` 单文件），部分成功 | import + 管理密码 |

**实施记录** `/api/training`

| 方法 | 路径 | 说明 | 权限 |
| --- | --- | --- | --- |
| GET | `/plans/{planId}/records` | 某计划的实施记录（含各自材料） | view |
| POST | `/plans/{planId}/records` | 登记实施 | manage |
| PUT | `/records/{id}` | 修改记录 | manage |
| DELETE | `/records/{id}` | 删除记录（连带其签到表 / 照片） | manage |

> 实施记录不要求管理密码：属现场高频录入，与维保「完成登记」口径一致，仅要求 `manage` 权限并落审计。

**材料** `/api/training/attachments`

| 方法 | 路径 | 说明 | 权限 |
| --- | --- | --- | --- |
| GET | `/attachments?planId=&kind=` | 某计划全部材料（可按 kind 过滤） | view |
| POST | `/attachments?ownerType=&ownerId=&kind=` | 上传（`files` 多文件） | manage |
| GET | `/attachments/{id}/download` | 下载 | view |
| GET | `/attachments/{id}/preview` | 在线预览（图片 / PDF 直出，Office 转 PDF） | view |
| DELETE | `/attachments/{id}` | 删除 | manage |

### 5.10 页面清单与交互

| 路由 | 页面 | 关键交互 |
| --- | --- | --- |
| `/training/plans` | 年度培训计划 | 5 张统计卡（总数 / 已发布 / 已实施 / 完成率 / 本月应培训）；筛选（年度、月份、形式、状态、实施情况、关键字）；列表分页；新增 / 编辑弹窗；发布（提示会归档） / 关闭 / 撤回 / 删除；Excel 导入弹窗（拖拽 + 覆盖勾选 + 结果与失败明细）；导出；下载模板 |
| — | 实施记录抽屉（非独立路由） | 计划信息 + 课件上传；实施记录表可展开，展开区内上传签到表 / 照片、查看参训人员标签；登记 / 编辑记录（日期 + 参训人员可增删可批量粘贴 + 小结）；材料预览弹窗（图片直显、其余 iframe） |
| `/` | 总门户 | 「培训管理」卡片按 `training:view` 显隐，点击进入 `/training/plans` |

### 5.11 验收要点

1. 发布后状态为「已发布」，并在版本归档里能查到 `培训管理_<年度>年度培训计划_<日期>_01.xlsx`。
2. 一条计划可登记多条实施记录；列表「实施情况」显示实施次数与最近日期，完成率随之变化。
3. 有实施记录的计划：删除与撤回均被拒绝，并给出可读原因。
4. 已关闭的计划：抽屉里「登记实施」按钮置灰，接口层同样拒绝。
5. 签到表与照片可预览；`soffice` 不可用时提示下载而不是报错。
6. 导入部分成功：新增 / 覆盖 / 跳过数量与行号明细（行号、字段、原因）都对得上；勾选覆盖时编号与发布状态保持不变。
7. 筛选「实施情况 = 未实施」后分页 `total` 与列表条数一致（验证子查询下推生效）。
8. 导出的 xlsx 改几行再导回去能正常识别；多出来的「实施次数」「参训人次」等列不影响导入。
9. 所有写操作在审计日志中有记录；管理密码未通过时接口返回 `1002`，前端弹口令框后自动重放原请求。
10. 1366×768 下统计卡 5 列不换行、列表操作列不横向溢出。

---

## 6. 模块三：合同管理（已实现）

> 模块前缀 `/api/contract`，表前缀 `ctr_`，前端目录 `views/contract/`，后端模块 `pm-module-contract`。
> 错误码段在 `ModuleCode.CONTRACT` 预留了 `4xxx`，但实际沿用公共码（`1001` 参数 / `1008` 不存在 / `1009` 冲突），与维保、培训一致，避免同一语义两套码。

### 6.1 模块定位与核心口径

**一条 `ctr_contract` = 一份合同台账记录；`ctr_item_rel` = 合同与维保项目的多对多关联。**

关键口径：

1. **状态只存三种终态，展示状态实时算。** 库内 `status` 存 `ACTIVE`/`EXPIRED`/`TERMINATED`；列表与详情展示的状态由 `CtrConstants.calcStatus(status, effective_end, today)` 现算——到期日已过就是「已到期」，不必等用户点「刷新」。`POST /refresh-status` 只负责把结果**落库**（幂等，可反复调用），前端进列表页时自动调一次。
2. **`effective_end` 为空 = 长期有效，不参与到期提醒**，`daysLeft` 返回 `null`，列表里排最后。
3. **「已到期」不吃 `status`**：用户把到期日改回将来，展示立刻恢复「生效中」，`update` 时顺带把库内 `status` 归一；`refresh-status` 另有 `revived` 分支兜底（库内 `EXPIRED` 但到期日在将来时恢复 `ACTIVE`）。
4. **一个维保项目同一时间只允许一份有效合同。** 关联时用 `CtrConstants.overlap(s1,e1,s2,e2)` 比较生效区间（`null` 端点视为无限），重叠且对方未终止即拒绝（`1009`），提示里带出占用方的合同号。
5. **台账是合同号/合同区间的唯一写入口。** 合同模块**不跨表写** `mnt_item`：反写走 `MntItemService.syncContract/clearContract`（`UpdateWrapper` 显式 `set`，保证能写 `null`）；解除关联或删除合同时只清「当前挂的正是这份合同号」的项目，避免误清后来接替的合同。
6. **终止是终态且不可逆**：原因必填（`@NotBlank`）、记终止日期、清空关联项目的反写；已终止的合同不能再编辑、不能再关联、不能重复终止，`refresh-status` 也不会把它改回生效中。
7. **编号 `HT-年-三位序号`**，按年递增、不跨日重置（`SeqService` 的 key 带年份且固定取 1 月 1 日）。**编号不可复用**：软删的行仍占 `uk_ctr_contract_no`，所以唯一性校验刻意包含已删除行，否则会先放行、插入时才撞唯一键，报错退化成 `1999`。

数据流：

```
ctr_contract（一份合同一行，编号 HT-2026-001）
   ├── 生效 create → 归档
   ├── 变更 update → 归档
   ├── 终止 terminate → 归档（终态，清空反写）
   ├── ctr_item_rel（合同 ↔ 维保项目，多对多）
   │        └── 物理删除 + 重插，并反写 mnt_item.contract_no/contract_start/contract_end
   └── file_path / file_name（扫描件，存 storage 相对路径）
```

### 6.2 数据表

| 表 | 关键字段 | 说明 |
| --- | --- | --- |
| `ctr_contract` | `contract_no`（`HT-2026-001`，唯一键）、`name`、`party_b`（乙方）、`contract_type`（`SERVICE`/`ENGINEERING`/`PURCHASE`）、`sign_date`、`effective_start`、`effective_end`（空=长期）、`amount`、`pay_method`、`contact`、`phone`、`file_path`、`file_name`、`status`（`ACTIVE`/`EXPIRED`/`TERMINATED`）、`terminate_date`、`terminate_reason`、`remark` | 合同台账 |
| `ctr_item_rel` | `contract_id`、`item_id`（`mnt_item.id`），唯一键 `(contract_id, item_id)` | 合同与维保项目关联 |

索引：`uk_ctr_contract_no`、`idx_ctr_contract_status`、`idx_ctr_contract_end`、`idx_ctr_contract_type`、`uk_ctr_item_rel(contract_id, item_id)`、`idx_ctr_item_rel_item(item_id)`。

**编码实现注意（本模块新踩的坑）**：

1. `type` 是保留字，列名落成 `contract_type`，实体用 `@TableField("contract_type") private String type;`。
2. `ctr_item_rel` 的整单重挂**必须物理删除**（`@Delete("DELETE FROM ctr_item_rel WHERE contract_id = #{contractId}")`）。MyBatis-Plus 的 `delete` 是逻辑删除，重插同一 `(contract_id, item_id)` 会直接撞唯一键。
3. 合同 ID 用 `Long` 传回前端时是字符串（全局 `Long → String` 序列化），前端比较 ID 一律用 `Number()` 或字符串比较。
4. 接口开着 `default-property-inclusion: non_null`，`daysLeft`/`effectiveEnd` 这类可为 `null` 的字段在 JSON 里会**直接消失**，前端按 `undefined` 处理，别写 `=== null`。

### 6.3 基础字典（`GET /api/contract/meta`）

| 键 | 取值 |
| --- | --- |
| `types` | `SERVICE` 服务类 / `ENGINEERING` 工程类 / `PURCHASE` 采购类 |
| `statuses` | `ACTIVE` 生效中 / `EXPIRED` 已到期 / `TERMINATED` 已终止 |
| `payMethods` | `MONTH` 按月 / `QUARTER` 按季 / `HALF_YEAR` 按半年 / `YEAR` 按年 / `ONCE` 一次性 / `PROGRESS` 按进度 |
| `expiryBuckets` | `90` / `30` / `7` 三档（门户待办与快捷筛选用同一组） |
| `defaults` | `expiryDays = 90`、`type = SERVICE` |
| `nextContractNo` | 静态提示语「留空自动生成（HT-年-序号）」，**不是**真实编号——否则每打开一次弹窗都会消耗一个序列号 |

对应 `sys_dict`：`ctr_type`、`ctr_status`、`ctr_pay_method`。

### 6.4 合同台账

- 多条件查询：`keyword`（编号 / 名称 / 乙方 / 联系人 模糊）、`type`、`status`（**按展示状态过滤**，不是库里的 `status`）、`expiringDays`（N 天内到期）、生效区间 `startFrom/startTo`、到期区间 `endFrom/endTo`。
- 排序：按到期日升序，**长期有效（无到期日）排最后**。H2/MySQL 的 `ASC` 都把 `NULL` 排最前，与业务期望相反，因此显式用 `CASE WHEN effective_end IS NULL THEN 1 ELSE 0 END` 压到末尾（这也是导出改用 `selectPage` 而不是 `last("LIMIT 2000")` 的原因——`last` 只能调一次）。
- 新增 / 编辑弹窗：编号留空自动生成；类型默认服务类；金额 `el-input-number` 且不允许负数；生效日期不能晚于到期日期；关联维保项目多选（可留空）。
- 删除：软删，同时解除项目反写、清关联、删扫描件文件。

### 6.5 状态流转与到期提醒

| 动作 | 接口 | 前置 | 结果 |
| --- | --- | --- | --- |
| 自动到期（展示） | 无（读时算） | `effective_end < today` | 列表/详情显示「已到期」，`daysLeft` 为负 |
| 批量落库 | `POST /contracts/refresh-status` | manage + 管理密码 | `{today, expired, revived, changed, message}`；`changed = 0` 表示已是最新 |
| 终止 | `POST /contracts/{id}/terminate` | manage + 管理密码 | 终态；原因必填；清空项目反写；归档 |

到期提醒三档：`GET /contracts/expiring?days=`（默认 90）与 `dashboard.buckets`（90/30/7）同源；`expiring` 只含 `0 ≤ 剩余天数 ≤ N`，**不含已过期**。

**与维保概览的口径一致性（本次修复）**：维保概览的 `expiringContracts`/`itemExpiring` 原先只判 `contract_end ≤ today+90`，没有下界，过期几百天的合同也会混进「即将到期」。合同模块接入后该口径必须与台账一致，已补 `days < 0` 跳过，现在两侧条数可直接对账（演示库均为 7）。

### 6.6 与维保项目关联

- 抽屉里多选维保项目（按名称 / 系统中文名搜索），保存时整单重挂。
- 校验：同一项目同一时间只允许一份有效合同（区间重叠且对方未终止 → `1009`）；已终止合同不允许再关联。
- 副作用：反写 `mnt_item.contract_no / contract_start / contract_end`，因此**维保概览的合同到期提醒、维保项目列表的「合同」列会同步变化**。
- 一个项目可以被多份**不重叠**的合同接续覆盖（如 2026 年度 + 2027 年度），反写取最后一次保存的那份。

### 6.7 扫描件

| 能力 | 接口 | 说明 |
| --- | --- | --- |
| 上传 / 替换 | `POST /contracts/{id}/file` | 单文件；替换时删旧文件 |
| 下载 | `GET /contracts/{id}/file` | `Content-Disposition` 带原文件名（UTF-8 编码） |
| 预览 | `GET /contracts/{id}/file/preview` | 图片与 PDF 内联；Office 走 `soffice` 转 PDF（缓存键取相对路径的 MD5，因为合同表不存文件 md5）；不支持的类型返回 `415` |
| 删除 | `DELETE /contracts/{id}/file` | 同时清 `file_path`/`file_name` |

### 6.8 归档与导出

- **归档**：`create`（生效）、`update`（变更）、`terminate`（终止）、`relate`（关联变更）、`export`（导出）五个触发点各写一条 `sys_archive_record`，文件名 `合同管理_<合同号>_<合同名>_<yyyyMMdd>_<序号>.xlsx`（序号 `%02d`，超过 99 自然变三位）。归档失败只记 `warn`，不回滚业务。
- **导出**：`GET /contracts/export`，走当前筛选条件（上限 2000 条），16 列：序号 / 合同编号 / 合同名称 / 乙方 / 类型 / 签订日期 / 生效日期 / 到期日期 / 金额 / 付款方式 / 联系人 / 联系电话 / 状态 / 剩余天数 / 关联项目 / 备注；「长期有效」的到期日写「长期」、「剩余天数」写「长期」。

### 6.9 接口清单（全部已实现）

**元数据与概览**

| 方法 | 路径 | 说明 | 权限 |
| --- | --- | --- | --- |
| GET | `/api/contract/meta` | 枚举字典（类型 / 状态 / 付款方式 / 到期档位 / 默认值） | view |
| GET | `/api/contract/dashboard` | 概览：总数、生效 / 即将到期 / 已到期 / 已终止、金额合计与在履金额、三档计数、类型分布、即将到期清单（≤20 条） | view |

**合同台账** `/api/contract/contracts`

| 方法 | 路径 | 说明 | 权限 / 管理密码 |
| --- | --- | --- | --- |
| GET | `/contracts?page=&size=&keyword=&type=&status=&expiringDays=&startFrom=&startTo=&endFrom=&endTo=` | 分页台账 | view |
| GET | `/contracts/{id}` | 详情 | view |
| POST | `/contracts` | 新增（编号可留空自动生成） | manage + 密码 |
| PUT | `/contracts/{id}` | 编辑（编号留空保留原号） | manage + 密码 |
| DELETE | `/contracts/{id}` | 删除（软删，解除反写） | manage + 密码 |
| POST | `/contracts/refresh-status` | 批量刷新到期状态（幂等） | manage + 密码 |
| GET | `/contracts/expiring?days=` | 即将到期清单（默认 90 天） | view |
| POST | `/contracts/{id}/terminate` | 终止（原因必填） | manage + 密码 |
| GET | `/contracts/export` | 导出台账 | export |
| GET | `/contracts/{id}/items` | 关联项目明细（带项目名） | view |
| PUT | `/contracts/{id}/items` | 整单重挂关联（含互斥校验） | manage + 密码 |
| POST | `/contracts/{id}/file` | 上传 / 替换扫描件 | manage + 密码 |
| GET | `/contracts/{id}/file` | 下载扫描件 | view |
| GET | `/contracts/{id}/file/preview` | 预览（图片 / PDF / Office 转 PDF） | view |
| DELETE | `/contracts/{id}/file` | 删除扫描件 | manage + 密码 |

权限种子：ENGINEER `view/manage/export`；OPERATOR `view/export`。

### 6.10 页面清单与交互

| 路由 | 页面 | 关键交互 |
| --- | --- | --- |
| `/contract/list` | 合同台账 | 5 张统计卡（总数 / 生效中 / 90 天内到期（附 30·7 天档）/ 已到期 / 已终止，各带金额或说明）；筛选（关键字、类型、状态、到期档位、生效区间）；表格行内显示「剩余天数 / 已过期 N 天 / 长期有效」，快到期与已过期行底色区分；刷新到期状态；导出台账；新增 / 编辑弹窗；终止弹窗（警示 + 日期 + 原因必填 + 计数）；关联维保项目抽屉（可搜索、多选）；扫描件弹窗（上传 / 预览 / 下载 / 删除）；预览弹窗（iframe）；详情抽屉 |
| `/` | 总门户 | 「合同管理」卡片按 `contract:view` 显隐，点击进入 `/contract/list` |

### 6.11 验收要点

1. 新建合同编号留空 → 自动生成 `HT-<年>-<三位序号>`，同一年内递增、跨日不重置；重复编号被拒（`1009`），且**已删除合同的编号同样不可复用**。
2. 到期日改到昨天，列表立刻显示「已到期」，无需手动刷新；点「刷新到期状态」后库内 `status` 落为 `EXPIRED`，再点一次返回 `changed = 0`。
3. 到期日再改回将来，展示立刻恢复「生效中」，库内状态同步归一；`refresh-status` 的 `revived` 分支仅作兜底。
4. 90 / 30 / 7 三档计数与 `expiring?days=` 返回条数一致；`dashboard.expiring` 与 `expiring?days=90` 条数相等。
5. 终止必须填原因；终止后不出现在即将到期清单、不能编辑、不能关联、不能重复终止；关联项目的合同号被清空。
6. 同一项目挂两份重叠区间的合同 → 拒绝并提示占用方合同号；区间不重叠（接续下一年度）可正常挂上；同一集合重复保存不会撞唯一键。
7. 关联/解除/删除合同后，维保项目库的合同号与区间随之变化，且**只清本合同持有的值**。
8. 扫描件上传后可下载（字节一致、文件名正确）、可预览（图片 `image/png` 内联）；无附件时下载返回 `1008`。
9. 导出 xlsx 可打开，列与筛选口径一致；归档目录里能查到 `合同管理_<编号>_<名称>_<日期>_<序号>.xlsx`，五个触发点各一条。
10. **两侧口径对账**：维保概览的「合同即将到期」条数 = 合同台账 90 天内到期条数（演示库均为 7），且已过期合同不再混入。
11. 管理密码未通过时写接口返回 `1002`，前端弹口令框后自动重放原请求；每次写操作在审计日志里都有记录。
12. 1366×768 下统计卡 5 列不换行、表格不横向溢出、生效区间单行显示。

---

## 7. 模块四：工程施工（已实现）

> 模块前缀 `/api/project`，表前缀 `prj_`，前端目录 `views/project/`，后端模块 `pm-module-project`。
> 错误码段在 `ModuleCode.PROJECT` 预留了 `5xxx`，实际沿用公共码（`1001` 参数 / `1006` 越权 / `1008` 不存在 / `1009` 冲突），与其余模块一致。

### 7.1 模块定位与核心口径

**一条 `prj_project` = 一个工程项目；`prj_progress` = 一次进度上报；`prj_archive` = 一份施工资料文件。**

关键口径：

1. **状态只存流程态，「逾期 / 超期未上报」实时算、不落库。** 库内 `status` 只有 `PLANNING`/`BIDDING`/`PREPARING`/`DOING`/`DONE`/`ACCEPTED`（终态 = `DONE`+`ACCEPTED`）；`overdue` 由 `PrjConstants.overdue(status, plan_end_date, today)` 现算，`stale` 由 `PrjConstants.stale(...)` 现算（默认 15 天）。不点任何「刷新」按钮也能看到逾期。
2. **`DONE` 只能由「进度到 100」触发**，不接受手工切换（`MANUAL_STATUSES` 只含前三个状态）。这样 `progress` 与 `status` 永远自洽，不会出现「已完工但进度 60%」。
3. **进度只能递增**，回退必须走 `POST /progress/adjust`：`@RequireManagePassword` + 原因必填 + 落 `rollback_flag=1` 与 `rollback_reason`。已完工工程回退到 100% 以下会自动退回「施工中」并清空实际完工日。
4. **每次进度提交都生成一份归档**，`versionNo` = 该工程的上报次数（`count(prj_progress)`），因此**版本号天然连续 1..N**，不需要单独维护版本计数器。
5. **归档的 `object_id` 必须是工程 id**，不是导出文件里的行序号——否则所有工程的归档都挂在 `1` 上，按对象回看历史版本会串台。
6. **资料完整性按 4 类必备（施工方案 / 隐蔽验收记录 / 竣工资料 / 施工图纸）**，缺口口径在四处同源：列表「缺 N 项」、缺口清单 `docs/missing`、概览 `docGap`、列表筛选 `docGap=1`（SQL 用「已具备的必备类别数 < 4」表达，不能用 `NOT EXISTS`，否则只覆盖「一份都没有」的工程）。
7. **编号 `GC-年-三位序号`**，按年递增、不跨日重置；**编号不可复用**（软删行仍占唯一键，唯一性校验刻意包含已删除行）。
8. **现场照片挂在进度记录上，施工资料挂在工程上。** 照片按 `photo_paths` 逗号串存，读取时校验「该路径确实属于本工程的某次上报」，防止拿任意相对路径读到别人的文件。

数据流：

```
prj_project（一个工程一行，编号 GC-2026-001）
   ├── 新建 create → 归档 v1
   ├── 变更 update → 归档 v1
   ├── prj_progress（每次上报一行：日期 / 进度 / 说明 / 照片 / 上报人）
   │        ├── applyProgress() 回写 project.progress / last_report_date / status / actual_end_date
   │        └── 每次上报 → 归档，versionNo = 上报次数
   ├── 回退 adjust（管理密码 + 原因）→ 归档，rollback_flag=1
   └── prj_archive（施工资料：类别 / 文件名 / 路径 / 必备标记）
            └── 4 类必备齐全 → docComplete=true
```

### 7.2 数据表

| 表 | 关键字段 | 说明 |
| --- | --- | --- |
| `prj_project` | `project_no`（`GC-2026-001`，唯一键）、`name`、`project_type`（`RENOVATE`/`REPAIR`/`NEWBUILD`/`SUPPORT`）、`contractor`、`owner`、`owner_phone`、`amount`、`start_date`、`plan_end_date`、`actual_end_date`、`progress`（0-100）、`status`、`last_report_date`、`remark` | 工程台账 |
| `prj_progress` | `project_id`、`report_date`、`progress`、`note`、`photo_paths`（逗号分隔相对路径）、`submitted_by`、`rollback_flag`、`rollback_reason` | 进度上报流水 |
| `prj_archive` | `project_id`、`category`（`SCHEME`/`HIDDEN`/`COMPLETION`/`DRAWING`/`OTHER`）、`file_name`、`file_path`、`file_size`、`required_flag`、`remark` | 施工资料文件 |

索引：`uk_prj_project_no`、`idx_prj_project_status`、`idx_prj_project_plan_end`、`idx_prj_project_type`、`idx_prj_progress_project(project_id, report_date)`、`idx_prj_archive_project(project_id)`。

**编码实现注意（本模块新踩的坑）**：

1. `type` 是保留字，列名落成 `project_type`，实体用 `@TableField("project_type") private String type;`。
2. MyBatis-Plus 的 `updateById` **默认忽略 null 字段**：回退要「清空实际完工日」时，必须再补一条 `LambdaUpdateWrapper.set(actualEndDate, null)`，否则库里永远是旧日期，界面却显示已清空。
3. 各模块同名 Controller 冲突：本模块三个 Controller 分别显式命名 `prjProjectController` / `prjMetaController` / `prjDashboardController`。
4. 接口开着 `default-property-inclusion: non_null`，`actualEndDate`/`daysSinceReport` 这类可为 `null` 的字段在 JSON 里会消失，前端按 `undefined` 处理。
5. 列表排序不能直接用 `plan_end_date ASC`：H2/MySQL 都把 `NULL` 排最前，要用 `CASE WHEN plan_end_date IS NULL THEN 1 ELSE 0 END` 压到末尾；`last()` 只能调一次，所以导出改用 `selectPage(1, 2000, false)` 而不是 `last("LIMIT 2000")`。
6. `docGap` 的 SQL 子查询要引用主表 `prj_project.id`（MyBatis-Plus 不生成别名），子查询里要自己带 `a.deleted = 0`。

### 7.3 基础字典（`GET /api/project/meta`）

| 键 | 取值 |
| --- | --- |
| `types` | `RENOVATE` 改造工程 / `REPAIR` 维修工程 / `NEWBUILD` 新建工程 / `SUPPORT` 配套工程 |
| `statuses` | `PLANNING` 规划中 / `BIDDING` 招标中 / `PREPARING` 准备中 / `DOING` 施工中 / `DONE` 已完工 / `ACCEPTED` 已验收 |
| `docCategories` | `SCHEME` 施工方案 / `HIDDEN` 隐蔽验收记录 / `COMPLETION` 竣工资料 / `DRAWING` 施工图纸 / `OTHER` 其他资料 |
| `requiredCategories` | 前四类（`SCHEME`/`HIDDEN`/`COMPLETION`/`DRAWING`） |
| `manualStatuses` | 六个状态全部可手选（改成终态时进度自动置 100%） |
| `defaults` | `type = RENOVATE`、`status = PLANNING`、`staleDays = 15` |
| `projectNoRule` | 静态提示语「留空自动生成（GC-年-三位序号）」，**不是**真实编号——否则每打开一次弹窗都会消耗一个序列号 |

对应 `sys_dict`：`prj_type`、`prj_status`、`prj_doc_category`。

### 7.4 工程台账

- 多条件查询：`keyword`（编号 / 名称 / 施工单位 / 负责人 模糊）、`type`、`status`、`overdue`（只看逾期）、`docGap`（只看资料不全）、计划完工区间 `planEndFrom/planEndTo`、开工区间 `startFrom/startTo`、进度区间 `progressFrom/progressTo`。
- 排序：未完工在前 → 计划完工日早的在前 → 同一天新工程在前（`DONE` 压后、`plan_end_date` 为空的压后）。
- 校验：名称必填；`start_date` 不得晚于 `plan_end_date`；金额不得为负；类型 / 状态必须是字典内的值。
- 删除：软删，同时物理删除 `prj_progress` / `prj_archive`（含照片与资料文件），避免残留占空间。
- 列表每行派生字段：`rangeLabel`（`2026-03-01 ~ 2026-09-30`）、`overdue/overdueDays`、`delayDays`（已完工且晚于计划）、`daysSinceReport/stale`、`docComplete/missingCount/missingDocs`、`reportCount`。

### 7.5 进度上报与回退

| 动作 | 接口 | 前置 | 结果 |
| --- | --- | --- | --- |
| 上报 | `POST /projects/{id}/progress` | manage（**不需要管理密码**，与维保「完成登记」同强度） | 写一条 `prj_progress`；回写 progress / last_report_date / status / actual_end_date；归档 v=N |
| 回退 | `POST /projects/{id}/progress/adjust` | manage + **管理密码** | 写一条 `rollback_flag=1` 的记录（含原因）；DONE 退回 DOING 并清空实际完工日；归档 v=N |
| 历史 | `GET /projects/{id}/progress` | view | 按上报日倒序（同日按 id 倒序），带照片相对路径 |

`applyProgress` 的派生规则（顺序不能乱）：

1. `progress >= 100` → 置 `DONE`，`actual_end_date` 为空时写成本次上报日，然后返回（不再判断其它）。
2. 已 `DONE` 但进度 < 100 且不是回退操作 → 拒绝（`1009`），防止绕过结项。
3. 回退时已 `DONE` → 退回 `DOING` 并清空 `actual_end_date`。
4. `PLANNING` 且进度 > 0 → 自动转 `DOING`；`start_date` 为空时用上报日补上。
5. `last_report_date` 只往后写（补报历史日期不会把它拉早）。

照片：先 `POST /projects/{id}/photos` 落文件拿相对路径，再随上报的 `photoPaths` 一起提交（避免半成品数据）。读取用 `GET /projects/{id}/photos?path=`，服务端校验归属，跨工程读取返回 `1006`。

### 7.6 版本归档

五个触发点各写一条 `sys_archive_record`：

| 触发 | `trigger_type` | `version_no` |
| --- | --- | --- |
| 新建 | `create` | 1 |
| 变更 | `update` | 1 |
| 进度上报 | `progress` | 该工程上报次数（1..N，连续） |
| 进度回退 | `adjust` | 上报次数（含回退记录本身） |
| 导出台账 | `export` | 1（`object_id = 0`） |

文件名 `工程施工_<工程编号>_<工程名>_<yyyyMMdd>_<序号>.xlsx`（序号 `%02d`，超过 99 自然变三位）。归档失败只写 `warn`，不回滚业务。回看方式：`GET /api/system/archives?module=project&objectType=prj_project&objectId=<工程id>`。

### 7.7 施工资料完整性

- 上传：`POST /projects/{id}/docs`（`category` + 文件），`required_flag` 由类别自动判定，不需要前端传。
- 缺口：`GET /projects/{id}/docs/missing` → `{count, items:[{code,label}]}`，列表「缺 N 项」与之一一对应。
- 预览：图片与 PDF 内联；Office 走 `soffice` 转 PDF（缓存键取相对路径的 MD5，因为资料表不存 md5）；不支持的类型返回 `415`。
- 下载：`GET /projects/{id}/docs/{docId}/file`，`Content-Disposition` 带原文件名；跨工程访问返回 `1008`。
- 删除：物理删文件 + 删记录，随后缺口清单立刻变化。

### 7.8 逾期与超期提醒

| 判定 | 定义 | 展示位置 |
| --- | --- | --- |
| 逾期 | 有 `plan_end_date`、已过今天、且未 `DONE` | 列表行底色 + 「已逾期 N 天」、`overdue=1` 筛选、概览「逾期未完工」卡、门户工程预警 |
| 延期完工 | 已 `DONE` 且 `actual_end_date > plan_end_date` | 详情 / 列表「延期完工 N 天」（**不算逾期**） |
| 超期未上报 | 未 `DONE` 且距上次上报（从未上报则按开工日/创建日）超过 15 天 | 列表「N 天前」标黄、概览 `stale`、门户工程预警 |

门户「工程预警（逾期 / 长期未上报）」表取 `/api/project/dashboard` 的 `overdueList + staleList` 合并去重，最多 6 条，点「去处理」跳 `/project/list`。

### 7.9 接口清单（全部已实现）

**元数据与概览**

| 方法 | 路径 | 说明 | 权限 |
| --- | --- | --- | --- |
| GET | `/api/project/meta` | 枚举字典（类型 / 状态 / 资料类别 / 必备类别 / 默认值 / 编号规则） | view |
| GET | `/api/project/dashboard` | 概览：总数、规划中 / 招标中 / 准备中 / 施工中 / 已完工 / 已验收、逾期、超期未上报、资料不全、金额合计与在建金额、平均进度、类型分布、逾期与超期清单（各 ≤20 条） | view |

**工程台账** `/api/project/projects`

| 方法 | 路径 | 说明 | 权限 / 管理密码 |
| --- | --- | --- | --- |
| GET | `/projects?page=&size=&keyword=&type=&status=&overdue=&docGap=&planEndFrom=&planEndTo=&startFrom=&startTo=` | 分页台账 | view |
| GET | `/projects/{id}` | 详情（含派生字段） | view |
| POST | `/projects` | 新增（编号可留空自动生成） | manage + 密码 |
| PUT | `/projects/{id}` | 编辑（已完工不能直接改回施工中） | manage + 密码 |
| DELETE | `/projects/{id}` | 删除（软删 + 清进度 / 资料文件） | manage + 密码 |
| GET | `/projects/export` | 导出台账（16 列），并写 export 归档 | export |

**进度与照片**

| 方法 | 路径 | 说明 | 权限 / 管理密码 |
| --- | --- | --- | --- |
| POST | `/projects/{id}/progress` | 上报进度（只能递增） | manage |
| POST | `/projects/{id}/progress/adjust` | 进度回退（原因必填，留痕） | manage + 密码 |
| GET | `/projects/{id}/progress` | 进度历史 | view |
| POST | `/projects/{id}/photos` | 上传现场照片，返回相对路径 | manage |
| GET | `/projects/{id}/photos?path=` | 读取照片（校验归属） | view |

**施工资料**

| 方法 | 路径 | 说明 | 权限 / 管理密码 |
| --- | --- | --- | --- |
| GET | `/projects/{id}/docs` | 资料列表 | view |
| GET | `/projects/{id}/docs/missing` | 资料缺口清单 | view |
| POST | `/projects/{id}/docs` | 上传资料（按类别） | manage |
| GET | `/projects/{id}/docs/{docId}/file` | 下载 | view |
| GET | `/projects/{id}/docs/{docId}/preview` | 预览（图片 / PDF / Office 转 PDF） | view |
| DELETE | `/projects/{id}/docs/{docId}` | 删除资料 | manage |

权限种子：ENGINEER `view/manage/export`；OPERATOR `view/export`。

### 7.10 页面清单与交互

| 路由 | 页面 | 关键交互 |
| --- | --- | --- |
| `/project/list` | 工程台账 | 5 张统计卡（工程总数 / 施工中 / 已完工 / 逾期未完工 / 资料不全，各带金额或说明）；筛选（关键字、类型、状态、计划完工区间、只看逾期、只看资料不全）；表格行内显示施工区间 + 逾期或剩余天数、`el-progress` 进度条、资料「齐全 / 缺 N 项」、最近上报与距今天数；上报弹窗（日期 + 进度 + 说明 + 多图上传）；进度回退弹窗（管理密码由全局弹窗接管）；进度历史抽屉（时间线 + 照片缩略图 + 回退原因）；施工资料抽屉（按 5 类分组、缺口提示、上传 / 预览 / 下载 / 删除）；详情抽屉；预览弹窗 |
| `/` | 总门户 | 「工程施工」卡片按 `project:view` 显隐；新增「工程预警（逾期 / 长期未上报）」表 |

### 7.11 验收要点

1. 编号留空 → 自动生成 `GC-<年>-<三位序号>`；重复编号被拒（`1009`），**已删除工程的编号同样不可复用**。
2. 新建工程默认 0% / 规划中；第一次上报进度 > 0 时自动转「施工中」并补开工日（招标中 / 准备中同样适用）。
3. 上报进度小于当前值 → `1009` 并提示改走「进度调整」；同值补报允许（可补说明与照片）。
4. 上报 100% → 自动结项，`actual_end_date` = 上报日；此后继续上报 90% 被拒，编辑里改状态回「施工中」也被拒（`1009`）。
5. 回退未过管理密码 → `1002`；原因为空 → `1001`；回退后状态回「施工中」、实际完工日清空、历史里该条 `rollback_flag=1` 且有原因。
6. **每次上报都生成归档且版本号连续 1..N**；回退归档 `trigger_type=adjust`、`version_no` 接在上报次数之后；归档 `object_id` = 工程 id。
7. 资料齐全时缺口为 0、列表显示「齐全」；删掉图纸后缺口变 1 且能定位到「施工图纸」；`docGap=1` 筛选条数 = 概览 `docGap`。
8. Office 资料可在线预览（`application/pdf`）、可下载（`attachment`，文件名正确）；跨工程读取资料返回 `1008`；未知类别返回 `1001`。
9. 现场照片能被本工程读到（`image/png`），用别工程的照片路径读取返回 `1006`，缺 `path` 参数返回 `1001`。
10. 计划完工日已过且未完工 → `overdue=true`、`overdueDays ≥ 1`，进概览 `overdueList` 与门户工程预警；已完工的不算逾期（改算延期完工）。
11. 距上次上报 30 天 → `stale=true`、`daysSinceReport=30`，进概览 `staleList` 与门户工程预警；昨天上报的不算。
12. 导出 xlsx 可打开（16 列），且写一条 `export` 归档；1366×768 下筛选栏单行、表格不横向溢出、操作列 5 个按钮不折行。
13. 未带 token / 伪造 token 访问台账返回 `1005`；所有写操作在审计日志里都有记录。

---

## 8. 模块五：排班管理（已实现）

> 模块前缀 `/api/schedule`，表前缀 `sch_`，错误码段 `6xxx`，前端目录 `views/schedule/`，后端模块 `pm-module-schedule`。

### 8.1 模块定位与核心口径

**一条 `sch_schedule` = 某人某天上一个班次。** 不排就是休息，不为「休息 / 请假」落行——否则一个月要写「人数 × 天数 × 2」条记录，且唯一键没法兜住「一天两班」。

本模块按物业工程现场的四条业务规则落地（后续新增岗位**不需要改代码**）：

1. 初始岗位为**维修岗、运行岗、弱电岗、电梯岗**，岗位表可任意增删；代码里不硬编码岗位名。
2. **每个岗位周一到周日的需求人数各自可配**，例如维修岗工作日 5 人、周六 3 人、周日 2 人。
3. **每个岗位的上班天数 / 休息规则各自可配**，支持「月休 N 天」「上 X 休 Y 轮转」「固定星期休（上五休二）」三种。
4. **请假人员不自动顶班**：系统只标出缺口与「待替岗」，由人指定替岗者后**再重新计算**。
5. **运行岗轮转优化**：白 / 中 / 夜班月度次数尽量均等、每个人倒班次数尽量少、当月排班参考上月最后几天的排班（详见 8.5.1）。

关键设计决策（已与业务确认）：

| 决策点 | 结论 |
| --- | --- |
| 人数口径 | 需求配到 **「岗位 × 班次 × 星期」**（`sch_demand`），不再是班次的 `required_count` |
| 班次 | 保留班次维度（白 / 中 / 夜），每个岗位在每个班次上分别配周一~周日人数 |
| 缺口策略 | **只标缺口，人工点「安排替岗」后自动重算**；系统不自动找人顶请假的人 |
| 休息规则强度 | 规则只影响**候选人的优先顺序**，不作绝对硬过滤。否则「编制 5 人 + 月休 4 天 + 工作日需求 5 人」永远显示缺 1 人；实际口径是「该休的人优先休，人不够时才顶上」 |

其他口径：

- **一天一人最多一班**，由唯一键 `(year, month, day, staff_id)` 兜底。
- **岗位 `schedulable = 0` 与停用人员不参与自动生成**，但排班表仍显示它们的行，历史格子与手工调整都保留。
- **请假存文本不建子表**：`sch_staff.leave_dates` 为逗号分隔 `yyyy-MM-dd`（也容忍 `11-03`）。
- **跨岗位替岗**时，替岗行的 `post_id` 记「被顶的岗位」，而不是替岗人自己的岗位——否则人来上班了，缺口却算不平。
- **版本只增不改**：`SAVE` / `CONFIRM` / `ROLLBACK` 各一条；回滚 = 旧快照覆盖当月明细 + 再记一条 ROLLBACK 版本。
- 班次 `required_count` 降级为「默认人数」，仅用于新建岗位时预填需求表，**不参与任何排班约束**。

数据流：

```
sch_post（岗位 + 休息规则）   sch_shift（班次）   sch_staff（人员 + 请假日期）
        │                        │                     │
        └──── sch_demand（岗位 × 班次 × 星期 = 需要几人）┘
                              │
                    自动生成（按天 → 岗位 → 班次）
                              │
                              ▼
                    sch_schedule（一天一人一条）
                      │            │
        请假只标 gaps /    人工 POST /substitute
        pendingSubstitutes       （替岗 + 缺口重算）
                      │            │
                      └────┬───────┘
                           ▼
                  sch_version（版本快照，含替岗字段）
                           │
                           ▼
        排班表 xlsx + 归档（排班管理_<年>年<月>月排班表_YYYYMMDD_01.xlsx）
```

### 8.2 数据表

| 表 | 关键字段 | 说明 |
| --- | --- | --- |
| `sch_post` | `name`（唯一）、`required_count`（编制人数，仅参考）、`schedulable`、`sort_no`、`active`、`remark`、**`rule_type` / `cycle_work` / `cycle_rest` / `month_rest` / `rest_weekdays`** | 岗位 + 休息规则 |
| `sch_demand` | `post_id`、`shift_id`、`weekday`（1=周一…7=周日）、`required_count`、**唯一键 `(post_id, shift_id, weekday)`** | **新规则核心表**：岗位 × 班次 × 星期的需求人数，0 表示这天不要人（不落行） |
| `sch_staff` | `name`、`post_id`、`phone`、`skills`、`available_time`、`leave_dates`（VARCHAR(2000)）、`sort_no`、`active` | 人员 |
| `sch_shift` | `name`（唯一）、`short_name`、`start_time`/`end_time`、`cross_day`、`color`、`required_count`（默认人数，仅预填用）、`sort_no`、`active` | 班次 |
| `sch_schedule` | `year`、`month`、`day`、`staff_id`、`post_id`（**被顶岗位**）、`shift_id`、`status`、`source`（`AUTO`/`MANUAL`）、**`substitute_for` / `is_substitute`**、**唯一键 `(year, month, day, staff_id)`** | 排班明细，只存要上班的格 |
| `sch_version` | `year`、`month`、`version_no`、`action`、`cell_count`、`change_summary`、`snapshot_json`（TEXT）、**唯一键 `(year, month, version_no)`** | 版本快照 |

`sch_post.rule_type` 三种取值与 `SchConstants`：

| 取值 | 中文 | 参数 | 例子 |
| --- | --- | --- | --- |
| `MONTH_REST` | 月休 N 天 | `month_rest` | 月休四天 = 4 |
| `CYCLE` | 上 X 休 Y 轮转 | `cycle_work` / `cycle_rest` | 上二休一 = 2 / 1 |
| `WEEKEND` | 固定星期休 | `rest_weekdays`（逗号分隔，1=周一…7=周日） | 上五休二 = `6,7` |

`rest_weekdays` / `cycle_*` / `month_rest` 由 `SchConstants.restQuotaDays(...)` 换算成「每人每月应休天数」，用于生成时的**休息额度兜底**；`ruleWorkOn(...)` 决定「规则说今天该上班」的优先顺序，并按人员在岗位内的序号错开轮转相位。

索引：`idx_sch_staff_post`、`idx_sch_schedule_ym(year, month)`、`idx_sch_schedule_staff(staff_id, year, month)`、`idx_sch_version_ym`、`uk_sch_demand`。

**编码实现注意（必须照做）**：

- `sch_schedule` 的整月删除与单格删除走**物理删除**（`deleteByMonth` / `deleteCell` 上的 `@Delete`），逻辑删除的行仍在唯一键里，重排同一天同一人会直接撞键。
- `sch_demand.deleteByPost` 同样必须是**物理删除**：整岗覆盖保存需求时先删旧行，否则撞 `(post_id, shift_id, weekday)`。
- `sch_post` / `sch_shift` 的删除也必须**物理删除**：它们的 `name` 有唯一索引，逻辑删除后同名岗位 / 班次再也建不出来。

**数据库迁移**：已按旧版建过库的 MySQL 8 环境执行 `sql/02-migrate-schedule-demand.sql`，它给 `sch_post` / `sch_schedule` 补列、新建 `sch_demand`，并把旧 `sch_shift.required_count` 兜底转成「每个岗位 × 每个班次 × 全周同一人数」。H2 开发库用 `schema-h2.sql` 里的 `ADD COLUMN IF NOT EXISTS` 自动升级。

### 8.3 基础字典

`GET /api/schedule/meta` 一次返回排班页需要的全部下拉与图例：

| 键 | 内容 |
| --- | --- |
| `posts` | 岗位列表（含 `staffCount`、`ruleType`、`ruleLabel`、`demandByWeekday`、`monthNeedPersonDays`、`monthCapacityPersonDays`、`balancePersonDays`） |
| `staffs` | 人员列表（含 `postName`、`leaveCount`） |
| `shifts` | 班次列表（含 `timeLabel`，如 `16:00-次日 00:00`） |
| `defaults` | `maxContinuous = 6`、`weeklyRest = 1`、`maxShiftPerDay = 1` |
| `colors` | 6 色板 |

`GET /api/schedule/meta/labels` 返回 `statuses` / `actions` / `sources` / **`ruleTypes`** / **`weekdays`**，前端休息规则单选与周一~周日表头都从这里取，不硬编码中文。`DataSeeder` 同时写入 `sch_status`、`sch_source`、`sch_version_action`、**`sch_rule_type`**、**`sch_weekday`** 五个字典供系统管理页维护。

### 8.4 基础资料（岗位 / 人员 / 班次）

| 对象 | 校验 | 拒绝场景 |
| --- | --- | --- |
| 岗位 | 名称非空、同名校验、`ruleType` 必须属于三种之一、`WEEKEND` 至少选一天休息日、需求 `weekday` 限 1~7、`requiredCount` 限 0~99 | 重名 → `岗位「X」已存在`；`未知的休息规则：X`；删除时岗位下还有人员 → `该岗位下还有 N 名人员…` |
| 人员 | 姓名必填、`postId` 必填 | 岗位不存在；姓名空白 |
| 班次 | 名称非空、同名校验 | 被排班使用 → `该班次已被 N 个排班格使用…` |

**岗位弹窗**是需求配置的主入口：

- 上半部分选休息规则并填参数（月休天数 / 上X休Y / 勾选固定休息星期）。
- 中间是「**班次 × 周一~周日**」的需求矩阵，每个启用班次一行、7 个数字输入 + 自动合计；填 0 表示这天该班次不要人。
- 下方实时预览「本月需求人天 / 按编制估算的可出勤人天 / 人手富余或短缺」，负数即人手不够，配之前就能看出来。
- 保存时 `saveDemands` 整岗覆盖：物理删旧行 → 只插非零格子。

请假日期前端用 `type="dates"` 多选、提交前 `join(',')`；人员列表全量不分页。班次简称不填时取名称首字。

### 8.5 自动排班算法（`POST /api/schedule/schedules/generate`）

按「**天 → 岗位（按 `sort_no`）→ 班次（按 `sort_no`）**」三层推进，每个「天 × 岗位 × 班次」从 `sch_demand` 按当天星期取 `required_count` 个人：

1. **需求索引**：只读本次选中班次对应的需求行，`demandTotal = 0` 直接报错 `所选岗位还没配置需求人数…`。
2. **候选池**：`active = 1` 且岗位在 `postIds` 内的人员，按岗位分组；组内序号用于轮转相位错开。
3. **逐个排除**（命中就跳过这个人，不是整格放弃）：
   - 今天已经排过班（`usedToday`，保证一天一班）；
   - `respectLeave = true` 且这天在请假日期里；
   - 连续上班会超 `maxContinuous`；
   - 本周休息会低于 `weeklyRest`（**只校验完整落在本月内的自然周**，残周不强制）；
   - 休息额度兜底：本月剩余天数已经不够他休满应休天数，今天必须休。
4. **排序取人**：`规则说今天该上班的优先` → `（开启轮转后）当前目标班次优先 → 本班次块已连续天数优先 → 该班次已排次数少优先` → `本月已排次数` → `上次上班日` → `sort_no` → `id`。规则只影响顺序，人不够时「该休的人」仍会被排上，避免永远显示缺口。
5. **补不满就记缺口**：`gaps = {day, postId, postName, shiftId, shiftName, need, got, gap, leaveNames}`；接口返回 `{created, needPersonDays, staffCount, postCount, shiftCount, gapCount, gapPeople, gaps[], rotation{}, message}`。
6. **覆盖开关**：当月已有格子且 `overwrite != true` 直接报错；`overwrite = true` 时先整月物理删除再生成。
7. **生成后自动记一条 `SAVE` 版本**，摘要形如 `自动生成 2026 年 11 月排班：400 个班次，需求 404 人次，缺人 4 处（缺 4 人次）；倒班 7 次（人均 0.58）`。

#### 8.5.1 运行岗轮转优化（白/中/夜均等 + 少倒班 + 跨月延续）

新增三个入参，默认即推荐值，**对所有岗位生效**，运行岗这类多班次轮转岗位收益最明显：

| 参数 | 默认 | 作用 |
| --- | --- | --- |
| `balanceShifts` | `true` | 开启「班次块轮转」：同一个人连续上同一班次，累计出勤满一块后才轮到下一班 |
| `shiftBlockSize` | `5` | 块大小（天）。扫描 2/3/4/5/6/8/10/12 后取 5：倒班少且白/中/夜最均等；越大倒班越少，但班次分布越不均 |
| `carryOverDays` | `7` | 参考上月最后 N 天排班；`0` = 不参考。`balanceShifts=false && carryOverDays=0` 即回到旧相位算法，便于 A/B 对比 |

实现要点：

- **全局相位锚点**：`CYCLE` 规则的相位改用 `LocalDate.toEpochDay()` 相对 `2024-01-01` 计算（`SchConstants.ruleWorkOnDate`），不再按「本月 1 号」重置，避免月初轮转断档。
- **跨月延续**：`loadPreviousCells()` 读取上月尾部 N 天，把「连续上班天数、自然周已休、上次班次、当前目标班次序号与块内天数」带入本月；`workedRel` 相对日期集合让连续上班上限与周休统计跨月连续；`switchCount` 把跨月边界也计入倒班。
- **均衡度量**：`shiftStdDev` = 每个人在每个「本岗位有需求的班次」上出勤次数的标准差（越小越均等）；`shiftDistribution` = 按班次名统计月度总格数。
- **返回 `rotation{}`**：`{balanceShifts, shiftBlockSize, carryOverDays, carryOverApplied, carryOverCells, switchCount, avgSwitch, shiftStdDev, shiftDistribution}`；`GET /schedules` 的 `stats` 同样回带 `switchCount / avgSwitch / shiftStdDev / shiftDistribution`。
- **A/B 实测**（隔离场景：12 人 / 白中夜各 2 人每天 / 2027-03、2027-04）：倒班 `60 → 7`（3 月）、`58 → 8`（4 月）；班次标准差 `2.39 → 0.6`；3 月三班各 62 格；4 月 `carryOverCells = 42`，跨月 3/31 → 4/1 连续上班的 3 人全部延续原班次；两月缺口均为 0。

### 8.6 请假、缺口与人工替岗（核心新规则）

**请假只标缺口，不自动顶班。** `matrix()` 逐日逐岗位计算：

- `gaps[]`：某天某岗位某班次 `在岗 < 需求` 就记一条，`leaveNames` 带上当天请假的人名。
- `pendingSubstitutes[]`：当天该岗位既有缺口、又有人请假时，为每个请假人生成一条 `{day, postId, postName, staffId, staffName, gap}`，前端点「安排替岗」直接带入。
- 顶部黄条常驻提示「本月有 N 处请假缺岗待人顶，共缺 M 人次」，弹窗分「待替岗」和「缺人明细」两张表。

`POST /api/schedule/schedules/substitute` 由人工指定替岗人：

| 校验 / 行为 | 说明 |
| --- | --- |
| 被替人与替岗人相同 | 拒绝 `被替人和替岗人不能是同一个人` |
| 替岗人当天也请假 | 拒绝 `X 在 11-10 也请假了，换个人` |
| 替岗人当天已排其他班次 | 拒绝 `…一天只能上一个班；请先把他的班调整掉`；同班次则就地改成替岗格 |
| 日期越界 | `2 月只有 28 天` |
| 被替人当天已有格子 | 先物理删除（人不在岗了） |
| 写入 | 替岗格 `source = MANUAL`、`is_substitute = 1`、`substitute_for = 被替人`、`post_id = 被顶岗位` |
| 返回 | `{message, postId, crossPost, gap, warning?}`，`gap` 是替换后该岗位当天剩余缺口，`crossPost` 标记跨岗位替岗 |
| 连续上班 ≥ 7 天 | 只返回 `warning`，不拦截 |

前端候选已排除「当天请假 / 当天已有排班 / 自己」，同岗位优先，其次按本月出勤天数从少到多。替换后 `matrix()` 的 `gapPeople`、`pendingSubstitute`、`substituteCount`、`posts[].gotByDay` **全部自动重算**，无需重新生成整月。

### 8.7 排班表（矩阵）与手工调整

`GET /api/schedule/schedules?year=&month=` 一次返回整月：

| 字段 | 说明 |
| --- | --- |
| `days` / `dayCount` | `[1..N]` 与当月天数 |
| `shifts` | 启用班次（图例与格内颜色） |
| `posts[]` | **岗位需求行**：`postId`、`postName`、`ruleLabel`、`staffCount`、`needByDay{}`、`gotByDay{}`、`leaveByDay{}`、`demandByWeekday[7]`、`monthNeedPersonDays`、`monthGotPersonDays` |
| `rows[]` | 人员行：`staffId`、`staffName`、`postId`、`postName`、`ruleLabel`、`workDays`、`substituteDays`、`leaveDays`、`restQuota`、`cells{day: {…, isSubstitute, substituteFor, substituteForName}}` |
| `gaps[]` | 缺人明细 |
| `pendingSubstitutes[]` | 待替岗清单 |
| `stats` | `staffCount`、`cellCount`、`needTotal`、`gotTotal`、`gapCount`、`gapPeople`、`pendingSubstitute`、`substituteCount`、`fillRate`，**`switchCount` / `avgSwitch` / `shiftStdDev` / `shiftDistribution{}`** |

**填充率 = `gotTotal / needTotal`**，分母是「Σ 每个岗位每天按星期取的需求人次」。人数口径完全由 `sch_demand` 决定。

轮转统计：`switchCount` 为相邻两个上班日班次不同的总次数（含跨月边界），`avgSwitch` 为人均，`shiftStdDev` 为「每人 × 每个本岗位有需求的班次」出勤次数的标准差（越小越均等），`shiftDistribution` 为按班次名统计的月度格数（后端会把启用但本月 0 格的班次也初始化为 0）。前端过滤 0 值项、按格数排序并保留班次全名，顶部统计胶囊显示「倒班 N 次」，卡片副标题显示班次分布与均衡度。

排班表按**岗位分组**渲染：每个岗位先显示「需要 / 在岗」行（缺人标红、周末偏红、需求为 0 的格子置灰），下面是该岗位的人员行；请假格显示「假」，替岗格带橙色圈并在悬浮里显示「替谁」。

手工调整 `PUT /api/schedule/schedules/cell`：

- `shiftId` 有值 = 换班（原来有别班就改并清掉替岗标记，没有就新增，`source = MANUAL`）；传 `null` = 置休。
- 三种「没事发生」：本来就空 → `这一天本来就没排班`；重复置休同样处理；换成本来的班 → `没有变化`。
- 请假当天强排 → 拒绝 `X 在 12-15 已登记请假，不能排班…`。
- 连续上班达到 7 天只返回 `warning`，不拦。
- 日期越界（2 月 31 号）→ `2 月只有 28 天`。

### 8.8 版本、对比、回滚、清空

| 动作 | 接口 | 行为 |
| --- | --- | --- |
| 自动记录 | `SAVE` | 生成排班、清空当月各记一条 |
| 确认 | `POST /schedules/confirm?year=&month=` | 拍 `CONFIRM` 快照；当月没格时拒绝 |
| 列表 | `GET /versions?year=&month=` | 按 `version_no` 倒序，含 `actionLabel`、`cellCount`、`changeSummary`、`createdByName` |
| 对比 | `GET /versions/compare?leftId=&rightId=` | 只允许同月两版；按 `staffId:day` 做键，输出 `ADD` / `REMOVE` / `CHANGE`，左侧没有显示「休息」；**替岗格显示为 `白班（替王磊）`** |
| 回滚 | `POST /versions/{id}/rollback` | 用快照覆盖当月明细（人员或班次已删除的跳过），**再记一条 `ROLLBACK` 版本** |
| 清空 | `DELETE /schedules?year=&month=` | 整月物理删除，随后记 `SAVE` 版本说明「清空…（删除 N 个班次）」 |

快照内容：`{staffId, staffName, day, postId, shiftId, shiftName, source, status, isSubstitute, substituteFor, substituteForName}`。存姓名 / 班次名是为了人员改名或删除后历史版本仍可读；**`postId` / `isSubstitute` / `substituteFor` 必须一并保存**，否则回滚后跨岗位替岗会丢归属、缺口会算错。老快照缺 `postId` 时退回按人员岗位推导。

### 8.9 接口清单（全部已实现）

**基础资料**

| 方法 | 路径 | 说明 | 权限 / 管理密码 |
| --- | --- | --- | --- |
| GET | `/api/schedule/meta` | 岗位 + 人员 + 班次 + 默认约束 + 色板 | view |
| GET | `/api/schedule/meta/labels` | 状态 / 动作 / 来源 / 休息规则 / 星期中文 | 登录即可 |
| GET | `/posts?schedulableOnly=` | 岗位列表（含需求矩阵与休息规则） | view |
| POST / PUT / DELETE | `/posts`、`/posts/{id}` | 岗位增改删（同时覆盖保存 `sch_demand`） | manage + 管理密码 |
| GET | `/staffs?postId=&keyword=&active=` | 人员列表 | view |
| POST / PUT / DELETE | `/staffs`、`/staffs/{id}` | 人员增改删 | manage + 管理密码 |
| GET | `/shifts` | 班次列表 | view |
| POST / PUT / DELETE | `/shifts`、`/shifts/{id}` | 班次增改删 | manage + 管理密码 |

**排班**

| 方法 | 路径 | 说明 | 权限 / 管理密码 |
| --- | --- | --- | --- |
| GET | `/schedules?year=&month=` | 月度排班矩阵（含 `posts[]` / `gaps[]` / `pendingSubstitutes[]`） | view |
| POST | `/schedules/generate` | 自动排班 | manage + 管理密码 |
| PUT | `/schedules/cell` | 换班 / 置休 | manage + 管理密码 |
| POST | `/schedules/substitute` | **人工替岗 + 缺口重算** | manage + 管理密码 |
| POST | `/schedules/confirm?year=&month=` | 确认排班（记版本） | manage + 管理密码 |
| DELETE | `/schedules?year=&month=` | 清空当月（记版本） | manage + 管理密码 |
| GET | `/schedules/export?year=&month=` | 导出 xlsx（同时归档） | export |

**版本**

| 方法 | 路径 | 说明 | 权限 / 管理密码 |
| --- | --- | --- | --- |
| GET | `/versions?year=&month=` | 版本列表 | view |
| GET | `/versions/compare?leftId=&rightId=` | 两版差异 | view |
| POST | `/versions/{id}/rollback` | 回滚到某版 | manage + 管理密码 |

导出的 xlsx 是**固定 31 天列**（`d1`…`d31`）+ 序号 / 岗位 / 姓名 / 出勤天数，小月后几列为空，方便现场按模板打印；导出同时写归档，归档失败只记 `warn`，不影响下载。

### 8.10 页面清单与交互

| 路由 | 页面 | 关键交互 |
| --- | --- | --- |
| `/schedule/month` | 月度排班 | 月份选择（支持 `?year=&month=` 直达）；顶部统计胶囊（需求 / 已排 / 缺口 / 待替岗 / 填充率 / **倒班次数**）与班次分布、均衡度副标题；黄条提示「本月有 N 处请假缺岗待人顶」；**按岗位分组的网格**，每岗先「需要 / 在岗」行再人员行；请假「假」、替岗橙圈；缺口与待替岗弹窗（点「安排替岗」进替岗弹窗，选人和班次后缺口自动重算）；点格子换班 / 置休；自动排班弹窗（含**运行岗轮转优化**：班次均衡开关、班次块大小、参考上月天数；生成结果弹窗展示 `rotation{}`）；确认 / 清空 / 导出 / 版本抽屉 |
| `/schedule/base` | 排班基础资料 | 三个页签。岗位页显示休息规则、周一~周日需求、人手富余/缺口；岗位弹窗选三种休息规则并填「班次 × 周一~周日」需求矩阵，实时预览本月需求人天与可出勤人天；人员页（含请假日期多选）；班次页（默认人数仅用于预填） |
| `/` | 总门户 | 「排班管理」卡片为真实入口，点击进入 `/schedule/month` |

### 8.11 验收要点

回归脚本：`PM_API=http://127.0.0.1:18183/api node deploy/dev/smoke-schedule.mjs`（主场景默认 2027-06，轮转 A/B 默认 2027-03 / 2027-04，均为「假月份」；自带唯一后缀、跑完自清，可重复执行，可用 `PM_SCH_MONTH` / `PM_SCH_ROT_MONTH` 覆盖）。**108 项断言**全部通过，连续跑三次均 108/108（含清理演示库残留数据后的最终回归），覆盖：

1. 字典：`labels` 暴露三种休息规则与周一~周日、`sch_rule_type` / `sch_weekday` 字典已初始化。
2. 岗位 / 人员 / 班次 CRUD、重名拒绝、未知休息规则拒绝、需求星期越界拒绝、需求矩阵 7 列回显、覆盖保存不撞唯一键、中文规则摘要、人手平衡预览。
3. 自动排班：需求人天严格等于「岗位 × 班次 × 星期」逐日累加；工作日 / 周末差异化需求；周末需求 0 不排班；一人一天最多一班；不参与排班岗位人员被排除。
4. 请假只标缺口：`gaps` 带 `leaveNames`、`pendingSubstitutes` 有待替岗条目、系统 `substituteCount = 0`（不自动顶班）。
5. 替岗校验：同人 / 替岗人请假 / 非法日期 / 当天已有其他班次全部拒绝。
6. 人工替岗：跨岗位替岗返回 `crossPost` + 被顶 `postId` + 当天剩余 `gap`；`gapPeople - 1`、`pendingSubstitute - 1`、`substituteCount + 1`；格子 `isSubstitute / substituteFor / substituteForName` 正确；缺口明细与待替岗清单清空。
7. 手工调整、版本对比（`白班（替X）`）、回滚后替岗标记与 `postId` 完整恢复、导出 xlsx 与归档、删除保护、物理删除后同名可重建。
8. **运行岗轮转优化**（隔离 A/B 场景：1 岗位 / 12 人 / 白中夜各 2 人每天）：`rotation{}` 正确回显 `balanceShifts / shiftBlockSize / carryOverDays`；新口径倒班 `60 → 7`（3 月）、`58 → 8`（4 月），班次标准差 `2.39 → 0.6`，3 月三班各 62 格；次月 `carryOverApplied=true / carryOverCells=42`，跨月首日 3 名连续上班人员全部延续原班次；轮转不增加缺口；`matrix.stats` 回带四个轮转字段；隔离场景跑完自清。

界面口径：1366×768 下 30 天 / 31 天满列均不横向滚动（`clientWidth = scrollWidth = 1112`）、统计标签中文可见、无控制台错误。截图见 `docs/screenshot-schedule-*.png`。

---

## 9. 模块六：作业文件（已实现）

> 模块前缀 `/api/doc`，表前缀 `doc_`，错误码段 `7xxx`（`ModuleCode.DOC` 预留，实际沿用公共码 `1001`/`1008`/`1009`），前端目录 `views/doc/`。
>
> **模块名变更**：按用户要求，模块名由「作业指导文件」改为**「作业文件」**。`ModuleCode.DOC.label`、归档目录 `archive/作业文件/`、归档文件名前缀、左侧菜单、页面标题、门户卡片统一为「作业文件」；数据表、接口前缀、错误码段沿用原设计不变。

### 9.1 模块定位与核心口径

**一份 `doc_file` = 一份作业文件台账；`doc_version` = 该文件的一个历史版本（`version_no` 从 1 递增）。**

关键口径：

1. **三态流程**：`DRAFT` 待发布 → `ACTIVE` 已发布 → `OBSOLETE` 已作废。台账新建即 `DRAFT`；发布后 `ACTIVE`；作废后 `OBSOLETE`。
2. **上传新版会把已发布文件打回 `DRAFT`**：内容变了就必须重新走发布（重新过管理密码、重新归档），避免「界面显示已发布、实际文件已换」。
3. **当前版本唯一**：`doc_file.version_no` / `ver_path` / `ver_name` / `ver_size` 是冗余字段，永远指向最新一版；历史版本只存在 `doc_version` 里，按 `version_no` 追溯。不存在「两个当前版本」。
4. **发布需管理密码**（`@RequireManagePassword`），写 `publish_date` / `effective_date`，并把当前版本转成 PDF 归档：`作业文件_<编号>_<名称>_V<版本>_<yyyyMMdd>_<2位流水>.pdf`。归档失败只记日志、不阻断发布，返回 `archived=null` 由前端提示。
5. **作废不删数据**：只改状态并把原因追加进备注；默认列表不展示作废文件，显式按 `status=OBSOLETE` 仍可查历史。作废后不能上传版本、不能发布（均返回 `1009`），要恢复只能新建台账。
6. **编号 `ZY-年-三位序号`**，按年递增、不跨日重置；**编号不可复用**（软删行仍占 `uk_doc_file_no`，唯一性校验刻意包含已删除行）。
7. **删除整份文件是物理清理**：连带删 `doc_version` 行与磁盘文件。版本表 `(file_id, version_no)` 有唯一键，逻辑删除会永久占位，所以走物理删除。
8. **`GET /api/doc/match` 为维保联动预留**：按类别 + 岗位取已发布文件，维保侧点作业时可跳转查看指导书（当前维保页面尚未接入）。

数据流：

```
doc_file（一份文件一行，编号 ZY-2026-001，version_no 指向最新版）
   ├── 新建（管理密码）→ status=DRAFT，version_no=0
   ├── doc_version（每次上传一行：版本号 / 文件名 / 路径 / MD5 / 变更说明 / 上传人）
   │        └── version_no = max(version_no) + 1，回写 doc_file 的当前版本字段，status 打回 DRAFT
   ├── 发布 publish（管理密码 + 发布日期 / 生效日期）
   │        ├── status=ACTIVE
   │        └── 当前版本 → PDF → sys_archive_record（object_id = 文件 id，version_no = 版本号）
   ├── 作废 obsolete（管理密码 + 原因）→ status=OBSOLETE（数据保留）
   └── 删除 delete（管理密码）→ 物理清理 doc_version + 磁盘文件
```

### 9.2 数据表

| 表 | 关键字段 | 说明 |
| --- | --- | --- |
| `doc_file` | `file_no`（`ZY-2026-001`，唯一键）、`name`、`category`（`GUIDE`/`RULE`/`EMERGENCY`）、`apply_post`、`version_no`、`publish_date`、`effective_date`、`author`、`reviewer`、`status`、`ver_path`、`ver_name`、`ver_size`、`remark` | 文件台账 + 当前版本冗余字段 |
| `doc_version` | `file_id`、`version_no`、`file_name`、`file_path`、`file_size`、`md5`、`change_note`、`uploaded_by`、`uploaded_at` | 版本历史，`uk_doc_version_no(file_id, version_no)` |

索引：`uk_doc_file_no`、`idx_doc_file_category`、`idx_doc_file_status`、`idx_doc_file_post`、`uk_doc_version_no`、`idx_doc_version_file`。

**编码实现注意（本模块新踩的坑）**：

1. **`CURRENT_PATH` 是 H2 2.x 保留字**（SQL 标准函数）。最初列名用 `current_path`，H2 在建表阶段直接语法错误，导致 `schema-h2.sql` 整体中断、后续建表全部没执行；因 `spring.sql.init.continue-on-error=true`，启动不报错，只在访问时抛 `Table "doc_file" not found`。已改为 `ver_path` / `ver_name` / `ver_size`。
2. **自定义 `@Select` 必须把用到的列都列出来**：`selectMatch` 起初漏了 `status`，实体字段为 `null`，`toVos` 兜底成 `DRAFT`，于是「匹配接口只返回已发布」的断言失败——这类字段静默为 null 的坑与第 12 章第 6 条同源。
3. **注解属性要编译期常量**：`DocConstants.MODULE = ModuleCode.DOC.getCode()` 不能用于 `@RequirePermission(module = ...)`，必须写字符串字面量 `"doc"`（与枚举值保持一致即可）。
4. 三个 Controller 显式命名 `docFileController` / `docMetaController` / `docDashboardController`。
5. Office 预览缓存键用 `doc_version.md5`；若为空再退回「相对路径的 MD5」。

### 9.3 基础字典（`GET /api/doc/meta`）

| 键 | 取值 |
| --- | --- |
| `categories` | `GUIDE` 作业指导书 / `RULE` 操作规程 / `EMERGENCY` 应急预案 |
| `statuses` | `DRAFT` 待发布 / `ACTIVE` 已发布 / `OBSOLETE` 已作废 |
| `defaults` | `category = GUIDE`、`status = DRAFT` |
| `fileNoRule` | 静态提示语「留空自动生成（ZY-年-三位序号）」，**不是**真实编号 |
| `archiveLabel` | `作业文件`（归档前缀，发布弹窗用它拼示例名） |
| `maxUploadMb` | `50`（与 `spring.servlet.multipart.max-file-size` 一致） |
| `previewHint` | 预览能力说明文案 |

### 9.4 台账

- **新增**：`POST /api/doc/files`（管理密码 + `doc:manage`）。`fileNo` 留空自动生成；类别必须合法；名称必填。
- **编号唯一**：`countByNo(no, excludeId)` 不过滤 `deleted`，占用即冲突（`1009`）。
- **修改**：只能改编号 / 名称 / 类别 / 适用岗位 / 编制人 / 审核人 / 备注；**状态不经由该接口改**（发布、作废各有专用接口）。
- **列表筛选**：`keyword`（编号/名称/岗位/编制人）、`category`、`status`（**不传时排除 `OBSOLETE`**）、`applyPost`、`missingFile=true`（`version_no` 为空或 0）、`effectiveFrom/To`。
- **排序**：`ACTIVE` → `DRAFT` → `OBSOLETE`，同状态按生效日期新→旧，`NULL` 用 `CASE` 压到最后。
- **导出**：`GET /api/doc/files/export`（`doc:export`），13 列（序号/编号/名称/类别/岗位/版本/状态/发布/生效/编制/审核/当前文件/备注）。
- **概览**：`GET /api/doc/dashboard` 返回 `total`/`active`/`draft`/`obsolete`/`missingFile`/`recentPublished`（近 30 天发布）/`byCategory`。

### 9.5 版本管理

- **上传**：`POST /api/doc/files/{id}/versions`（管理密码 + `doc:manage`，multipart `file` + `changeNote`）。`version_no = max(version_no) + 1` 并回写台账；`uploaded_by` 取当前登录人；`change_note` 可空。
- **列表**：`GET /api/doc/files/{id}/versions`，按版本号倒序，返回 `current`（是否当前版本）与 `previewable`（pdf / 图片 / 可转 PDF 的 Office）。
- **下载**：`GET /api/doc/files/{id}/versions/{vid}/file`，附件名用原始文件名（UTF-8 编码）。
- **限制**：作废文件不能再上传（`1009`）；删除整份文件时版本行物理清理。

### 9.6 发布与归档

- `POST /api/doc/files/{id}/publish`（管理密码 + `doc:manage`），入参 `publishDate` / `effectiveDate` / `note`。
- 校验：必须先有版本（否则 `1001`）；作废文件不能发布（`1009`）；`effectiveDate` 不能早于 `publishDate`（`1001`）。
- 归档：当前版本是 PDF 直接读字节；Office 先 `FileStorageService.previewPdf` 转 PDF（失败退原文件与原扩展名）；其余格式按原扩展名归档。`object_id` = 文件 id（不是导出序号），`version_no` = 发布版本号，`trigger_type = publish`。
- 返回：`status`/`statusLabel`/`versionNo`/`versionLabel`/`publishDate`/`effectiveDate`/`archived`/`message`。

### 9.7 作废

- `POST /api/doc/files/{id}/obsolete`（管理密码 + `doc:manage`），原因必填（`1001`），重复作废 `1009`。
- 效果：`status=OBSOLETE`，备注追加「作废原因：…」（超长截尾）。数据、版本、归档全部保留。

### 9.8 预览与下载

| 场景 | 行为 |
| --- | --- |
| PDF | 内联返回 `application/pdf` |
| 图片（png/jpg/jpeg/gif/webp/bmp） | 内联返回对应 `image/*` |
| Office（doc/docx/xls/xlsx/ppt/pptx/wps/et/dps） | `soffice` 转 PDF 后内联；转换不可用返回 **204**，前端提示「请下载查看」 |
| 其它格式 | 返回 **415**，前端同样提示下载 |

前端统一走 `responseType: 'blob'` 拿 objectURL，弹窗内 iframe（PDF）或 img（图片）展示，关闭时 `revokeObjectURL`。

### 9.9 与维保的联动（预留）

`GET /api/doc/match?category=GUIDE&post=制冷&limit=10`：只返回 `ACTIVE`，岗位为空或包含 `post` 即命中，按生效日期倒序。维保侧「作业详情/矩阵」后续接入时带类别与岗位直接跳转，当前维保页面未接。

### 9.10 接口清单（全部已实现）

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| GET | `/api/doc/meta` | `doc:view` | 字典 |
| GET | `/api/doc/dashboard` | `doc:view` | 概览 |
| GET | `/api/doc/files` | `doc:view` | 台账分页（默认不含作废） |
| GET | `/api/doc/files/export` | `doc:export` | 导出台账 |
| GET | `/api/doc/files/{id}` | `doc:view` | 详情 |
| POST | `/api/doc/files` | `doc:manage` + 管理密码 | 新建 |
| PUT | `/api/doc/files/{id}` | `doc:manage` + 管理密码 | 修改 |
| DELETE | `/api/doc/files/{id}` | `doc:manage` + 管理密码 | 删除（级联版本与文件） |
| GET | `/api/doc/files/{id}/versions` | `doc:view` | 版本列表 |
| POST | `/api/doc/files/{id}/versions` | `doc:manage` + 管理密码 | 上传新版本 |
| GET | `/api/doc/files/{id}/versions/{vid}/file` | `doc:view` | 下载版本 |
| GET | `/api/doc/files/{id}/versions/{vid}/preview` | `doc:view` | 在线预览 |
| POST | `/api/doc/files/{id}/publish` | `doc:manage` + 管理密码 | 发布 + 归档 |
| POST | `/api/doc/files/{id}/obsolete` | `doc:manage` + 管理密码 | 作废 |
| GET | `/api/doc/match` | `doc:view` | 维保联动匹配（预留） |

写操作全部带 `@AuditLog`（`create`/`update`/`delete`/`version_upload`/`publish`/`obsolete`/`export`）。

### 9.11 页面清单与交互

| 路由 | 页面 | 要点 |
| --- | --- | --- |
| `/doc/list` | 作业文件台账 | 5 张统计卡（总数/已发布/待发布/缺文件/已作废）、筛选栏、表格（编号/名称+当前文件/类别/岗位/版本+版本数/状态/发布与生效/编制审核/操作） |
| — | 新增·编辑弹窗 | 编号（留空自动生成）、类别、名称、适用岗位、编制人、审核人、备注 |
| — | 版本抽屉（760px） | 头部台账摘要 + 拖拽上传新版本（含变更说明）+ 版本表格（版本/文件/当前/变更说明/上传人时间/预览·下载） |
| — | 发布弹窗 | 发布日期、生效日期、发布说明；底部给出归档命名示例 |
| — | 作废 | `ElMessageBox.prompt` 原因必填 |
| — | 预览弹窗（960px） | PDF iframe / 图片 img / 不支持时文字提示 |

侧边菜单「作业文件 → 作业文件台账」（`doc:view`），门户「业务模块」卡片同步启用。

### 9.12 验收要点

1. 同一文件多版本可追溯：`version_no` 连续递增，版本列表按版本号倒序，`current` 唯一。
2. 当前版本唯一：台账 `version_no` 与版本表最大号一致，`ver_name`/`ver_size` 同步。
3. 作废后不出现在默认列表，按 `status=OBSOLETE` 可查；作废文件不能上传、不能发布。
4. 归档命名含编号、名称、版本号与日期：`作业文件_ZY-2026-001_<名称>_V2_20261130_01.pdf`；`object_id` 挂文件 id。
5. 上传新版后状态回到 `DRAFT`，必须重新发布才产生新归档。
6. 预览：PDF/图片 200 内联；Office 转 PDF 成功则 200，失败 204；其它 415。
7. 回归：`node deploy/dev/smoke-doc.mjs`，**79 项断言**，连跑两轮全绿（含管理密码 `1002` → 校验 → 重放）。


---

## 10. 系统管理（已实现基础）

| 功能 | 现状 |
| --- | --- |
| 用户与权限 | 用户增删改、重置密码、角色分配、角色权限矩阵（module × action） |
| 审计日志 | 按模块/动作/操作人/时间查询，展示前后快照（密码字段脱敏），无删除入口 |
| 版本归档 | 归档台账查询、下载；展示模块、对象类型、版本、大小、触发方式 |
| 任务日志 | 定时任务执行记录（成功/跳过/失败 + 原因 + 耗时） |
| 备份与恢复 | **未实现**：`sys_backup_config` / `sys_backup_record` / `sys_maintenance_mode` 表已建，调度与恢复流程待开发（P7） |
| 回收站 | **未实现**：软删除已生效，缺「已删除列表 + 恢复 + 30 天清理」 |

---

## 11. 数据模型对照（维保部分：原设计 → 现实现）

| 原设计 | 现实现 | 说明 |
| --- | --- | --- |
| `mnt_annual_plan`（年度计划，含 equipment_name/location/frequency_type） | `mnt_item`（维保项目库） | 项目库持有周期 + 起始月 + 基准日，不再有 draft/published/closed 状态机；「要不要做」由 `active` 表达 |
| `mnt_monthly_task`（月度任务，plan_month 唯一） | `mnt_work`（一次作业一条，唯一键 `year+item_id+month+seq`） | 半月同月 2 次必须靠 `seq` 区分，同时保留幂等 |
| `mnt_task_attachment` | `mnt_work_attach` | 增加 `kind`（照片/报告/其他）与 `md5` 去重 |
| `mnt_annual_plan.id` 被 `ctr_plan_rel` 引用 | 改为引用 `mnt_item.id` | 合同模块落地时按此调整 |
| 周期：按天/周/月/季/半年/年/一次性 | 半月/月度/季度/半年/年度 | 物业维保实际只到半月粒度；一次性由「停用项目」表达 |

培训模块（`trn_`）落地时同样做了调整：原设计只有 `trn_annual_plan` + `trn_record`（签到表、照片存路径字段），改为 `trn_plan` + `trn_record` + `trn_attach` 三张表，材料统一进附件表，详见 5.2。

排班模块（`sch_`）落地时对原设计改了五处：① 需求人数由「班次固定人数」升级为独立表 `sch_demand`（岗位 × 班次 × 星期），见 8.2；② `sch_post` 增加 `rule_type` / `cycle_work` / `cycle_rest` / `month_rest` / `rest_weekdays` 承载岗位休息规则；③ `sch_schedule` 增加 `substitute_for` / `is_substitute`，替岗行的 `post_id` 记被顶岗位；④ `sch_schedule` / `sch_demand` / `sch_post` / `sch_shift` 的删除全部走**物理删除**（逻辑删除会撞唯一键或名称唯一索引）；⑤ 请假日期仍是文本字段，不建子表，且请假只标缺口、由人工替岗后重算。详见 8.1、8.2、8.6。

其余模块（`ctr_` / `prj_` / `doc_`）表结构保持不变，公共字段（`id`、`created_*`、`updated_*`、`deleted`、`version`）与现框架一致。

---

## 12. 新增模块的开发约定（照此接入即可）

1. **后端**：新建 `pm-module-{module}`（`pom.xml` + 包结构同上），在父 `pom.xml` 的 `<modules>` 与 `pm-boot/pom.xml` 的依赖中放开注释；包名 `com.company.pm.{module}`。
2. **枚举与字典**：模块内建 `XxxConstants`，并提供 `GET /api/{module}/meta` 返回中文标签，前端统一从 meta 取，不在前端硬编码中文。
3. **表**：`sql/01-schema-mysql.sql` 与 `pm-boot/src/main/resources/db/schema-h2.sql` 同步新增；表名带前缀；公共字段齐全。
4. **权限**：`DataSeeder` 里为 ENGINEER / OPERATOR 追加 `{module}: view/manage/import/export` 种子。
5. **Controller Bean 名必须显式指定**：`@RestController("{前缀}XxxController")`，例如 `@RestController("trnMetaController")`。Spring 默认 Bean 名取类简名首字母小写，两个模块都写 `MetaController` / `DashboardController` 会在**启动时**抛 `ConflictingBeanDefinitionException`，编译期完全看不出来（培训模块踩过，已修）。
6. **自定义 `@Select` 的列别名一律用下划线**（`AS plan_id`，不能写 `AS planId`）：H2 的 `DATABASE_TO_LOWER=TRUE` 会把驼峰别名降成全小写，与 `mapUnderscoreToCamelCase` 不匹配，字段静默为 `null`，不报任何错。
7. **前端**：`src/api/{module}.js`、`src/views/{module}/`、路由（`meta.title` + `meta.module` + `meta.action`）、侧边菜单；把占位卡片换成真实入口（`views/portal` 的 `plannedModules`）。
8. **审计与归档**：写接口全部 `@AuditLog`；有归档需求的按 `ArchiveService` 调用，`objectType` 用「表名」风格（如 `mnt_item`）。
9. **错误码**：按段使用，模块内 `BizException.param/notFound` 即可，不新增全局码。
10. **测试**：接口回归（含管理密码 1002 → 验证 → 重放）、导入真实表格样本、1366 宽度下的列表/表单检查。
11. **部署**：新模块**不得新增对外端口或独立进程**，静态资源并进同一个 `dist`，后端仍是同一个 jar；新增的定时任务必须走 `JobLogService.tryLock` 防重入（WSL 单机不允许并行重跑）。数据目录如需新增，只能建在 `/data/` 下并授权给 `pm` 用户。

---

## 13. 全系统验收清单

| # | 条目 | 状态 |
| --- | --- | --- |
| 1 | 六模块 Controller 前缀正确，模块间无跨表写 | 维保 / 培训 / 排班 / 合同 / 工程施工 / 作业文件 / 系统 全部通过 |
| 2 | 所有写操作有 `@AuditLog`，审计表无删除接口 | 通过 |
| 3 | 管理接口有 `@RequireManagePassword`，30 分钟 / 5 次锁定 | 通过 |
| 4 | 导入部分成功 / 预览冲突识别 / 模板下载 | 通过（维保两步式含冲突预览；培训一次落库带行号明细） |
| 5 | 排程幂等、重排不产生重复作业、不补历史 | 通过 |
| 6 | 归档命名正确、流水号并发不重号 | 维保 / 培训 / 合同 / 工程施工 / 作业文件通过（作业文件：`作业文件_<编号>_<名称>_V<n>_<日期>_<流水>.pdf`） |
| 7 | 备份文件夹命名、双条件清理 | 未实现 |
| 8 | 一键恢复有维护模式、恢复前快照、失败回滚 | 未实现 |
| 9 | Office 附件可转 PDF 预览，失败有提示 | 通过（soffice 已装，含中文字体） |
| 10 | 软删除可回收站恢复（30 天） | 未实现 |
| 11 | 排班需求矩阵 / 休息规则 / 请假缺口 / 人工替岗 / 版本回滚 / 运行岗轮转 | 通过（108 项接口断言，含轮转 A/B，见 8.11） |
| 12 | 门户按权限渲染，待办可跳转 | 六个业务模块入口均可跳转（含作业文件 `/doc/list`） |
| 13 | 无移动端适配，1366×768 可用 | 通过 |
| 14 | 部署脚本、启停脚本、开机初始化、备份恢复手册 | 部署与开机初始化已有（`deploy/`）；备份恢复手册待补 |
| 15 | 局域网内其他 PC 用 `http://<机器名>/` 可访问 | 需 portproxy 生效，`check-env.ps1` 会自检 |
| 16 | 宿主重启后无需人工干预即恢复服务 | 依赖自动登录 + 登录触发计划任务（WSL2 固有限制） |
| 17 | WSL 虚拟磁盘不无限膨胀 | 每周压缩任务已注册，增长 ≥2 GB 才执行 |
| 18 | 后端进程只监听 WSL 内回环，对外仅 80 | 通过 |
| 19 | 合同状态/到期口径唯一：台账、门户、维保概览三处一致 | 通过（101 项接口断言，见 6.11；维保概览 `itemExpiring` 已与台账 90 天档对齐） |
| 20 | 合同编号不可复用、终止不可逆、一个项目同期仅一份有效合同 | 通过（见 6.11 第 1/5/6 条） |
| 21 | 工程施工进度只能递增、回退需管理密码并留痕、100% 自动结项 | 通过（108 项接口断言，见 7.11） |
| 22 | 每次进度提交都生成归档且版本号连续、归档可按工程回看 | 通过（见 7.6 / 7.11 第 6 条） |
| 23 | 作业文件多版本可追溯、当前版本唯一、作废不进默认列表、归档含版本号 | 通过（79 项接口断言，见 9.12） |
