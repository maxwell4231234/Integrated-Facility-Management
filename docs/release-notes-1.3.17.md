## 1.3.17 · 部署目录统一收拢到 `/opt/ifm` 下

本版是**部署布局调整版**，业务功能与 1.3.16 完全一致（无新增 SQL、无表结构变更、无权限码变化，表仍 77 张）。

### 变更

1.3.17 起，原本散落在系统各处的配置、数据、日志、部署备份统一收拢到程序目录 `/opt/ifm` 下（程序文件仍在 `/opt/ifm` 根）：

| 用途 | 旧位置（≤1.3.16） | 新位置（1.3.17+） | 属主 / 权限 |
| --- | --- | --- | --- |
| 配置 | `/etc/ifm/pm.env` | `/opt/ifm/conf/pm.env` | 目录 `root:pm 750`；文件 `pm:pm 600` |
| 数据（db/archive/backup/attachments/cache） | `/var/lib/ifm` | `/opt/ifm/data` | `pm:pm 750` |
| 日志（pm-server.log/stdout.log/stderr.log/backup.log） | `/var/log/ifm` | `/opt/ifm/logs` | `pm:pm 750` |
| 部署备份与升级快照 | `/var/backups/ifm` | `/opt/ifm/backups` | `root:root 750` |

- **脚本默认值同步**：`install.sh`、`upgrade.sh`、`rollback.sh`、`backup.sh`、`run.sh`、`uninstall.sh`、`pm-deploy.sh`、`pm-server.service`、`pm.env.example`、`.env.example`、`application-prod*.yml` 默认路径全部切到新布局；环境变量名不变（`PM_APP_DIR` / `PM_ETC_DIR` / `PM_DATA_DIR` / `PM_LOG_DIR` / `PM_BAK_DIR`），`pm-deploy paths` 仍可把 `data/` 挪到独立数据盘。
- **权限操作收窄**：所有脚本不再对 `/opt/ifm` 整体 `chown -R` / `chmod -R`（只递归 `web/`、`sql/`、`deploy/`、`data/`、`logs/`），避免把 `conf/`、`backups/` 的属主改掉。
- **新增 `deploy/debian/migrate-home.sh`**：旧布局一键迁移。支持 `--dry-run`、`--yes`、`--rollback`；迁移前先把 4 个旧目录与 systemd 单元打包到 `/root/ifm-pre-migrate-<时间>.tar.gz`；停服 → 改写 `pm.env` 与 unit 路径 → 搬目录（同盘 `mv`；跨盘先拷到临时目录、清单校验一致后原子改名再删源）→ `usermod -d /opt/ifm/data pm` → 修正权限 → `daemon-reload` → 启动并轮询 `/api/health`（90 秒）；任一步失败自动反向搬回旧布局并恢复服务。
- **`upgrade.sh` 增加旧布局拦截**：检测到 `/etc/ifm/pm.env` 且 `/opt/ifm/conf/pm.env` 不存在时直接报错并提示先跑 `migrate-home.sh`，避免在旧布局上改错文件。
- **`uninstall.sh` 行为调整**：默认只删程序文件，保留 `/opt/ifm/{conf,data,logs,backups}`；`--purge` 才全部删除，删前把四项打包到 `/root/ifm-databak-<时间>.tar.gz`；`--drop-db` 仍只在 `--purge` 下生效。
- **Docker 不变**：`deploy/docker/` 的镜像与容器内路径（`/etc/ifm/pm.env`、`/data` 卷）保持原样，仅版本号升到 1.3.17。
- **systemd 单元**：仍保留在 `/etc/systemd/system/pm-server.service`，单元里的 `EnvironmentFile` / `HOME` / `ReadWritePaths` / stdout、stderr 均指向 `/opt/ifm/{conf,data,logs}`；MariaDB 仍在 `/var/lib/mysql`、库仍 `pm_portal`，nginx `/etc/nginx`、cron `/etc/cron.d/ifm-backup`、logrotate `/etc/logrotate.d/ifm` 位置不变（若启用，其内容指向新日志路径）。

### 升级必读（已有旧布局安装必须先迁移）

标准发布包 `IFM-1.3.17.tar.gz` 不再兼容直接覆盖旧布局，按下面顺序执行：

```bash
# 0) 上传并解压新包（以下示例 /root/IFM-1.3.17）
cd /root && tar -xzf IFM-1.3.17.tar.gz

# 1) 先演练，确认迁移计划（不动任何文件）
sudo /root/IFM-1.3.17/deploy/debian/migrate-home.sh --dry-run

# 2) 正式迁移旧布局 → /opt/ifm/{conf,data,logs,backups}
#    自动全量备份到 /root/ifm-pre-migrate-<时间>.tar.gz；失败自动回退
sudo /root/IFM-1.3.17/deploy/debian/migrate-home.sh --yes

# 3) 复核：健康检查、目录权限、旧目录已消失
curl -s http://127.0.0.1:<端口>/api/health
ls -ld /opt/ifm /opt/ifm/conf /opt/ifm/data /opt/ifm/logs /opt/ifm/backups
ls -l /opt/ifm/conf/pm.env

# 4) 用新包内 upgrade.sh 升级到 1.3.17（旧 /opt/ifm 里的脚本默认路径还是旧的，不要用）
sudo /root/IFM-1.3.17/deploy/debian/upgrade.sh /root/IFM-1.3.17
```

- 迁移完成后旧服务（1.3.16）即可在新布局下运行，随后升级为 1.3.17；回滚点位于 `/opt/ifm/backups/<时间>`。
- 如需退回旧布局：`sudo /root/IFM-1.3.17/deploy/debian/migrate-home.sh --rollback`（会重新停服、回迁目录并改写配置/单元路径）。
- 全新安装：直接执行新包内 `install.sh` 即可，默认就是新布局与上述权限。
- 若 1.3.16 曾启用 nginx / cron / logrotate：迁移后确认 nginx 配置里的日志仍正常（站点配置未改）、`/etc/cron.d/ifm-backup` 若启用需把日志重定向路径从 `/var/log/ifm/backup.log` 改为 `/opt/ifm/logs/backup.log`（`pm-deploy backup --cron` 会按新 `LOG_DIR` 自动重写）、`/etc/logrotate.d/ifm` 同理重跑生成即可。

### 验证

- 脚本语法：全部 `deploy/debian/*.sh` 通过 `bash -n`。
- 迁移脚本本地演练（覆盖 `--dry-run`、同盘 `mv`、强制跨盘拷贝路径、`--rollback`、迁移中途失败自动回退）：目录与隐藏文件（`.config` 等）完整迁移，`pm.env` 与 unit 路径改写正确，权限（`conf` 750 / `pm.env` 600 / `backups` 750）符合约定；失败回退后旧目录与旧配置、服务状态恢复。
- 安装演练：`IFM-1.3.17` 解压包用 `PREFIX` 安装通过，生成 `/opt/ifm` 下 `conf/data/logs/backups` 新布局及对应 unit；用新布局 `run.sh` 启动 1.3.17 实例，`/api/health` UP 1.3.17，`/` 与 `/m/` 均返回 200。
- 功能回归（无 Java/前端业务代码改动）：inventory 21/21、schedule 195/195、contract 143/143、training 102/102、project 163/163、task 105/105、doc 121/121、inspection 20/20（基线 H2 副本 8088），maintenance 17/17（新布局 1.3.17 实例 18094）。
- 发布包：`release/IFM-1.3.17.tar.gz`（70M，sha256 `b85e7571be08f39de51f976bb30c39cd64ad6c09cb0bc7f0bd5487814845c0c9`），包内 `install.sh` / `migrate-home.sh` / `upgrade.sh` / `uninstall.sh` / `pm-deploy.sh` 与工作区一致。
- 生产上线（迁移 + 升级）待用户确认后执行，结果记录到后续提交与记忆。
