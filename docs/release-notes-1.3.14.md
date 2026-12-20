## 1.3.14 · 合同台账看板 MariaDB 兼容修复（保留字别名 `terminated`）

本版是 1.3.13 上线后修复生产「合同台账」页 500 的热修补丁，功能与 1.3.13 一致：

- 无新增 SQL、无 DDL（`sql/migrations.conf` 仍 12 个增量脚本，业务表保持 **77** 张），**无新增权限码**（68 个），无数据改写。
- 建议所有 1.3.13 环境升级到本版；1.3.11 及更早版本可直接升级到 1.3.14。

### 修了什么

- **现象**：升级 1.3.13 后打开合同管理 → 合同台账，列表返回 500，页面提示
  `服务器内部错误：### Error querying database ... java.sql.SQLSyntaxErrorException: You have an error in your SQL syntax ... near 'terminated, COALESCE(SUM(CASE WHEN status <> 'TERMINATED' ...' at line 1`；
  生产日志指向 `CtrContractService.dashboard()` → `CtrContractMapper.selectDashStat`（`GET /api/contract/dashboard`）。
- **根因**：看板聚合 SQL 里 `COALESCE(SUM(...), 0) AS terminated` 的别名 `terminated` 是 **MariaDB/MySQL 保留字**
  （`LOAD DATA ... TERMINATED BY`），不能用裸别名；H2 接受该别名，所以 8086 副本库冒烟（`smoke-contract.mjs`）全过、生产 MariaDB 报 1064。
- **修复**：`CtrContractMapper.selectDashStat` 别名改为反引号 `` AS `terminated` ``（`ContractDashStat.terminated` 映射不变），并补注释说明保留字坑。
  已同时把全仓 mapper 的 87 个 SQL 别名在生产 MariaDB 上逐个验证，无其他保留字冲突。
- **回归**：`smoke-contract.mjs` 已覆盖 `GET /contract/dashboard`（143/143 PASS）；生产升级后合同台账与总览接口返回 200 / `code=0`。

### 升级必读

- 无新增迁移脚本、无表结构变化、无权限码变化。
- 标准流程（先备份，用**包里**的 `upgrade.sh`）：

```bash
sudo /opt/pm-portal/deploy/debian/pm-deploy.sh backup

scp pm-portal-1.3.14.tar.gz user@host:/tmp/
ssh user@host 'tar -xzf /tmp/pm-portal-1.3.14.tar.gz -C /tmp && \
  sudo /tmp/pm-portal-1.3.14/deploy/debian/upgrade.sh /tmp/pm-portal-1.3.14'
```

- 升级后核对：① `/api/health` 返回 `status=UP`、`version=1.3.14`；② 表仍为 77 张；
  ③ 打开「合同管理 → 合同台账」正常（或 `GET /api/contract/dashboard` 返回 `code=0` 且含 `total/active/expired/terminated` 等字段）。
