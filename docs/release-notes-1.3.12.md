## 1.3.12 · 六模块优化（文件安全与归档审计、状态机门禁、排班一致性、并发与数据范围、查询导入前端、全量冒烟）

按维保、点检模块的优化范式，对**培训管理、排班管理、工程施工、任务管理、作业文件、合同管理**六个模块做了一轮「业务流程 + 代码本身」的优化，共 7 个阶段 54 项：
**文件安全与内容寻址、归档/审计与全局异常、状态机与业务门禁、排班数据安全与一致性、并发事务与数据范围、查询导入导出与前端、冒烟回归与上线**。

本版**无新增增量 SQL、无 DDL**（`sql/migrations.conf` 仍 12 个增量脚本，业务表保持 **77** 张），**无新增权限码**（仍 68 个，任务交付物复用 `task.deliverables:view/write`）。逐条清单与实测数字见 `docs/六模块-优化清单.md`，设计取舍与口径说明见 `docs/交付说明.md`「十一之十二、六模块优化（1.3.12）」。

### 1. 文件安全与内容寻址（S1）

| 能力 | 说明 |
| --- | --- |
| 业务侧不再物理删文件 | 工程 `delete/deleteDoc`、合同 `delete/deleteFile/uploadFile`、作业文件 `delete` 全部移除 `storageService.delete` 调用；删除只删索引行 / 逻辑删台账，物理文件交给 `FileGcService` 按引用计数 + 保护期回收 |
| 同内容共享互不误伤 | 附件按 MD5 内容寻址落盘，同内容多记录共享同一物理文件；删其中一份/同内容重传覆盖后，另一份仍可下载且字节一致（修复前会把共享文件一起删掉） |
| 任务 GC 引用补齐 | `FileRefMapper` 新增 `tskDeliverableFilePaths()`、`tskProgressPhotoPaths()`，`FileGcService.referencedPaths()` 汇总交付物/进度照片路径，任务在用附件不再被 GC 误收 |
| 子表逻辑删 | 工程资料/进度子表由物理删改为逻辑删（`deleted=1`），保留追溯 |

### 2. 归档、审计与全局异常（S2）

- **归档按对象可查、版本递增**：`ArchiveService.nextVersionNo(module, objectType, objectId)` 统一按 `(module, objectType, objectId)` 当前最大版本 +1；单对象归档 `objectId`=业务主键（合同/任务/工程/作业文件 id），导出归档 `objectId=0` 独立递增，后续单合同归档不再和导出混号。
- **归档失败可追**：工程/任务/合同/作业文件/培训归档失败写 `sys_job_log`（`REQUIRES_NEW`，失败不回滚业务，接口返回 `archived=null`）。
- **归档回滚清孤儿**：归档记录入库失败、或所在事务最终未提交（`afterCompletion` 非 COMMITTED）时自动删除已写出的归档文件，避免回滚后残留孤儿文件。
- **审计快照**：合同 create/update/terminate/uploadFile/deleteFile、任务 create/update/start/complete/cancel/reportProgress/rollbackProgress、工程资料上传/删除（`targetId=资料 id`）、作业文件 create/update/uploadVersion/publish/obsolete/delete 补齐 `AuditContext` 的 `targetId`/before/after 快照；失败动作记 `action[FAILED]`。
- **并发撞唯一键统一 1009**：`GlobalExceptionHandler` 将 `DuplicateKeyException` 统一映射 `1009「数据已存在或正在被修改，请刷新后重试」`，不再落到 `1999` 并回显 SQL/索引名。

### 3. 状态机与业务门禁（S3）

| 模块 | 口径 |
| --- | --- |
| 任务 | `reportProgress(100)` 与 `complete()` 共用「必备交付物（`required_flag=1`）全部 `ACCEPTED`」校验，未验收 `1009` 且**不写进度、不改状态**（可选项不阻断）；交付物 `PENDING/REJECTED` 可改删、`SUBMITTED/ACCEPTED` 冻结（先驳回）、删除交付物需管理密码；回退目标进度最高 99（到 100 必须走完成任务/上报 100），回退清空 `actual_end`；TODO 上报 0% 不启动、TODO 回退 >0 自动进 `DOING` 补 `actualStart`；取消原因必填，终态（完成/取消）冻结 |
| 工程施工 | 状态迁移统一 `assertTransition`（非法 1001）；`DONE/ACCEPTED` 终态不可逆，`DONE → ACCEPTED` 走独立验收接口 `POST /project/projects/{id}/accept`（仅 DONE 可验收）；`{ACCEPTED}` 不可回退；规划/招标/准备阶段不可直接 100%；进度调整 `adjustProgress` 需管理密码（`1002`）；进度上报/调整日期不晚于今天、不早于开工日 |
| 作业文件 | 仅 `DRAFT` 可编辑元数据；`ACTIVE` 改内容必须上传新版本（自动回 `DRAFT` 重新发布），`OBSOLETE` 只读；`publish` 需管理密码；无版本/生效日期早于发布日期 `1001` |
| 合同 | 已终止合同扫描件上传/删除/编辑/再审关联全部 `1009`；终止日期默认今天、不得晚于今天/早于生效日（`1001`）；`PUT` 不传 `itemIds` 但改编号/区间时仍重跑互斥校验并刷新维保项目反写；同一项目被多份不重叠合同关联时反写取最新一份 |
| 培训计划 | `DRAFT / PUBLISHED / CLOSED` 状态矩阵：`PUBLISHED` 锁定计划字段与月份、可加月度状态/录改记录/传删附件；`CLOSED` 全只读；`close` 仅 `PUBLISHED → CLOSED`，草稿直接关闭 `1009`；导入覆盖仅允许 `DRAFT`，已发布/已关闭计划记行级错误跳过 |
| 编号复用 | 任务、合同、作业文件编号**含已删除记录不可复用**（查重不过滤 `deleted`，命中 `1009` 并提示不可复用） |

### 4. 排班数据安全与一致性（S4）

- **清空先拍快照**：`resetMonth` 先把当月全部排班格（人员/日期/班次/替岗标记/跨岗位 `post_id`）写入 `sch_version`（`action=CLEAR`、`cellCount=删除前格数`）并返回 `versionId`，再删除；回滚逐格恢复且回滚本身再记新版本。
- **范围重排**：`generate` 带 `postIds/shiftIds` 时只删除/重排所选岗位与班次组合，范围外岗位与其他班次排班原样保留；未勾覆盖统计所选范围已有格并 `1009`；同一人同日不会排两个班。
- **替岗/换班校验**：被替人与替岗人不可同人、替岗人不可当天请假、有目标格时班次必须一致、目标格需求必须存在、班次启用、替岗人当天已有其他班次拒、重复替岗 `1009`；操作前拍 `SAVE` 快照（可回滚）。
- **人员/岗位删除与调岗**：有当月及以后排班的人员/岗位删除 `1009`（提示先替换/清空）；停用岗位/人员不参与排班与统计；调岗同步当前及以后月份 `sch_schedule.post_id`，历史月份保留原岗位。
- **版本与审计**：版本快照按年月加锁并重试，`nextVersionNo` 过滤已删行；版本列表不加载大字段；`generate/reset/confirm/rollback/saveCell/substitute/export/archiveMonth` 审计 `targetId` 与返回 id 对齐。
- **非法参数**：未传年月仍取当前年月，显式 `year=0/-1`、`month=0/13` 对 matrix/generate/reset/versions 均 `1001`（不再 500）；`CYCLE` 规则 `cycleWork/cycleRest` 必须在 1~31；删除班次同时清理 `sch_demand` 需求行；岗位需求弹窗回显全部班次（停用班次标「停用」、需求保留但汇总只计启用班次）。

### 5. 并发、事务与数据范围（S5）

- **乐观锁统一判行数**：新增 `RowGuard`（`updated/deleted`，`rows<=0` → `1009`），接入工程/任务/交付物/作业文件/合同/培训/排班全部更新入口；并发两请求固定「一个 0 一个 1009」，库内为胜方值。
- **作业文件发布并发**：上传版本先按乐观锁回写台账再插版本（撞唯一键亦 `1009`）；`publish` 状态更新放独立小事务，提交后再做 LibreOffice 转换与归档；`previewPdf` 进程内并发上限 2（繁忙返回 204，不拖垮服务）。
- **合同互斥并发**：`MntItemMapper.lockOne` 行锁逐条锁定项目，`CtrContractMapper.selectByIdsIgnoreScope` 忽略数据范围查冲突；缺失 itemId `1001`；冲突提示用通用文案不泄露他方合同编号；并发关联仅一个成功、项目只挂胜出合同。
- **数据范围**：`tsk_task` 纳入 `SCOPED_TABLES`（7 张单据表）；任务交付物/进度/下载/预览经所属任务可见性校验（不可见 `1008`）；`trn_record/trn_attach/trn_plan_status` 不入白名单，经所属计划可见性校验；合同互斥查询忽略范围（`*IgnoreScope` 方法名约定）；`doc_file` 维持按 `created_by` 过滤（受限角色查他人发布文件需授 ALL）。
- **培训矩阵事务**：月度状态与 `plan.months` 回写同事务，非法月份/状态 `1001` 且无部分写入；`unpublish` 清空 `publishedAt/publishedBy` 真实写 NULL。
- **工程照片归属校验**：进度照片去重、最多 6 张、前缀 `project/photo/`、禁路径穿越、扩展名白名单、文件必须存在、不得被其他工程引用，任一非法 `1001` 且进度不落库。

### 6. 查询、导入导出与前端（S6）

- **看板 SQL 聚合**：工程/任务/作业文件/合同看板改为固定 SQL 聚合，去掉全表加载与逐条 N+1；口径写入 VO 注释（工程 `avgProgress` 只算未完工、任务完成率分母排除已取消、作业文件 `missingFile` 排除已作废、合同状态按到期日实时计算）。
- **导入行级校验**：任务导入模板 9 列（不含进度/状态），解析移出事务、逐行独立事务，行级错误带行号跳过不整批挂；培训导入年度 1900-2999、月份严格 1-12、文件内重复主题记错误跳过、覆盖仅 `DRAFT`。
- **导出上限提示**：统一 2000 条上限，超限时响应头 `X-Export-Truncated: true` / `X-Export-Total`（保留 `Access-Control-Expose-Headers`），前端 `download()` 统一提示缩小筛选；合同导出响应与导出归档复用同一份 xlsx 字节。
- **岗位精确匹配**：作业文件 `/doc/match` 岗位按「、/，/逗号」拆 token 精确匹配（`post=电工` 不再误中「维修电工学徒」），空岗位视为通用文件，返回当前版本文件名/大小。
- **到期清单边界**：合同 `/contract/contracts/expiring` 天数 0~3650（超界/负数 `1001`），单次最多 200 条；任务 `/task/tasks/expiring` 同样 0~3650 且排除终态，排序「逾期在前 → 近到期升序」。
- **前端**：默认日期统一本地 `YYYY-MM-DD`（替换 UTC `toISOString`）；确认框统一 `confirmAction` + 请求 `try/catch`；按钮显示与后端权限注解逐项对齐；合同 `fileBlobUrl` 对 204/415/404/空 blob 返回 `null` 并提示「该格式暂不支持在线预览，请下载查看」；作业文件/排班/培训等页面按新门禁调整编辑/发布/删除入口。

### 权限与审计变动速查

| 接口 / 能力 | 权限 / 管理态 | 审计 action |
| --- | --- | --- |
| 任务 `POST /task/tasks/{id}/progress`（100%）与 `POST .../complete` | `task.tasks:write`，必备交付物未验收 `1009` | `report_progress` / `complete` |
| `POST /task/tasks/{id}/progress-rollback`、`DELETE /task/tasks/{id}`、`POST .../cancel`、`POST /task/tasks/import` | 管理密码（`1002`）分别 + `tasks:write` / `tasks:delete` / `tasks:import` | `rollback_progress` / `delete` / `cancel` / `import` |
| 交付物 `DELETE /task/deliverables/{id}` | `task.deliverables:write` + 管理密码 | `delete_deliverable` |
| 工程 `POST /project/projects/{id}/accept`（新增） | `project.projects:write` | `accept` |
| 工程 `POST /project/projects/{id}/progress-adjust` | `project.projects:write` + 管理密码 | `progress_adjust` |
| 作业文件 `POST /doc/files/{id}/publish` | `doc.files:write` + 管理密码 | `publish` |
| 作业文件 `DELETE /doc/files/{id}` / `POST .../obsolete` | 管理密码 | `delete` / `obsolete` |
| 合同 `POST /contract/contracts/{id}/terminate`、`POST/DELETE .../file`、`DELETE /contract/contracts/{id}` | 管理密码 | `terminate` / `upload` / `delete_file` / `delete` |
| 排班 `POST /schedule/schedules/generate|reset|confirm|substitute`、版本 `rollback` | `schedules:write/delete`、`versions:delete` | `generate/reset/confirm/substitute/rollback`（`targetId`=版本/格 id） |
| 培训导入 `POST /training/plans/import` | 仅覆盖 `DRAFT` 计划，月度严格校验 | `import` |

> 三档权限模型不变：只读角色写接口一律 `1006`、未登录 `1005`；删除/作废/终止/发布/进度回退/导入覆盖等破坏性或影响生效口径的动作保留管理密码（`1002`），日常新建、编辑草稿、上传版本等不需要管理密码。

### 升级必读

> 本版**无新增增量 SQL 脚本**（`sql/migrations.conf` 仍为 12 个；业务表保持 **77** 张），`upgrade.sh` 不会执行任何 DDL；
> **无新增权限码**（仍 12 模块 / 68 权限码），升级后无需重新授权；无破坏性数据改写，老数据原样兼容。
>
> 行为变化提示（升级后请告知使用人员）：
> 1. 作业文件「已发布」状态不能直接改台账信息，需上传新版本后重新发布；`publish` 需管理密码。
> 2. 任务进度到 100% 或「完成任务」前，必备交付物必须全部提交并验收；已提交/已验收的交付物不能改删，需先驳回。
> 3. 任务、合同、作业文件删除后**编号不可复用**（含已删除记录查重）；合同已终止后扫描件只读、不可再上传或删除。
> 4. 排班整月「清空」会先生成一个 `CLEAR` 版本，可回滚恢复；调岗仅同步当前月及以后排班，历史月不变。
> 5. 培训计划仅草稿可被导入覆盖；已发布计划需先撤回草稿；已关闭计划全只读。
> 6. 受限数据范围角色（SELF/DEPT）在作业文件模块按 `created_by` 过滤，需查看他人发布的作业文件请授予 ALL。

```bash
sudo /opt/pm-portal/deploy/debian/pm-deploy.sh backup

scp pm-portal-1.3.12.tar.gz user@host:/tmp/
ssh user@host 'tar -xzf /tmp/pm-portal-1.3.12.tar.gz -C /tmp && \
  sudo /tmp/pm-portal-1.3.12/deploy/debian/upgrade.sh /tmp/pm-portal-1.3.12'
```

升级后核对：① `/api/health` 版本 `1.3.12` 且 `status UP`；② 表数保持 77（无新表/无删表）；③ 页面六模块（培训/排班/工程/任务/作业文件/合同）正常打开；
④（可选）对验收实例跑冒烟：`PM_API=http://<host>:18183/api node deploy/dev/smoke-task.mjs`（105 条）及 `smoke-project.mjs`（163 条）等，全部 PASS。

### 验证（S7-04，副本库 8086）

- 九个冒烟脚本全部 PASS / exit 0：`smoke-inventory` 21/21、`smoke-schedule` 195/195、`smoke-contract` 143/143、`smoke-training` 102/102、`smoke-project` 163/163、`smoke-task` 105/105、`smoke-doc` 121/121、`smoke-maintenance` 17/17、`smoke-inspection` 20/20。新增/扩展断言均在修复后版本连跑两遍 PASS。
- 四个校验脚本全部通过：`tools/verify-role-perm.py` **53/0**、`tools/verify-perm-matrix.py` 全行 PASS、`tools/verify-data-scope.py` **43/0**、`tools/verify-file-storage.py` **17/0**（本轮为该脚本补上 `argv[1]` BASE 参数，可指向任意实例；`PM_ATTACH_ROOT` 指向实例附件根）。
- 构建闸门：`./mvnw -o -q -DskipTests package`、`npm run build`、`tools/check-migrations.sh` 均通过；启动日志 `PermissionCatalogCheck`：392 个接口，15 个显式豁免，12 个模块 / 68 个权限码。
- 说明：本轮冒烟在副本库 `/tmp/pm-opt9` 运行，产生的逻辑删墓碑（`deleted=1`）留在副本库内，接口查询已过滤；生产验收如跑冒烟，请按既有清单清理 `[SMK]` 残留并复核基线。
