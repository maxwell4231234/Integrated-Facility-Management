<template>
  <div class="page energy-page">
    <div class="page-head">
      <div class="head-left">
        <h2>月度能耗</h2>
        <span class="sub">按月录入水 / 电 / 燃气 / 燃油用量与单价，费用自动计算；同月重复保存自动覆盖</span>
      </div>
      <div class="head-right">
        <el-select v-model="year" style="width: 108px" @change="load">
          <el-option v-for="y in yearOptions" :key="y" :label="`${y} 年`" :value="y" />
        </el-select>
        <el-button v-if="canImport" :icon="Upload" @click="openImport">导入</el-button>
        <el-button v-if="canExport" :icon="Download" @click="onExport">导出</el-button>
        <el-button v-if="canWrite" type="primary" :icon="Plus" @click="openDialog(defaultMonth)">录入某月</el-button>
      </div>
    </div>

    <div class="summary-bar">
      <div class="sb-item"><span>{{ year }} 年费用合计</span><b>{{ fmtMoney(data.totalAmount) }}</b></div>
      <div class="sb-item"><span>已录入月份</span><b>{{ savedMonths }} / 12</b></div>
      <div class="sb-tip">用量保留 3 位小数、单价 4 位小数；费用 = ROUND(用量 × 单价, 2)</div>
    </div>

    <div class="card" v-loading="loading">
      <el-table :data="data.months || []" size="small" border :row-class-name="rowClass">
        <el-table-column label="月份" width="76" align="center" fixed>
          <template #default="{ row }"><b>{{ row.month }} 月</b></template>
        </el-table-column>
        <el-table-column v-for="t in types" :key="t.value" :label="`${t.label}（${t.unit}）`" min-width="158">
          <template #default="{ row }">
            <template v-if="itemOf(row, t.value).saved">
              <div class="cell-main">{{ fmtQty(itemOf(row, t.value).consumption) }} {{ t.unit }}</div>
              <div class="cell-sub">{{ fmtMoney(itemOf(row, t.value).amount) }} · 单价 {{ fmtPrice(itemOf(row, t.value).unitPrice) }}</div>
            </template>
            <span v-else class="muted">未录入</span>
          </template>
        </el-table-column>
        <el-table-column label="当月费用合计" min-width="125" align="right">
          <template #default="{ row }">
            <b v-if="row.saved">{{ fmtMoney(row.totalAmount) }}</b>
            <span v-else class="muted">—</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="140" align="center" fixed="right">
          <template #default="{ row }">
            <el-button v-if="canWrite" link type="primary" @click="openDialog(row.month)">
              {{ row.saved ? '编辑' : '录入' }}
            </el-button>
            <el-button v-if="row.saved && canDelete" link type="danger" @click="onClear(row)">清空</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <!-- 录入弹窗：按月一屏 -->
    <el-dialog v-model="dlgVisible" :title="`${dlgSaved ? '编辑' : '录入'}能耗 · ${year} 年 ${form.month} 月`"
               width="900px" destroy-on-close>
      <div class="dlg-bar">
        <span class="dlg-label">月份</span>
        <el-select v-model="form.month" style="width: 96px" @change="loadMonth">
          <el-option v-for="m in 12" :key="m" :label="`${m} 月`" :value="m" />
        </el-select>
        <span class="dlg-hint">填写用量即可录入（单价默认带出上月单价，可改）；整行用量留空 = 该类型不录入</span>
      </div>
      <el-table :data="form.rows" size="small" border v-loading="monthLoading">
        <el-table-column label="能源类型" width="126">
          <template #default="{ row }">
            <span class="tc-dot" :style="{ background: colorOf(row.energyType) }"></span>
            <span class="type-name">{{ row.label }}</span>
            <span class="muted">（{{ row.unit }}）</span>
            <div v-if="row.saved" class="saved-tag"><el-tag size="small" type="success" effect="plain">已录</el-tag></div>
          </template>
        </el-table-column>
        <el-table-column label="用量" min-width="150">
          <template #default="{ row }">
            <el-input v-model="row.consumption" size="small" inputmode="decimal" placeholder="留空 = 不录入" />
          </template>
        </el-table-column>
        <el-table-column label="单价（元 / 单位）" min-width="170">
          <template #default="{ row }">
            <el-input v-model="row.unitPrice" size="small" inputmode="decimal" placeholder="必填" />
            <div v-if="row.prevUnitPrice != null" class="prev-hint">
              上月（{{ row.prevYearMonth }}）单价 {{ fmtPrice(row.prevUnitPrice) }}{{ row.saved ? '' : '（已带出）' }}
            </div>
          </template>
        </el-table-column>
        <el-table-column label="费用（元，自动算）" width="128" align="right">
          <template #default="{ row }"><span class="amt-preview">{{ previewAmount(row) }}</span></template>
        </el-table-column>
        <el-table-column label="备注" min-width="150">
          <template #default="{ row }">
            <el-input v-model="row.remark" maxlength="500" size="small" placeholder="可选" />
          </template>
        </el-table-column>
      </el-table>
      <div class="dlg-total">当月费用合计预览：<b>{{ fmtMoney(dlgTotal) }}</b></div>
      <template #footer>
        <el-button @click="dlgVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onSave">保存</el-button>
      </template>
    </el-dialog>

    <!-- Excel 导入 -->
    <el-dialog v-model="importVisible" title="Excel 导入月度能耗" width="600px" destroy-on-close>
      <el-upload drag :show-file-list="false" :http-request="onImportUpload" :disabled="importing" accept=".xlsx,.xls">
        <el-icon class="el-icon--upload"><UploadFilled /></el-icon>
        <div class="el-upload__text">拖拽 Excel 到此处，或<em>点击上传</em></div>
        <template #tip>
          <div class="el-upload__tip">支持 .xlsx / .xls，先下载模板按列填写（模板示例行导入时自动忽略）</div>
        </template>
      </el-upload>
      <div class="import-opts">
        <el-button link type="primary" :icon="Download" @click="onTemplate">下载导入模板</el-button>
        <el-checkbox v-model="importOverwrite">已存在同（年、月、能源类型）时覆盖更新</el-checkbox>
      </div>
      <div class="import-hint">{{ importHint }}</div>
      <div v-if="importResult" class="import-result">
        <div class="result-line">
          共 {{ importResult.total }} 行 · 新建 {{ importResult.created }} · 更新 {{ importResult.updated }} · 跳过 {{ importResult.skipped }}
        </div>
        <div v-if="importResult.errors && importResult.errors.length" class="result-errors">
          <div v-for="(e, i) in importResult.errors" :key="i" class="err-line">
            第 {{ e.row }} 行{{ e.field ? '（' + e.field + '）' : '' }}：{{ e.message }}
          </div>
        </div>
      </div>
      <template #footer>
        <el-button @click="importVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Download, Plus, Upload, UploadFilled } from '@element-plus/icons-vue'
import { useUserStore } from '@/store/user'
import {
  energyMeta, recordExport, recordImport, recordMonth, recordMonthClear, recordMonthSave,
  recordTemplate, recordYear
} from '@/api/energy'

const route = useRoute()
const userStore = useUserStore()

const canWrite = computed(() => userStore.hasPerm('energy.records', 'write'))
const canDelete = computed(() => userStore.hasPerm('energy.records', 'delete'))
const canExport = computed(() => userStore.hasPerm('energy.records', 'export'))
const canImport = computed(() => userStore.hasPerm('energy.records', 'import'))

const TYPE_FALLBACK = [
  { value: 'WATER', label: '水', unit: 'm³' },
  { value: 'ELECTRIC', label: '电', unit: 'kWh' },
  { value: 'GAS', label: '燃气', unit: 'm³' },
  { value: 'FUEL', label: '燃油', unit: 'L' }
]
const COLORS = { WATER: '#3b82f6', ELECTRIC: '#f59e0b', GAS: '#14b8a6', FUEL: '#8b5cf6' }
const colorOf = (code) => COLORS[code] || '#909399'

const meta = ref({ types: TYPE_FALLBACK, minYear: 2000, maxYear: 2100, currentYear: new Date().getFullYear(), currentMonth: new Date().getMonth() + 1 })
const types = computed(() => (meta.value.types && meta.value.types.length ? meta.value.types : TYPE_FALLBACK))
const year = ref(Number(route.query.year) || new Date().getFullYear())
const defaultMonth = computed(() => {
  const qm = Number(route.query.month)
  if (qm >= 1 && qm <= 12 && year.value === Number(route.query.year || year.value)) return qm
  return year.value === meta.value.currentYear ? meta.value.currentMonth : 1
})
const data = ref({ year: year.value, months: [], totalAmount: 0 })
const loading = ref(false)

const yearOptions = computed(() => {
  const cy = meta.value.currentYear || new Date().getFullYear()
  const min = meta.value.minYear || 2000
  const max = meta.value.maxYear || 2100
  const arr = []
  for (let y = Math.min(max, cy + 1); y >= Math.max(min, cy - 9); y--) arr.push(y)
  if (!arr.includes(year.value)) arr.unshift(year.value)
  return arr
})

const savedMonths = computed(() => (data.value.months || []).filter((m) => m.saved).length)
const itemOf = (row, code) => (row.items || []).find((i) => i.energyType === code) || {}
const rowClass = ({ row }) => (row.saved ? '' : 'row-empty')

// ---------------------------------------------------------------- 格式化

const fmtMoney = (v) => (v == null || v === '' ? '—' : `¥${Number(v).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`)
const fmtQty = (v) => (v == null || v === '' ? '—' : Number(v).toLocaleString('zh-CN', { maximumFractionDigits: 3 }))
const fmtPrice = (v) => (v == null || v === '' ? '—' : Number(v).toLocaleString('zh-CN', { minimumFractionDigits: 4, maximumFractionDigits: 4 }))
const qtyToInput = (v) => (v == null ? '' : String(Number(Number(v).toFixed(3))))
const priceToInput = (v) => (v == null ? '' : Number(v).toFixed(4))

// ---------------------------------------------------------------- 列表

async function load() {
  loading.value = true
  try {
    data.value = await recordYear({ year: year.value })
  } catch (e) {
    /* 拦截器已提示 */
  } finally {
    loading.value = false
  }
}

async function onExport() {
  try {
    await recordExport({ year: year.value })
  } catch (e) {
    /* 拦截器已提示 */
  }
}

async function onClear(row) {
  try {
    await ElMessageBox.confirm(
      `确定清空 ${year.value} 年 ${row.month} 月的全部能源记录吗？清空后不可恢复（需管理密码验证）。`,
      '清空当月', { type: 'warning', confirmButtonText: '清空', cancelButtonText: '取消' })
  } catch (e) {
    return
  }
  try {
    await recordMonthClear({ year: year.value, month: row.month })
    ElMessage.success('已清空当月记录')
    await load()
  } catch (e) {
    /* 拦截器已提示（管理密码取消等） */
  }
}

// ---------------------------------------------------------------- 录入弹窗

const dlgVisible = ref(false)
const monthLoading = ref(false)
const saving = ref(false)
const form = reactive({ month: 1, rows: [] })
const dlgSaved = computed(() => form.rows.some((r) => r.saved))

function openDialog(month) {
  const m = Number(month) >= 1 && Number(month) <= 12 ? Number(month) : 1
  form.month = m
  dlgVisible.value = true
  loadMonth()
}

async function loadMonth() {
  monthLoading.value = true
  try {
    const detail = await recordMonth({ year: year.value, month: form.month })
    form.rows = (detail.items || []).map((it) => ({
      energyType: it.energyType,
      label: it.label,
      unit: it.unit,
      saved: !!it.saved,
      consumption: it.saved ? qtyToInput(it.consumption) : '',
      unitPrice: it.saved ? priceToInput(it.unitPrice) : (it.prevUnitPrice != null ? priceToInput(it.prevUnitPrice) : ''),
      remark: it.remark || '',
      prevUnitPrice: it.prevUnitPrice != null ? it.prevUnitPrice : null,
      prevYearMonth: it.prevYearMonth || ''
    }))
  } catch (e) {
    form.rows = []
  } finally {
    monthLoading.value = false
  }
}

function parseInput(raw) {
  const s = String(raw ?? '').trim()
  if (s === '') return { empty: true, value: null }
  if (!/^\d+(\.\d+)?$/.test(s)) return { empty: false, value: null, invalid: true }
  const n = Number(s)
  if (!Number.isFinite(n)) return { empty: false, value: null, invalid: true }
  return { empty: false, value: n }
}

function calcAmount(row) {
  const q = parseInput(row.consumption)
  const p = parseInput(row.unitPrice)
  if (q.empty || q.invalid || p.empty || p.invalid) return null
  return Math.round((q.value * p.value + Number.EPSILON) * 100) / 100
}

function previewAmount(row) {
  const amt = calcAmount(row)
  return amt == null ? '—' : fmtMoney(amt)
}

const dlgTotal = computed(() => {
  let sum = 0
  for (const row of form.rows) {
    const amt = calcAmount(row)
    if (amt != null) sum += amt
  }
  return Math.round(sum * 100) / 100
})

async function onSave() {
  const items = []
  let active = 0
  for (const row of form.rows) {
    const q = parseInput(row.consumption)
    const p = parseInput(row.unitPrice)
    if (q.invalid) {
      ElMessage.warning(`${row.label}：用量只能填写非负数字`)
      return
    }
    if (q.empty) {
      // 整行用量留空 = 不录入（即使单价栏带出了上月单价）
      items.push({ energyType: row.energyType, consumption: null, unitPrice: null })
      continue
    }
    if (p.invalid || p.empty) {
      ElMessage.warning(`${row.label}：请填写正确的单价`)
      return
    }
    active++
    items.push({
      energyType: row.energyType,
      consumption: q.value,
      unitPrice: p.value,
      remark: String(row.remark || '').trim() || null
    })
  }
  if (!active) {
    ElMessage.warning('至少填写一类能源的用量')
    return
  }
  saving.value = true
  try {
    await recordMonthSave({ year: year.value, month: form.month, items })
    ElMessage.success('保存成功')
    dlgVisible.value = false
    await load()
  } catch (e) {
    /* 拦截器已提示 */
  } finally {
    saving.value = false
  }
}

// ---------------------------------------------------------------- 导入

const importVisible = ref(false)
const importing = ref(false)
const importOverwrite = ref(false)
const importResult = ref(null)
const importHint = ref('列：年份、月份、能源类型（水/电/燃气/燃油，或 WATER/ELECTRIC/GAS/FUEL）、用量、单价、备注；示例行导入时自动忽略')

function openImport() {
  importResult.value = null
  importOverwrite.value = false
  importVisible.value = true
}

async function onTemplate() {
  try {
    await recordTemplate()
  } catch (e) {
    /* 拦截器已提示 */
  }
}

async function onImportUpload({ file }) {
  importing.value = true
  importResult.value = null
  try {
    importResult.value = await recordImport(file, importOverwrite.value)
    ElMessage.success('导入完成')
    await load()
  } catch (e) {
    /* 拦截器已提示（含管理密码取消） */
  } finally {
    importing.value = false
  }
}

onMounted(async () => {
  try {
    const m = await energyMeta()
    meta.value = m
    if (!route.query.year && m.currentYear) year.value = m.currentYear
    if (m.importHint) importHint.value = m.importHint
  } catch (e) {
    /* 使用默认值 */
  }
  await load()
})
</script>

<style scoped>
.energy-page { padding: 16px 20px 28px; }
.page-head { display: flex; justify-content: space-between; align-items: flex-start; gap: 12px; margin-bottom: 12px; flex-wrap: wrap; }
.head-left h2 { margin: 0 0 4px; font-size: 20px; }
.sub { color: #909399; font-size: 13px; }
.head-right { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }

.summary-bar { display: flex; flex-wrap: wrap; align-items: baseline; gap: 8px 28px; background: #fff; border: 1px solid #ebeef5; border-radius: 8px; padding: 10px 16px; margin-bottom: 12px; font-size: 13px; }
.sb-item span { color: #7a8599; margin-right: 6px; }
.sb-item b { font-size: 16px; color: #1f2633; }
.sb-tip { color: #a0a6b2; font-size: 12px; margin-left: auto; }

.card { background: #fff; border: 1px solid #ebeef5; border-radius: 8px; padding: 12px; }
.cell-main { font-size: 13px; color: #1f2633; }
.cell-sub { font-size: 12px; color: #909399; margin-top: 1px; }
.muted { color: #b1b6c0; }
:deep(.row-empty) { color: #b1b6c0; }
:deep(.row-empty td.el-table__cell) { background: #fafafa; }

.dlg-bar { display: flex; align-items: center; gap: 8px; margin-bottom: 10px; flex-wrap: wrap; }
.dlg-label { font-size: 13px; color: #606266; }
.dlg-hint { color: #909399; font-size: 12px; }
.tc-dot { display: inline-block; width: 8px; height: 8px; border-radius: 50%; margin-right: 5px; }
.type-name { font-weight: 600; }
.saved-tag { margin-top: 3px; }
.prev-hint { color: #a0a6b2; font-size: 11px; margin-top: 2px; line-height: 1.4; }
.amt-preview { font-weight: 600; color: #1f2633; }
.dlg-total { text-align: right; margin-top: 10px; color: #606266; font-size: 13px; }
.dlg-total b { color: #1f2633; font-size: 15px; }

.import-opts { display: flex; align-items: center; justify-content: space-between; margin-top: 10px; }
.import-hint { color: #909399; font-size: 12px; line-height: 1.6; margin-top: 6px; }
.import-result { margin-top: 10px; background: #f7f9fc; border: 1px solid #edf0f5; border-radius: 6px; padding: 10px 12px; font-size: 12px; }
.result-line { color: #1f2633; font-weight: 600; }
.result-errors { margin-top: 6px; max-height: 160px; overflow: auto; }
.err-line { color: #f56c6c; line-height: 1.7; }
</style>
