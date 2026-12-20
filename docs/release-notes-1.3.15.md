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

- 本地回归（全新 H2 副本 `/tmp/pm-opt12` + 8088，新构建 jar）：9 个冒烟脚本全部通过——inventory 21/21、schedule 195/195、contract 143/143、training 102/102、project 163/163、task 105/105、doc 121/121、maintenance 17/17、inspection 20/20。
- Release 校验：commit `21f4caf`，`check-migrations` 与 `release` 两个 workflow 均 success；`v1.3.15` 附件 `IFM-1.3.15.tar.gz` 与 `.sha256` 一致（摘要 `sha256:890c455f68077918445af5655eca71f3f071c8f2be8fdb6921a6efb258687962`）。
- 生产 `192.168.1.63` 迁移（2026-12-20 09:31）：先做全量备份 `ifm-20261220-093102.tar.gz`（13M），停服搬迁 5 个目录并改名备份包，改写 `/etc/ifm/pm.env` 与 systemd 单元路径，`usermod -d /var/lib/ifm pm`，`daemon-reload` 后启动；1.3.14 在新路径 health UP，随后上传本地构建包（sha256 `5e280a09…`，远程校验一致）用包内 `upgrade.sh` 升级到 `1.3.15`（回滚点 `/var/backups/ifm/20261220093130`）。
- 生产复核：`/api/health` UP `1.3.15`、`/` 与 `/m/` 200、77 张表；数据基线不变（mnt_item 52 / mnt_work 132 / mnt_report 6 / trn_plan 35 / ctr_contract alive 0 / prj_project alive 10 / doc_file alive 9 / tsk_* 0 / sys_user 5 / sys_role 4 / sys_archive_record 195 / 附件 106 文件 12,722,779 B / 归档任务目录 2 文件）；升级后日志无 ERROR/Exception；`/etc/ifm/pm.env` 属主 `pm:pm` 权限 `600`，`JWT_SECRET` 已显式配置故登录态不受默认密钥字面量变化影响。
