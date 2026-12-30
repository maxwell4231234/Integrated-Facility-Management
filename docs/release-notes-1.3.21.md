## 1.3.21 · 文件管理升级（原「作业文件」）

把「作业文件」升级为「文件管理」：自定义类别、文件夹树、文件名搜索、Office/PDF/图片在线预览、跨文件夹移动。模块编码 `doc`、接口 `/api/doc/**`、表前缀 `doc_`、权限码 `doc.files:*` 全部保持不变，历史数据与已有授权零迁移。

### 新增能力

- **自定义文件类别**：内置三类（作业指导书 / 操作规程 / 应急预案）沿用原编码与文案；页面「类别管理」支持新增（编码自动 `CAT-0001` 起）、改名、排序、启停、删除。停用后不可选但历史文件仍显示类别名；被文件引用的类别禁止删除（提示改为停用）；删除需管理密码。
- **文件夹树**：可建多级文件夹（最多 5 级），左侧树显示各文件夹文件数（含子文件夹汇总）；同父重名拦截、重命名、移动到其他文件夹（整棵子树随迁，禁止移入自身/子孙）、仅空文件夹可删（需管理密码）。
- **文件归属与移动**：文件可归属某个文件夹（不选则挂「未分类」根目录）；行内「移动」与勾选批量「移动到…」（一次 ≤200 份，已发布/已作废文件也可整理）；只改逻辑归属，磁盘仍按 MD5 落盘，版本与下载不受影响。
- **文件名搜索**：搜索框支持 文件名称 / 编号 / **原始文件名**（当前版本上传名）；输入关键字时自动切为**全库搜索**（跨全部文件夹，结果带「所在文件夹」列并高亮命中词），清空后回到当前文件夹；`%` `_` 按字面匹配。
- **在线预览**：PDF / 图片直接内联预览，Word / Excel / PPT / WPS 由服务端 LibreOffice 转 PDF 预览；预览弹窗新增加载态、下载、新窗口打开、失败/超时的明确提示（前端预览请求独立超时 180s）。
- **更名**：菜单「作业文件 → 文件管理」、二级菜单「文件库」、页面标题、权限目录中文名、审计/归档/门户/登录页/角色说明文案同步；发布归档 PDF 前缀改为「文件管理_」（历史归档文件名不变）。

### 数据库

- 新增迁移脚本 `sql/18-file-manager.sql`（已登记 `sql/migrations.conf`，升级与全新安装共用；幂等）：
  - 新表 `doc_folder`（`parent_id` + `path` 物化路径 + `depth`，同 `eqp_location` 写法）、`doc_category`（`code` 唯一，内置三类种子）；
  - `doc_file` 加列 `folder_id`（默认 0 = 根目录）+ 索引，旧数据全部挂根（不按旧类别自动建目录）；
  - H2 基线 94 → **96** 张表（`schema-h2.sql` 同步，含内置类别种子）。

### 接口

- 新增：`GET /api/doc/folders/tree`、`POST /api/doc/folders`、`PUT /api/doc/folders/{id}`、`PUT /api/doc/folders/{id}/move`、`DELETE /api/doc/folders/{id}`；`GET /api/doc/categories`、`POST /api/doc/categories`、`PUT /api/doc/categories/{id}`、`DELETE /api/doc/categories/{id}`；`POST /api/doc/files/move`。
- 扩展：`GET /api/doc/files` 支持 `folderId`、`includeSub`（默认含子文件夹；不传 = 全库）、`keyword` 增加匹配 `ver_name`；文件 VO 增 `folderId/folderName/folderPath`；`/api/doc/meta` 的类别改为读表（含 `maxFolderDepth`）；导出 Excel 增「所在文件夹」列、文件名「文件管理台账.xlsx」。

### 权限与审计

- **不新增权限码**：文件夹/类别/移动复用 `doc.files:view / write / delete`（删除文件夹、删除类别需管理密码），老角色无需重新授权。
- 新增审计动作：`move`、`folder_create`、`folder_update`、`folder_move`、`folder_delete`、`category_create`、`category_update`、`category_delete`。

### 前端

- `views/doc/index.vue` 改为「左侧文件夹树 + 右侧文件列表与面包屑」；拆出 `components/FolderTree.vue`、`FileMoveDialog.vue`、`CategoryManageDialog.vue`、`PreviewDialog.vue`；`api/doc.js` 增加文件夹/类别/移动接口。

### 升级说明

- 标准流程：上传 `IFM-1.3.21.tar.gz`，用**包内** `deploy/debian/upgrade.sh` 升级（已安装的旧脚本不含 `18-file-manager.sql`）；升级前先 `pm-deploy backup`。升级后刷新页面即可，无需重新登录（权限码未变）。
- 回归：`node deploy/dev/smoke-doc.mjs`（本版扩展至 **180/180 通过**，含类别、文件夹树/移动、文件归属筛选、原始文件名搜索、批量移动、图片预览、新审计动作）；`tools/check-migrations.sh` 通过；`pm-server` 打包与 `pm-web` 构建通过。
- 相关文档：`docs/文件管理模块-优化方案.md`。
