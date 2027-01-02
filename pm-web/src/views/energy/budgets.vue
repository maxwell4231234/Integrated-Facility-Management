<template>
  <div class="page energy-page">
    <div class="page-head">
      <div class="head-left">
        <h2>预算管理</h2>
        <span class="sub">按年维护水 / 电 / 燃气 / 燃油的月度费用预算（元），年预算 = 12 个月合计</span>
      </div>
      <div class="head-right">
        <el-select v-model="year" style="width: 108px" @change="onYearChange">
          <el-option v-for="y in yearOptions" :key="y" :label="`${y} 年`" :value="y" />
        </el-select>
        <el-tag v-if="dirty" type="warning" size="small" effect="plain">有未保存修改</el-tag>
        <el-button v-if="canWrite" :icon="CopyDocument" @click="onCopyLastYear">复制上年预算</el-button>
        <el-button v-if="canWrite" :icon="Histogram" @click="openSpread">按年总额均摊</el-button>
        <el-button v-if="canWrite" type="primary" :icon="Check" :loading="saving" :disabled="!dirty" @click="onSave">保存</el-button>
        <el-button v-if="canExport" :icon="Download" @click="onExport">导出</el-button>
        <el-button v-if="canDelete" type="danger" plain :icon="Delete" @click="onClearYear">清空本年</el-button>
      </div>
    </div>

    <!-- 预算执行速览 -->
    <div v-if="quick" class="quick-grid">
      <div class="quick-card">
        <div class="q-label">年累计实际费用</div>
        <div class="q-value">{{ fmtMoney(quick.ytdAmount) }}</div>
        <div class="q-foot">YTD 至 {{ quick.ytdMonths ?? 0 }} 月</div>
      </div>
      <div class="quick-card">
        <div class="q-label">年度预算（{{ year }} 年）</div>
        <div class="q-value">{{ fmtMoney(quick.annualBudget) }}</div>
        <div class="q-foot">1–12 月预算合计（已保存口径）</div>
      </div>
      <div class="quick-card">
        <div class="q-label">年度预算执行率（YTD）</div>
        <div class="q-value" :class="rateClass(quick.ytdRate)">{{ fmtPct(quick.ytdRate) }}</div>
        <div class="q-foot">YTD 实际 ÷ YTD 预算</div>
      </div>
      <div class="quick-card">
        <div class="q-label">全年预算完成度</div>
        <div class="q-value" :class="rateClass(quick.annualCompletionRate)">{{ fmtPct(quick.annualCompletionRate) }}</div>
        <div class="q-foot">YTD 实际 ÷ 全年预算</div>
      </div>
    </div>

    <div class="card" v-loading="loading">
      <div class="card-title">
        {{ year }} 年度费用预算矩阵
        <span class="card-sub">空白 = 0 = 未编；单元格保留 2 位小数；年合计与每月合计自动求和</span>
      </div>
      <el-table :data="tableRows" size="small" border>
        <el-table-column label="能源类型" width="96" fixed="left" align="center">
          <template #default="{ row }">
            <template v-if="!row.isTotal">
              <span class="tc-dot" :style="{ background: colorOf(row.energyType) }"></span>{{ row.label }}
            </template>
            <b v-else>合计</b>
          </template>
        </el-table-column>
        <el-table-column v-for="m in 12" :key="m" :label="`${m} 月`" min-width="112" align="center">
          <template #default="{ row }">
            <el-input-number
              v-if="!row.isTotal"
              v-model="grid[row.energyType][m - 1]"
              :precision="2"
              :min="0"
              :max="1000000000000"
              :controls="false"
              :value-on-clear="0"
              size="small"
              class="cell-input"
              @change="(v) => onCellChange(row.energyType, m - 1, v)"
            />
            <span v-else class="cell-total">{{ fmtNum(row.months[m - 1]) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="年合计" width="130" fixed="right" align="right">
          <template #default="{ row }">
            <b class="cell-total">{{ fmtMoney(row.total) }}</b>
          </template>
        </el-table-column>
      </el-table>
      <div class="matrix-foot">
        <span>全年费用预算合计 <b>{{ fmtMoney(grandTotal) }}</b></span>
        <span class="muted">修改后请点击「保存」；清空本年 / 清空单格（改为 0）均以保存后的数据为准</span>
      </div>
    </div>

    <!-- 按年总额均摊 -->
    <el-dialog v-model="fillVisible" title="按年总额均摊" width="560px" destroy-on-close>
      <div class="spread-tip">
        填写各能源类型的年度费用总额，系统按 12 个月均摊：
        <b>每月 = ROUND(年度总额 ÷ 12, 2)</b>，余数调整至 12 月，确保 12 个月合计严格等于年度总额。
      </div>
      <el-table :data="fillRows" size="small" border>
        <el-table-column label="能源类型" width="110">
          <template #default="{ row }">
            <span class="tc-dot" :style="{ background: colorOf(row.energyType) }"></span>{{ row.label }}
            <span class="muted">（{{ row.unit }}）</span>
          </template>
        </el-table-column>
        <el-table-column label="年度费用总额（元）" min-width="200">
          <template #default="{ row }">
            <el-input-number v-model="row.annualAmount" :precision="2" :min="0" :max="1000000000000"
                             :controls="false" :value-on-clear="0" size="small" class="cell-input" />
          </template>
        </el-table-column>
      </el-table>
      <template #footer>
        <el-button @click="fillVisible = false">取消</el-button>
        <el-button type="primary" :loading="spreadSaving" @click="onSpreadConfirm">生成均摊</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { onBeforeRouteLeave, useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Check, CopyDocument, Delete, Download, Histogram } from '@element-plus/icons-vue'
import { useUserStore } from '@/store/user'
import { budgetClear, budgetExport, budgetFill, budgetMatrix, budgetSave, energyAnalysis, energyMeta } from '@/api/energy'

const route = useRoute()
const userStore = useUserStore()

const canWrite = computed(() => userStore.hasPerm('energy.budgets', 'write'))
const canDelete = computed(() => userStore.hasPerm('energy.budgets', 'delete'))
const canExport = computed(() => userStore.hasPerm('energy.budgets', 'export'))
const canAnalysis = computed(() => userStore.hasPerm('energy.analysis', 'view'))

const COLORS = { WATER: '#3b82f6', ELECTRIC: '#f59e0b', GAS: '#14b8a6', FUEL: '#8b5cf6' }
const colorOf = (code) => COLORS[code] || '#909399'

const meta = ref({ minYear: 2000, maxYear: 2100, currentYear: new Date().getFullYear(), currentMonth: new Date().getMonth() + 1 })
const year = ref(Number(route.query.year) || new Date().getFullYear())
const loadedYear = ref(year.value)
const matrix = ref({ types: [] })
const grid = ref({})
const savedJson = ref('')
const loading = ref(false)
const saving = ref(false)
const quick = ref(null)

const yearOptions = computed(() => {
  const cy = meta.value.currentYear || new Date().getFullYear()
  const min = meta.value.minYear || 2000
  const max = meta.value.maxYear || 2100
  const arr = []
  for (let y = Math.min(max, cy + 1); y >= Math.max(min, cy - 9); y--) arr.push(y)
  if (!arr.includes(year.value)) arr.unshift(year.value)
  return arr
})

const round2 = (v) => Math.round((Number(v || 0) + Number.EPSILON) * 100) / 100
const fmtNum = (v) => Number(v || 0).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
const fmtMoney = (v) => (v == null ? '—' : `¥${Number(v || 0).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`)
const fmtPct = (v) => (v == null ? '—' : `${Number(v).toFixed(1)}%`)
const rateClass = (v) => (v == null ? '' : Number(v) > 100 ? 'over' : 'ok')

const typeRows = computed(() => (matrix.value.types || []).map((t) => {
  const months = grid.value[t.energyType] || Array(12).fill(0)
  const total = round2(months.reduce((s, v) => s + Number(v || 0), 0))
  return { energyType: t.energyType, label: t.label, unit: t.unit, months, total }
}))

const monthTotals = computed(() => {
  const out = Array(12).fill(0)
  for (const r of typeRows.value) {
    for (let i = 0; i < 12; i++) out[i] = round2(out[i] + Number(r.months[i] || 0))
  }
  return out
})

const grandTotal = computed(() => round2(monthTotals.value.reduce((s, v) => s + v, 0)))

const tableRows = computed(() => {
  const rows = typeRows.value.map((r) => ({ ...r, isTotal: false }))
  rows.push({ isTotal: true, label: '合计', months: monthTotals.value, total: grandTotal.value })
  return rows
})

const dirty = computed(() => JSON.stringify(grid.value) !== savedJson.value)

// ---------------------------------------------------------------- 加载

function applyMatrix(m) {
  matrix.value = m
  const g = {}
  for (const t of m.types || []) {
    g[t.energyType] = (t.months || []).map((v) => round2(v))
  }
  grid.value = g
  savedJson.value = JSON.stringify(g)
}

async function loadQuick() {
  if (!canAnalysis.value) {
    quick.value = null
    return
  }
  try {
    quick.value = await energyAnalysis({ year: year.value, month: meta.value.currentMonth || 1 })
  } catch (e) {
    quick.value = null
  }
}

async function load() {
  loading.value = true
  try {
    const m = await budgetMatrix({ year: year.value })
    applyMatrix(m)
    loadedYear.value = year.value
    loadQuick()
  } catch (e) {
    /* 拦截器已提示 */
  } finally {
    loading.value = false
  }
}

async function onYearChange() {
  if (dirty.value) {
    try {
      await ElMessageBox.confirm('当前有未保存的预算修改，切换年份将放弃修改，是否继续？', '提示', { type: 'warning' })
    } catch (e) {
      year.value = loadedYear.value
      return
    }
  }
  await load()
}

function onCellChange(type, idx, val) {
  if (!grid.value[type]) return
  grid.value[type][idx] = round2(val)
}

// ---------------------------------------------------------------- 保存 / 填充 / 清空

async function onSave() {
  if (!canWrite.value) return
  const items = []
  for (const t of matrix.value.types || []) {
    const arr = grid.value[t.energyType] || []
    for (let m = 1; m <= 12; m++) {
      items.push({ energyType: t.energyType, month: m, amount: round2(arr[m - 1]) })
    }
  }
  saving.value = true
  try {
    const m = await budgetSave({ year: year.value, items })
    applyMatrix(m)
    ElMessage.success('预算已保存')
    loadQuick()
  } catch (e) {
    /* 拦截器已提示 */
  } finally {
    saving.value = false
  }
}

function applyCells(items) {
  const g = { ...grid.value }
  for (const c of items || []) {
    if (!g[c.energyType]) continue
    const arr = [...g[c.energyType]]
    arr[c.month - 1] = round2(c.amount)
    g[c.energyType] = arr
  }
  grid.value = g
}

async function onCopyLastYear() {
  if (dirty.value) {
    try {
      await ElMessageBox.confirm('当前有未保存的修改，复制上年预算会覆盖矩阵，是否继续？', '提示', { type: 'warning' })
    } catch (e) {
      return
    }
  }
  try {
    const res = await budgetFill({ year: year.value, mode: 'copyLastYear' })
    applyCells(res.items)
    ElMessage.success('已填入上一年预算，点击「保存」后生效')
  } catch (e) {
    /* 拦截器已提示（上一年无预算等） */
  }
}

const fillVisible = ref(false)
const fillRows = ref([])
const spreadSaving = ref(false)

function openSpread() {
  fillRows.value = typeRows.value.map((r) => ({
    energyType: r.energyType,
    label: r.label,
    unit: r.unit,
    annualAmount: round2(r.total)
  }))
  fillVisible.value = true
}

async function onSpreadConfirm() {
  const items = []
  for (const r of fillRows.value) {
    const v = Number(r.annualAmount || 0)
    if (!Number.isFinite(v) || v < 0) {
      ElMessage.warning(`${r.label}：年度总额不能为负数`)
      return
    }
    items.push({ energyType: r.energyType, annualAmount: round2(v) })
  }
  spreadSaving.value = true
  try {
    const res = await budgetFill({ year: year.value, mode: 'spreadAnnual', items })
    applyCells(res.items)
    fillVisible.value = false
    ElMessage.success('已按年总额均摊到 12 个月（余数调至 12 月），点击「保存」后生效')
  } catch (e) {
    /* 拦截器已提示 */
  } finally {
    spreadSaving.value = false
  }
}

async function onClearYear() {
  try {
    await ElMessageBox.confirm(
      `确定清空 ${year.value} 年全部预算吗？清空后不可恢复（需管理密码验证）。`,
      '清空本年预算', { type: 'warning', confirmButtonText: '清空', cancelButtonText: '取消' })
  } catch (e) {
    return
  }
  try {
    await budgetClear({ year: year.value })
    ElMessage.success('已清空本年预算')
    await load()
  } catch (e) {
    /* 拦截器已提示 */
  }
}

async function onExport() {
  try {
    await budgetExport({ year: year.value })
  } catch (e) {
    /* 拦截器已提示 */
  }
}

// ---------------------------------------------------------------- 离开提醒

function onBeforeUnload(e) {
  if (dirty.value) {
    e.preventDefault()
    e.returnValue = ''
  }
}

onBeforeRouteLeave(async () => {
  if (!dirty.value) return true
  try {
    await ElMessageBox.confirm('当前有未保存的预算修改，确定离开吗？', '提示', { type: 'warning' })
    return true
  } catch (e) {
    return false
  }
})

onMounted(async () => {
  window.addEventListener('beforeunload', onBeforeUnload)
  try {
    const m = await energyMeta()
    meta.value = m
    if (!route.query.year && m.currentYear) year.value = m.currentYear
  } catch (e) {
    /* 使用默认值 */
  }
  await load()
})

onUnmounted(() => {
  window.removeEventListener('beforeunload', onBeforeUnload)
})
</script>

<style scoped>
.energy-page { padding: 16px 20px 28px; }
.page-head { display: flex; justify-content: space-between; align-items: flex-start; gap: 12px; margin-bottom: 12px; flex-wrap: wrap; }
.head-left h2 { margin: 0 0 4px; font-size: 20px; }
.sub { color: #909399; font-size: 13px; }
.head-right { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }

.quick-grid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 12px; margin-bottom: 12px; }
.quick-card { background: #fff; border: 1px solid #ebeef5; border-radius: 8px; padding: 12px 16px; }
.q-label { color: #7a8599; font-size: 13px; }
.q-value { font-size: 21px; font-weight: 600; margin: 4px 0; color: #1f2633; }
.q-value.over { color: #f56c6c; }
.q-value.ok { color: #67c23a; }
.q-foot { color: #a0a6b2; font-size: 12px; }

.card { background: #fff; border: 1px solid #ebeef5; border-radius: 8px; padding: 14px 16px; }
.card-title { font-weight: 600; font-size: 15px; margin-bottom: 10px; }
.card-sub { color: #909399; font-size: 12px; font-weight: 400; margin-left: 6px; }
.tc-dot { display: inline-block; width: 8px; height: 8px; border-radius: 50%; margin-right: 5px; }
.cell-input { width: 100%; }
.cell-input :deep(.el-input__wrapper) { padding: 0 6px; }
.cell-input :deep(.el-input__inner) { text-align: right; font-variant-numeric: tabular-nums; }
.cell-total { font-variant-numeric: tabular-nums; color: #1f2633; }
.matrix-foot { display: flex; justify-content: space-between; align-items: baseline; gap: 12px; margin-top: 10px; font-size: 13px; flex-wrap: wrap; }
.matrix-foot b { font-size: 16px; color: #1f2633; }
.muted { color: #b1b6c0; font-size: 12px; }
.spread-tip { color: #606266; font-size: 13px; line-height: 1.7; margin-bottom: 10px; }
.spread-tip b { color: #1f2633; }

@media (max-width: 1100px) {
  .quick-grid { grid-template-columns: repeat(2, 1fr); }
}
</style>
