## 1.3.13 · 生产环境两项修复（中文归档路径编码、MariaDB 并发乐观锁 1020→1009）

本版是 1.3.12 生产上线（S7-06）后针对生产冒烟暴露的两个缺陷所做的补丁版：

- **六模块功能与 1.3.12 完全一致**，无新增 SQL、无 DDL（`sql/migrations.conf` 仍 12 个增量脚本，业务表保持 **77** 张），**无新增权限码**（仍 12 模块 / 68 权限码），无破坏性数据改写。
- 建议所有 1.3.12 环境升级到本版；1.3.11 及更早版本可直接按标准流程升级到 1.3.13。

### 修了什么

#### 1. 中文归档目录/文件名在生产机全部失败

- **现象**：1.3.12 升级到生产 `192.168.1.63` 后，任务归档全部失败；`sys_job_log` 出现
  `task-archive FAILED ... error=Malformed input or input contains unmappable characters: 工程任务管理`，
  接口仍返回成功但 `archived=null`；任务归档下载、导出归档递增、覆盖导入补归档等 4 条冒烟断言连带失败。
- **根因**：主机 `/etc/default/locale` 里 `LC_TIME=en_DK.UTF-8` 对应的 locale 未生成（`locale -a` 只有 `C`、`C.utf8`、`en_US.utf8`、`POSIX`），
  `setlocale(LC_ALL, "")` 整体失败，JVM 的 `sun.jnu.encoding` / `native.encoding` 退化成 `ANSI_X3.4-1968`（ASCII），
  `ArchiveServiceImpl` 用中文模块名拼路径（`Paths.get(archiveRoot).resolve("工程任务管理")`）直接抛 `InvalidPathException`。
  注意：`-Dsun.jnu.encoding=UTF-8` 在 JDK 21 实测无效；单独设 `LANG=C.UTF-8` 也会被失效的 `LC_TIME` 拖累，必须 `LC_ALL` 压过。
- **修复**：
  - 进程环境固定 `LANG=C.UTF-8` 与 `LC_ALL=C.UTF-8`（`LC_ALL` 优先级最高，不依赖主机 locale 是否齐全）。
  - `deploy/debian/install.sh` 生成的 `pm.env`、`deploy/debian/pm.env.example`、Docker 镜像默认值都带上这两项；
  - `deploy/debian/upgrade.sh` 升级时**幂等补齐**（仅追加缺失的键，不覆盖已有配置），老环境升级即自动修复；
  - `deploy/debian/run.sh` 读取 `pm.env` 后也做 `LANG` / `LC_ALL` 兜底，前台运行同样生效。
  - 验证：生产升级后进程环境 `LC_ALL=C.UTF-8`，任务归档（新建/编辑/开始/上报/导出/导入补归档）全部正常，版本号 1..N 连续递增。

#### 2. MariaDB 并发编辑同一任务返回 1999 而不是 1009

- **现象**：两个请求并发 `PUT` 编辑同一任务，H2 下后者返回 `1009`；生产 MariaDB/InnoDB 下后者被包成
  `UncategorizedSQLException`（`Record has changed since last read in table 'tsk_task'; try restarting transaction`，
  SQL state `HY000`，error code **1020**），未被映射，最终落到 `1999 服务器内部错误`。
- **根因**：H2 的 `UPDATE ... WHERE id=? AND version=?` 被并发更新时返回 0 行，由 `RowGuard.updated` 抛 1009；
  但 MariaDB 对同一行被另一事务先改过的乐观锁更新会直接抛 1020，异常在 Mapper 执行阶段就抛出，走不到 `RowGuard`。
- **修复**：`GlobalExceptionHandler` 兜底异常处理前统一识别并发写冲突（异常链中的 `SQLException`：error code `1020` / `1213`，
  SQLState `40001`，或消息含 `Record has changed since last read` / `Deadlock found`），统一返回
  `code=1009`、文案「数据已被他人修改，请刷新后重试」，不再落到 1999。覆盖所有使用乐观锁/唯一键并发写的模块。

### 升级必读

- 无新增迁移脚本、无表结构变化、无权限码变化。
- 升级仍按标准流程（先备份，再上传包，用**包里**的 `upgrade.sh`）：

```bash
sudo /opt/pm-portal/deploy/debian/pm-deploy.sh backup

scp pm-portal-1.3.13.tar.gz user@host:/tmp/
ssh user@host 'tar -xzf /tmp/pm-portal-1.3.13.tar.gz -C /tmp && \
  sudo /tmp/pm-portal-1.3.13/deploy/debian/upgrade.sh /tmp/pm-portal-1.3.13'
```

- 升级后核对：
  1. `/api/health` 返回 `status=UP`、`version=1.3.13`；
  2. `grep -E '^(LANG|LC_ALL)=' /etc/pm-portal/pm.env` 应有两行 `C.UTF-8`（老环境由 `upgrade.sh` 自动补齐）；
  3. 进程环境 `/proc/<MainPID>/environ` 含 `LC_ALL=C.UTF-8`（`systemctl show pm-server -p MainPID --value` 取 PID）；
  4. 业务表仍为 **77** 张，核心表行数与升级前一致；
  5. 冒烟：`PM_API=http://<host>:18183/api node deploy/dev/smoke-task.mjs` 应 **105/105 PASS**（含并发 1009 与归档 4 条断言）。

### 验证（本地副本库 8087，H2 2.2 + 修复后 jar）

- 九个冒烟脚本全部 exit 0：`smoke-inventory` 21/21、`smoke-schedule` 195/195、`smoke-contract` 143/143、`smoke-training` 102/102、
  `smoke-project` 163/163、`smoke-task` 105/105、`smoke-doc` 121/121、`smoke-maintenance` 17/17、`smoke-inspection` 20/20。
- 生产 `192.168.1.63`：1.3.12 升级后 `smoke-task` 暴露上述 5 条失败（100/105）；升级 1.3.13 后复测 **105/105 PASS**，
  中文归档目录正常写入、并发 PUT 返回 `1009`，健康检查 `UP 1.3.13`，表数 77、数据基线一致。
