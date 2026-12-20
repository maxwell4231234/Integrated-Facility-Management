# IFM 部署引导程序（pm-deploy）

`deploy/debian/pm-deploy.sh` 是部署的统一入口：环境检测、依赖补装、路径设置、安装、升级、备份、恢复、巡检、nginx 接入都在一个地方，不用再记六个脚本的参数。

底层仍然复用已经过测的 `install.sh` / `upgrade.sh` / `backup.sh` / `rollback.sh` / `uninstall.sh`，`pm-deploy` 只做编排和新增能力（巡检、恢复、诊断包、nginx、路径迁移）。**两者可以混用**，`pm-deploy` 改的东西 `install.sh` 认得，反之亦然。

---

## 一、形态约定

| profile | 数据库 | 运行方式 | 用途 |
| --- | --- | --- | --- |
| `prod` | **MariaDB** | systemd 常驻 | **发布包默认**，正式部署 |
| `prod-h2` | 内置 H2 文件库 | systemd 常驻 | 单机小规模、零依赖 |
| `dev` | H2 文件库 | 前台运行 | **本机测试**，数据放当前目录，不装服务、不碰生产库 |

对应你说的策略：本机测试走 `dev`（H2），部署发布包走 `prod`（MariaDB）。

---

## 二、命令一览

```bash
sudo ./pm-deploy.sh                 # 交互菜单（推荐给现场实施）
sudo ./pm-deploy.sh <命令> [选项]    # 子命令（推荐给脚本化运维）
```

| 命令 | 作用 | 需要 root |
| --- | --- | --- |
| `menu` | 交互菜单（不带命令时的默认行为） | 视具体操作 |
| `status` | 一屏看清：版本、形态、端口、目录、服务、数据量 | 否 |
| `doctor` | 环境与运行状态巡检，7 组检查，给出修复建议 | 建议 sudo |
| `env` | 环境完善：只补依赖，不部署程序 | 是 |
| `install` | 安装部署（向导：形态 / 端口 / 路径 / nginx） | 是 |
| `paths` | 查看 / 修改数据目录、端口（含数据搬迁） | 改的时候要 |
| `upgrade <包目录>` | 升级：可先全量备份 → 升级 → 自检，失败自动回滚 | 是 |
| `backup [目录]` | 立即备份；加 `--cron` 安装每日 02:30 定时备份 + 日志轮转 | 是 |
| `restore [备份文件]` | 从备份还原数据库 + 归档 + 附件（还原前自动快照当前） | 是 |
| `rollback [快照]` | 回滚到升级前的程序/数据库快照 | 是 |
| `service <动作>` | `start` `stop` `restart` `status` `enable` `disable` `logs` | 改状态要 |
| `nginx <动作>` | `setup` `https-selfsigned` `https-letsencrypt` `status` | 是 |
| `diag` | 生成脱敏诊断包，可直接发远程支持 | 是 |
| `dev` | 本机 H2 测试环境，前台跑，Ctrl+C 退出 | 否 |
| `uninstall` | 卸载（默认保留数据） | 是 |

### 选项

| 选项 | 说明 |
| --- | --- |
| `--profile prod\|prod-h2\|dev` | 部署形态，默认 `prod` |
| `--db mariadb\|h2` | 等价于指定数据库形态 |
| `--port N` | 应用端口 |
| `--data-dir /path` | 数据目录（建议独立数据盘） |
| `--app-dir /path` | 程序目录 |
| `--with-nginx` | 同时配置 nginx 反向代理 |
| `--cron` | 配合 `backup`：安装定时备份 |
| `--yes` | 全部默认，不交互（脚本化用） |
| `--dry-run` | 只打印要做什么 |

---

## 三、典型场景

### 1. 全新服务器从零到能用

```bash
sudo ./deploy/debian/pm-deploy.sh          # 菜单
# 1) 环境检测 → 看缺什么
# 2) 环境完善 → 装 JDK / LibreOffice / MariaDB / 中文字体
# 3) 安装部署 → 选 prod、端口、数据目录
```

或者一条命令：

```bash
sudo ./deploy/debian/pm-deploy.sh install --profile prod --port 8080 --yes
```

### 2. 本机起一套 H2 测试环境

```bash
./deploy/debian/pm-deploy.sh dev                    # 默认 8080，数据放 ./pm-dev-data
./deploy/debian/pm-deploy.sh dev --port 18080 --data-dir /tmp/pm-test
```

不需要 root、不装 systemd、不碰生产库，首次启动自动建表并灌 10 类报告模板种子。

### 3. 数据盘扩容 / 换盘

```bash
sudo ./deploy/debian/pm-deploy.sh paths
# 选 2) 把数据目录挪到别的盘 → 输入 /data/ifm
```

会停服 → 整体拷贝 → 改写 `pm.env` 的四个路径 → 起服 → 健康检查；**新目录起不来会自动把 `pm.env` 改回去**，旧目录不删。

### 4. 升级

```bash
cd /root && tar xzf IFM-1.0.1-debian13.tar.gz
sudo /opt/ifm/deploy/debian/pm-deploy.sh upgrade /root/IFM-1.0.1
```

会先问要不要全量备份，然后交给 `upgrade.sh`：快照 → 停服 → 替换 → 自检，健康检查超时自动回滚（含数据库）。

> **1.3.16 及以前（旧目录布局）升级到 1.3.17+**：先用新包里的 `migrate-home.sh` 把 `/etc/ifm`、`/var/lib/ifm`、`/var/log/ifm`、`/var/backups/ifm`
> 收拢到 `/opt/ifm/{conf,data,logs,backups}`（自动备份 + 失败回退），再用新包里的 `upgrade.sh` 升级；
> 直接跑新包 `upgrade.sh` 会被布局检查拦下并提示。

> **升级到带三档权限的版本时**，`upgrade.sh` 会自动执行 `sql/06-permission-3tier.sql`
> 收回老库里的超配授权（`ENGINEER` 的 `manage`/`import`/`template`、`OPERATOR` 的 `export`），
> 起服后 `DataSeeder` 再补齐 `write` / `export` / `system:archive` / `system:job`。
> 只跑 `prod-h2` 形态时脚本没有 H2 命令行，会打印手工执行的命令，照着敲一次即可。
> 这个脚本可重复执行，跑两次不会出问题。

### 5. 每日自动备份

```bash
sudo ./deploy/debian/pm-deploy.sh backup --cron
```

装两样东西：`/etc/cron.d/ifm-backup`（每天 02:30，保留 14 份）、`/etc/logrotate.d/ifm`（日志保留 30 天）。MariaDB 模式备份不停服。

### 6. 出了故障要远程求助

```bash
sudo ./deploy/debian/pm-deploy.sh diag
# → /opt/ifm/backups/pm-diag-<时间>.tar.gz
```

包含：系统与依赖版本、资源占用、端口、服务状态、journalctl 最近 200 行、应用日志末 2000 行、巡检结果、**脱敏后的** `pm.env`、各表行数、文件计数。**不含业务数据和附件内容**，`JWT_SECRET` 与 `DB_PASSWORD` 已替换为 `***已脱敏***`。

### 7. 要 80 端口和 HTTPS

```bash
sudo ./deploy/debian/pm-deploy.sh nginx setup              # 反代到应用端口
sudo ./deploy/debian/pm-deploy.sh nginx https-selfsigned   # 自签（内网）
sudo ./deploy/debian/pm-deploy.sh nginx https-letsencrypt  # Let's Encrypt（需域名）
```

`setup` 会从 `nginx-pm.conf.example` 复制模板，自动改 `upstream` 端口与 `server_name`，禁用 default 站点，`nginx -t` 通过才 reload。

---

## 四、doctor 检查了什么

| 组 | 检查项 |
| --- | --- |
| 1 系统 | 发行版与版本、架构、systemd、时区 |
| 2 运行时 | Java 版本（≥17，含 `JAVA_HOME` 兜底）、LibreOffice、中文字体数量 |
| 3 数据库 | H2 库文件与目录可写；MariaDB 服务状态、连接、表数量 |
| 4 配置目录 | `pm.env` 存在与权限（应 600）、`JWT_SECRET` 长度、版本一致性、三个目录属主 |
| 5 服务端口 | systemd active/enabled、端口监听与占用进程、`/api/health`、运行版本 vs 包内版本 |
| 6 磁盘容量 | 数据分区可用空间与使用率、归档/附件文件数 |
| 7 反向代理 | nginx 语法、站点是否启用、HTTPS 证书剩余天数 |

退出码：有 `[FAIL]` 时返回 1，可直接用于监控脚本。

---

## 五、安全设计

- **危险操作要打确认词**：`restore` 要输入 `RESTORE`，`paths` 搬数据要输入 `MOVE`；非交互模式必须显式 `--yes` 才放行。
- **先快照再动手**：`restore` 会把当前 `db` + `archive` + `attachments` 快照到 `/opt/ifm/backups/pre-restore-<时间>/`。
- **失败自动退回**：`paths` 改目录后健康检查不过，会自动把 `pm.env` 改回原路径并重启；`upgrade.sh` 健康检查超时自动回滚。
- **不覆盖已有配置**：`install` 重跑时 `pm.env` 保留不动，只补缺失的键。

---

## 六、和旧脚本的关系

| 旧脚本 | pm-deploy 里对应 | 说明 |
| --- | --- | --- |
| `install.sh` | `install` / `env` | 新增 `--deps-only`（只装依赖）与 `PM_APP_DIR/PM_ETC_DIR/PM_LOG_DIR/PM_DATA_DIR/PM_BAK_DIR` 五个路径覆盖 |
| `upgrade.sh` | `upgrade` | 原样调用，额外加了「升级前备份」询问 |
| `backup.sh` | `backup` | 新增 `--cron` 定时备份与 logrotate；路径改为可被 `PM_*_DIR` 覆盖 |
| `rollback.sh` | `rollback` | 原样调用 |
| `uninstall.sh` | `uninstall` | 原样调用 |
| `run.sh` | `dev` | `run.sh` 读 `pm.env` 前台跑已装实例；`dev` 是临时 H2 实例，不依赖 `pm.env` |
| — | `doctor` `restore` `diag` `nginx` `paths` | 新增能力 |

直接调旧脚本仍然有效，两者不冲突。

---

## 七、常见问题

**Q：`env` 和 `install` 有什么区别？**
`env` 只补系统依赖（JDK / LibreOffice / MariaDB / 字体），不部署程序，可以反复跑；`install` 会把程序装到 `/opt/ifm` 并注册 systemd。换机器先 `env` 再 `install` 也行，`install` 内部也会做依赖检查。

**Q：`dev` 起不来，提示找不到 jar？**
`dev` 依次找 `./pm-server.jar`、`pm-server/target/pm-server.jar`、`pm-server/pm-boot/target/pm-server.jar`。在仓库里跑要先 `cd pm-server && mvn -DskipTests package`；在发布包里跑直接就有 jar。

**Q：`paths` 搬完数据，旧目录能删吗？**
确认新目录跑稳（浏览器能用、`doctor` 全绿）之后再删。脚本不自动删，防止搬错。

**Q：`doctor` 报中文字体为 0 / PDF 中文变方块？**
`sudo apt install -y fonts-wqy-microhei fonts-wqy-zenhei`，然后 `pm-deploy service restart`。

**Q：`restore` 之后发现恢复错了？**
`/opt/ifm/backups/pre-restore-<时间>/` 里有恢复前的 `db` 和 `files`，手工拷回数据目录再重启即可（脚本没有做「恢复的回退」，因为那等于又覆盖一次）。

**Q：`diag` 的包能直接发给外部吗？**
可以。已脱敏 `JWT_SECRET` 和 `DB_PASSWORD`，不含业务数据、附件内容、用户密码哈希。但仍含内网 IP、主机名、表名与行数，对外分享前按需确认。
