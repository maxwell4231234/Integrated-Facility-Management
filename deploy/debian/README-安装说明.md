# 综合设施管理 IFM · Debian 13 安装说明

> 适用版本：v1.0.0
> 目标系统：**Debian 13 (trixie)**，全新最小化安装（netinst）即可
> 文档日期：2026-11-30
>
> **日常部署建议先用引导程序 `deploy/debian/pm-deploy.sh`**（菜单式：环境检测 / 依赖补装 / 路径设置 / 安装 / 升级 / 备份 / 恢复 / 巡检 / 诊断 / nginx），
> 说明见 **`README-部署引导.md`**。本文档保留为**手工安装与运维的完整参考**，两者命令可混用。

---

## 目录

1. [交付物清单](#一交付物清单)
2. [服务器要求](#二服务器要求)
3. [全新 Debian 13 的系统准备](#三全新-debian-13-的系统准备)
4. [上传安装包](#四上传安装包)
5. [一键安装](#五一键安装)
6. [安装后验证](#六安装后验证)
7. [首次使用配置](#七首次使用配置)
8. [日常运维](#八日常运维)（含 [8.7 升级到新版本](#87-升级到新版本)、备份恢复、故障处置）
9. [域名、反向代理与 HTTPS（可选）](#九域名反向代理与-https可选)
10. [防火墙与安全加固](#十防火墙与安全加固)
11. [故障排查](#十一故障排查)
12. [目录、端口与卸载](#十二目录端口与卸载)
13. [附录 A：不用脚本的手工安装](#附录-a不用脚本的手工安装)
14. [附录 B：从旧版本升级](#附录-b从旧版本升级)

---

## 一、交付物清单

安装包文件名形如 `IFM-1.0.0-debian13.tar.gz`，解压后结构固定：

```
IFM-1.0.0/
├── pm-server.jar                 后端程序（Spring Boot 3.3 + 内置 Tomcat + 内置前端托管）
├── web/                          前端静态产物（Vue 3 构建结果）
│   ├── index.html
│   └── assets/
├── sql/
│   ├── 01-schema-mariadb.sql     基础结构（MariaDB 10.6+ / Debian 13 自带）—— 只有基础表
│   ├── 01-schema-mysql.sql       基础结构（MySQL 8.x 外部实例用）
│   ├── migrations.conf           ★ 增量脚本清单：装库和升级都按它执行，唯一权威
│   ├── 08-file-storage.sql       文件存储（mnt_report_photo 等）
│   ├── 11-inventory.sql          仓库管理建表
│   ├── 12-task.sql               工程任务建表
│   └── 13-supplier.sql           供应商管理建表 + inv_supplier 存量迁移
├── deploy/debian/
│   ├── install.sh                一键安装（本文档第五章）
│   ├── upgrade.sh                升级（含自动回滚）
│   ├── rollback.sh               手动回滚
│   ├── backup.sh                 备份（可挂 cron）
│   ├── uninstall.sh              卸载
│   ├── run.sh                    前台运行（无 systemd 或排障时用）
│   ├── pm-server.service         systemd 单元模板
│   ├── pm.env.example            环境变量模板
│   └── nginx-pm.conf.example     nginx 站点模板
├── README-安装说明.md            本文档
└── VERSION                       版本号
```

**不需要额外准备**：不用装 Tomcat、不用装 nginx、不用单独部署前端——`pm-server.jar` 一个进程同时提供接口与页面。

---

## 二、服务器要求

| 项目 | 最低 | 推荐 | 说明 |
|---|---|---|---|
| CPU | 2 核 | 4 核 | 导出 Excel、转 PDF 是 CPU 密集型 |
| 内存 | 2 GB | 4 GB | 2 GB 需把 `-Xmx` 调到 1024m；LibreOffice 转换另占 200–400 MB |
| 磁盘 | 20 GB | 50 GB + | 归档 PDF 与附件长期堆积，建议单独数据盘挂 `/opt/ifm/data` |
| 系统 | Debian 13 (trixie) amd64 | 同左 | arm64 也能跑（纯 Java + H2） |
| 网络 | 内网可达 | 固定 IP 或域名 | 首次安装需要外网访问 Debian 源 |

端口占用：

| 端口 | 用途 | 是否必需 |
|---|---|---|
| 8080 | 应用 HTTP（可改） | 必需 |
| 80 / 443 | nginx 反向代理 | 可选（启用 `--with-nginx` 时） |
| 3306 | MariaDB | 仅 `--db mariadb` 时，只监听 127.0.0.1 |

---

## 三、全新 Debian 13 的系统准备

刚装好的 Debian 13 只保证能登录，下面几步做完再装程序。

### 3.1 确认系统版本

```bash
cat /etc/os-release
# 期望看到：PRETTY_NAME="Debian GNU/Linux 13 (trixie)"
uname -m          # x86_64 或 aarch64 都可以
```

### 3.2 切换到国内 apt 源（可选，但强烈建议）

Debian 13 默认源在国内很慢，装 LibreOffice 那一步会卡很久。

```bash
cp /etc/apt/sources.list /etc/apt/sources.list.bak 2>/dev/null || true

cat > /etc/apt/sources.list <<'EOF'
deb http://mirrors.aliyun.com/debian/ trixie main contrib non-free non-free-firmware
deb http://mirrors.aliyun.com/debian/ trixie-updates main contrib non-free non-free-firmware
deb http://mirrors.aliyun.com/debian/ trixie-backports main contrib non-free non-free-firmware
deb http://mirrors.aliyun.com/debian-security/ trixie-security main contrib non-free non-free-firmware
EOF

apt update
```

> Debian 13 默认使用新的 deb822 格式（`/etc/apt/sources.list.d/debian.sources`）。
> 如果你的系统里存在该文件，请改那个文件而不是新建 `sources.list`，否则会重复。

### 3.3 设置时区与主机名

```bash
timedatectl set-timezone Asia/Shanghai
timedatectl status | grep "Time zone"

hostnamectl set-hostname pm-server      # 按实际命名
```

### 3.4 安装基础工具

```bash
apt install -y curl ca-certificates vim tar
```

> `install.sh` 会自己装 curl/tzdata，这里只是为了后面下载/排障方便。

### 3.5 确认没有其他程序占用 8080

```bash
ss -lntp | grep -E ':8080|:80' || echo "8080/80 空闲"
```

---

## 四、上传安装包

### 4.1 从本机上传（在**本机**执行）

```bash
# scp 方式
scp IFM-1.0.0-debian13.tar.gz root@<服务器IP>:/root/

# Windows 上用 WinSCP / MobaXterm 也可以，传到 /root 即可
```

### 4.2 在服务器上解压

```bash
cd /root
tar -xzf IFM-1.0.0-debian13.tar.gz
cd IFM-1.0.0
ls -lh
# 应该看到 pm-server.jar / web / sql / deploy / README-安装说明.md / VERSION
```

### 4.3 校验完整性（可选）

```bash
# 本机与服务器分别执行，比对输出
sha256sum pm-server.jar
du -sh web
```

---

## 五、一键安装

### 5.1 先选数据库形态

这是唯一需要你做决定的地方：

| 形态 | 参数 | 适用场景 | 优点 | 限制 |
|---|---|---|---|---|
| **MariaDB** | `--db mariadb`（默认） | **发布包标准形态**：正式部署、要接 BI/报表、数据量较大 | Debian 13 官方源自带，装完即用；备份不停服 | 需要多做一次库初始化 |
| **内置 H2 文件库** | `--db h2` | 本机测试、单机小规模、并发 < 50、数据量 < 20 万行 | 零依赖，一条命令跑起来；备份=拷目录 | 不支持多实例、不支持 DBA 直接连库做报表 |
| **MySQL 8.x** | `--db mysql` | 已有 MySQL 8 实例（本机或远程） | 与原开发环境一致 | **Debian 13 官方源没有 MySQL 8**，必须加 Oracle 第三方源或连远程实例 |

> **为什么默认是 MariaDB？**
> 部署策略是「本机测试用 H2，发布包默认 MariaDB」。Debian 13 的 `default-mysql-server` 实际就是 MariaDB，
> 官方源直接装、无需第三方源；标准 SQL 库便于接 BI/报表，且备份用 `mariadb-dump` **不停服**（H2 备份必须短暂停服）。
> 只想本机跑一下看效果，用 `--db h2`，或者直接 `pm-deploy dev`。

### 5.2 安装（默认 MariaDB）

```bash
cd /root/IFM-1.0.0
chmod +x deploy/debian/*.sh

sudo ./deploy/debian/install.sh --port 8080          # 默认 MariaDB
# 本机测试用 H2： sudo ./deploy/debian/install.sh --db h2 --port 8080
```

脚本会依次做 9 步，全程约 3–8 分钟（主要耗在装 LibreOffice）：

```
1/9 环境检查      确认 Debian 13 / root / 安装包完整
2/9 系统依赖      装 openjdk-21-jre-headless、curl、LibreOffice、中文字体
3/9 时区          设为 Asia/Shanghai
4/9 用户与目录    建系统用户 pm，建 /opt/ifm、/opt/ifm/data、/opt/ifm/logs
5/9 部署文件      jar → /opt/ifm/，web → /opt/ifm/web
6/9 配置文件      生成 /opt/ifm/conf/pm.env（含随机 JWT_SECRET）
7/9 数据库        H2 无需操作；MariaDB 则建库建账号
8/9 systemd       注册 pm-server.service（开机自启）
9/9 nginx         默认跳过
然后启动服务并轮询 /api/health
```

看到下面这段就是成功了：

```
============================================================
 安装完成 · IFM 综合设施管理 1.0.0
============================================================
  访问地址    : http://192.168.1.100:8080/
  健康检查    : http://192.168.1.100:8080/api/health
  默认账号    : admin / Admin@123      ← 登录后立刻改密码
  管理密码    : Manage@123             ← 删除/作废等高危操作要用
```

### 5.3 安装（MariaDB）

```bash
cd /root/IFM-1.0.0
sudo ./deploy/debian/install.sh --db mariadb --port 8080
```

额外做的事：
- `apt install mariadb-server mariadb-client`
- `systemctl enable --now mariadb`
- 导入 `sql/01-schema-mariadb.sql`（基础 42 张表），再按 `sql/migrations.conf`
  顺序补跑增量脚本（文件存储 / 仓库 / 工程任务 / 供应商 …），最终 60 张表左右
- 建库账号 `pm@localhost`，随机密码写入 `/opt/ifm/conf/pm.env`

> **别再只导 01-schema**：它只到维保报告模块为止，后加模块都在 `sql/NN-*.sql` 里。
> 唯一权威清单是 `sql/migrations.conf`，`install.sh` 和 `upgrade.sh` 都读它。

> 如果 MariaDB 里**已存在** `pm_portal` 库，脚本会跳过导入，避免覆盖生产数据。
> 想强制重建：先 `mariadb -e "DROP DATABASE pm_portal"` 再重跑。

### 5.4 安装（已有 MySQL 8）

```bash
# 1) 在建好的库上导入基础结构
mysql -h<host> -u<user> -p < sql/01-schema-mysql.sql

# 2) 按清单补跑增量脚本（01-schema-mysql.sql 缺 inv_ 等表，必须补）
cd sql && for f in $(grep -vE '^[[:space:]]*(#|$)' migrations.conf); do
  mysql -h<host> -u<user> -p pm_portal < "$f"
done

# 3) 再安装，指定连接信息（交互式写入 pm.env）
sudo ./deploy/debian/install.sh --db mysql --port 8080
sudo vim /opt/ifm/conf/pm.env     # 填 DB_HOST/DB_PORT/DB_USER/DB_PASSWORD
sudo systemctl restart pm-server
```

> 所有增量脚本都是幂等的（`IF NOT EXISTS` / 条件 ALTER / `NOT EXISTS` 去重），
> 重复执行不会破坏存量数据，所以第 2 步多跑几遍也无妨。

### 5.5 常用参数

```bash
sudo ./deploy/debian/install.sh --help

  --db h2|mariadb|mysql   数据库形态，默认 h2
  --port 8080             应用端口
  --with-nginx            同时配置 nginx 80 端口反代
  --server-name 名称      nginx server_name（域名或 IP）
  --no-office             不装 LibreOffice（Word/Excel 无法在线预览）
  --no-apt                跳过 apt（依赖已手工装好）
  --yes                   全默认不交互
  --dry-run               只打印不执行，先看看会改什么
```

想在正式安装前先看一眼动作，用 `--dry-run`：

```bash
sudo ./deploy/debian/install.sh --db h2 --dry-run
```

---

## 六、安装后验证

### 6.1 三条命令确认服务健康

```bash
# 1) 服务状态：应是 active (running)
systemctl status pm-server --no-pager

# 2) 健康检查：应返回 {"status":"UP",...}
curl -s http://127.0.0.1:8080/api/health

# 3) 首页：应是 200 且 text/html
curl -s -o /dev/null -w '%{http_code} %{content_type}\n' http://127.0.0.1:8080/
```

### 6.2 浏览器登录并走一遍点检

用浏览器打开 `http://<服务器IP>:8080/`，用 `admin / Admin@123` 登录，按下表逐项点一遍：

| # | 检查项 | 预期结果 |
|---|---|---|
| 1 | 首页（工作台） | 六个模块卡片全部可点，无「建设中」 |
| 2 | 项目管理 → 台账 | 有数据，分页正常 |
| 3 | 合同管理 → 台账 | 有数据，能打开详情 |
| 4 | 维保管理 → 本月计划 | 有数据，能看工单 |
| 5 | 培训管理 → 台账 | 有数据 |
| 6 | 作业文件 → 台账 | 有 9 份演示文件，能点「版本」「预览」 |
| 7 | 作业文件 → 预览 | PDF 正常显示中文（不出现方块/空白） |
| 8 | 任意列表 → 导出 Excel | 下载得到 xlsx，中文不乱码 |
| 9 | 新建一条记录 | 弹出「管理密码」框，输入 `Manage@123` 后保存成功 |
| 10 | 系统管理 → 用户管理 | 能看到账号列表 |

第 7 项特别重要：**PDF 预览中文变方块**说明中文字体没装上，执行
`sudo apt install -y fonts-wqy-microhei fonts-wqy-zenhei` 后重启服务即可。
**预览空白/转圈**说明 LibreOffice 没装，执行
`sudo apt install -y --no-install-recommends libreoffice-writer libreoffice-calc libreoffice-impress` 后重启。

### 6.3 从其他机器访问不通？

见 [十一、故障排查](#十一故障排查) 第 1 条（防火墙）。

---

## 七、首次使用配置

安装完第一件事不是录数据，是**把默认账号处理掉**。

### 7.1 改掉 admin 密码

登录 → 右上角头像 → 修改密码。新密码要求：8 位以上，含大小写字母与数字。

### 7.2 处理演示账号

系统初始化时预置了几个演示账号（工程师、操作工等），这些账号密码是弱口令。
进「系统管理 → 用户管理」：

- 本单位要用的：改密码、改姓名岗位
- 不用的：点「停用」（不要直接删，删除需要管理密码且历史记录会失去关联人）

### 7.3 核对组织与岗位

「系统管理 → 组织架构 / 岗位管理」里把演示的部门、岗位改成实际的。
**这一步要在录业务数据之前做**，因为项目、维保计划都要挂岗位。

### 7.4 关于管理密码

删除、作废、批量导入这类不可逆操作，系统会再要一次「管理密码」（默认 `Manage@123`），
输入后 30 分钟内免重复输入。

管理密码存在数据库 `sys_manage_pwd` 表里（BCrypt 哈希），**没有界面修改入口**。
如需更换，由实施人员生成新哈希后更新该表第 1 行，或联系开发方处理。
日常建议：不要把这个密码写在便签上贴在显示器旁。

### 7.5 导入真实数据

各模块列表页右上角「导入」按钮支持 Excel 批量导入，模板点「下载模板」获取。
建议顺序：组织/岗位 → 人员 → 项目 → 合同 → 维保计划 → 作业文件。

---

## 八、日常运维

### 8.1 服务启停

```bash
sudo systemctl start pm-server      # 启动
sudo systemctl stop pm-server       # 停止（会等 45 秒让请求处理完）
sudo systemctl restart pm-server    # 重启（改完 pm.env 必须重启）
sudo systemctl status pm-server     # 状态
sudo systemctl enable pm-server     # 开机自启（安装时已设）
```

### 8.2 看日志

```bash
# 实时跟踪应用日志
sudo tail -f /opt/ifm/logs/pm-server.log

# systemd 侧（启动失败先看这个）
sudo journalctl -u pm-server -n 100 --no-pager

# 崩溃堆栈在 stderr
sudo tail -50 /opt/ifm/logs/stderr.log
```

排障时可以临时停掉 systemd 服务、用 `run.sh` 前台跑，日志直接打屏（Ctrl+C 退出）：

```bash
sudo systemctl stop pm-server
sudo -u pm /opt/ifm/deploy/debian/run.sh          # 前台运行
sudo -u pm /opt/ifm/deploy/debian/run.sh --check  # 只检查配置，不启动
```

> `run.sh` 按 systemd 的语义解析 `pm.env`（第一个 `=` 右边整段都是值）。
> 不要自己用 `set -a; . pm.env` 去加载——`JAVA_OPTS` 里带空格，bash 会把后面几段当成命令执行。

日志没有自动轮转。建议装 logrotate：

```bash
sudo tee /etc/logrotate.d/ifm >/dev/null <<'EOF'
/opt/ifm/logs/*.log {
    daily
    rotate 30
    compress
    delaycompress
    missingok
    notifempty
    copytruncate
}
EOF
```

### 8.3 改配置

所有可调项都在 `/opt/ifm/conf/pm.env`：

```bash
sudo vim /opt/ifm/conf/pm.env
sudo systemctl restart pm-server
```

常见调整：

| 需求 | 改哪一项 |
|---|---|
| 换端口 | `SERVER_PORT=9090` |
| 内存不足 / 给太大 | `JAVA_OPTS=... -Xmx1024m ...` |
| 换 JWT 密钥（所有人强制重登） | `JWT_SECRET=<openssl rand -hex 32>` |
| 换数据库 | `SPRING_PROFILE=prod` + `DB_*` 一组 |
| 归档目录挪到大盘 | `PM_ARCHIVE_ROOT=/data/pm/archive`（记得 chown pm） |

### 8.4 备份

```bash
# 手工备份一次
sudo /opt/ifm/deploy/debian/backup.sh

# 备份到 NAS 并保留 30 份
sudo /opt/ifm/deploy/debian/backup.sh /mnt/nas/pm-bak --keep 30
```

备份内容：数据库 + `archive/`（归档 PDF）+ `attachments/`（附件）+ `pm.env`。
输出到 `/opt/ifm/backups/ifm-<时间戳>.tar.gz`。

**注意**：H2 模式下备份会短暂停服（10–30 秒）以保证数据库文件一致。
所以挂 cron 要放在凌晨：

```bash
sudo crontab -e
# 每天 02:30 备份，保留 14 份
30 2 * * * /opt/ifm/deploy/debian/backup.sh --keep 14 >> /opt/ifm/logs/backup.log 2>&1
```

MariaDB 模式用 `mariadb-dump`，不停服，可以放到任意时间。

### 8.5 恢复

```bash
# 1) 看有哪些备份
ls -lht /opt/ifm/backups/

# 2) 停服务
sudo systemctl stop pm-server

# 3) 解包
sudo mkdir -p /tmp/restore && cd /tmp/restore
sudo tar -xzf /opt/ifm/backups/ifm-20261130-023000.tar.gz

# 4) H2 模式：覆盖数据库与文件目录
sudo rm -rf /opt/ifm/data/db
sudo cp -a db /opt/ifm/data/db
sudo cp -a files/archive /opt/ifm/data/ 2>/dev/null || true
sudo cp -a files/attachments /opt/ifm/data/ 2>/dev/null || true
sudo chown -R pm:pm /opt/ifm/data

# 5) MariaDB 模式：导回去
# sudo gunzip -c db.sql.gz | mariadb pm_portal

# 6) 启动并验证
sudo systemctl start pm-server
curl -s http://127.0.0.1:8080/api/health
```

### 8.6 磁盘占用监控

归档 PDF 和附件会持续增长，建议监控：

```bash
du -sh /opt/ifm/data/*
df -h /opt/ifm/data
```

`archive/` 增长过快通常是导出归档频繁，可按年份清理旧归档（先备份再删）。

### 8.7 升级到新版本

**先看清现在跑的是哪一版**：

```bash
cat /opt/ifm/VERSION
curl -s http://127.0.0.1:8080/api/health      # 里面也有 version 字段
```

两者应一致。如果 `health` 里的版本和 `VERSION` 文件不一样，说明 `pm.env` 里的 `PM_VERSION` 没跟上，改一下再重启即可。

#### 8.7.1 升级前

| # | 事项 | 命令 / 说明 |
|---|---|---|
| 1 | 拿到新包并核对版本 | `tar -xzf IFM-1.0.1-debian13.tar.gz && cat IFM-1.0.1/VERSION` |
| 2 | 挑维护窗口 | 升级会**停服务约 30–90 秒**，别在工作时间做 |
| 3 | 手工备份一次（双保险） | `sudo /opt/ifm/deploy/debian/backup.sh` |
| 4 | 看一眼磁盘 | `df -h /opt/ifm/backups`，升级要额外留出「jar + web + 数据库」的空间 |

#### 8.7.2 执行升级

```bash
# 1) 上传新包到 /root 并解压
cd /root && tar -xzf IFM-1.0.1-debian13.tar.gz

# 2) 先演练一遍，看看它会改什么（不动任何文件）
sudo /opt/ifm/deploy/debian/upgrade.sh /root/IFM-1.0.1 --dry-run

# 3) 正式升级
sudo /opt/ifm/deploy/debian/upgrade.sh /root/IFM-1.0.1
```

正常输出：

```
== 1/5 检查 ==
  当前版本：1.0.0
  目标版本：1.0.1
  [ OK ] 安装包 jar 正常（58 MB）
  [ OK ] 备份空间充足（需约 91 MB，可用 15596 MB）
== 2/5 备份程序文件 ==
  [ OK ] jar / web / VERSION / pm.env → /opt/ifm/backups/20261130214534
== 3/5 停服务与数据库 ==
  [ OK ] 服务已停止
  [ OK ] 数据库快照：/opt/ifm/backups/20261130214534/db
== 4/5 替换文件 ==
  [ OK ] jar / web / sql / deploy 已更新（/opt/ifm/conf/pm.env 未改动）
== 5/5 启动与自检 ==
  [ OK ] 升级成功：1.0.0 → 1.0.1
  {"status":"UP","app":"pm-server","version":"1.0.1",...}
```

#### 8.7.3 它到底做了什么

| 步骤 | 动作 | 安全措施 |
|---|---|---|
| 1 检查 | 校验新包 jar 头与体积（拦上传中断的半截文件）、版本是否相同、备份空间是否够 | 不通过直接中止，**不碰任何文件** |
| 2 备份 | 拷 jar / web / VERSION / pm.env | 服务仍在跑，不影响使用 |
| 3 停服 + 快照 | 停服务→拷数据库（H2 只有停了才一致）→执行 `sql/02-*.sql` | 停服务失败即中止，不会出现新旧版混跑 |
| 4 替换 | jar 先写 `.new` 再原子 `mv`；web 整目录换掉 | 半截文件不会顶上生产；`pm.env` 一个字不动 |
| 5 启动 + 自检 | 轮询 `/api/health`，超时 **自动回滚（含数据库）** | 回滚前把失败版本的数据留在 `db.failed-<时间>` 备查 |

备份目录保留最近 5 份（`KEEP_BACKUPS=5` 可调），再老的自动清掉。

#### 8.7.4 升级后验证

```bash
# 版本号应变成新版本，且和 VERSION 文件一致
cat /opt/ifm/VERSION
curl -s http://127.0.0.1:8080/api/health

# 页面能开
curl -s -o /dev/null -w '%{http_code}\n' http://127.0.0.1:8080/

# 抽查一个业务接口（未登录返回 1005 说明接口在）
curl -s http://127.0.0.1:8080/api/doc/files
```

浏览器里再点一遍：登录 → 工作台六个卡片 → 随便打开一个台账 → 预览一份作业文件。

#### 8.7.5 回滚

```bash
# 看有哪些备份（最新在最上面）
ls -lt /opt/ifm/backups/

# 回滚（数据库一起回退）
sudo /opt/ifm/deploy/debian/rollback.sh /opt/ifm/backups/20261130214534

# 只想回程序、不动数据库（确认新版没改表结构时才用）
sudo /opt/ifm/deploy/debian/rollback.sh /opt/ifm/backups/20261130214534 --no-db
```

回滚前会把「当前」再存一份到 `pre-rollback-<时间>`，回滚错了还能再回来；
回滚前的数据库留在 `db.rolled-back-<时间>`，不会直接丢弃。

#### 8.7.6 几个容易踩的点

- **`pm.env` 不会被覆盖**。端口、内存、数据库密码这些改过的值都保留；只有 `PM_VERSION` 这一行会被改成新版本号。
- **H2 的表结构自动对齐**，但只保证「加表 / 加列」这类向前兼容变更。如果新版会删列、改类型，升级说明里一定会写要手工处理——**照说明做**，别指望脚本。
- **MySQL / MariaDB 走 `sql/02-*.sql`**，脚本按文件名顺序执行。执行失败会中止，此时服务是停着的，先回滚或手工处理后 `systemctl start pm-server`。
- **跨主版本（1.x → 2.x）别直接上生产**，先在测试机跑一遍，并确认数据库能回退。
- **同版本重装**会二次确认。想重装同一版本，用 `install.sh` 更干净（它不会动数据库）。
- 升级脚本本身也在被替换：`deploy/debian/*.sh` 会随新包更新，所以下个版本能用上新脚本的修复。

---

## 九、域名、反向代理与 HTTPS（可选）

不用 nginx 也能跑（直接访问 8080）。需要 80 端口、域名或 HTTPS 时才装。

### 9.1 安装时一并配置

```bash
sudo ./deploy/debian/install.sh --db h2 --with-nginx --server-name pm.example.com
```

### 9.2 已装好后补配 nginx

```bash
sudo apt install -y nginx
sudo cp /opt/ifm/deploy/debian/nginx-pm.conf.example /etc/nginx/sites-available/ifm.conf
sudo vim /etc/nginx/sites-available/ifm.conf      # 改 server_name
sudo ln -sf /etc/nginx/sites-available/ifm.conf /etc/nginx/sites-enabled/
sudo rm -f /etc/nginx/sites-enabled/default
sudo nginx -t && sudo systemctl reload nginx
```

### 9.3 配 HTTPS（Let's Encrypt）

前提：域名已解析到本机，80 端口可从公网访问。

```bash
sudo apt install -y certbot python3-certbot-nginx
sudo certbot --nginx -d pm.example.com
# 按提示填邮箱、同意条款，选「重定向 HTTP 到 HTTPS」
sudo systemctl status certbot.timer     # 确认自动续期已启用
```

内网自签证书场景（不推荐但可用）：用 `openssl` 生成自签证书后在 nginx 里配 `ssl_certificate`，
浏览器首次访问需手动信任。

### 9.4 nginx 关键限制

模板里已经设好，改的时候别删：

```nginx
client_max_body_size 64m;      # 必须 ≥ 应用侧 60MB，否则上传先被 nginx 拦下
proxy_read_timeout 300s;       # 导出 Excel / 归档 PDF 可能跑几分钟
proxy_buffering off;           # 大文件下载走流式
```

---

## 十、防火墙与安全加固

### 10.1 放行端口

Debian 13 默认可能已装 `nftables`，也可能什么都没有。按实际情况选一种：

```bash
# 情况 A：用 ufw
sudo apt install -y ufw
sudo ufw allow 22/tcp
sudo ufw allow 8080/tcp          # 直接用应用端口
# sudo ufw allow 80,443/tcp      # 用 nginx 时改成这两行
sudo ufw enable
sudo ufw status verbose

# 情况 B：用 nftables（Debian 13 默认）
sudo nft add rule inet filter input tcp dport 8080 accept
# 持久化：写进 /etc/nftables.conf 的 filter input 链里
```

### 10.2 只允许内网访问（推荐）

如果系统只在内网用，用 nginx 做来源限制比开公网安全得多：

```nginx
# 在 server 块里加
allow 192.168.0.0/16;
allow 10.0.0.0/8;
deny  all;
```

### 10.3 检查清单

- [ ] `admin` 默认密码已改
- [ ] 演示账号已停用或改密码
- [ ] `pm.env` 权限是 `600` 且属主 `pm`（`ls -l /opt/ifm/conf/pm.env`）
- [ ] `JWT_SECRET` 是随机 64 位（安装脚本已自动生成）
- [ ] 数据库密码不是 `change-me`
- [ ] MariaDB 只监听 127.0.0.1（`ss -lntp | grep 3306`）
- [ ] 已配置每日备份且验证过能恢复
- [ ] 服务器 SSH 已禁用密码登录，改密钥（可选但建议）

---

## 十一、故障排查

### 1. 浏览器打不开页面

按顺序排查：

```bash
# a) 服务在跑吗
systemctl is-active pm-server          # 期望 active

# b) 本机能访问吗
curl -s http://127.0.0.1:8080/api/health

# c) 端口在监听吗，监听在哪个地址
ss -lntp | grep 8080                   # 期望 0.0.0.0:8080 或 *:8080

# d) 防火墙拦了吗
sudo nft list ruleset | grep -i 8080
sudo ufw status
```

如果 b 通、c 显示只监听 `127.0.0.1:8080`，说明绑到了回环地址——检查 `pm.env` 里有没有
`SERVER_PORT` 之外的 `--server.address=127.0.0.1`。

### 2. 服务启动失败（`systemctl status` 显示 failed）

```bash
sudo journalctl -u pm-server -n 100 --no-pager
sudo tail -50 /opt/ifm/logs/pm-server.log
```

常见原因：

| 报错关键字 | 原因 | 处理 |
|---|---|---|
| `Port 8080 was already in use` | 端口被占 | `ss -lntp \| grep 8080` 找进程，或改 `SERVER_PORT` |
| `Permission denied` + `/opt/ifm/data` | 目录属主不对 | `sudo chown -R pm:pm /opt/ifm/data` |
| `Access denied for user 'pm'` | 数据库密码不对 | 改 `pm.env` 的 `DB_PASSWORD`，或重设库密码 |
| `Communications link failure` | 连不上 MySQL | 检查 `DB_HOST`、3306 是否可达、MySQL 是否在跑 |
| `Database may be already in use` | H2 被另一个进程占用 | `ps -ef \| grep pm-server`，杀掉重复进程 |
| `JWT secret too short` | 密钥太短 | 用 `openssl rand -hex 32` 重新生成 |

### 3. 登录报「用户名或密码错误」

- 确认账号是 `admin`，密码 `Admin@123`（注意大小写，`@` 不是 `a`）
- 改过密码忘了：由管理员进「用户管理 → 重置密码」；没有管理员可用时见下面「重置 admin」

重置 admin 密码（H2 模式，需停服）：

```bash
sudo systemctl stop pm-server
# 用程序自带的 H2 工具连库（jar 内已含 H2）
cd /opt/ifm
sudo -u pm java -cp pm-server.jar -Dloader.main=org.h2.tools.Shell \
  org.springframework.boot.loader.launch.PropertiesLauncher 2>/dev/null || \
  echo "若上面失败，直接删库重来：mv /opt/ifm/data/db /opt/ifm/data/db.bak"
sudo systemctl start pm-server
```

> 更稳妥的做法是恢复最近的备份，而不是手工改密码哈希。

### 4. Excel 导出点了没反应 / 下载 0 字节

- 看 `/opt/ifm/logs/pm-server.log` 有没有 `OutOfMemoryError`
- 内存不够：把 `JAVA_OPTS` 的 `-Xmx` 调大（4 GB 内存机器可用 `-Xmx2048m`）
- nginx 反代时 `proxy_read_timeout` 太小会 504，模板里已设 300s

### 5. 作业文件预览空白 / 中文变方块

```bash
# 有没有 LibreOffice
soffice --version
# 有没有中文字体
fc-list :lang=zh | head
```

缺什么补什么（见 6.2 节），改完 `sudo systemctl restart pm-server`。

如果 `soffice --version` 有输出但预览仍失败，看日志里 `LibreOffice 转 PDF 失败`：

```bash
# 手工试一次，看真实报错
sudo -u pm HOME=/opt/ifm/data soffice --headless --convert-to pdf \
  --outdir /tmp /opt/ifm/data/attachments/<某个docx>
ls -l /tmp/*.pdf
```

最常见原因是 `HOME` 不可写（LibreOffice 要写 `~/.config`）。unit 文件里已设
`Environment=HOME=/opt/ifm/data`，确认没被覆盖。

### 6. 页面能开但接口全 401 / 1005

- 浏览器清一下 localStorage（token 过期或密钥换过）
- 换过 `JWT_SECRET` 后必须重新登录

### 7. 上传附件报 413

nginx 的 `client_max_body_size` 小于应用侧的 60 MB。改成 `64m` 后 `systemctl reload nginx`。

### 8. 时间不对（差 8 小时）

```bash
timedatectl set-timezone Asia/Shanghai
sudo systemctl restart pm-server
```

`pm.env` 里的 `-Duser.timezone=Asia/Shanghai` 已固定 JVM 时区，但数据库连接串也带
`serverTimezone=Asia/Shanghai`，两边要一致。

### 9. 磁盘满了

```bash
df -h
du -sh /opt/ifm/data/*
du -sh /opt/ifm/logs/*
```

优先清理：`/opt/ifm/logs/*.log`（配 logrotate）、`/opt/ifm/data/cache`（预览缓存，可全删，会重建）、
`/opt/ifm/backups` 里过旧的备份。

### 10. 想彻底重装

```bash
# 保留数据
sudo /opt/ifm/deploy/debian/uninstall.sh
# 连数据一起删（会二次确认，并自动压缩备份到 /root）
sudo /opt/ifm/deploy/debian/uninstall.sh --purge
```

### 11. 归档/附件中文文件名报 `Malformed input or input contains unmappable characters`

日志出现 `任务归档失败 ... Malformed input or input contains unmappable characters: 工程任务管理`，
或 `/opt/ifm/data/archive` 下没有新文件。原因是进程 locale 不完整（如系统缺 `LC_TIME=en_DK.UTF-8`），
JVM 的 `sun.jnu.encoding` 退化成了 ASCII，中文路径无法构造。检查并修复：

```bash
grep -E '^(LANG|LC_ALL)=' /opt/ifm/conf/pm.env   # 应输出 C.UTF-8 两行
locale -a | grep -i utf8                           # 至少要有 C.utf8 / en_US.utf8
sudo systemctl restart pm-server
```

老版本升级时 `upgrade.sh` 会自动在 `pm.env` 补齐 `LANG=C.UTF-8` 与 `LC_ALL=C.UTF-8`；
若手工删掉了，补回这两行重启即可（`LC_ALL` 优先级最高，不能只写 `LANG`）。

---

## 十二、目录、端口与卸载

### 12.1 目录约定

1.3.17 起配置、数据、日志、部署备份都统一收在程序目录 `/opt/ifm` 下（不再分散到 `/etc`、`/var/lib`、`/var/log`）：

| 路径 | 内容 | 属主 / 权限 | 备份 |
|---|---|---|---|
| `/opt/ifm/` | 程序（jar、web、sql、deploy、VERSION、README） | `pm:pm` `750` | 不需要（重装即可） |
| `/opt/ifm/conf/` | 配置目录 | `root:pm` `750` | 要 |
| `/opt/ifm/conf/pm.env` | **全部配置与密钥** | `pm:pm` `600` | **要** |
| `/opt/ifm/data/` | 数据根目录（`db/archive/backup/attachments/cache`） | `pm:pm` `750` | **要** |
| `/opt/ifm/data/db/` | H2 数据库文件 | `pm:pm` `750` | **要** |
| `/opt/ifm/data/archive/` | 归档 PDF | `pm:pm` | **要** |
| `/opt/ifm/data/attachments/` | 上传的附件原文件 | `pm:pm` | **要** |
| `/opt/ifm/data/cache/` | 预览缓存（可删） | `pm:pm` | 不要 |
| `/opt/ifm/data/backup/` | 应用内导出备份 | `pm:pm` | 要 |
| `/opt/ifm/logs/` | 日志（`pm-server.log`、`stdout.log`、`stderr.log`、`backup.log`） | `pm:pm` `750` | 可选 |
| `/opt/ifm/backups/` | `backup.sh` 产物、升级快照、诊断包 | `root:root` `750` | 异地存一份 |

> **权限约定**：程序与 `web/`、`data/`、`logs/` 归 `pm:pm`；`conf/` 归 `root:pm`（改配置需 `sudo`），`pm.env` 归 `pm:pm 600`；`backups/` 归 `root:root`（防运行用户误删备份）。**不要**对 `/opt/ifm` 整体 `chown -R`/`chmod -R`。
>
> **从 1.3.16 及以前升级**：旧布局（`/etc/ifm`、`/var/lib/ifm`、`/var/log/ifm`、`/var/backups/ifm`）必须用**新包**里的脚本迁移：
> `sudo /root/IFM-1.3.17/deploy/debian/migrate-home.sh`（先全量备份到 `/root/ifm-pre-migrate-<时间>.tar.gz`，失败自动回退），
> 迁移完再用**新包**的 `upgrade.sh` 升级；旧 `/opt/ifm` 下 1.3.16 的脚本仍指向旧路径，别直接用它。

### 12.2 系统用户

```
用户：pm（系统用户，shell 为 /usr/sbin/nologin，不能登录）
家目录：/opt/ifm/data（LibreOffice 需要可写 HOME）
```

### 12.3 卸载

```bash
# 安全卸载：只删程序文件，保留 conf/、data/、logs/、backups/，重装能接着用
sudo /opt/ifm/deploy/debian/uninstall.sh

# 彻底卸载：删程序 + conf/ + data/ + logs/ + backups/ + 用户
# （删前把四项自动打包到 /root/ifm-databak-<时间>.tar.gz）
sudo /opt/ifm/deploy/debian/uninstall.sh --purge

# 彻底卸载 + 删 MariaDB 库
sudo /opt/ifm/deploy/debian/uninstall.sh --purge --drop-db
```

---

## 附录 A：不用脚本的手工安装

脚本跑不通（比如受限环境不允许执行第三方脚本）时按下面手工做，效果完全一致。

```bash
# ---------- 1. 依赖 ----------
apt update
apt install -y --no-install-recommends \
  openjdk-21-jre-headless curl tzdata ca-certificates \
  libreoffice-writer libreoffice-calc libreoffice-impress \
  fonts-wqy-microhei fonts-wqy-zenhei

# ---------- 2. 用户与目录 ----------
mkdir -p /opt/ifm
useradd --system --create-home --home-dir /opt/ifm/data \
        --shell /usr/sbin/nologin --comment "IFM 综合设施管理" pm

mkdir -p /opt/ifm/web /opt/ifm/conf /opt/ifm/backups \
         /opt/ifm/logs \
         /opt/ifm/data/{db,archive,backup,attachments,cache}

# ---------- 3. 放程序 ----------
install -m 755 pm-server.jar /opt/ifm/pm-server.jar
cp -a web/. /opt/ifm/web/
cp -a sql /opt/ifm/
cp -a deploy /opt/ifm/
echo 1.3.17 > /opt/ifm/VERSION
# 程序与数据/日志归 pm:pm；conf 归 root:pm；backups 归 root:root
chown pm:pm /opt/ifm
chown -R pm:pm /opt/ifm/web /opt/ifm/sql /opt/ifm/deploy /opt/ifm/data /opt/ifm/logs
chown pm:pm /opt/ifm/pm-server.jar /opt/ifm/VERSION
chmod 750 /opt/ifm /opt/ifm/data /opt/ifm/logs
chown root:pm /opt/ifm/conf && chmod 750 /opt/ifm/conf
chown root:root /opt/ifm/backups && chmod 750 /opt/ifm/backups
chmod -R a+rX /opt/ifm/web

# ---------- 4. 配置 ----------
cat > /opt/ifm/conf/pm.env <<EOF
SPRING_PROFILE=prod-h2
SERVER_PORT=8080
JAVA_OPTS=-Xms256m -Xmx1536m -XX:+UseG1GC -Duser.timezone=Asia/Shanghai
PM_DB_DIR=/opt/ifm/data/db
JWT_SECRET=$(openssl rand -hex 32)
PM_WEB_ROOT=/opt/ifm/web
PM_ARCHIVE_ROOT=/opt/ifm/data/archive
PM_BACKUP_ROOT=/opt/ifm/data/backup
PM_ATTACHMENT_ROOT=/opt/ifm/data/attachments
PM_PREVIEW_CACHE=/opt/ifm/data/cache
PM_LOG_FILE=/opt/ifm/logs/pm-server.log
PM_SOFFICE=soffice
EOF
chmod 600 /opt/ifm/conf/pm.env
chown pm:pm /opt/ifm/conf/pm.env

# ---------- 5. systemd ----------
cp deploy/debian/pm-server.service /etc/systemd/system/pm-server.service
sed -i "s#^ExecStart=/usr/bin/java#ExecStart=$(command -v java)#" \
  /etc/systemd/system/pm-server.service
systemctl daemon-reload
systemctl enable --now pm-server

# ---------- 6. 验证 ----------
sleep 20
curl -s http://127.0.0.1:8080/api/health
```

> 手工安装不会自动生成随机密码、不会做 MariaDB 初始化，请自行处理。
>
> 如果这台机器没有 systemd（容器里常见），跳过第 5 步，改用前台脚本：
>
> ```bash
> sudo -u pm /opt/ifm/deploy/debian/run.sh
> # 容器里需要常驻时，把它交给容器的入口进程或 supervisord 管理
> ```

---

## 附录 B：升级速查

完整说明（升级前检查、失败处置、注意事项）见 [8.7 升级到新版本](#87-升级到新版本)。

```bash
# 1) 上传并解压新包到 /root
cd /root && tar -xzf IFM-1.0.1-debian13.tar.gz

# 2) 演练（不动文件）
sudo /opt/ifm/deploy/debian/upgrade.sh /root/IFM-1.0.1 --dry-run

# 3) 正式升级（自动备份，失败自动回滚）
sudo /opt/ifm/deploy/debian/upgrade.sh /root/IFM-1.0.1

# 4) 确认版本
cat /opt/ifm/VERSION && curl -s http://127.0.0.1:8080/api/health

# 出问题：回滚
ls -lt /opt/ifm/backups/
sudo /opt/ifm/deploy/debian/rollback.sh /opt/ifm/backups/<时间戳>
```

---

## 附：安装速查（打印贴在机柜上）

```
安装： tar -xzf IFM-1.0.0-debian13.tar.gz
       cd IFM-1.0.0 && chmod +x deploy/debian/*.sh
       sudo ./deploy/debian/install.sh --db h2

访问： http://<IP>:8080/        admin / Admin@123

运维： systemctl {status|restart} pm-server
       tail -f /opt/ifm/logs/pm-server.log
       sudo /opt/ifm/deploy/debian/backup.sh

升级： sudo /opt/ifm/deploy/debian/upgrade.sh /root/IFM-<新版>
       curl -s http://127.0.0.1:8080/api/health    # 看 version 是否变新

自检： curl -s http://127.0.0.1:8080/api/health
```
