## 1.3.11 · 维保模块优化（状态机与日志、事务/文件顺序、口径与查询）

按点检模块的开发范式，对维保模块做了一轮「业务流程 + 代码本身」的优化，共 6 个阶段 42 项：
**数据安全、事务与文件一致性、模板与报告流程、状态机与作业日志、人员/口径/查询、验收与上线**。
相对 `1.3.10`，本版新增 1 个增量 SQL 脚本（`16-maintenance-opt.sql`，业务表 **76 → 77**），其余为代码与页面行为改进；
逐条清单与实测数字见 `docs/维保模块-优化清单.md`，交付说明新增「十一之十一、维保模块优化（1.3.11）」章节。

### 1. 数据安全：重排 / 清格 / 清年不再误删已完成作业

| 能力 | 说明 |
| --- | --- |
| 统一可丢弃判据 | 只物理删「`PENDING` 且 `done_date / inspector / work_order / note` 全空、且无附件行」的作业；`DONE / DELAY / CANCEL` 与任何有登记痕迹的 `PENDING` 一律保留，不改写其 `plan_date / cycle_code / half`，附件行不动 |
| 清格 / 清年 | 清格拆出专用接口 `POST /api/maintenance/schedule/cell/clear`（`schedule:write` + **管理密码** + 审计 `clear_cell`），返回 `works / kept / dropped`；导入「清空年度」默认 `false`，显式传 `true` 也只清空白 `PENDING`，返回 `cleared / kept`；前端未进管理态自动弹管理密码框 |
| 导入重名行 | 同一文件内项目重名从第 2 行起标 `DUPLICATE_IN_FILE`，`strict=true` 时跳过整行计入 `skipped` |
| 统一物理删 | `deleteWorksPhysically` 固定**先删 `mnt_work_attach` 再删 `mnt_work`**（500 一批），重排/清格/清年/停用清排/删项目/导入提交共用，消除附件孤儿行 |
| 停用项目清排 | 停用项目只清该年空白 `PENDING`（返回 `clearedWorks / keptWorks`），重新启用不自动排程，需手动一键排程或改周期 |
| 权限收口 | `POST /works/{id}/undo`、`POST /schedule/auto` 的权限注解由 `delete` 改为 `write`（权限码不新增）；清格 / 清年 / 删项目 / 删报告 / 恢复内置模板仍需管理密码（未验证 `1002`） |

### 2. 事务与文件一致性

- **排程写方法全事务**：`applySlots / writeDates / syncCellCodes / syncCell / autoScheduleAll / clearPending / clearYearDisposable / deleteWorksPhysically` 均加 `@Transactional`；`POST /schedule/auto` 整批一个事务、单次上限 2000 个项目（超出 `1001`），审计记 `before {"items","year"}` / `after {"items","year","works"}`。
- **报告保存**：事务内只写库（乐观锁 `version`，冲突 `1009`）；提交后再按「`bundle_path` 里的年月 vs 报告年月」调 `relocateIfNeeded` 迁移报告包，旧 `version` 改年月撞 `1009` 时文件与库都停在旧目录，迁移失败下次保存自愈。
- **报告包迁移**：逐文件 `move`（不用 `REPLACE_EXISTING`，目标有同名文件直接 `1009`），**全部成功后**才删旧目录并清空父目录；中途失败把已搬文件搬回再抛，库仍指旧路径。
- **照片上传**：先写新文件 → DB upsert（同槽并发冲突统一 `1009「照片槽位正在被修改，请重试」`）→ DB 成功后才删旧文件（`afterCommit`）；失败清掉刚写的新文件，不误删胜出方文件。
- **`report.json` 校验**：`POST /reports/{id}/bundle/json` 用 Jackson 校验必须是 JSON 对象，`{bad`、`[1]`、空字节均 `1001`。
- **PDF 并发生成保护**：`ReportBundleService.generatePdf()` 进程内 `Semaphore(2)`，最多 2 个并发生成，等待 30 秒仍繁忙返回 `1001「PDF 生成繁忙，请稍后重试」`。

### 3. 模板与报告流程

- **模板物理删除**：模板与类别改物理删（绕开 `@TableLogic`），删掉同 `sys_code` 后可重建、移除类别可加回同 `cat_code`；`POST /report-templates/reset` 需管理密码（审计 `reset_templates`），连续两次都返回内置 10 条（会重灌并重排模板 id）。
- **模板排序与并发**：`sort_no` 改为取最大值 + 1；并发同 `sys_code` 新建由唯一键兜底转 `1009`。
- **模板匹配去兜底**：设备系统匹配不到模板时不再套第一个，返回 `tplMatched=false` 并清空系统/类别，前端提示手动选择。
- **报告定稿锁定**：`DONE` 状态下 `PUT /reports/{id}` 直接 `1001「报告已定稿，请先撤回再修改」`；`fill()` 不再接受请求体 `status`（新建固定 `DRAFT`）。
- **定稿 / 撤回拆成动作接口**：`POST /reports/{id}/finalize`（审计 `finalize`）、`POST /reports/{id}/reopen`（审计 `reopen`，before/after 记状态）；旧 `POST /reports/{id}/status` 保留兼容。
- **复制报告清脏**：`duplicate` 清空 `photoPages` 与审核/归档字段（`oppo=0`），保留设备信息、检查项与关联；不再复制出「格子空着但说明还在」的假照片页。
- **完成日期保护**：已完成作业再次保存/完成时未显式传 `doneDate` 就保留原完成日期；只有首次转 `DONE` 且未传日期才落今天。
- **改周限制**：`DONE` / `CANCEL` 作业调 `POST /works/{id}/week` 返回 `1001`；`planDate` 必须落在作业所属年月内。

### 4. 作业状态机与操作日志

- 合法迁移表 `MntConstants.WORK_TRANSITIONS`：`PENDING → DONE / DELAY / CANCEL`、`DELAY → DONE / CANCEL / PENDING`、`DONE → PENDING`（仅撤销）、`CANCEL → PENDING`（仅撤销）；非法迁移 `1001「作业状态不允许：X → Y」`。
- `MntWorkService.transition()` 成为唯一写入口：`save / complete / delay / undo` 全走它；`PUT /works/{id}` 带 `status` 也不能绕过状态机，专用入口动作优先于请求体 `status`。
- 新表 `mnt_work_log`（只增不改不删）：每次成功动作记录 `action / from_status / to_status / note / operator_id / operator_name / created_at`；`DONE` 调 `delay`、`PENDING` 调 `undo` 返回 `1001` 且不写日志。
- 新接口 `GET /api/maintenance/works/{id}/logs`（`maintenance.works:view`），倒序返回带中文标签的 VO；前端作业详情页新增「操作记录」时间线。

### 5. 人员、口径与查询

- **维保人关联用户**：`mnt_work` 新增 `inspector_id`（`sys_user.id`），作业与月度计划保存 / 完成 / 回显贯通；前端维保人改为「系统用户下拉（可搜索）+ 可手填外部姓名」，选中用户写 `inspectorId + inspector(姓名)`，手填或清空写 `inspectorId=null`、`inspector` 文本照旧保存为快照。派工单页完成弹窗同步补齐。
- **完成率口径**：保留一位小数（`33.3% / 50.0% / 100.0%`，分母 0 显示 `-`）；**`CANCEL` 不进完成率分母**（`total = status <> 'CANCEL'`，6 处统计 SQL 与 `month()` 同步，`pending` 也扣除取消数，`DispatchVo` 新增 `cancel`）。
- **查询精简**：dashboard 改走 `matrixSummary`，固定 6 条 SQL（原 9+ 条且含全量矩阵行组装），返回字段不变；`getByCode` 合并为 2 条 SQL；作业两份 `toVo` 合并为 `fillWorkVo`。
- **导出与缓存**：项目导出改为按 `id` 游标分页（每批 500、循环到空批，去掉 `LIMIT 5000` 截断，实测 5001 条完整导出）；导入预览缓存上限 200 条，超限先逐出最旧。
- **清理死码**：删除 `MntItemService.reschedule()`、`MaintenanceJob.statusOf()`、`MntWorkService.DAY` 等未用代码。

### 权限与审计变动速查

| 接口 | 权限 / 管理态 | 审计 action |
| --- | --- | --- |
| `POST /api/maintenance/schedule/cell/clear`（新增） | `maintenance.schedule:write` + **管理密码** | `clear_cell` |
| `POST /api/maintenance/schedule/auto` | 权限由 `schedule:delete` 改为 `schedule:write` + **管理密码** | `auto_schedule`（含 before/after） |
| `POST /api/maintenance/works/{id}/undo` | 权限由 `works:delete` 改为 `works:write` | — |
| `POST /api/maintenance/reports/{id}/finalize` / `reopen`（新增） | `maintenance.reports:write` | `finalize` / `reopen` |
| `POST /api/maintenance/report-templates/reset` | `maintenance.reportTemplates:template` + **管理密码** | `reset_templates` |
| `DELETE /api/maintenance/items/{id}`、`DELETE /api/maintenance/reports/{id}`、导入提交（清年） | **管理密码** | 原有审计 |

### 升级必读

> 本版新增 1 个增量脚本：`sql/16-maintenance-opt.sql`（已登记 `sql/migrations.conf`，**表 76 → 77**）：
> 新建 `mnt_work_log`、`mnt_work` 加列 `inspector_id BIGINT NULL`。脚本幂等（`CREATE TABLE IF NOT EXISTS` +
> 查 `information_schema` 动态加列），由 `upgrade.sh` 自动执行；**不要手工跑**。
> 回滚脚本 `sql/16-maintenance-rollback.sql` 会 DROP `mnt_work_log` 并删 `inspector_id` 列（**不可逆**，执行前先备份），
> 不在 `migrations.conf` 内、不会自动执行。
>
> 本版无破坏性数据改写：老数据不动，`inspector_id` 初始为空（维保人文本 `inspector` 照旧显示）；
> 报告、模板、作业均向后兼容（旧 `PUT /reports/{id}/status` 与旧字段保留）。
> 注意：`POST /report-templates/reset` 仍会把模板恢复为内置 10 条并重排模板 id，如现场自定义过模板请先记录。

```bash
sudo /opt/pm-portal/deploy/debian/pm-deploy.sh backup

scp pm-portal-1.3.11.tar.gz user@host:/tmp/
ssh user@host 'tar -xzf /tmp/pm-portal-1.3.11.tar.gz -C /tmp && \
  sudo /tmp/pm-portal-1.3.11/deploy/debian/upgrade.sh /tmp/pm-portal-1.3.11'
```

升级后核对：① 表数 77（`mnt_work_log` 存在、`mnt_work.inspector_id` 存在）；② 页面「维保管理」各页正常打开；
③（可选）对测试实例跑冒烟验收脚本，17 条断言全 PASS：

```bash
PM_API=http://<host>:18183/api node deploy/dev/smoke-maintenance.mjs
```

### 验证

- 冒烟验收 `deploy/dev/smoke-maintenance.mjs`（17 条断言一条一个 `ok()`，`[SMK]-<stamp>` 隔离并自清）：副本库 + 8086 连跑两遍 **17 PASS / 0 FAIL**。
- 既有脚本：`tools/verify-file-storage.py` **17/0**（新增 A9 两条：`1009` 冲突文件不搬、正常改年月迁移后新路径可下载）、`tools/verify-role-perm.py` **53/0**、`tools/verify-perm-matrix.py` 全行 PASS、`tools/verify-data-scope.py` **43/0**。
- 六模块冒烟回归（各连跑两遍全 exit 0）：`smoke-inventory` 21/21、`smoke-schedule` 108/108、`smoke-contract` 101/101、`smoke-training` 62/62、`smoke-project` 114/114、`smoke-doc` 80/80、`smoke-inspection` 20/20。
- 本地/CI 构建闸门：`./mvnw -o -q -DskipTests package`、`./mvnw -o -q test`、`npm run build`、`tools/check-migrations.sh` 均通过。

> 说明：`smoke-maintenance.mjs` 的清理阶段会为临时角色创建并停用临时账号（系统无删除用户接口），
> 并在 `mnt_work_log` 留下测试作业已物理删除后的日志行；仅在验收测试库运行，生产验收后按清单用 SQL 清理残留。
> 本地起实例验点检扫码需带 `PM_QR_SECRET`；本版未改动点检模块。
