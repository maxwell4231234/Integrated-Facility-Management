综合设施管理（IFM）· 演示数据库包
====================================

内含一份可直接启动的 H2 演示库 + 归档文件 + 附件，用来在另一台机器上
复现「带演示数据」的开发/演示环境，省得从空库手工灌数据。

一、包内容
----------
  db/pmdb.mv.db      H2 单文件库（约 1.1 MB，已 SHUTDOWN COMPACT 压缩），
                     全部业务表与演示数据
  archive/           「版本归档」的文件实体（175 份 xlsx/pdf，与库内记录一一对应）
  attachments/       上传的附件与现场照片（85 个实体文件，覆盖库内全部附件引用）

  目录名是 attachments（复数），与 application.yml 里 app.attachment-root
  的默认值 ${user.home}/pm-data/attachments 保持一致；若你的数据根是
  ~/pm-data，直接整体拷过去即可，不需要额外加启动参数。

  完整性：附件全部命中、归档 175/175 命中，下载与预览链路可直接走通。
  可用 deploy/demo-data/check-attachments.sh <数据根> 自行复验。

演示数据规模（2026-12-05 导出）：
  维保项目 17 条、工程 10 个（规划 1 / 施工 6 / 完工 2 / 验收 1）、设备 20 台
  合同 15 份、培训计划 11 个、作业文件 8 份（另有 1 份已作废）、排班若干
  维保报告 1 份（客梯 · 半月保 · 2026 年 12 月，状态：草稿）
  报告模板 10 类设备系统、13 个保养类别（内置种子，可在页面上改）
  全局管理密码 Manage@123

二、演示账号（三个角色，用来演示权限差异）
------------------------------------------
  账号        密码        角色            能做什么
  ----------  ----------  --------------  ------------------------------------
  admin       Admin@123   系统管理员      全部模块；含报告模板配置
  engineer    Test@123    工程主管        维保管理全部功能；可配置报告模板
  operator    Test@123    维保执行人      可填报维保报告，但看不到「模板配置」
                                          按钮，直连模板页会被路由守卫挡回首页

  验证权限差异的最快方式：用 operator 登录 → 维保管理 → 维保报告，
  顶部只有「新建报告」，没有「模板配置」；换 engineer 登录同一页，
  「模板配置」按钮出现且可增删改模板。

三、怎么用（三选一）
--------------------
【方式 A：本地开发（推荐）】
  1) 停掉正在跑的服务（H2 是单文件库，运行中覆盖会导致文件损坏）
  2) 解压后把三个目录覆盖到本地数据根目录，默认是 ~/pm-data/
       mkdir -p ~/pm-data
       cp -r pm-data-demo/db pm-data-demo/archive pm-data-demo/attachments ~/pm-data/
  3) 正常启动服务（deploy/dev/start-dev.sh 或 java -jar pm-server.jar）
     → 首页看板、各模块列表应直接是演示数据

【方式 B：改过数据根目录的（自定义路径）】
  启动参数里这三个值指向哪里，就覆盖到哪里：
     --spring.datasource.url=jdbc:h2:file:<root>/db/pmdb;MODE=MySQL;...
     --app.archive-root=<root>/archive
     --app.attachment-root=<root>/attachments

【方式 C：只是想看数据，不想覆盖现有库】
  解压到任意目录，用独立的端口和数据根启动一份"影子实例"：
     java -jar pm-server.jar --server.port=18184 \
       "--spring.datasource.url=jdbc:h2:file:/tmp/pm-demo/db/pmdb;MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;NON_KEYWORDS=YEAR,MONTH,DAY,HOUR,MINUTE,SECOND" \
       --app.archive-root=/tmp/pm-demo/archive \
       --app.attachment-root=/tmp/pm-demo/attachments

四、注意
--------
1. 库是 H2 2.x 文件格式，MySQL/MariaDB 部署不能直接用这个包，只能用于 H2 形态。
   走 MySQL/MariaDB 的话用 sql/ 下的建表脚本 + 应用首次启动自动播种。
2. 停止服务再覆盖；运行中覆盖 = 必坏。
3. 包里的 archive/attachments 是「文件实体」，库内记录的是相对路径；
   只拷 db 不拷这两个目录，页面能打开但下载/预览会 404。
4. 演示数据里包含历史回归测试产生的少量归档（已清理 [SMK] 与【测试】条目），
   若看到某条归档文件名带旧编号属正常现象。
5. attachments/ 里另有若干未被任何表引用的残留文件（约 200 KB），
   是历史操作留下的实体，保留不影响任何功能，可直接忽略。
6. 维保报告的照片只存在浏览器 localStorage，不进这个库；所以包里的报告样例
   有正文、有照片页版式，但照片位是空的。上传照片需要在你自己机器上操作。
7. 这是演示包，不要在生产库上覆盖；生产升级请走 deploy/debian/README-安装说明.md。
