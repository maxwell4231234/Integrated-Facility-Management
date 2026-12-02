# Windows 10 LTSC 部署手册

> 目标环境：**Windows 10 LTSC（21H2）+ WSL2（Debian）+ nginx + LibreOffice**，宿主机 32 GB 内存。
> 用户通过局域网浏览器访问 `http://<机器名>/`，不需要装任何客户端。
> 本文所有命令都可以直接复制执行。

---

## 一、拓扑与端口约定

```
局域网 PC（Chrome / Edge ≥ 100）
        │  http://<机器名>/        80
        ▼
Windows 10 LTSC 宿主机  32 GB
        │  netsh portproxy  0.0.0.0:80 → <WSL IP>:80
        ▼
WSL2 · Debian  内存上限 8 GB
        ├─ nginx :80        /var/www/pm 静态资源 + /api 反代
        ├─ Spring Boot :8080   /opt/pm/pm-server.jar
        ├─ MySQL 8 :3306       库 pm_portal
        └─ soffice             Office 附件转 PDF 预览
```

| 端口 | 谁在听 | 说明 |
| --- | --- | --- |
| 80 | WSL 内 nginx | 用户唯一需要访问的端口 |
| 8080 | Spring Boot | 只监听 WSL 内回环，不对外 |
| 3306 | MySQL | 同上 |

**关键点：Windows 10 不支持 WSL2 的 `mirrored` 网络模式**（那是 Win11 22H2+ 的能力），所以局域网访问必须靠 `netsh portproxy` 转发。WSL2 每次重启 IP 都会变，这个转发规则必须由脚本在开机时重建 —— `start-stack.ps1` 就是干这件事的。

---

## 二、目录说明

```
deploy/
├── README-Win10部署.md        本文件
├── windows/                   Windows 宿主机侧（PowerShell，需管理员）
│   ├── .wslconfig.example     放到 C:\Users\<用户名>\.wslconfig
│   ├── check-env.ps1          环境体检（只读，不改配置）
│   ├── start-stack.ps1        拉起 WSL + 重建端口转发 + 自检
│   ├── register-tasks.ps1     注册登录自启、每周压缩磁盘
│   └── compact-vhdx.ps1       压缩 ext4.vhdx（Win10 没有稀疏文件支持）
├── wsl/                       WSL 内部（bash，需 root）
│   ├── install.sh             装 nginx / JDK17 / LibreOffice / 中文字体，建目录与用户
│   ├── deploy.sh              发布 jar + dist + nginx 配置
│   ├── bootstrap.sh           无 systemd 时的启停脚本
│   ├── pm-server.service      systemd unit（systemd 可用时）
│   ├── pm.env.example         环境变量模板
│   └── nginx-pm.conf          nginx 站点配置
└── dev/                       本地开发
    ├── start-dev.sh           H2 + Vite 一键起
    └── stop-dev.sh
```

---

## 三、部署步骤

### 步骤 0 · 体检（先跑这个，决定后面走哪条分支）

把整个 `deploy` 目录拷到目标机器，管理员 PowerShell：

```powershell
cd <部署目录>\deploy\windows
powershell -ExecutionPolicy Bypass -File .\check-env.ps1 -Distro Debian
```

**看两项结果，决定后续路线：**

| `wsl --version` 输出 | 含义 | 后续 |
| --- | --- | --- |
| 打印出版本号（WSL 2.x） | Store 版 WSL，功能完整 | 可以用 `systemd=true` |
| 报「命令行选项无效」 | 系统自带老版 WSL | 必须用 `/etc/wsl.conf` 的 `[boot] command` |

> LTSC 默认不带 Microsoft Store，所以**大概率是老版 WSL**。`install.sh` 会自动判别并写入对应配置，你不用手工选。

### 步骤 1 · Windows 侧资源限制

```powershell
copy .wslconfig.example "$env:USERPROFILE\.wslconfig"
wsl --shutdown
```

`.wslconfig` 内容已针对 32 GB 内存调到 8 GB 上限。**注意里面故意没有 `networkingMode` 和 `autoMemoryReclaim`** —— 这两项在 Windows 10 上无效，写了只会让人误以为配好了。

### 步骤 2 · WSL 内装依赖

```bash
wsl -d Debian
cd /mnt/c/<你的部署目录>/deploy/wsl
sudo ./install.sh
```

它会做这些事：

- 时区设为 `Asia/Shanghai`
- 装 OpenJDK 17、nginx、curl
- 装 **中文字体**（`fonts-wqy-*`）—— 不装的话 Office 转 PDF 预览里中文会变方块，这是最容易漏的一步
- 装 LibreOffice 的 writer/calc/impress 三个过滤器（不装整套桌面，省 500 MB）
- 建 `pm` 用户、`/opt/pm` `/var/www/pm` `/log` `/data/{archive,backup,attachments,preview_cache}`
- 装 nginx 站点配置，移除 Debian 默认站点
- 自动判别 systemd：有就装 unit，没有就写 `/etc/wsl.conf`

### 步骤 3 · 数据库（这一步有坑，务必看）

**必须是 MySQL 8.x，不能用 MariaDB。** Debian 源里的 `default-mysql-server` 实际装的是 MariaDB，而本系统建库脚本用了 MySQL 8 专有的 `utf8mb4_0900_ai_ci` 排序规则，MariaDB 会直接建表失败。

装 MySQL 8（任选一种）：

```bash
# A. 官方 APT 源（推荐）
wget https://dev.mysql.com/get/mysql-apt-config_0.8.35-1_all.deb
sudo dpkg -i mysql-apt-config_0.8.35-1_all.deb      # 选 MySQL 8.0 + OK
sudo apt-get update && sudo apt-get install -y mysql-server

# B. 已有 Windows 侧 / 另一台 MySQL 8
#    跳过安装，后面把 pm.env 的 DB_HOST 指过去就行
```

建库与授权：

```bash
mysql -uroot -p < /mnt/c/<部署目录>/sql/01-schema-mysql.sql

mysql -uroot -p -e "
CREATE USER IF NOT EXISTS 'pm'@'localhost' IDENTIFIED BY '换成你的密码';
GRANT ALL PRIVILEGES ON pm_portal.* TO 'pm'@'localhost';
FLUSH PRIVILEGES;"
```

> 库名固定 `pm_portal`，共 15 张表，脚本幂等可重复执行。

### 步骤 4 · 环境变量

```bash
sudo nano /opt/pm/pm.env
```

必改两项：

```
DB_PASSWORD=上一步设的密码
JWT_SECRET=用 openssl rand -hex 32 生成的随机串
```

> `JAVA_OPTS` 那一行**必须带双引号**（含空格），否则 systemd 和 bootstrap 都解析不了。

### 步骤 5 · 发布

在 WSL 里（会自动 `mvn package` + `npm run build`）：

```bash
cd /mnt/c/<部署目录>/deploy/wsl
sudo ./deploy.sh
```

已经有构建产物、只想发版：

```bash
sudo ./deploy.sh --skip-build
```

`deploy.sh` 会备份上一版 jar（保留最近 3 个），清空并替换 `/var/www/pm`，重载 nginx，重启后端。

### 步骤 6 · 端口转发与开机自启

回到**管理员 PowerShell**：

```powershell
cd <部署目录>\deploy\windows
powershell -ExecutionPolicy Bypass -File .\start-stack.ps1 -Distro Debian -Port 80
powershell -ExecutionPolicy Bypass -File .\register-tasks.ps1 -Distro Debian -Port 80
```

`start-stack.ps1` 处理四件 Win10 特有的麻烦：

1. **IP Helper 服务**（`iphlpsvc`）—— 它停着的时候 portproxy 规则加了也不生效，这是最隐蔽的坑
2. 拉起 WSL 并轮询等 IP（最多 60 秒）
3. 删旧规则、按新 IP 重建 portproxy
4. 建防火墙入站规则，然后用**局域网 IP** 做端到端自检（而不是 127.0.0.1，因为那走的是 localhostForwarding，测不到真实路径）

`register-tasks.ps1` 注册两个任务：登录后 30 秒启动栈、每周日凌晨 3 点检查磁盘。

### 步骤 7 · 验收

```powershell
powershell -ExecutionPolicy Bypass -File .\check-env.ps1 -Distro Debian
```

全部 `[ OK ]` 后，在任意一台局域网电脑打开 `http://<机器名>/`，用 `admin / Admin@123` 登录，管理密码 `Manage@123`。**两者上线后必须立刻改。**

---

## 四、日常运维

### 发版

```bash
cd /mnt/c/<部署目录>/deploy/wsl && sudo ./deploy.sh
```

WSL 内部，无需碰 Windows 侧配置，除非 IP 变了（重启后由计划任务自动处理）。

### 重启顺序

**正确顺序：先开 Windows → 登录 → 等 30 秒**。计划任务会自动拉起 WSL、重建转发。
如果手工来：

```powershell
.\start-stack.ps1
```

### 日志位置

| 内容 | 位置 |
| --- | --- |
| 后端 stdout / stderr | `/var/log/pm/pm-server.out` `.err` |
| 后端应用日志 | `/var/log/pm/pm-server.log` |
| nginx 访问 / 错误 | `/var/log/nginx/pm-access.log` `pm-error.log` |
| 启动脚本日志 | `%LOCALAPPDATA%\pm-stack.log` |
| systemd 服务日志 | `journalctl -u pm-server -e --no-pager` |

### 磁盘膨胀（Win10 必须定期做）

WSL2 的 `ext4.vhdx` **只涨不缩**，LibreOffice 装进去就是 1 GB 打底。Windows 11 有 `wsl --manage --set-sparse`，**Windows 10 没有**，只能手工压：

```powershell
.\compact-vhdx.ps1          # 增长不足 2GB 会自动跳过
.\compact-vhdx.ps1 -Force   # 强制压
```

已注册成每周日 3:00 自动执行。压缩期间服务中断 1-3 分钟，脚本结束后会自动恢复。

### 内存不回落

Windows 10 上 `autoMemoryReclaim` 不可用，`vmmem` 进程涨上去不会自己还。偶发内存吃紧时：

```powershell
wsl --shutdown
.\start-stack.ps1
```

---

## 五、故障排查

| 现象 | 原因 | 处理 |
| --- | --- | --- |
| 同事打不开，本机 `127.0.0.1` 正常 | portproxy 没生效 | `netsh interface portproxy show v4tov4` 看规则；查 `iphlpsvc` 是否运行 |
| 重启后突然打不开 | WSL IP 变了，转发没重建 | 跑 `start-stack.ps1`，或等登录任务 |
| 页面 502 | 后端没起来 | `/opt/pm/bootstrap.sh status`；`tail -100 /var/log/pm/pm-server.out` |
| 页面 404 但接口正常 | dist 没发上去 | `ls /var/www/pm`，重跑 `deploy.sh` |
| 附件预览转圈后失败 | soffice 缺字体或超时 | `soffice --version`；装 `fonts-wqy-*`；nginx 超时已是 600s |
| 登录报数据库错 | 用了 MariaDB 或没建库 | `mysql --version` 必须是 MySQL 8；确认 `pm_portal` 有 15 张表 |
| 中文全是方块 | 缺中文字体 | `sudo apt install fonts-wqy-microhei fonts-wqy-zenhei` |
| vhdx 吃掉 30 GB | 从来没压过 | `compact-vhdx.ps1 -Force` |
| 机器重启后必须有人点桌面 | WSL2 需要登录会话 | 开自动登录 + 锁屏，别用注销 |

---

## 六、为什么这么设计（Win10 vs Win11 差异）

| 能力 | Windows 11 | Windows 10 LTSC | 本方案的做法 |
| --- | --- | --- | --- |
| `networkingMode=mirrored` | 支持，局域网直接可达 | **不支持** | `netsh portproxy` + 开机脚本重建 |
| `autoMemoryReclaim` | 支持 | **不支持** | 偶发吃紧时 `wsl --shutdown` |
| `wsl --manage --set-sparse` | 支持 | **不支持** | `diskpart compact vdisk` |
| `systemd=true` | Store WSL 默认支持 | 取决于 WSL 版本 | `install.sh` 自动判别双分支 |
| 开机自启 | 同上 | WSL 必须有登录会话 | 登录触发计划任务 + 建议自动登录 |

**唯一无法绕过的限制**：WSL2 不能在无人登录的情况下以系统服务运行。所以这台机器必须设置自动登录（`netplwiz` 取消「必须输入用户名和密码」）并配合屏幕锁定，否则断电重启后系统不会自己恢复。

---

## 七、客户端要求

后端跑在 Linux 上，客户端是 Windows 浏览器，所以**后端选型跟客户端无关**。唯一的真实约束在前端：Vite 5 的产物需要 **Chrome / Edge ≥ 88**（ES2020 模块）。

Windows 10 LTSC 2021 自带 Edge 是 Chromium 90 左右，够用；**LTSC 2019 自带的还是 Edge Legacy，跑不了 Vue 3**。派工单里如果有老机器，要么统一升 Edge，要么在 `vite.config.js` 里把 `build.target` 降到 `es2015` 并加 polyfill。
