## 1.3.10 · 修复点检计划页加载报错（activeOnly 类型不匹配）

### 问题
打开「点检计划」页时，弹窗报：

```
服务器内部错误: Method parameter 'activeOnly': Failed to convert value of type
'java.lang.String' to required type 'java.lang.Integer'; For input string: "true"
```

原因：计划页加载选项时调 `GET /api/equipment/categories/tree?activeOnly=true`（`plans.vue` 传布尔值），
而设备分类 / 位置两个树接口的 `activeOnly` 参数声明成了 `Integer`，Spring 把 `"true"` 转 `Integer` 失败 → 500。

### 修复
- `CategoryController#tree`、`LocationController#tree` 的 `activeOnly` 由 `Integer` 改为 `Boolean`
- `EqpCategoryService#tree`、`EqpLocationService#tree` 同步改 `Boolean`，过滤判定改 `Boolean.TRUE.equals(activeOnly)`
- 兼容旧调用：`activeOnly=true` / `1` 都过滤启用项，`false` / `0` / 不传返回全部。

### 验证
- 本地：`categories/tree`、`locations/tree` 传 `true / false / 1 / 0 / 不传` 全部 `code=0`；`GET /api/inspection/plans` 正常返回
- 生产：升级后 `GET /api/equipment/categories/tree?activeOnly=true` 返回 `code=0`，点检计划页无报错

### 升级
无 SQL 变更，`upgrade.sh` 替换 jar / web 即可。
