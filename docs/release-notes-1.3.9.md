## 1.3.9 · 点检 S6 异常处理 + S7 报表落地

本版把 1.3.8 发布说明里标为「占位页」的两页补齐：**异常处理（S6，8 项）** 与 **指标报表（S7，5 项）**，
点检模块的任务清单 S1–S7 到此全部勾完。相对 `1.3.8`，数据库表结构无新增（沿用 `14-inspection.sql` 的
`ins_issue` / `ins_issue_log` 等表），升级只需替换 jar 与 web 产物。

### 1. 异常处理（S6）

| 能力 | 说明 |
| --- | --- |
| 自动建单 | 点检记录提交后，每个判 `NG` 的明细自动建一张异常单；按 `(task_id, source, source_id)` 去重，`source_id` = 记录明细 id，默认等级「中」、要求完成 +24h；单号 `YC-yyyyMMdd-%04d`；建单失败只记日志不回滚记录提交 |
| 人工上报 | `POST /api/inspection/issues`，必须挂一台在账设备，来源 `MANUAL`，同样进单号序列 |
| 状态机 | `OPEN → ACK → PROCESSING → RESOLVED → CLOSED`，`RESOLVED → PROCESSING`（驳回重做，清空 `resolved_at`），`OPEN/ACK/PROCESSING → CANCELLED`；非法迁移统一 `13011`，必填缺失 `13014`；每次动作写 `ins_issue_log`（含操作人、前后状态、备注） |
| 权限分档 | 列表/详情 `inspection.issues:view`；上报与 ack/start/resolve/reject/cancel 要 `write`；**关闭必须 `inspection.issues:audit`**，没有该权限时界面上干脆不显示关闭按钮，不会点出来才报 `1006` |
| 设备履历 | `eqp_log` 新类型 `CHECK`（点检），记录提交时写一条 `点检记录 #JL-…`，设备详情与履历页直接可见 |
| 超期升级 | 未结束且已过 `deadline` 的异常单打 `escalated_at` 并写 `ESCALATE` 日志；定时作业每 30 分钟跑一次（`app.jobs.inspection-issue-escalate-cron`），也可 `POST /api/inspection/jobs/issues/run` 手工触发（需 `audit`） |
| 菜单角标 | `GET /api/inspection/meta/todo-count` 返回 `todo`（指派给我的待执行/执行中任务）、`timeout`（其中已过时间窗）、`issue`（未关闭异常单）；侧边栏「点检任务 / 异常处理」菜单直接带数字，有超时标红 |

页面 `inspection/issues`：状态 / 等级 / 来源 / 建单日 / 关键字筛选，超期行淡红左条、已结束行置灰；
详情抽屉含基本信息 + 处理时间轴（按动作上色）+ 按当前状态显隐的动作按钮；人工上报弹窗支持远程搜索设备。

### 2. 点检报表（S7）

5 张报表 + Excel 导出，口径全部写死在 `InsReportService` 的 SQL 里（页面与导出同源）：

| 报表 | 行粒度 | 口径要点 |
| --- | --- | --- |
| 点检完成率 | 按计划 | 应检 = 业务日在区间内的有效任务（不含 `VOID`）；完成率 = `DONE / 应检` |
| 及时率 | 按设备 | 及时 = `DONE` 且 `finished_at <= window_end_at`（无时间窗视为及时）；及时率 = 及时 / 实检 |
| 异常统计 | 按设备 + 异常单汇总 | 只统计 `superseded = 0` 的最新记录；异常任务率按记录、异常项率按检查项；另附异常单总数 / 未关闭 / 关闭率 |
| 超时与漏检明细 | 任务级 | `TIMEOUT` 或已过时间窗仍未完成的任务，带设备、计划、执行人、时间窗与情形 |
| 人员工作量 | 按执行人 | 任务数、实检、及时、及时率、异常发现数、平均耗时 |

- 接口：`GET /api/inspection/reports/{type}` 与 `GET /api/inspection/reports/{type}/export`；
  返回体同时带 `columns`（列 key/label）、`rows`、`summary`，导出列与页面列取自同一份定义
- 权限：查看要 `inspection.reports:view`，导出要 `inspection.reports:export`（日常操作档默认有、仅查看档默认无）
- 日期缺省最近 7 天，区间写反或类型未知返回 `13014`

### 3. 设备二维码批量打印（S7-04）

设备台账新增勾选列与工具栏「批量打印二维码（N）」，弹窗内每台一张标签（本地 `qrcode` 出码，不依赖外网），
`@media print` 下每张标签独占一页；标签内容 = 二维码 + 设备名 / 编号 / 版本 + 位置（不再重复印两遍）。

### 4. 权限目录与文档同步

- `PermissionCatalog` 新增 `inspection.issues`（view / write / audit）与 `inspection.reports`（view / export）两个子模块，
  当前为 **12 个模块 / 56 个子模块 / 68 个权限码**；启动自检实测 `387 个接口，15 个显式豁免`
- 日常操作档 109 项、仅查看档 46 项、点检员 14 项（播种按目录自动跟随）
- `docs/点检模块-任务清单.md` S6 / S7 全部勾选，并补实施记录；`docs/权限管控方案.md`、`docs/模块扩展指南.md` 数量同步

### 升级必读

> 本版**无新增 SQL 脚本**（`sql/migrations.conf` 不变），`ins_issue` / `ins_issue_log` 等表 1.3.8 已建。
> 仍请走 `upgrade.sh`（它会备份并替换 jar / web）；直接替换 jar 也能起，但少了备份。

```bash
sudo /opt/pm-portal/deploy/debian/pm-deploy.sh backup

scp pm-portal-1.3.9.tar.gz user@host:/tmp/
ssh user@host 'tar -xzf /tmp/pm-portal-1.3.9.tar.gz -C /tmp && \
  sudo /tmp/pm-portal-1.3.9/deploy/debian/upgrade.sh /tmp/pm-portal-1.3.9'
```

验证：`tools/verify-inspection-issues.py` 32/32、`tools/verify-inspection-reports.py` 31/31、
`tools/verify-role-perm.py` 53/53、`tools/verify-perm-matrix.py` 全通过。

> 提示：本地起服务验二维码相关页面时须配置 `PM_QR_SECRET`（仓库根 `.env` 有开发用固定值），
> 否则取码接口返回「二维码签名未启用」，批量打印弹窗里只有文字没有二维码。
