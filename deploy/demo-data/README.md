# 演示数据库包（pm-data-demo.tar.gz）

一份可直接启动的 H2 演示库 + 归档文件 + 附件，用于在另一台机器上复现「带演示数据」的开发/演示环境。

| 项 | 值 |
| --- | --- |
| 文件 | `pm-data-demo.tar.gz`（约 14 MB，解压后约 17 MB） |
| 内容 | `db/pmdb.mv.db`（H2 单文件库，已 `SHUTDOWN COMPACT` 压缩至约 1.1 MB）、`archive/`（175 份归档实体）、`attachments/`（85 个附件实体）、`README-恢复说明.txt` |
| 打包时间 | 2026-12-05（本次为加入「维保报告」后的重打） |
| sha256 | `d3d59b8b4b419388823ae1e83cdd78b6933e7a0692b16859cc942edb817c08c0` |
| 数据量 | 维保项目 17 · 工程 10（规划 1 / 施工 6 / 完工 2 / 验收 1）· 设备 20 · 合同 15 · 培训计划 11 · 作业文件 8（+1 作废）· **维保报告 1 份** · **报告模板 10 类 / 13 个保养类别** |
| 账号 | 见下方「演示账号」 |
| 全局管理密码 | `Manage@123` |

## 演示账号

三个账号覆盖三种权限形态，用来演示「报告模板配置」的权限边界：

| 账号 | 密码 | 角色 | 档位 | 权限差异 |
| --- | --- | --- | --- | --- |
| `admin` | `Admin@123` | 系统管理员 | A | 全部模块，含删除、批量导入、模板配置、账号与审计 |
| `engineer` | `Test@123` | 日常操作 | B | 能录能改能导出；**不能删、不能批量导入、不能改配置** |
| `operator` | `Test@123` | 仅查看 | C | 只看不改，连导出也不给 |
| `viewer` | `View@123` | 仅查看 | C | 与 `operator` 同档；由 `DataSeeder` 自动补建，演示包里没有 |

用 `operator` 和 `engineer` 分别登录「维保管理 → 维保报告」页，对比顶部按钮即可看出差异；再用 `engineer` 登录「合同管理」，表格里没有「删除」「终止」，右上角有「新增合同」「导出」。

> ⚠️ **本包是旧权限口径**（`ENGINEER` 带 `manage`、`OPERATOR` 带 `export`、`ENGINEER` 带 `template`）。
> 升级到三档版本后，请执行一次 `sql/06-permission-3tier.sql` 收回超配授权，再重启服务让 `DataSeeder` 补齐 `write` / `export`。
> 不执行的话三档只在界面上生效一半：`ENGINEER` 仍能删数据。

## 本轮新增的演示内容

| 项 | 说明 |
| --- | --- |
| 报告样例 | 客梯 · 半月保 · 2026 年 12 月，状态「草稿」，由作业 #23 预填生成，含 11 条检查项正文 |
| 报告模板 | 10 类设备系统（电梯 / 空调 / 消防 / 给排水 / 供配电 / 燃气 / 压力容器 / 厨房排烟 / 弱电 / 其他），13 个保养类别 |
| 相关表 | `mnt_report`、`mnt_report_tpl`、`mnt_report_tpl_cat` |

> 报告照片只存在浏览器 `localStorage`，不进库，所以包内样例有正文和照片页版式，但照片位是空的。上传照片需在你自己机器上操作。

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
H2JAR=~/.m2/repository/com/h2database/h2/2.2.224/h2-2.2.224.jar

# 0) 先自检：必须全绿再打包
./deploy/demo-data/check-attachments.sh "$D"

rm -rf /tmp/pm-data-demo && mkdir -p /tmp/pm-data-demo/pm-data-demo/db
cp "$D/db/pmdb.mv.db" /tmp/pm-data-demo/pm-data-demo/db/
cp -r "$D/archive" "$D/attachments" /tmp/pm-data-demo/pm-data-demo/   # 注意是 attachments（复数）
cp <本目录>/README-恢复说明.txt /tmp/pm-data-demo/pm-data-demo/
```

库里有历史测试留下的软删除行（`deleted=1`），列表接口看不到但会占体积，打包前顺手清掉并压缩：

```bash
# 1) 物理清除软删除的业务行（以维保报告为例，其他表按需）
java -cp "$H2JAR" org.h2.tools.RunScript -url \
  "jdbc:h2:file:/tmp/pm-data-demo/pm-data-demo/db/pmdb;MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE" \
  -user sa -script <(echo "DELETE FROM mnt_report WHERE deleted = 1;")

# 2) 压缩：11 MB -> 约 1.1 MB。收尾会报 "Database is already closed"，属正常
java -cp "$H2JAR" org.h2.tools.RunScript -url \
  "jdbc:h2:file:/tmp/pm-data-demo/pm-data-demo/db/pmdb;MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE" \
  -user sa -script <(echo "SHUTDOWN COMPACT;")

# 3) 删掉压缩过程产生的 trace 文件，否则会一起打进包
rm -f /tmp/pm-data-demo/pm-data-demo/db/pmdb.trace.db
```

```bash
cd /tmp/pm-data-demo && tar czf pm-data-demo.tar.gz pm-data-demo
sha256sum pm-data-demo.tar.gz    # 回填到本文件顶部表格
```

打包完成后建议再验一次：解压到空目录 → `./check-attachments.sh <解压后的数据根>` 应全绿；
再用独立端口起一次影子实例，确认模板、报告、账号权限都对。
