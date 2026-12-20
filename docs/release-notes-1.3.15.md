## 1.3.15 · 部署标识统一改名：`pm-portal` → `IFM` / `ifm`

本版是**部署层与发布包的标识改名版**，业务功能与 1.3.14 完全一致（无新增 SQL、无 DDL、无权限码变化）。
仓库内所有 `pm-portal` 字面量统一替换，规则如下：

| 类别 | 旧 | 新 |
| --- | --- | --- |
| 服务器目录（小写） | `/opt/pm-portal`、`/etc/pm-portal`、`/var/lib/pm-portal`、`/var/log/pm-portal`、`/var/backups/pm-portal`、`/data/pm-portal` | `/opt/ifm`、`/etc/ifm`、`/var/lib/ifm`、`/var/log/ifm`、`/var/backups/ifm`、`/data/ifm` |
| 配置/站点/日志 | `/etc/nginx/sites-*/pm-portal.conf`、`pm-portal.access.log`、`/etc/cron.d/pm-portal-backup`、`/etc/logrotate.d/pm-portal`、`pm-portal.crt` / `pm-portal.key` | `ifm.conf`、`ifm.access.log`、`/etc/cron.d/ifm-backup`、`/etc/logrotate.d/ifm`、`ifm.crt` / `ifm.key` |
| 发布包/安装包（大写显示名） | `release/pm-portal-<版本>/`、`pm-portal-<版本>.tar.gz`（+ `.sha256`）、`pm-portal-<版本>.docker.tar.gz` | `release/IFM-<版本>/`、`IFM-<版本>.tar.gz`（+ `.sha256`）、`IFM-<版本>.docker.tar.gz` |
| 服务器备份包 | `/var/backups/pm-portal/pm-portal-<时间戳>.tar.gz` | `/var/backups/ifm/ifm-<时间戳>.tar.gz` |
| Docker | 镜像/容器/服务 `pm-portal`、卷 `pm-portal-data` | 镜像/容器/服务 `ifm`、卷 `ifm-data`（Docker 镜像名必须小写） |

**未改名**（不含 `pm-portal` 字面量，保持兼容）：systemd 服务名 `pm-server`、系统用户 `pm`、环境变量前缀 `PM_*`、
MariaDB 库名 `pm_portal`、应用端口 8080（生产 18183）。

### 升级必读（重要：路径已变）

- 新装：直接解压 `IFM-<版本>.tar.gz`，按 `deploy/debian/README-安装说明.md` 执行 `install.sh`（默认目录已是 `/opt/ifm` 等）。
- **已有旧路径部署（如生产机 192.168.1.63）必须先迁移目录，再用新包升级**：
  1. 备份当前数据：`sudo /opt/pm-portal/deploy/debian/pm-deploy.sh backup`
  2. 停服并搬迁目录：`systemctl stop pm-server`，`mv /opt/pm-portal /opt/ifm`、`mv /etc/pm-portal /etc/ifm`、
     `mv /var/lib/pm-portal /var/lib/ifm`、`mv /var/log/pm-portal /var/log/ifm`、`mv /var/backups/pm-portal /var/backups/ifm`
     （若有 `/data/pm-portal` 数据盘目录同样改名）。
  3. 旧备份包改名以匹配新脚本的 `ifm-*.tar.gz` 检索：在 `/var/backups/ifm` 下把 `pm-portal-*` 重命名为 `ifm-*`。
  4. 改配置与 systemd 单元里的旧路径：对 `/etc/ifm/pm.env` 与 `/etc/systemd/system/pm-server.service`
     执行 `sed -i 's#/opt/pm-portal#/opt/ifm#g; s#/etc/pm-portal#/etc/ifm#g; s#/var/lib/pm-portal#/var/lib/ifm#g; s#/var/log/pm-portal#/var/log/ifm#g; s#/var/backups/pm-portal#/var/backups/ifm#g; s#/data/pm-portal#/data/ifm#g'`，
     然后 `systemctl daemon-reload && systemctl start pm-server`，确认 `/api/health` 正常。
  5. 若启用了 nginx / cron / logrotate：站点软链与配置改名 `ifm.conf`、`/etc/cron.d/ifm-backup`、`/etc/logrotate.d/ifm`，
     证书改名 `ifm.crt` / `ifm.key` 并同步 nginx 配置，`nginx -t && systemctl reload nginx`。
  6. 迁移完成后再上传 `IFM-1.3.15.tar.gz` 到 `/tmp/`，用**包里**的脚本升级：
     `sudo /tmp/IFM-1.3.15/deploy/debian/upgrade.sh /tmp/IFM-1.3.15`（备份/回滚点均落在 `/var/backups/ifm`）。
- **登录态**：`application.yml` 的默认 JWT 密钥字面量随更名改为 `ifm-secret-...`；若 `pm.env` 未显式配置 `JWT_SECRET`，
  升级/重启后原有登录令牌失效，需重新登录。
- 无新增迁移脚本、表结构不变（业务表 77 张）、权限码不变。

### 验证

- 本地 8087 H2 副本（`/tmp/pm-opt11`）用新构建 jar 跑 `smoke-contract.mjs` 等回归全部通过（回归结果见提交记录）。
- 生产迁移与 `1.3.14 → 1.3.15` 升级记录见 `docs/六模块-优化清单.md` / `.workbuddy/memory`。
