<template>
  <div class="page">
    <div class="page-head">
      <div class="head-left">
        <h2>仓库概览</h2>
        <span class="sub">库存总值、低库存预警、近 12 个月出入库趋势</span>
      </div>
    </div>

    <div class="stat-grid" v-loading="loading">
      <div class="stat-card">
        <div class="num">{{ data.materialCount ?? 0 }}</div>
        <div class="lbl">物料总数</div>
      </div>
      <div class="stat-card">
        <div class="num">{{ data.warehouseCount ?? 0 }}</div>
        <div class="lbl">库房数</div>
      </div>
      <div class="stat-card">
        <div class="num">{{ data.supplierCount ?? 0 }}</div>
        <div class="lbl">供应商</div>
      </div>
      <div class="stat-card warn">
        <div class="num">{{ data.lowStockCount ?? 0 }}</div>
        <div class="lbl">低库存</div>
      </div>
      <div class="stat-card danger">
        <div class="num">{{ data.expiringCount ?? 0 }}</div>
        <div class="lbl">临期失效</div>
      </div>
      <div class="stat-card">
        <div class="num">¥{{ formatNum(data.stockValue) }}</div>
        <div class="lbl">库存总值（参考单价）</div>
      </div>
    </div>

    <div class="card">
      <div class="card-title">预警清单<span class="card-sub">低库存 + 临期失效（30 天内）</span></div>
      <el-table :data="data.alerts || []" size="small" border empty-text="暂无预警">
        <el-table-column label="类型" width="90" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.type === 'LOW'" size="small" type="warning" effect="plain">低库存</el-tag>
            <el-tag v-else size="small" type="danger" effect="plain">临期失效</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="code" label="编码" width="110" />
        <el-table-column label="物料" min-width="150">
          <template #default="{ row }">
            <div class="nm">{{ row.name }}</div>
            <div class="ct">{{ row.spec || '—' }}</div>
          </template>
        </el-table-column>
        <el-table-column prop="kindLabel" label="类别" width="76" align="center" />
        <el-table-column label="当前库存" width="90" align="right">
          <template #default="{ row }">{{ row.qty ?? 0 }} {{ row.unit }}</template>
        </el-table-column>
        <el-table-column label="安全库存" width="90" align="right">
          <template #default="{ row }">{{ row.minStock ?? '—' }}</template>
        </el-table-column>
        <el-table-column label="预计失效日" width="120" align="center">
          <template #default="{ row }">{{ row.expireDate || '—' }}</template>
        </el-table-column>
      </el-table>
    </div>

    <div class="card" style="margin-top: 16px">
      <div class="card-title">近 12 个月出入库数量</div>
      <div class="bars">
        <div v-for="m in data.monthly || []" :key="m.month" class="bar-item">
          <div class="bar-lbl">{{ m.month }}月</div>
          <div class="bar-track">
            <div class="bar-in" :style="{ width: inPct(m) }" :title="`入库 ${m.inQty ?? 0}`" />
            <div class="bar-out" :style="{ width: outPct(m) }" :title="`出库 ${m.outQty ?? 0}`" />
          </div>
          <div class="bar-val">入{{ m.inQty ?? 0 }} / 出{{ m.outQty ?? 0 }}</div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { dashboard } from '@/api/inventory'

const loading = ref(false)
const data = ref({})

const maxQty = () => {
  let max = 0
  for (const m of data.value.monthly || []) {
    max = Math.max(max, Number(m.inQty || 0), Number(m.outQty || 0))
  }
  return max || 1
}

const inPct = (m) => `${Math.round((Number(m.inQty || 0) / maxQty()) * 100)}%`
const outPct = (m) => `${Math.round((Number(m.outQty || 0) / maxQty()) * 100)}%`
const formatNum = (v) => Number(v || 0).toLocaleString('zh-CN', { maximumFractionDigits: 2 })

onMounted(async () => {
  loading.value = true
  try {
    data.value = (await dashboard()).data
  } finally {
    loading.value = false
  }
})
</script>

<style scoped>
.page { padding: 16px; }
.page-head { display: flex; justify-content: space-between; align-items: center; margin-bottom: 16px; }
.head-left h2 { margin: 0 0 4px; font-size: 20px; }
.sub { color: #909399; font-size: 13px; }
.stat-grid { display: grid; grid-template-columns: repeat(6, 1fr); gap: 12px; margin-bottom: 16px; }
.stat-card { background: #fff; border-radius: 8px; padding: 16px; box-shadow: 0 1px 4px rgba(0,0,0,0.05); }
.stat-card .num { font-size: 26px; font-weight: 600; color: #303133; }
.stat-card.warn .num { color: #e6a23c; }
.stat-card.danger .num { color: #f56c6c; }
.stat-card .lbl { font-size: 13px; color: #909399; margin-top: 4px; }
.card { background: #fff; border-radius: 8px; padding: 16px; box-shadow: 0 1px 4px rgba(0,0,0,0.05); }
.card-title { font-size: 15px; font-weight: 600; margin-bottom: 12px; }
.card-sub { font-size: 12px; font-weight: 400; color: #909399; margin-left: 8px; }
.nm { font-weight: 500; }
.ct { color: #909399; font-size: 12px; }
.bars { display: flex; flex-direction: column; gap: 8px; }
.bar-item { display: flex; align-items: center; gap: 10px; }
.bar-lbl { width: 40px; text-align: right; color: #606266; font-size: 12px; }
.bar-track { flex: 1; height: 14px; background: #f5f7fa; border-radius: 4px; overflow: hidden; display: flex; }
.bar-in { background: #409eff; height: 100%; }
.bar-out { background: #e6a23c; height: 100%; }
.bar-val { width: 140px; font-size: 12px; color: #909399; }
</style>
