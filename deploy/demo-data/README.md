# 演示数据库包（pm-data-demo.tar.gz）

一份可直接启动的 H2 演示库 + 归档文件 + 附件，用于在另一台机器上复现「带演示数据」的开发/演示环境。

| 项 | 值 |
| --- | --- |
| 文件 | `pm-data-demo.tar.gz`（约 1.2 MB，解压后约 13 MB） |
| 内容 | `db/pmdb.mv.db`（H2 单文件库）、`archive/`（175 份归档实体，与库内记录一一对应）、`attachments/`（**仅 3 个实体文件**，见「已知限制」）、`README-恢复说明.txt` |
| 打包时间 | 2026-12-03 |
| 数据量 | 维保项目 17 · 工程 10（规划 1 / 施工 6 / 完工 2 / 验收 1）· 设备 20 · 合同 15 · 培训计划 11 · 作业文件 8（+1 作废） |
| 账号 | `admin / Admin@123`，全局管理密码 `Manage@123` |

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

## 已知限制

库里有 **76 条附件引用**（培训 27 · 工程资料 24 · 工程进度照片 11 · 作业文件 9 · 维保现场照片 3 · 合同扫描件 2），但包里 `attachments/` 只有 3 个文件，且其中仅 1 个（`project/doc/202612/09/cc95269a….xlsx`，被 `prj_archive` 引用）命中，另 2 张照片在库里无人引用。

结果：这 75 条记录的「下载 / 预览」会 404，**列表、表单、导出和其它业务功能不受影响**。要在演示里走通附件链路，得从附件实体齐全的数据根重新打包（见下节）。

> `archive/` 是完整的：175 份归档实体与 `sys_archive_record` 的 175 条记录完全对齐。

随时可以用校验脚本看当前数据根的实际情况：

```bash
./deploy/demo-data/check-attachments.sh ~/pm-data
# 数据根：/home/you/pm-data
#   prj_archive      命中   1 / 共  24   缺 23
#   ...
# ⚠️  附件：76 条引用中 75 条缺实体文件（下载/预览会 404）。
# ✅ 归档：175 条引用全部命中实体文件。
```

## 注意

- 只适用于 **H2 形态**；MySQL / MariaDB 部署不能用这个包。
- `db` 与 `archive` / `attachments` 要一起拷：只拷库，页面能打开但下载与预览会 404。
- 目录名是 `attachments`（复数），与 `app.attachment-root` 的默认值 `${user.home}/pm-data/attachments` 对齐；改成单数就会 404。
- 这是演示数据，**不要**在生产库上覆盖。

## 怎么重新生成

```bash
# 停服后（保证 H2 文件一致），从服务实际使用的数据根目录打包
D=~/pm-data           # 或你启动参数里的数据根

# 0) 先自检：实体文件是不是都在（附件缺失过半就别打了）
./deploy/demo-data/check-attachments.sh "$D"

mkdir -p /tmp/pm-data-demo/db && cp "$D/db/pmdb.mv.db" /tmp/pm-data-demo/db/
cp -r "$D/archive" "$D/attachments" /tmp/pm-data-demo/   # 注意是 attachments（复数）
# 可按需写入 README-恢复说明.txt
cd /tmp && tar czf pm-data-demo.tar.gz pm-data-demo
```

打包完成后建议再验一次：解压到空目录 → `./check-attachments.sh <解压后的数据根>` 应全绿。
