# 演示数据库包（pm-data-demo.tar.gz）

一份可直接启动的 H2 演示库 + 归档文件 + 附件，用于在另一台机器上复现「带演示数据」的开发/演示环境。

| 项 | 值 |
| --- | --- |
| 文件 | `pm-data-demo.tar.gz`（约 1.2 MB，解压后约 13 MB） |
| 内容 | `db/pmdb.mv.db`（H2 单文件库）、`archive/`（175 份归档实体）、`attachment/`（3 份附件）、`README-恢复说明.txt` |
| 打包时间 | 2026-12-03 |
| 数据量 | 维保项目 17 · 工程 10（规划 1 / 施工 6 / 完工 2 / 验收 1）· 设备 20 · 合同 15 · 培训计划 11 · 作业文件 8（+1 作废） |
| 账号 | `admin / Admin@123`，全局管理密码 `Manage@123` |

## 用法（默认路径，最省事）

```bash
# 1) 先停掉正在跑的服务（H2 是单文件库，运行中覆盖会损坏）
# 2) 解压并覆盖到数据根目录（默认 ~/pm-data）
tar xzf pm-data-demo.tar.gz
mkdir -p ~/pm-data
cp -r pm-data-demo/db pm-data-demo/archive pm-data-demo/attachment ~/pm-data/

# 3) 启动
cd ../.. && ./deploy/dev/start-dev.sh
```

改过数据根目录的，按启动参数里的 `db` / `--app.archive-root` / `--app.attachment-root` 指向覆盖即可；
只想看数据不想动现有库，可用独立端口 + 独立路径起一个影子实例（详细命令见包内 `README-恢复说明.txt`）。

## 注意

- 只适用于 **H2 形态**；MySQL / MariaDB 部署不能用这个包。
- `db` 与 `archive` / `attachment` 要一起拷：只拷库，页面能打开但下载与预览会 404。
- 这是演示数据，**不要**在生产库上覆盖。

## 怎么重新生成

```bash
# 停服后（保证 H2 文件一致），从服务实际使用的数据根目录打包
D=~/pm-data           # 或你启动参数里的数据根
mkdir -p /tmp/pm-data-demo && cp "$D/db/pmdb.mv.db" /tmp/pm-data-demo/db/
cp -r "$D/archive" "$D/attachment" /tmp/pm-data-demo/
# 可按需写入 README-恢复说明.txt
cd /tmp && tar czf pm-data-demo.tar.gz pm-data-demo
```
