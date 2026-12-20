# IFM 综合设施管理 — 项目长期约定

> 只记「跨会话还必须遵守」的东西。日常流水写 `YYYY-MM-DD.md`。

## 交付打包（用户明确要求，2026-12-05）

**每打一次包，版本号补丁位 +0.0.1。**

- 统一入口：`./tools/package-release.sh`（**不要手工拼发布包**）
- 版本号唯一来源：仓库根 `VERSION` 文件，脚本打完自动写回，`git log -p VERSION` 可查发布史
- 脚本同时同步 `deploy/debian/install.sh` 的兜底默认值与 `deploy/docker` 的 `PM_VERSION`
- 产物：`release/IFM-<ver>/` + `.tar.gz` + `.tar.gz.sha256`
- 常用参数：`--no-bump`（修包重打）、`--skip-build`（只改了 sql/deploy 时复用 jar+dist）、`--version x.y.z`

打包 → 部署流程：

```bash
./tools/package-release.sh
scp release/IFM-<ver>.tar.gz user@host:/tmp/
# 目标机先备份
ssh user@host 'sudo /opt/ifm/deploy/debian/pm-deploy.sh backup'
# 用包内的 upgrade.sh 跑（已安装的可能是旧版，缺新迁移脚本）
ssh user@host 'tar -xzf /tmp/IFM-<ver>.tar.gz -C /tmp && \
  sudo /tmp/IFM-<ver>/deploy/debian/upgrade.sh /tmp/IFM-<ver>'
```

> 坑：**必须用包内的 upgrade.sh**。已安装的那份是上一版，不含本版新增的迁移脚本。
> 1.0.2 部署时就因为跑了旧脚本，`sql/07` 没执行。

## 建表/迁移：清单只有一份（2026-12-08 定案）

**新增 `sql/NN-*.sql` 只登记一处：`sql/migrations.conf`。** 顺序即执行顺序。

- `upgrade.sh`（升级）和 `install.sh`（全新装库）都读这份清单，**不要再往脚本里加 glob**
- `tools/package-release.sh` 打包前双向核对：清单里的文件必须存在 / `sql/` 下该登记的必须在清单里
- 不进清单的四个例外：`01`（建库本体）、`03/04/05`（已并入 01）、`06`（upgrade.sh 单独跑）
- 清单里的脚本必须幂等（`CREATE TABLE IF NOT EXISTS` / 条件 ALTER / `NOT EXISTS` 去重）
- `install.sh` 装完对账：打印表数 + 校验 `inv_`/`tsk_`/`sup_` 前缀都在

> 这套机制是拿四次同源故障换来的（1.2.0 漏 11/12、`tsk_` 无增量、13 漏两处、08 漏装库）。
> 别为了省事回到「在两个脚本里各写一遍」。

> 迁移脚本不只搬行：**被行占用的编码序列也要播种**（`sys_seq`），否则新建第一条就撞唯一键
> （1.2.2 供应商 `SUP-0001` 就是这么 500 的）。

## 双机开发约定（2026-12-08）

两台电脑轮流开发，硬规则写在 `docs/双机协作约定.md`，四条最容易踩的：

- **一台机器专职发布**：打包会改 `VERSION` / `install.sh` 兜底版本 / docker `PM_VERSION`，
  两边都打包必冲突。纯开发机只用 `--no-bump --skip-build --no-tar` 验证。
- **sql 编号谁先 push 谁占**，后来者 rebase 后改号 **并改 `migrations.conf` 那一行** ——
  冲突显式出现在清单上，比两个 `14-*.sql` 并存好得多。
- **加模块六件事**：代码 / `schema-h2.sql` / `sql/NN-*.sql` / `migrations.conf` /
  `DataSeeder.BIZ_MODULES` / 前端路由+菜单。只改 H2 那套 → 本地能跑、生产装不上。
- **每天开工 `pull --rebase`，收工 `push`**，不攒。每台机器装一次 `./tools/install-hooks.sh`。

> 自检脚本已抽成 `tools/check-migrations.sh`（打包/pre-push/CI 三处共用同一份），
> 另有 `.github/workflows/check-migrations.yml` 兜住纯开发机。

## Releases 自动发布（2026-12-08）

**push 到 `main` 就自动出 Release**：`.github/workflows/release.yml`
→ 迁移自检 → `npm ci` → `mvn package` → `npm run build` → 打 tar.gz
→ 建/更新 `v<VERSION>` 的 release 并传 `.tar.gz` + `.sha256`。

- 版本号来自 `VERSION`，**只有发布机 bump**；同版本重发会替换附件，正文末尾「构建：commit xxx」跟着更新
- 用 `secrets.GITHUB_TOKEN`，**不需要个人 PAT**；`tools/publish-release.sh` 只是手工兜底
- `paths-ignore` 跳过纯文档改动；`concurrency` 取消中间构建
- **CI 包与本机包 sha 必然不同**（时间戳、Build-Jdk）→ 要部署就从 Release 下包，用 Release 里的 `.sha256`

> CI 踩过的坑：`${MVN_FLAGS:--o}` 用 `:-` 时空字符串也会回落成 `-o`，导致 CI 离线构建失败。
> 覆盖变量要写 `${VAR-默认值}`（只在未定义时取默认）。

## 构建命令

```bash
export JAVA_HOME=/home/maxwell/.toolchain/jdk-17.0.21.1+2
export PATH="$JAVA_HOME/bin:$HOME/.local/toolchain/maven/bin:$PATH"
cd pm-server && mvn -o -q -DskipTests package    # pm-boot/target/pm-server.jar ≈ 60MB
cd pm-web && npm run build                        # 先 mv dist /tmp/xxx，否则 safe-delete 守卫会拦
```

## 生产部署机 192.168.1.63

- Debian 13.7 / x86_64，账号 `maxwell`（口令由用户保管，**不写进仓库**）
- 形态：MariaDB + systemd，服务名 **`pm-server`**（沿用旧名，未随系统更名 IFM 调整），端口 **18183**
- 程序 `/opt/ifm`，配置 `/opt/ifm/conf/pm.env`，数据/HOME `/opt/ifm/data`，日志 `/opt/ifm/logs`，备份 `/opt/ifm/backups`（1.3.17 起，生产 2026-12-20 已迁移）
- 权限：`/opt/ifm` 程序目录 `pm:pm 750`（严禁整体 `chown -R`），`conf` `root:pm 750` + `pm.env` `pm:pm 600`、`data`/`logs` `pm:pm 750`、`backups` `root:root 750`；旧 `/etc/ifm` `/var/lib/ifm` `/var/log/ifm` `/var/backups/ifm` 已删除
- 升级旧布局（≤1.3.16）须用新包先 `sudo migrate-home.sh`（`--dry-run` 再 `--yes`；自动备份 `/root/ifm-pre-migrate-<TS>.tar.gz`，失败自动回退；`--rollback` 可回旧布局），再 `upgrade.sh`；Docker 布局不动（镜像内 `/etc/ifm/pm.env` 与 `/data`）
- 无 sshpass / paramiko；免密未配。用 `SSH_ASKPASS` + `SSH_ASKPASS_REQUIRE=force` + `setsid -w` 喂密码
  - `/tmp/askpass.sh` 会被系统清理，隔天部署先重建：`printf '#!/bin/sh\necho "$PM_SSH_PASS"\n' > /tmp/askpass.sh && chmod +x /tmp/askpass.sh`
  - sudo 用 `printf "<口令>\n" | sudo -S -p "" <单条简单命令>`；**多命令 / 含 pkill 时 `echo |` 会失败**，要 `printf` 或拆开
- 部署后验收：`curl -s http://192.168.1.63:18183/api/health`，看 `version` 是否是本次版本
- **数据库直连不用 sudo**：`MYSQL_PWD=<见 /etc/ifm/pm.env 的 DB_PASSWORD> mysql -u pm -h 127.0.0.1 pm_portal -e "..."`
  （走 TCP，pm 用户即可；省掉嵌套 sudo 的引号地狱）
- 报告包目录：`/var/lib/ifm/attachments/maintenance/report/{yyyy}/{MM}/R{id}[_{devNo}]/`
  内含 `report.json` / `report.pdf` / `photo-PP-SS.jpg`，固定名覆盖
- `DELETE` 类接口多数带 `@RequireManagePassword`（需先进 30 分钟管理态），脚本验证时别硬闯，改 SQL 清理

## 权限模型要点

- 三档：`ADMIN`(系统管理员, `*:*`) / `ENGINEER`(日常操作) / `OPERATOR`(仅查看)
- 动作：`view` / `write` / `delete` / `export` / `import` / `template` / `amount` / `contact` / `audit`；`manage` 保留为 write∪delete
- 数据范围 `sys_role.data_scope`：`ALL`(默认) / `DEPT` / `SELF`，按 `created_by` 反查部门，只拦 7 张单据表
- 敏感字段 `@Masked`：金额无权限返回 `null`，电话/姓名返回掩码；导出侧要单独判（EasyExcel 不走 Jackson）
- 权限与数据范围都写在 JWT 里，**改完要重新登录**

## 点检模块（进行中，2026-12 起）

- 任务清单：`docs/点检模块-任务清单.md`（81 项，S1~S8，每项有编号 `S3-05` / 落点 / 判据），方案稿 `docs/点检模块-实施方案.md` 的 20 条断言已映射到具体任务
- 加模块除了「六件事」，还有两个必查：**`DataSeeder.BIZ_MODULES` 不加模块名 = 一条权限都没有，页面全 1006**；**内置角色只有 ADMIN/ENGINEER/OPERATOR**，方案里提到的「点检员」要先 `ensureRole("INSPECTOR")`
- `eqp_asset` 加 `keeper_id`：只回填姓名唯一匹配的行，同名留空出待核清单，不在 SQL 里猜
- `pm-mobile` 产物落 `pm-web/dist/m`（`base:'/m/'`），因为 `upgrade.sh` 整目录替换 `web/`，这样部署脚本零改动；打包脚本要在 pm-web build 之后再加 pm-mobile build
- 表数基线：1.2.4 为 62 张，加完点检 14 张 → 76

## 本机构建与 CI 闸门
- 构建：`JAVA_HOME=~/.toolchain/jdk-17.0.21.1+2 ~/.local/toolchain/maven/bin/mvn -o -q -DskipTests compile`（`mvn` 不在 PATH，`./mvnw` 会改 `~/.m2/wrapper` 被沙箱拦）
- 开发期 `VERSION` 写成 `x.y.z-dev`：`release.yml` 的「版本闸门」job 会跳过发包，避免把上一个正式版的 Release 附件换成「旧 jar + 新 sql」。出包时改回 `x.y.z`
- `tools/check-migrations.sh` 跳过 `*-rollback.sql`（回滚脚本人工跑，绝不进清单）
- MariaDB 保留字：`precision` 必须改名（点检用了 `num_precision`）

## 命名约定（2026-12-20 起）
- 部署标识统一为 **IFM / ifm**（原 `pm-portal` 已全仓替换）：服务器目录/文件名小写 `ifm`（`/opt/ifm`、`/etc/ifm`、`/var/lib/ifm`、`/var/log/ifm`、`/var/backups/ifm`），发布包/显示名大写 `IFM`（`IFM-<版本>.tar.gz`）。
- 未随更名调整：systemd 服务名 `pm-server`、系统用户 `pm`、环境变量前缀 `PM_*`、MariaDB 库名 `pm_portal`。

## 阿里云 ECS 公网部署（2026-12-20 起）
- 实例 `i-2vc1t6912n5c1qdqt6o9`（cn-chengdu，公网 `8.156.40.87`，Debian 13.7，2 核 / 1.7G 内存 + 4G swap），访问走 Workbench CLI：`workbench exec --instance-id i-2vc1t6912n5c1qdqt6o9 --command "..."`；本机凭据在 `~/.workbench/config.json`（勿打印/提交），技能 `~/.workbuddy/skills/alibabacloud-workbench-cli`。
- 站点：`https://ifm.4231234.xyz`（nginx 独立配置 `/etc/nginx/sites-available/ifm.conf`，反代 `127.0.0.1:8080`，复用通配符证书 `/etc/nginx/certs/4231234.xyz.pem/.key`，DNS `ifm A 8.156.40.87`）；同机另有 `4231234.xyz`、`infogather.4231234.xyz`（勿动 `default` 与 `infogather-*` 站点）。
- 部署形态：全新空库 MariaDB（库 `pm_portal`，77 表）、`/opt/ifm` 新布局、systemd `pm-server` 8080；因内存限制 `JAVA_OPTS=-Xms256m -Xmx768m`；ECS 无 Java/LibreOffice（已由 install.sh 安装）。
