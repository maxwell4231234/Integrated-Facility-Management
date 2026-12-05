# 演示数据库包（pm-data-demo.tar.gz）

一份可直接启动的 H2 演示库 + 归档文件 + 附件，用于在另一台机器上复现「带演示数据」的开发/演示环境。

| 项 | 值 |
| --- | --- |
| 文件 | `pm-data-demo.tar.gz`（约 14 MB，解压后约 26 MB） |
| 内容 | `db/pmdb.mv.db`（H2 单文件库）、`archive/`（175 份归档实体）、`attachments/`（85 个附件实体）、`README-恢复说明.txt` |
| 打包时间 | 2026-12-05 |
| sha256 | `d4007df1e18dcd80194c7347a98a3ad4fdfc48b8e23d40774986c81ff7942be2` |
| 数据量 | 维保项目 17 · 工程 10（规划 1 / 施工 6 / 完工 2 / 验收 1）· 设备 20 · 合同 15 · 培训计划 11 · 作业文件 8（+1 作废） |
| 账号 | `admin / Admin@123`，全局管理密码 `Manage@123` |

## 完整性

包是**完整可用的**：附件 76 条引用全部命中实体文件，归档 175 条引用全部命中，下载与预览链路可直接走通。

| 表 | 命中 / 总数 |
| --- | --- |
| `trn_attach`（培训附件） | 27 / 27 |
| `prj_archive`（工程资料） | 24 / 24 |
| `prj_progress`（进度照片） | 11 / 11 |
| `doc_version`（作业文件） | 9 / 9 |
| `mnt_work_attach`（维保现场） | 3 / 3 |
| `ctr_contract`（合同扫描件） | 2 / 2 |

`attachments/` 里另有 12 个未被任何表引用的残留文件（约 200 KB），是历史操作留下的实体，保留不影响任何功能。

## 用法（默认路径，最省事）

```bash
# 1) 先停掉正在跑的服务（H2 是单文件库，运行中覆盖会损坏）
# 2) 解压并覆盖到数据根目录（默认 ~/pm-data）
tar xzf pm-data-demo.tar.gz
mkdir -p ~/pm-data
cp -r pm-data-demo/db pm-data-demo/archive pm-data-demo/attachments ~/pm-data/

# 3) 启动
cd ../.. && ./deploy/dev/start-dev.sh
```

改过数据根目录的，按启动参数里的 `db` / `--app.archive-root` / `--app.attachment-root` 指向覆盖即可；
只想看数据不想动现有库，可用独立端口 + 独立路径起一个影子实例（详细命令见包内 `README-恢复说明.txt`）。

## 自检

随时可以用校验脚本看某个数据根的实际情况（需要 JDK，H2 jar 从 `~/.m2` 自动找）：

```bash
./deploy/demo-data/check-attachments.sh ~/pm-data
#   ctr_contract     命中   2 / 共   2   OK
#   doc_version      命中   9 / 共   9   OK
#   mnt_work_attach  命中   3 / 共   3   OK
#   prj_archive      命中  24 / 共  24   OK
#   prj_progress     命中  11 / 共  11   OK
#   trn_attach       命中  27 / 共  27   OK
# ✅ 附件：76 条引用全部命中实体文件。
# ✅ 归档：175 条引用全部命中实体文件。
```

脚本会读库里的 `file_path` / `photo_paths` 字段，逐条比对 `attachments/` 与 `archive/` 下的实体，缺哪个直接列出来。

## 注意

- 只适用于 **H2 形态**；MySQL / MariaDB 部署不能用这个包。
- `db` 与 `archive` / `attachments` 要一起拷：只拷库，页面能打开但下载与预览会 404。
- 目录名是 `attachments`（复数），与 `app.attachment-root` 的默认值 `${user.home}/pm-data/attachments` 对齐；改成单数就会 404。
- 这是演示数据，**不要**在生产库上覆盖。

## 怎么重新生成

```bash
# 停服后（保证 H2 文件一致），从服务实际使用的数据根目录打包
D=~/pm-data           # 或你启动参数里的数据根

# 0) 先自检：必须全绿再打包
./deploy/demo-data/check-attachments.sh "$D"

rm -rf /tmp/pm-data-demo && mkdir -p /tmp/pm-data-demo/pm-data-demo/db
cp "$D/db/pmdb.mv.db" /tmp/pm-data-demo/pm-data-demo/db/
cp -r "$D/archive" "$D/attachments" /tmp/pm-data-demo/pm-data-demo/   # 注意是 attachments（复数）
cp <本目录>/README-恢复说明.txt /tmp/pm-data-demo/pm-data-demo/

cd /tmp/pm-data-demo && tar czf pm-data-demo.tar.gz pm-data-demo
sha256sum pm-data-demo.tar.gz    # 回填到本文件顶部表格
```

打包完成后建议再验一次：解压到空目录 → `./check-attachments.sh <解压后的数据根>` 应全绿。
