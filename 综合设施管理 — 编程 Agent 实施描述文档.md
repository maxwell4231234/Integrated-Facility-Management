# 综合设施管理（IFM）— 编程 Agent 实施描述文档

> 本文档面向编程 Agent（或开发团队），基于《需求规格说明书 v1.3》与《系统架构建议》，提供可直接执行的实施描述：技术栈锁定、工程结构、数据模型、接口规范、关键实现逻辑、任务拆分与验收标准。**目标是让 Agent 按本文档即可搭建出可运行的 v1.3 系统骨架并逐模块交付。**

---

## 1. 项目总览

| 项目     | 内容                                                                   |
| -------- | ---------------------------------------------------------------------- |
| 系统名称 | 综合设施管理（Integrated Facility Management，简称 IFM） |
| 部署环境 | Windows 宿主机 + WSL2(Ubuntu) + Nginx + MySQL 8.x                      |
| 访问方式 | 局域网内 PC 浏览器（Chrome/Edge），不做移动端适配                      |
| 用户规模 | ≤50 人同时在线                                                         |
| 架构     | 单体模块化（Spring Boot 单应用 + 六模块包隔离 + 统一数据库）           |
| 前端     | Vue 3 + Vite + Element Plus + Pinia + Vue Router                       |
| 后端     | Java 17 + Spring Boot 3.x + MyBatis-Plus + Spring Security + EasyExcel |
| 数据库   | MySQL 8.x（统一库，表前缀分模块）                                      |
| 预览转换 | LibreOffice headless 转 PDF                                            |
| 调度     | Spring `@Scheduled` + 数据库任务锁                                     |

---

## 2. 强制约束（Agent 必须遵守）

1. **单一数据库**：不得拆库拆实例；表名必须按模块前缀（`mnt_`/`trn_`/`ctr_`/`prj_`/`sch_`/`doc_`/`sys_`）。
2. **模块隔离**：Controller 路径前缀固定 `/api/{module}`；模块间禁止直接写对方表，跨模块读通过 Service 接口或只读 Mapper。
3. **全局管理密码**：全系统一套，与登录密码分离；管理操作统一经 `@RequireManagePassword` 注解 + 拦截器校验，会话内 30 分钟有效，错误 5 次全局锁定 10 分钟。
4. **审计全覆盖**：所有写操作必须落审计日志，日志只增不删。
5. **停机不补执行**：月度计划生成、整站备份均不得补跑历史；开机初始化只处理当前及未来。
6. **归档命名**：`模块名称_文件名称_YYYYMMDD_2位流水号.扩展名`，流水号并发安全，跨日重置。
7. **备份命名**：`站点备份YYYYMMDD_01`，同日从 `_01` 起递增，跨日重置；保留 30 天/30 份双条件先到先清理。
8. **软删除**：台账类数据统一软删除 + 回收站（30 天可恢复）。
9. **导入部分成功**：有效行入库、失败行不入库、错误明细可导出到“行号+字段+原因”。
10. **不做移动端**：界面按 PC 1920×1080，最小 1366×768。

---

## 3. 工程结构

### 3.1 后端（Maven 多模块）

```
pm-server/                          # 父 POM
├── pm-common/                      # 公共：响应体、异常、审计、附件、导出、密码、调度、工具
├── pm-system/                      # 用户/角色/权限/字典/审计/归档台账/备份配置
├── pm-module-maintenance/          # 维保管理 mnt_
├── pm-module-training/             # 培训管理 trn_
├── pm-module-contract/             # 合同管理 ctr_
├── pm-module-project/              # 工程施工 prj_
├── pm-module-schedule/             # 排班管理 sch_
├── pm-module-doc/                  # 作业指导文件 doc_
└── pm-boot/                        # 启动模块，聚合所有模块，打包可执行 jar
```

**包结构（每个模块内）**：

```
com.company.pm.{module}/
├── controller/     # REST 接口，路径 /api/{module}/...
├── service/        # 业务逻辑
├── service/impl/
├── mapper/         # MyBatis-Plus Mapper
├── entity/         # 数据库实体
├── dto/            # 入参/出参
├── convert/        # 对象转换
└── job/            # 该模块定时任务（如有）
```

### 3.2 前端（Vue 3）

```
pm-web/
├── src/
│   ├── api/                 # 按模块拆：maintenance.js / training.js / ...
│   ├── router/              # 路由，按模块分组，守卫校验权限
│   ├── store/               # Pinia：user / permission / dict / manageAuth
│   ├── layout/              # 门户布局、侧边栏、待办中心
│   ├── views/
│   │   ├── portal/          # 总门户
│   │   ├── maintenance/     # 维保管理页面
│   │   ├── training/
│   │   ├── contract/
│   │   ├── project/
│   │   ├── schedule/
│   │   ├── doc/
│   │   └── system/          # 用户/角色/备份/归档/审计
│   ├── components/          # 公共：导入弹窗、导出按钮、附件上传、PDF预览、版本对比
│   └── utils/               # request 封装、下载、日期
└── vite.config.js           # 开发代理 /api → localhost:8080
```

---

## 4. 数据库设计（核心表清单 + 关键字段）

> Agent 需按此建表；公共字段统一：`id`(bigint PK)、`created_by`、`created_at`、`updated_by`、`updated_at`、`deleted`(tinyint 软删)、`version`(乐观锁)。

### 4.1 系统表 `sys_`

| 表                     | 关键字段                                                                                              |
| ---------------------- | ----------------------------------------------------------------------------------------------------- |
| `sys_user`             | username, password_hash, real_name, status, must_change_pwd                                           |
| `sys_role`             | code, name                                                                                            |
| `sys_user_role`        | user_id, role_id                                                                                      |
| `sys_permission`       | role_id, module_code, action(view/manage/import/export/audit)                                         |
| `sys_dict`             | dict_type, dict_code, dict_label, sort                                                                |
| `sys_audit_log`        | user_id, module, action, target_id, before_json, after_json, ip, created_at                           |
| `sys_manage_pwd`       | password_hash, fail_count, lock_until                                                                 |
| `sys_archive_record`   | module, object_type, object_id, version_no, file_name, file_path, md5, size, trigger_type, created_at |
| `sys_backup_config`    | cycle_type, cycle_value, run_time, keep_days, keep_count                                              |
| `sys_backup_record`    | folder_name, status, size, duration, manifest_path, permanent, created_at                             |
| `sys_job_log`          | job_name, trigger_type, status, message, started_at, finished_at                                      |
| `sys_maintenance_mode` | enabled, reason, started_at                                                                           |

### 4.2 维保 `mnt_`

| 表                    | 关键字段                                                                                                                                                                        |
| --------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `mnt_annual_plan`     | plan_no(唯一), year, equipment_name, location, category, content, frequency_type, frequency_value, owner_post, owner_user, start_date, end_date, status(draft/published/closed) |
| `mnt_monthly_task`    | task_no, annual_plan_id, plan_month, plan_date, owner_user, status(pending/doing/done/overdue/cancelled), finish_time, finish_user, finish_note                                 |
| `mnt_task_attachment` | task_id, file_name, file_path, file_type, size                                                                                                                                  |

### 4.3 培训 `trn_`

| 表                | 关键字段                                                                                       |
| ----------------- | ---------------------------------------------------------------------------------------------- |
| `trn_annual_plan` | plan_no, year, topic, content, trainer, target, plan_month, hours, form, material_path, status |
| `trn_record`      | plan_id, actual_date, attendee_json, sign_path, photo_paths, summary                           |

### 4.4 合同 `ctr_`

| 表             | 关键字段                                                                                                                                                            |
| -------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `ctr_contract` | contract_no(唯一), name, party_b, type, sign_date, effective_start, effective_end, amount, pay_method, contact, phone, file_path, status(active/expired/terminated) |
| `ctr_plan_rel` | contract_id, annual_plan_id, created_by, created_at                                                                                                                 |

### 4.5 工程 `prj_`

| 表             | 关键字段                                                                                                              |
| -------------- | --------------------------------------------------------------------------------------------------------------------- |
| `prj_project`  | project_no(唯一), name, type, contractor, owner, amount, start_date, plan_end_date, actual_end_date, progress, status |
| `prj_progress` | project_id, report_date, progress, note, photo_paths, submitted_by                                                    |
| `prj_archive`  | project_id, category, file_name, file_path, required_flag                                                             |

### 4.6 排班 `sch_`

| 表             | 关键字段                                                     |
| -------------- | ------------------------------------------------------------ |
| `sch_post`     | name, required_count, schedulable                            |
| `sch_staff`    | name, post_id, available_time, skills, leave_dates           |
| `sch_shift`    | name, start_time, end_time, required_count                   |
| `sch_schedule` | month, staff_id, day, shift_id, status(work/rest)            |
| `sch_version`  | month, version_no, snapshot_json, change_summary, created_by |

### 4.7 作业文件 `doc_`

| 表            | 关键字段                                                                                                                                     |
| ------------- | -------------------------------------------------------------------------------------------------------------------------------------------- |
| `doc_file`    | file_no(唯一), name, category, apply_post, version_no, publish_date, effective_date, author, reviewer, status(active/obsolete), current_path |
| `doc_version` | file_id, version_no, file_path, uploaded_by, created_at                                                                                      |

**约束**：业务编号唯一索引；外键/逻辑外键；`deleted=0` 默认查询条件。

---

## 5. API 规范

### 5.1 统一响应体

```json
{ "code": 0, "message": "ok", "data": {...} }
```

- `code`：0 成功；非 0 业务错误码（模块内定义，见 5.4）。
- 分页：`data = { list, total, page, size }`。

### 5.2 接口前缀

| 模块     | 前缀               |
| -------- | ------------------ |
| 维保     | `/api/maintenance` |
| 培训     | `/api/training`    |
| 合同     | `/api/contract`    |
| 工程     | `/api/project`     |
| 排班     | `/api/schedule`    |
| 作业文件 | `/api/doc`         |
| 系统     | `/api/system`      |

### 5.3 通用接口约定（每模块均需实现）

| 方法   | 路径                           | 说明                         |
| ------ | ------------------------------ | ---------------------------- |
| GET    | `/{resource}`                  | 分页查询（多条件）           |
| GET    | `/{resource}/{id}`             | 详情                         |
| POST   | `/{resource}`                  | 新增（需管理密码）           |
| PUT    | `/{resource}/{id}`             | 修改（需管理密码）           |
| DELETE | `/{resource}/{id}`             | 软删除（需管理密码）         |
| POST   | `/{resource}/import`           | 导入（需管理密码，部分成功） |
| GET    | `/{resource}/export`           | 导出（记录审计）             |
| GET    | `/{resource}/template`         | 导入模板下载（带版本号）     |
| POST   | `/{resource}/{id}/attachments` | 附件上传                     |
| GET    | `/attachments/{id}/preview`    | 转 PDF 预览                  |
| GET    | `/attachments/{id}/download`   | 下载                         |

### 5.4 错误码约定

- `1xxx` 通用（参数、未登录、无权限、管理密码错误/锁定）
- `2xxx` 维保、`3xxx` 培训、`4xxx` 合同、`5xxx` 工程、`6xxx` 排班、`7xxx` 文件、`8xxx` 系统
- 导入失败返回 `{ successCount, failCount, failRows:[{row, field, reason}] }`

### 5.5 管理密码验证接口

```
POST /api/system/manage-auth/verify   { password }
→ { code:0, data:{ expireAt } }        成功，会话内 30 分钟有效
→ 错误码 1003 密码错误（累计 5 次锁定 10 分钟，返回 lockUntil）
```

---

## 6. 关键实现逻辑（Agent 必须按此实现）

### 6.1 全局管理密码拦截器

- 注解 `@RequireManagePassword` 标注在管理类接口上。
- 拦截器检查 session/Redis 中的 `manageAuthExpireAt > now`，未通过则返回 `1002 需管理密码验证`。
- 验证接口校验密码哈希，失败计数存库，达 5 次写 `lock_until = now+10min`；锁定期间直接拒绝。
- 每次验证成功/失败写审计日志。

### 6.2 审计 AOP

- 注解 `@AuditLog(module, action)`，切面记录：操作人、模块、动作、目标ID、before/after JSON（实体快照）、IP、时间。
- 审计表只插入，不提供删除接口。

### 6.3 导入（部分成功）

1. 下载模板（带模板版本号与示例行）。
2. 上传 xlsx → EasyExcel 逐行读取。
3. 每行校验：必填、格式、唯一键查重（数据库 + 本批次内）、外键存在。
4. 有效行收集后批量插入（单事务）；失败行收集 `{row, field, reason}`。
5. 返回成功数/失败数/失败明细，前端可导出失败明细。
6. 整个导入操作记审计。

### 6.4 月度计划自动生成

- 定时：每月 1 日 01:00 执行；开机初始化：应用启动后执行一次。
- 逻辑：查所有 `status=published` 且未关闭的年度计划 → 按频次计算本月应生成任务 → 以 `(annual_plan_id, plan_month)` 唯一约束幂等插入 → 跳过已存在。
- **不追溯历史月份**：只生成 `plan_month >= 当前月` 的未生成任务；手动补生成需管理密码并记审计。
- 异常行（计划已截止、责任人停用）记录跳过原因到 `sys_job_log`。
- 生成完成后由管理员“确认”，确认动作触发版本归档。

### 6.5 版本归档

- 触发点：年度计划发布/关闭、月度计划确认、培训计划发布、排班保存/确认、合同生效/变更/终止、工程进度提交。
- 流程：生成导出文件（EasyExcel/PDF）→ 计算文件名（模块+文件名称+YYYYMMDD+流水号）→ 流水号用 `sys_archive_seq` 表 `SELECT ... FOR UPDATE` 或唯一索引重试保证并发安全 → 写入 `ARCHIVE_ROOT/模块/` → 写 `sys_archive_record`（含 MD5）。
- 归档失败：写 `sys_job_log` 并在门户待办告警，支持手动重试（新流水号）。

### 6.6 整站备份

- 调度器按 `sys_backup_config` 执行（默认每日 02:00）。
- 流程：`mysqldump` 全量导出 → 复制 attachments/archive → 收集 config（脱敏）→ 生成 `manifest.json`（大小/MD5/版本）→ 校验 → 写 `sys_backup_record`。
- 文件夹：`BACKUP_ROOT/站点备份YYYYMMDD_01/`，同日从 `_01` 递增。
- 保留：按 `keep_days`/`keep_count` 双条件清理最旧（`permanent=1` 跳过），清理记日志。
- 停机不补：启动时只检查下一次计划时间，不补跑。

### 6.7 一键恢复

1. 管理员选择备份 → 二次确认 + 管理密码。
2. 开启维护模式（`sys_maintenance_mode.enabled=1`），全局拦截器对写请求返回维护提示。
3. 校验 manifest 完整性与 MD5。
4. 生成“恢复前快照”备份到临时目录。
5. 恢复数据库（导入 dump）、附件、归档、配置。
6. 校验 → 关闭维护模式 → 写恢复报告 + 审计。
7. 任一步失败：从恢复前快照回滚，保持维护模式并告警，不允许半恢复对外服务。

### 6.8 在线预览转 PDF

- 上传后异步或首次预览时调用 LibreOffice headless：`soffice --headless --convert-to pdf`。
- 转换结果按附件 MD5 缓存到 `preview_cache/`。
- 失败返回“暂不支持预览，请下载查看”，记日志。

### 6.9 排班生成与版本

- 输入：月份、岗位/人员/班次、约束开关。
- 算法：按日按班次需求，贪心 + 回溯校验约束（每日最多 1 班、周休下限、连续上限、请假不排、人数满足）；冲突输出缺人明细。
- 保存即生成 `sch_version` 快照；支持对比与回滚（回滚生成新版本）。
- 支持“复制上月”预填再调整。

---

## 7. 前端实现要点

1. **门户**：六模块卡片（按权限显隐）+ 待办中心（六类提醒计数，点击跳转）+ 最近访问。
2. **统一组件**：`ImportDialog`（模板下载/上传/结果/失败明细导出）、`ExportButton`、`AttachmentUpload`（拖拽/进度/重试）、`PdfPreview`、`VersionDiff`、`ManageAuthModal`（触发管理密码验证）。
3. **管理操作**：所有管理按钮点击先调 `manageAuth` 校验，未通过弹密码框，验证通过后再执行。
4. **列表**：多条件筛选 + 保存“我的视图” + 列显隐 + 批量操作 + 软删除回收站入口。
5. **表单**：长表单草稿暂存（localStorage + 离开提示）。
6. **路由守卫**：按 `permission` 校验 view/manage，无权限置灰或隐藏。

---

## 8. 任务拆分与交付顺序（Agent 执行计划）

| 阶段 | 任务                                                                       | 交付物                  | 验收                                     |
| ---- | -------------------------------------------------------------------------- | ----------------------- | ---------------------------------------- |
| P0   | 骨架：父 POM、common、system、boot、前端脚手架、Nginx 配置、MySQL 建库脚本 | 可启动空系统            | 登录、字典、审计、管理密码可用           |
| P1   | 公共能力：附件上传/预览、导入导出组件、审计 AOP、软删除回收站、待办中心    | 公共组件                | 上传预览、导入部分成功、审计落库         |
| P2   | 维保管理（贯通样板）：年度计划→月度生成→完成跟踪→附件→归档                 | `pm-module-maintenance` | 定时生成幂等、开机不补、归档命名正确     |
| P3   | 培训管理、合同管理（含计划关联）                                           | 两模块                  | 发布归档、合同到期提醒、终止归档         |
| P4   | 作业文件管理（版本+预览）                                                  | 一模块                  | 转 PDF、版本上传、作废归档               |
| P5   | 工程施工（台账+资料+进度版本）                                             | 一模块                  | 每次提交生成版本归档                     |
| P6   | 排班管理（约束+版本历史+归档）                                             | 一模块                  | 约束校验、冲突提示、回滚                 |
| P7   | 备份与一键恢复                                                             | 系统备份页              | 文件夹命名、保留策略、维护模式、失败回滚 |
| P8   | 联调、恢复演练、验收清单逐项核对                                           | 验收报告                | 第 10 章 14 条验收全通过                 |

---

## 9. 目录与配置约定

```yaml
# application.yml 关键配置
app:
  archive-root: /data/archive
  backup-root: /data/backup
  attachment-root: /data/attachments
  preview-cache: /data/preview_cache
  manage-password:
    session-minutes: 30
    max-fail: 5
    lock-minutes: 10
  backup:
    default-cycle: daily
    default-run-time: "02:00"
    keep-days: 30
    keep-count: 30
```

Nginx 关键片段：

```nginx
server {
  listen 80;
  root /var/www/portal;
  location / { try_files $uri $uri/ /index.html; }
  location /api/ { proxy_pass http://127.0.0.1:8080; client_max_body_size 50m; }
}
```

WSL 挂载：`/data/attachments`、`/data/archive`、`/data/backup` 必须映射到 Windows 宿主机目录（如 `D:\pm-data\...`），便于人工异地备份。

---

## 10. Agent 自检清单（交付前必须逐项确认）

1. 六模块 Controller 前缀正确，模块间无跨表写。
2. 所有写操作有 `@AuditLog`，审计表无删除接口。
3. 管理接口有 `@RequireManagePassword`，30 分钟会话、5 次锁定生效。
4. 导入部分成功、失败明细可导出、模板带版本号。
5. 月度生成幂等、开机不补历史、跳过原因落日志。
6. 六类对象归档命名符合规则，流水号并发不重号。
7. 备份文件夹 `站点备份YYYYMMDD_01`，同日递增、跨日重置、30 天/30 份双条件清理。
8. 一键恢复有维护模式、恢复前快照、失败回滚。
9. Office 附件可转 PDF 预览，失败有提示。
10. 软删除可回收站恢复（30 天）。
11. 排班约束校验与冲突提示、版本对比回滚可用。
12. 前端门户按权限渲染，待办中心六类提醒可跳转。
13. 无移动端适配，1366×768 可用。
14. 部署脚本、启动/停止脚本、开机初始化脚本、备份恢复手册齐全。

---

**给 Agent 的执行提示**：按第 8 章顺序推进，每阶段完成后对照第 10 章对应条目自检并输出简短交付说明（已完成项、已知问题、下一步）。遇到需求歧义以《需求规格说明书 v1.3》为准，本文档与 v1.3 冲突时以 v1.3 为准。
