# IFM 综合设施管理 · Docker 部署说明

> 适用版本：v1.0.0
> 形态：**单容器 + 内置 H2 文件库 + LibreOffice**，数据全部在一个命名卷里
> 与裸机部署的关系：二选一。裸机见 `README-安装说明.md`，容器见本文。

---

## 一、为什么用容器（和裸机比）

| | 裸机 install.sh | Docker |
|---|---|---|
| 装依赖 | 9 步，要配 apt 源、装 JDK/LibreOffice/字体 | 镜像里全有，宿主机只需 docker |
| 环境差异 | 每台机器版本可能不同 | 镜像固定，渲染结果一致 |
| 升级 | 停服→备份→换文件→回滚 | 换 tag 重启，卷不动 |
| 迁移 | 重跑安装 | `docker save` / `load` |
| 体积 | 0（用系统包） | 镜像约 1 GB |
| H2 多副本 | 不行 | 也不行（H2 单进程独占） |

**基础镜像用 `debian:trixie-slim`**，不用 `eclipse-temurin`：这样镜像里的 JDK、LibreOffice、中文字体版本和裸机 `install.sh` 装出来的完全一致，同一份 Word 两种部署方式转出的 PDF 不会有差异。

---

## 二、构建镜像

在**开发机**或任意有网机器上构建（宿主机需要 docker）：

```bash
cd <项目根>

# 用 release/ 里现成的 jar 与 web 构建（推荐，快）
./deploy/docker/build.sh

# 顺带导出 tar，给不能上网的服务器用
./deploy/docker/build.sh --save

# 指定版本号
./deploy/docker/build.sh --tag 1.0.1
```

`build.sh` 会：
1. 把 `deploy/docker/` 下的文件拷进发布包目录（构建上下文）
2. `docker build` 打标签 `pm-portal:<版本>`
3. **起一个临时容器跑冒烟测试**（轮询 `/api/health`，80 秒不通就报错并打印日志）
4. `--save` 时导出 `release/pm-portal-<版本>.docker.tar.gz` + sha256

镜像分层：系统层（JDK + LibreOffice + 字体，约 700 MB）很少变，app 层（jar + web，约 60 MB）每次发版变。所以升级时只重新传最上面一层。

---

## 三、离线服务器部署

```bash
# 1) 传到服务器
scp release/pm-portal-1.0.0.docker.tar.gz root@<服务器IP>:/root/

# 2) 导入（不需要联网）
gunzip -c /root/pm-portal-1.0.0.docker.tar.gz | docker load
docker images | grep pm-portal

# 3) 准备配置
mkdir -p /opt/pm-portal && cd /opt/pm-portal
# 把包里的 deploy/docker/{docker-compose.yml,.env.example,backup.sh} 拷过来
cp .env.example .env
chmod 600 .env
sed -i "s|^JWT_SECRET=.*|JWT_SECRET=$(openssl rand -hex 32)|" .env

# 4) 启动
docker compose up -d
docker compose ps
```

访问 `http://<服务器IP>:8080/`，默认账号见交付文档（登录后立刻改密码）。

> 没装 compose 插件的话：`apt install docker-compose-v2`（Debian 13），
> 或者退化成 `docker run`：
> ```bash
> docker run -d --name pm-portal --restart unless-stopped \
>   -p 8080:8080 -v pm-portal-data:/data \
>   -e JWT_SECRET=$(openssl rand -hex 32) \
>   pm-portal:1.0.0
> ```

---

## 四、目录与数据

容器内路径（都挂在 `pm-portal-data` 卷上）：

| 容器内 | 内容 | 备份 |
|---|---|---|
| `/data/db` | H2 数据库文件 | **要** |
| `/data/archive` | 归档 PDF | **要** |
| `/data/attachments` | 上传的附件 | **要** |
| `/data/backup` | 应用内导出备份 | **要** |
| `/data/cache` | 预览缓存 | 不要（可删，会重建） |
| `/data/logs` | 应用日志 | 可选 |
| `/app` | 程序（jar + web） | 不要 |

运行用户固定 `uid=gid=10001`。用 **bind mount**（把宿主机目录挂进去）时属主对不上会写不进去，先执行：

```bash
sudo chown -R 10001:10001 /srv/pm-data
# compose 里把 volumes 改成：- /srv/pm-data:/data
```

用命名卷就没这个问题。

---

## 五、备份与恢复

H2 是单进程独占的文件库，**运行中直接拷文件可能拿到不一致快照**，所以备份要短暂停容器（20–40 秒）。

```bash
# 备份到当前目录的 backups/（默认保留 7 份）
sudo ./backup.sh

# 备份到 NAS，保留 30 份
sudo ./backup.sh /mnt/nas/pm-bak --keep 30

# 恢复到某个备份
sudo ./backup.sh --restore ./backups/pm-data-20261130-023000.tar.gz
```

脚本用 **pm-portal 镜像自带的 tar** 打包卷，不需要额外拉 alpine 镜像（离线环境也能用）。恢复前会把当前数据另存成 `pre-restore-<时间>.tar.gz`。

挂 cron：

```bash
sudo crontab -e
# 每天 02:30 备份
30 2 * * * cd /opt/pm-portal && ./backup.sh /mnt/nas/pm-bak --keep 30 >> /var/log/pm-backup.log 2>&1
```

---

## 六、升级

```bash
# 1) 导入新镜像（tag 不同，旧镜像还在，随时能退）
gunzip -c pm-portal-1.0.1.docker.tar.gz | docker load

# 2) 备份
sudo ./backup.sh

# 3) 改 compose 里的 image 版本，重建容器（卷不动）
sed -i 's|pm-portal:1.0.0|pm-portal:1.0.1|' docker-compose.yml
docker compose up -d

# 4) 验证
curl -s http://127.0.0.1:8080/api/health     # version 应变新
docker compose logs --tail 50 pm-portal
```

**回滚**：把 `image` 改回旧 tag，`docker compose up -d`。整个过程不碰数据卷。
如果新版改过表结构且不可逆，再执行 `./backup.sh --restore <升级前的备份>`。

> H2 的表结构在启动时自动对齐（只加不减）。跨主版本升级先在测试机跑一遍。

---

## 七、运维

```bash
docker compose ps                    # 状态与健康
docker compose logs -f pm-portal     # 实时日志
docker stats pm-portal               # CPU / 内存
docker compose restart pm-portal     # 重启
docker compose stop / start          # 停止 / 启动
docker exec -it pm-portal bash       # 进容器排查
docker exec pm-portal ls -lh /data   # 看数据目录
```

改配置：编辑 `.env` 或 `docker-compose.yml` 的 `environment`，然后 `docker compose up -d`。

**环境变量优先级**：`docker run -e` / compose `environment` **高于** 镜像内 `/etc/pm-portal/pm.env`。所以调端口、调内存只改 compose，不用重建镜像。

---

## 八、排障

| 现象 | 原因 | 处理 |
|---|---|---|
| 容器起来就退出 | `/data` 不可写 | `docker logs pm-portal` 看 `[entrypoint][FAIL]`；bind mount 时先 `chown 10001:10001` |
| 健康检查一直是 unhealthy | 启动慢（首次建表 + 字体缓存） | 等 90 秒；仍不行看日志 |
| 端口冲突 | 宿主机 8080 被占 | `.env` 里改 `PM_PORT=9090` |
| Office 附件预览空白 | 镜像没带 LibreOffice，或 HOME 不可写 | 本镜像已带；确认没覆盖 `HOME` |
| PDF 中文变方块 | 字体缺失 | 本镜像已带文泉驿；确认没自定义基础镜像 |
| 内存被 OOM Kill | `mem_limit` 太小 | 调到 `3g`，或把 `-Xmx` 降到 1024m |
| 迁移后数据没了 | 没挂卷 | `docker inspect pm-portal --format '{{json .Mounts}}'` 确认 `/data` 有挂载 |
| `docker compose` 命令不存在 | 只装了 docker.io | `apt install docker-compose-v2` |

查容器里的实际配置：

```bash
docker exec pm-portal env | sort
docker exec pm-portal cat /etc/pm-portal/pm.env
docker run --rm -e PM_DRY_RUN=1 --entrypoint /usr/local/bin/entrypoint.sh pm-portal:1.0.0
```

最后那条会打印解析后的全部配置（profile、端口、JVM 参数、目录、java 与 soffice 版本），**不启动服务**，排查环境问题最快。

---

## 九、安全建议

- `.env` 权限 `600`，不要提交到仓库。
- `JWT_SECRET` 必须换（`openssl rand -hex 32`），否则任何人都能伪造令牌。
- 只在内网用，或前面加 nginx 做 80/443 + 来源限制：
  ```yaml
  ports:
    - "127.0.0.1:8080:8080"    # 只暴露给本机 nginx
  ```
- 容器以非 root（10001）运行，`NoNewPrivileges` 由 docker 默认策略兜底；需要更严可加：
  ```yaml
  read_only: true
  tmpfs: [/tmp]
  security_opt: ["no-new-privileges:true"]
  ```
  （注意 `read_only: true` 时要确保 `/data` 是卷，否则写不进去。）
