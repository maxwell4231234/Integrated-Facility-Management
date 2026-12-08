## 1.2.4 · 履约评价 + 合同/仓库统一挂主档

供应商模块第二批：把「合同」「仓库」两处对供应商的引用统一收到主档，并补上履约评价。

### 新增能力

- **履约评价**：按周期（`2026` 全年 / `2026-H1`·`2026-H2` 半年）打分
  - 四项：质量 / 交付 / 服务 / 价格
  - 总分**加权**：质量 40% + 交付 30% + 服务 20% + 价格 10%
  - 等级：≥90 A、≥80 B、≥70 C、其余 D，自动回写主档
  - 同供应商同周期唯一；评价人姓名存快照
- **合同挂主档**：合同新增/编辑从主档下拉选供应商，不再手填名称；`ctr_contract.supplier_id`
- **仓库挂主档**：`inv_order` / `inv_material` 的 `supplier_id` 改读主档，只给合格供应商
  - 仓库「基础资料 → 供应商」变为**只读**，附「去供应商管理」入口
  - 旧接口 `POST/PUT/DELETE /api/inventory/suppliers` 下线（供应商 CRUD 统一到 `/api/supplier/suppliers`）

### 升级必读

> 本版 `sup_evaluation` 新增 `evaluator_name` 列。**必须走 `upgrade.sh`** 让
> `sql/13-supplier.sql` 的幂等 ALTER 补列；直接替换 jar 会在第一次保存评价时报
> `Unknown column 'evaluator_name'`。

```bash
# 目标机先备份
sudo /opt/pm-portal/deploy/debian/pm-deploy.sh backup

scp pm-portal-1.2.4.tar.gz user@host:/tmp/
ssh user@host 'tar -xzf /tmp/pm-portal-1.2.4.tar.gz -C /tmp && \
  sudo /tmp/pm-portal-1.2.4/deploy/debian/upgrade.sh /tmp/pm-portal-1.2.4'
```

### 交付物

| 文件 | 说明 |
| --- | --- |
| `pm-portal-1.2.4.tar.gz` | 完整安装包（jar 74MB + 前端 dist + sql + deploy 套件） |
| `pm-portal-1.2.4.tar.gz.sha256` | 校验和，`sha256sum -c` 可直接用 |

安装包内含 `VERSION`（1.2.4）、`sql/migrations.conf`（增量脚本唯一清单）与
双形态部署脚本（Debian·MariaDB / Docker·MySQL）。

### 上次版本的坑（已修）

- 1.2.2 新增供应商会 500（`Duplicate entry 'SUP-0001'`）——
  `13-supplier.sql` 现已按存量最大编码播种 `sys_seq`，只升不降、可重复执行。

### 已知限制

- 存量供应商迁移只填「准入日期」，**「合作起始」为空**（历史数据没有该字段，界面显示 `—`）
- 黑名单解除（`BLACKLIST → SUSPENDED`）需先进管理态
- 未做供应商评分汇总、合同履约率联动

---

## 发布方式（自本版起自动化）

推送 `main` 后 GitHub Actions 会自动执行：

```
迁移自检 → npm ci → mvn package → npm run build → 打 tar.gz → 更新 Release 附件
```

- 版本号来自仓库根 `VERSION`；同一版本多次推送会**替换**附件，说明末尾带构建 commit
- 因此 **Release 上的产物由 CI 构建**，部署请以 Release 里的 `.sha256` 为准
  （与本地 `package-release.sh` 的产物字节不同：时间戳、Build-Jdk 等）
- 想手工重发：`./tools/publish-release.sh --notes-file docs/release-notes-<ver>.md`
