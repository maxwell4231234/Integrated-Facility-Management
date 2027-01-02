<template>
  <div class="page energy-page">
    <div class="page-head">
      <div class="head-left">
        <h2>能源看板</h2>
        <span class="sub">水 / 电 / 燃气 / 燃油 · 月度统计 · 费用预算达成 · 环比与同比</span>
      </div>
      <div class="head-right">
        <el-select v-model="year" style="width: 108px" @change="load">
          <el-option v-for="y in yearOptions" :key="y" :label="`${y} 年`" :value="y" />
        </el-select>
        <el-select v-model="month" style="width: 88px" @change="load">
          <el-option v-for="m in 12" :key="m" :label="`${m} 月`" :value="m" />
        </el-select>
        <el-select v-model="energyType" placeholder="全部能源" style="width: 118px" @change="onTypeChange">
          <el-option label="全部能源" value="" />
          <el-option v-for="t in types" :key="t.value" :label="t.label" :value="t.value" />
        </el-select>
        <el-button :icon="Refresh" @click="load">刷新</el-button>
        <el-dropdown v-if="canAnyExport" trigger="click" @command="onExport">
          <el-button :icon="Download">
            导出<el-icon class="el-icon--right"><ArrowDown /></el-icon>
          </el-button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item v-if="canRecordsExport" command="records">月度明细</el-dropdown-item>
              <el-dropdown-item v-if="canAnalysisExport" command="summary">年度汇总</el-dropdown-item>
              <el-dropdown-item v-if="canBudgetExport" command="budget">预算表</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
        <el-button v-if="canRecordsWrite" type="primary" :icon="EditPen" @click="gotoRecords">去录入</el-button>
      </div>
    </div>

    <!-- KPI -->
    <div class="kpi-grid" v-loading="loading">
      <div class="kpi-card">
        <div class="kpi-label">年累计费用（{{ a.year || year }} 年）</div>
        <div class="kpi-value">{{ fmtMoney(a.ytdAmount) }}</div>
        <div class="kpi-foot">
          <span class="muted">同比</span>
          <span :class="chgClass(a.ytdAmountYoy)">{{ chgText(a.ytdAmountYoy) }}</span>
          <span class="muted">· YTD 至 {{ a.ytdMonths ?? 0 }} 月</span>
        </div>
      </div>
      <div class="kpi-card">
        <div class="kpi-label">年度预算执行率（YTD）</div>
        <div class="kpi-value" :class="{ over: (a.ytdRate ?? 0) > 100 }">{{ fmtPct(a.ytdRate) }}</div>
        <el-progress :percentage="clampPct(a.ytdRate)" :stroke-width="6" :show-text="false" :color="rateColor(a.ytdRate)" />
        <div class="kpi-foot">
          全年预算完成度 <b>{{ fmtPct(a.annualCompletionRate) }}</b> · 年度预算 {{ fmtMoney(a.annualBudget) }}
        </div>
      </div>
      <div class="kpi-card">
        <div class="kpi-label">本月费用（{{ month }} 月）</div>
        <div class="kpi-value">{{ fmtMoney(a.monthActualAmount) }}</div>
        <div class="kpi-foot">
          <span class="muted">环比</span>
          <span :class="chgClass(a.monthAmountMom)">{{ chgText(a.monthAmountMom) }}</span>
          <span class="sep">/</span>
          <span class="muted">同比</span>
          <span :class="chgClass(a.monthAmountYoy)">{{ chgText(a.monthAmountYoy) }}</span>
        </div>
      </div>
      <div class="kpi-card">
        <div class="kpi-label">本月预算达成率</div>
        <div class="kpi-value" :class="{ over: (a.monthRate ?? 0) > 100 }">{{ fmtPct(a.monthRate) }}</div>
        <div class="kpi-foot">
          本月预算 {{ fmtMoney(a.monthBudgetAmount) }} · 较上月 <b>{{ fmtPp(a.monthRateDeltaPp) }}</b>
        </div>
      </div>
    </div>

    <!-- 分能源类型概览 -->
    <div class="type-grid" v-loading="loading">
      <div v-for="t in a.types || []" :key="t.energyType" class="type-card"
           :class="{ active: energyType === t.energyType }" @click="selectType(t.energyType)">
        <div class="tc-head">
          <span class="tc-dot" :style="{ background: colorOf(t.energyType) }"></span>
          <span class="tc-name">{{ t.label }}</span>
          <span class="tc-unit">{{ t.unit }}</span>
          <span class="tc-rate" :class="rateClass(t.monthRate)">
            {{ t.monthSaved ? fmtPct(t.monthRate) : '未录入' }}
          </span>
        </div>
        <div class="tc-main">
          <div>
            <span class="tc-label">本月用量</span>
            <b>{{ t.monthSaved ? fmtQty(t.monthConsumption) : '—' }}</b>
          </div>
          <div>
            <span class="tc-label">本月费用</span>
            <b>{{ fmtMoney(t.monthAmount) }}</b>
          </div>
        </div>
        <div class="tc-sub">
          用量环比 <span :class="chgClass(t.monthConsumptionMom)">{{ chgText(t.monthConsumptionMom) }}</span>
          · 同比 <span :class="chgClass(t.monthConsumptionYoy)">{{ chgText(t.monthConsumptionYoy) }}</span>
        </div>
        <div class="tc-foot">
          年累计用量 {{ fmtQty(t.ytdConsumption) }} {{ t.unit }} · 年累计费用 {{ fmtMoney(t.ytdAmount) }}
        </div>
      </div>
    </div>

    <!-- 图表 -->
    <div class="chart-grid" v-loading="loading">
      <div class="chart-card span2">
        <div class="chart-head">
          <div class="chart-title">月度费用与预算趋势</div>
          <div class="chart-sub">堆叠柱 = 各能源类型费用（元） · 虚线 = 当月预算（元）</div>
        </div>
        <div class="chart-box">
          <div ref="amtEl" class="chart-canvas"></div>
          <div v-if="isYearEmpty" class="chart-empty">
            <el-empty description="该年度暂无能源数据" :image-size="64">
              <el-button type="primary" size="small" @click="gotoRecords">去录入 →</el-button>
            </el-empty>
          </div>
        </div>
      </div>

      <div class="chart-card">
        <div class="chart-head">
          <div class="chart-title">
            消耗量趋势
            <span class="chart-sub">{{ typeLabel(chartType) }}（{{ typeUnit(chartType) }}）</span>
          </div>
          <el-radio-group v-model="chartType" size="small">
            <el-radio-button v-for="t in types" :key="t.value" :value="t.value">{{ t.label }}</el-radio-button>
          </el-radio-group>
        </div>
        <div class="chart-box">
          <div ref="consEl" class="chart-canvas"></div>
          <div v-if="noRecord" class="chart-empty"><span>该年度暂无能源数据</span></div>
        </div>
      </div>

      <div class="chart-card">
        <div class="chart-head">
          <div class="chart-title">预算达成率趋势</div>
          <el-radio-group v-model="rateMode" size="small">
            <el-radio-button value="ALL">合计</el-radio-button>
            <el-radio-button v-for="t in types" :key="t.value" :value="t.value">{{ t.label }}</el-radio-button>
          </el-radio-group>
        </div>
        <div class="chart-box">
          <div ref="rateEl" class="chart-canvas"></div>
          <div v-if="noRecord" class="chart-empty"><span>该年度暂无能源数据</span></div>
        </div>
      </div>
    </div>

    <!-- 月度明细 -->
    <div class="card">
      <div class="card-title">
        月度明细
        <span class="card-sub">{{ energyType ? `${typeLabel(energyType)} · 用量 / 单价 / 费用 / 预算 / 达成率 / 环比同比` : '全部能源 · 费用可跨类型合计，用量不合计' }}</span>
      </div>

      <div v-if="!energyType">
        <div class="year-summary">
          <div class="ys-item"><span>年累计费用</span><b>{{ fmtMoney(a.ytdAmount) }}</b></div>
          <div class="ys-item"><span>年度预算</span><b>{{ fmtMoney(a.annualBudget) }}</b></div>
          <div class="ys-item"><span>年度预算执行率（YTD）</span><b :class="rateClass(a.ytdRate)">{{ fmtPct(a.ytdRate) }}</b></div>
          <div class="ys-item"><span>全年预算完成度</span><b :class="rateClass(a.annualCompletionRate)">{{ fmtPct(a.annualCompletionRate) }}</b></div>
          <div class="ys-item"><span>费用同比</span><b :class="chgClass(a.ytdAmountYoy)">{{ chgText(a.ytdAmountYoy) }}</b></div>
        </div>
        <el-table :data="a.months || []" size="small" border :row-class-name="allRowClass">
          <el-table-column label="月份" width="68" align="center" fixed>
            <template #default="{ row }">{{ row.month }} 月</template>
          </el-table-column>
          <el-table-column v-for="t in types" :key="t.value" :label="`${t.label}（${t.unit}）`" min-width="150">
            <template #default="{ row }">
              <template v-if="row.types && row.types[t.value] && row.types[t.value].saved">
                <div class="cell-main">{{ fmtQty(row.types[t.value].consumption) }} {{ t.unit }}</div>
                <div class="cell-sub">{{ fmtMoney(row.types[t.value].amount) }} · 达成率 {{ fmtPct(row.types[t.value].rate) }}</div>
              </template>
              <span v-else class="muted">未录入</span>
            </template>
          </el-table-column>
          <el-table-column label="总费用" min-width="110" align="right">
            <template #default="{ row }"><b>{{ fmtMoney(row.actualAmount) }}</b></template>
          </el-table-column>
          <el-table-column label="总预算" min-width="105" align="right">
            <template #default="{ row }">{{ Number(row.budgetAmount || 0) > 0 ? fmtMoney(row.budgetAmount) : '未编' }}</template>
          </el-table-column>
          <el-table-column label="达成率" width="86" align="right">
            <template #default="{ row }"><span :class="rateClass(row.rate)">{{ fmtPct(row.rate) }}</span></template>
          </el-table-column>
          <el-table-column label="费用环比" width="100" align="right">
            <template #default="{ row }"><span :class="chgClass(row.amountMom)">{{ chgText(row.amountMom) }}</span></template>
          </el-table-column>
          <el-table-column label="费用同比" width="100" align="right">
            <template #default="{ row }"><span :class="chgClass(row.amountYoy)">{{ chgText(row.amountYoy) }}</span></template>
          </el-table-column>
        </el-table>
      </div>

      <div v-else>
        <div class="year-summary">
          <template v-if="selectedSummary">
            <div class="ys-item"><span>年累计用量</span><b>{{ fmtQty(selectedSummary.ytdConsumption) }} {{ selectedSummary.unit }}</b></div>
            <div class="ys-item"><span>年平均单价</span><b>{{ fmtPrice(selectedSummary.avgUnitPrice) }} 元</b></div>
            <div class="ys-item"><span>年累计费用</span><b>{{ fmtMoney(selectedSummary.ytdAmount) }}</b></div>
            <div class="ys-item"><span>年度预算</span><b>{{ fmtMoney(selectedSummary.annualBudget) }}</b></div>
            <div class="ys-item"><span>年度预算执行率（YTD）</span><b :class="rateClass(selectedSummary.ytdRate)">{{ fmtPct(selectedSummary.ytdRate) }}</b></div>
            <div class="ys-item"><span>全年预算完成度</span><b :class="rateClass(selectedSummary.annualCompletionRate)">{{ fmtPct(selectedSummary.annualCompletionRate) }}</b></div>
            <div class="ys-item"><span>用量同比</span><b :class="chgClass(selectedSummary.consumptionYoy)">{{ chgText(selectedSummary.consumptionYoy) }}</b></div>
            <div class="ys-item"><span>费用同比</span><b :class="chgClass(selectedSummary.amountYoy)">{{ chgText(selectedSummary.amountYoy) }}</b></div>
          </template>
        </div>
        <el-table :data="a.months || []" size="small" border :row-class-name="typeRowClass">
          <el-table-column label="月份" width="68" align="center">
            <template #default="{ row }">{{ row.month }} 月</template>
          </el-table-column>
          <el-table-column :label="`用量（${typeUnit(energyType)}）`" min-width="110" align="right">
            <template #default="{ row }">{{ tp(row).saved ? fmtQty(tp(row).consumption) : '—' }}</template>
          </el-table-column>
          <el-table-column label="单价（元）" min-width="100" align="right">
            <template #default="{ row }">{{ tp(row).saved ? fmtPrice(tp(row).unitPrice) : '—' }}</template>
          </el-table-column>
          <el-table-column label="费用（元）" min-width="110" align="right">
            <template #default="{ row }"><b>{{ tp(row).saved ? fmtMoney(tp(row).amount) : '—' }}</b></template>
          </el-table-column>
          <el-table-column label="预算（元）" min-width="105" align="right">
            <template #default="{ row }">{{ Number(tp(row).budget || 0) > 0 ? fmtMoney(tp(row).budget) : '未编' }}</template>
          </el-table-column>
          <el-table-column label="达成率" width="86" align="right">
            <template #default="{ row }"><span :class="rateClass(tp(row).rate)">{{ fmtPct(tp(row).rate) }}</span></template>
          </el-table-column>
          <el-table-column label="用量环比" width="100" align="right">
            <template #default="{ row }"><span :class="chgClass(tp(row).consumptionMom)">{{ chgText(tp(row).consumptionMom) }}</span></template>
          </el-table-column>
          <el-table-column label="用量同比" width="100" align="right">
            <template #default="{ row }"><span :class="chgClass(tp(row).consumptionYoy)">{{ chgText(tp(row).consumptionYoy) }}</span></template>
          </el-table-column>
          <el-table-column label="费用环比" width="100" align="right">
            <template #default="{ row }"><span :class="chgClass(tp(row).amountMom)">{{ chgText(tp(row).amountMom) }}</span></template>
          </el-table-column>
          <el-table-column label="费用同比" width="100" align="right">
            <template #default="{ row }"><span :class="chgClass(tp(row).amountYoy)">{{ chgText(tp(row).amountYoy) }}</span></template>
          </el-table-column>
          <el-table-column label="状态" width="76" align="center">
            <template #default="{ row }">
              <el-tag v-if="tp(row).saved" size="small" type="success" effect="plain">已录</el-tag>
              <el-tag v-else size="small" type="info" effect="plain">未录</el-tag>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </div>

    <!-- 年度汇总表 -->
    <div class="card" style="margin-top: 16px">
      <div class="card-title">
        年度汇总（按能源类型）
        <span class="card-sub">年累计 = {{ a.ytdMonths ?? 0 }} 个月累计；年平均单价 = 年累计费用 ÷ 年累计用量</span>
      </div>
      <el-table :data="annualRows" size="small" border>
        <el-table-column prop="label" label="能源类型" width="96" />
        <el-table-column label="年累计用量" min-width="110" align="right">
          <template #default="{ row }">{{ row.isTotal ? '—' : fmtQty(row.ytdConsumption) }}</template>
        </el-table-column>
        <el-table-column prop="unit" label="单位" width="66" align="center">
          <template #default="{ row }">{{ row.isTotal ? '—' : row.unit }}</template>
        </el-table-column>
        <el-table-column label="年平均单价(元)" min-width="115" align="right">
          <template #default="{ row }">{{ row.isTotal ? '—' : fmtPrice(row.avgUnitPrice) }}</template>
        </el-table-column>
        <el-table-column label="年累计费用(元)" min-width="120" align="right">
          <template #default="{ row }"><b>{{ fmtMoney(row.ytdAmount) }}</b></template>
        </el-table-column>
        <el-table-column label="年度预算(元)" min-width="115" align="right">
          <template #default="{ row }">{{ fmtMoney(row.annualBudget) }}</template>
        </el-table-column>
        <el-table-column label="年度预算执行率（YTD）" min-width="150" align="right">
          <template #default="{ row }"><span :class="rateClass(row.ytdRate)">{{ fmtPct(row.ytdRate) }}</span></template>
        </el-table-column>
        <el-table-column label="全年预算完成度" min-width="120" align="right">
          <template #default="{ row }"><span :class="rateClass(row.annualCompletionRate)">{{ fmtPct(row.annualCompletionRate) }}</span></template>
        </el-table-column>
        <el-table-column label="费用同比" min-width="100" align="right">
          <template #default="{ row }"><span :class="chgClass(row.amountYoy)">{{ chgText(row.amountYoy) }}</span></template>
        </el-table-column>
        <el-table-column label="用量同比" min-width="100" align="right">
          <template #default="{ row }">
            <span v-if="!row.isTotal" :class="chgClass(row.consumptionYoy)">{{ chgText(row.consumptionYoy) }}</span>
            <span v-else class="muted">—</span>
          </template>
        </el-table-column>
      </el-table>
    </div>
  </div>
</template>

<script setup>
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ArrowDown, Download, EditPen, Refresh } from '@element-plus/icons-vue'
import echarts from '@/utils/echarts'
import { useUserStore } from '@/store/user'
import { analysisExport, budgetExport, energyAnalysis, energyMeta, recordExport } from '@/api/energy'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const canRecordsWrite = computed(() => userStore.hasPerm('energy.records', 'write'))
const canRecordsExport = computed(() => userStore.hasPerm('energy.records', 'export'))
const canAnalysisExport = computed(() => userStore.hasPerm('energy.analysis', 'export'))
const canBudgetExport = computed(() => userStore.hasPerm('energy.budgets', 'export'))
const canAnyExport = computed(() => canRecordsExport.value || canAnalysisExport.value || canBudgetExport.value)

const TYPE_FALLBACK = [
  { value: 'WATER', label: '水', unit: 'm³' },
  { value: 'ELECTRIC', label: '电', unit: 'kWh' },
  { value: 'GAS', label: '燃气', unit: 'm³' },
  { value: 'FUEL', label: '燃油', unit: 'L' }
]
const COLORS = { WATER: '#3b82f6', ELECTRIC: '#f59e0b', GAS: '#14b8a6', FUEL: '#8b5cf6', ALL: '#303133' }

const meta = ref({ types: TYPE_FALLBACK, minYear: 2000, maxYear: 2100, currentYear: new Date().getFullYear(), currentMonth: new Date().getMonth() + 1 })
const year = ref(Number(route.query.year) || new Date().getFullYear())
const month = ref(Number(route.query.month) || new Date().getMonth() + 1)
const energyType = ref('')
const chartType = ref('WATER')
const rateMode = ref('ALL')
const analysis = ref({})
const loading = ref(false)

const a = computed(() => analysis.value || {})
const types = computed(() => (meta.value.types && meta.value.types.length ? meta.value.types : TYPE_FALLBACK))

const yearOptions = computed(() => {
  const cy = meta.value.currentYear || new Date().getFullYear()
  const min = meta.value.minYear || 2000
  const max = meta.value.maxYear || 2100
  const arr = []
  for (let y = Math.min(max, cy + 1); y >= Math.max(min, cy - 9); y--) arr.push(y)
  if (!arr.includes(year.value)) arr.unshift(year.value)
  return arr
})

const monthRows = computed(() => a.value.months || [])
const noRecord = computed(() => !monthRows.value.some((m) => m.saved))
const isYearEmpty = computed(() => noRecord.value && !(Number(a.value.annualBudget || 0) > 0))

const selectedSummary = computed(() => {
  if (!energyType.value) return null
  return (a.value.types || []).find((t) => t.energyType === energyType.value) || null
})

const annualRows = computed(() => {
  const rows = (a.value.types || []).map((t) => ({ ...t, isTotal: false }))
  rows.push({
    isTotal: true,
    label: '费用合计',
    unit: '—',
    ytdAmount: a.value.ytdAmount,
    annualBudget: a.value.annualBudget,
    ytdRate: a.value.ytdRate,
    annualCompletionRate: a.value.annualCompletionRate,
    amountYoy: a.value.ytdAmountYoy,
    consumptionYoy: null
  })
  return rows
})

// ---------------------------------------------------------------- 格式化

const fmtMoney = (v) => (v == null || v === '' ? '—' : `¥${Number(v).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`)
const fmtQty = (v) => (v == null || v === '' ? '—' : Number(v).toLocaleString('zh-CN', { maximumFractionDigits: 3 }))
const fmtPrice = (v) => (v == null || v === '' ? '—' : Number(v).toLocaleString('zh-CN', { minimumFractionDigits: 4, maximumFractionDigits: 4 }))
const fmtPct = (v) => (v == null ? '—' : `${Number(v).toFixed(1)}%`)
const fmtChange = (v) => (v == null ? '—' : `${Number(v) > 0 ? '+' : ''}${Number(v).toFixed(1)}%`)
const fmtPp = (v) => (v == null ? '—' : `${Number(v) > 0 ? '+' : ''}${Number(v).toFixed(1)} pp`)
const chgText = (v) => {
  if (v == null) return '—'
  if (Number(v) > 0) return `▲ ${fmtChange(v)}`
  if (Number(v) < 0) return `▼ ${fmtChange(v)}`
  return '0.0%'
}
const chgClass = (v) => (v == null || Number(v) === 0 ? '' : Number(v) > 0 ? 'up' : 'down')
const rateClass = (v) => (v == null ? '' : Number(v) > 100 ? 'over' : 'ok')
const rateColor = (v) => (v == null ? '#909399' : Number(v) > 100 ? '#f56c6c' : '#67c23a')
const clampPct = (v) => Math.max(0, Math.min(100, Number(v || 0)))
const compactNum = (v) => {
  const n = Number(v || 0)
  if (Math.abs(n) >= 100000000) return `${(n / 100000000).toFixed(1)}亿`
  if (Math.abs(n) >= 10000) return `${(n / 10000).toFixed(1)}万`
  return `${n}`
}
const hexToRgba = (hex, alpha) => {
  const h = String(hex || '#3b82f6').replace('#', '')
  const r = parseInt(h.slice(0, 2), 16)
  const g = parseInt(h.slice(2, 4), 16)
  const b = parseInt(h.slice(4, 6), 16)
  return `rgba(${r},${g},${b},${alpha})`
}
const dot = (color) => `<span style="display:inline-block;width:8px;height:8px;border-radius:50%;background:${color};margin-right:5px"></span>`
const colorOf = (code) => COLORS[code] || '#909399'
const typeMeta = (code) => types.value.find((t) => t.value === code) || { value: code, label: code, unit: '' }
const typeLabel = (code) => typeMeta(code).label
const typeUnit = (code) => typeMeta(code).unit
const tp = (row) => (row && row.types && row.types[energyType.value]) || {}

const allRowClass = ({ row }) => (row.saved ? '' : 'row-empty')
const typeRowClass = ({ row }) => (tp(row).saved ? '' : 'row-empty')

// ---------------------------------------------------------------- 加载

async function load() {
  loading.value = true
  try {
    analysis.value = await energyAnalysis({
      year: year.value,
      month: month.value,
      energyType: energyType.value || undefined
    })
    await nextTick()
    renderAll()
  } catch (e) {
    /* 错误提示由请求拦截器统一处理 */
  } finally {
    loading.value = false
  }
}

function onTypeChange() {
  if (energyType.value) chartType.value = energyType.value
  load()
}

function selectType(code) {
  energyType.value = energyType.value === code ? '' : code
  if (energyType.value) chartType.value = energyType.value
  load()
}

function gotoRecords() {
  router.push({ path: '/energy/records', query: { year: year.value, month: month.value } })
}

async function onExport(type) {
  try {
    if (type === 'records') await recordExport({ year: year.value })
    else if (type === 'summary') await analysisExport({ year: year.value })
    else if (type === 'budget') await budgetExport({ year: year.value })
  } catch (e) {
    if (!(e instanceof Error)) ElMessage.error('导出失败')
  }
}

// ---------------------------------------------------------------- 图表

const amtEl = ref(null)
const consEl = ref(null)
const rateEl = ref(null)
let amtChart = null
let consChart = null
let rateChart = null

function ensureCharts() {
  if (!amtChart && amtEl.value) amtChart = echarts.init(amtEl.value)
  if (!consChart && consEl.value) consChart = echarts.init(consEl.value)
  if (!rateChart && rateEl.value) rateChart = echarts.init(rateEl.value)
}

function renderAmount() {
  ensureCharts()
  if (!amtChart) return
  const months = monthRows.value
  const typeList = types.value
  const series = typeList.map((t) => ({
    name: t.label,
    type: 'bar',
    stack: 'amount',
    barMaxWidth: 26,
    itemStyle: { color: colorOf(t.value) },
    emphasis: { focus: 'series' },
    data: months.map((m) => {
      const p = m.types && m.types[t.value]
      return p && p.saved ? Number(p.amount || 0) : null
    })
  }))
  series.push({
    name: '当月预算',
    type: 'line',
    smooth: true,
    symbol: 'circle',
    symbolSize: 6,
    lineStyle: { width: 2, type: 'dashed', color: '#909399' },
    itemStyle: { color: '#909399' },
    data: months.map((m) => (Number(m.budgetAmount || 0) > 0 ? Number(m.budgetAmount) : null))
  })
  amtChart.setOption({
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      formatter: (ps) => {
        const idx = ps && ps.length ? ps[0].dataIndex : 0
        const mp = months[idx]
        if (!mp) return ''
        let html = `<div style="font-weight:600;margin-bottom:4px">${mp.month} 月</div>`
        for (const t of typeList) {
          const p = mp.types && mp.types[t.value]
          if (p && p.saved) {
            html += `<div>${dot(colorOf(t.value))}${t.label}：用量 ${fmtQty(p.consumption)} ${t.unit} · 费用 ${fmtMoney(p.amount)} · 达成率 ${fmtPct(p.rate)}</div>`
          } else {
            html += `<div>${dot(colorOf(t.value))}${t.label}：未录入</div>`
          }
        }
        const bud = Number(mp.budgetAmount || 0) > 0 ? fmtMoney(mp.budgetAmount) : '未编'
        html += `<div style="margin-top:4px">${dot('#909399')}当月预算：${bud} · 当月费用：${fmtMoney(mp.actualAmount)} · 达成率：${fmtPct(mp.rate)}</div>`
        return html
      }
    },
    legend: { top: 0, itemWidth: 12, itemHeight: 8, textStyle: { fontSize: 12 } },
    grid: { left: 10, right: 16, top: 34, bottom: 8, containLabel: true },
    xAxis: { type: 'category', data: months.map((m) => `${m.month}月`), axisTick: { alignWithLabel: true } },
    yAxis: { type: 'value', axisLabel: { formatter: (v) => compactNum(v) } },
    series
  }, true)
}

function renderConsumption() {
  ensureCharts()
  if (!consChart) return
  const code = chartType.value
  const tm = typeMeta(code)
  const color = colorOf(code)
  const months = monthRows.value
  const data = months.map((m) => {
    const p = m.types && m.types[code]
    return p && p.saved ? Number(p.consumption || 0) : null
  })
  consChart.setOption({
    tooltip: {
      trigger: 'axis',
      formatter: (ps) => {
        const idx = ps && ps.length ? ps[0].dataIndex : 0
        const mp = months[idx]
        const p = mp && mp.types && mp.types[code]
        if (!p || !p.saved) return `<b>${mp ? mp.month : ''} 月</b><br/>${tm.label}：未录入`
        return `<div style="font-weight:600;margin-bottom:4px">${mp.month} 月 · ${tm.label}</div>` +
          `<div>用量：${fmtQty(p.consumption)} ${tm.unit}</div>` +
          `<div>单价：${fmtPrice(p.unitPrice)} 元 · 费用：${fmtMoney(p.amount)}</div>` +
          `<div>用量环比：${fmtChange(p.consumptionMom)} · 同比：${fmtChange(p.consumptionYoy)}</div>` +
          `<div>预算达成率：${fmtPct(p.rate)}</div>`
      }
    },
    grid: { left: 10, right: 20, top: 22, bottom: 8, containLabel: true },
    xAxis: { type: 'category', data: months.map((m) => `${m.month}月`), axisTick: { alignWithLabel: true } },
    yAxis: { type: 'value', axisLabel: { formatter: (v) => compactNum(v) } },
    series: [{
      name: `${tm.label}用量`,
      type: 'line',
      smooth: true,
      connectNulls: false,
      symbol: 'circle',
      symbolSize: 7,
      itemStyle: { color },
      lineStyle: { width: 2.5, color },
      areaStyle: { color: hexToRgba(color, 0.12) },
      data
    }]
  }, true)
}

function renderRate() {
  ensureCharts()
  if (!rateChart) return
  const mode = rateMode.value
  const months = monthRows.value
  const color = mode === 'ALL' ? COLORS.ALL : colorOf(mode)
  const name = mode === 'ALL' ? '合计达成率' : `${typeLabel(mode)}达成率`
  const data = months.map((m) => {
    if (mode === 'ALL') return m.rate == null ? null : Number(m.rate)
    const p = m.types && m.types[mode]
    return p && p.rate != null ? Number(p.rate) : null
  })
  rateChart.setOption({
    tooltip: {
      trigger: 'axis',
      formatter: (ps) => {
        const idx = ps && ps.length ? ps[0].dataIndex : 0
        const mp = months[idx]
        if (!mp) return ''
        if (mode === 'ALL') {
          return `<b>${mp.month} 月 · 合计</b><br/>费用：${fmtMoney(mp.actualAmount)}<br/>预算：${Number(mp.budgetAmount || 0) > 0 ? fmtMoney(mp.budgetAmount) : '未编'}<br/>达成率：${fmtPct(mp.rate)}`
        }
        const p = mp.types && mp.types[mode]
        if (!p || !p.saved) return `<b>${mp.month} 月 · ${typeLabel(mode)}</b><br/>未录入`
        return `<b>${mp.month} 月 · ${typeLabel(mode)}</b><br/>费用：${fmtMoney(p.amount)}<br/>预算：${Number(p.budget || 0) > 0 ? fmtMoney(p.budget) : '未编'}<br/>达成率：${fmtPct(p.rate)}`
      }
    },
    grid: { left: 10, right: 20, top: 22, bottom: 8, containLabel: true },
    xAxis: { type: 'category', data: months.map((m) => `${m.month}月`), axisTick: { alignWithLabel: true } },
    yAxis: { type: 'value', axisLabel: { formatter: '{value}%' } },
    series: [{
      name,
      type: 'line',
      smooth: true,
      connectNulls: false,
      symbol: 'circle',
      symbolSize: 6,
      itemStyle: { color },
      lineStyle: { width: 2.5, color },
      data,
      markLine: {
        silent: true,
        symbol: 'none',
        data: [{ yAxis: 100 }],
        lineStyle: { color: '#f56c6c', type: 'dashed' },
        label: { formatter: '100%', position: 'insideEndTop', color: '#f56c6c' }
      }
    }]
  }, true)
}

function renderAll() {
  renderAmount()
  renderConsumption()
  renderRate()
}

function onResize() {
  amtChart && amtChart.resize()
  consChart && consChart.resize()
  rateChart && rateChart.resize()
}

watch(chartType, () => renderConsumption())
watch(rateMode, () => renderRate())

onMounted(async () => {
  window.addEventListener('resize', onResize)
  try {
    const m = await energyMeta()
    meta.value = m
    if (!route.query.year && m.currentYear) year.value = m.currentYear
    if (!route.query.month && m.currentMonth) month.value = m.currentMonth
  } catch (e) {
    /* 解析失败时用默认年份继续 */
  }
  await load()
})

onUnmounted(() => {
  window.removeEventListener('resize', onResize)
  if (amtChart) amtChart.dispose()
  if (consChart) consChart.dispose()
  if (rateChart) rateChart.dispose()
  amtChart = null
  consChart = null
  rateChart = null
})
</script>

<style scoped>
.energy-page { padding: 16px 20px 28px; }
.page-head { display: flex; justify-content: space-between; align-items: flex-start; gap: 12px; margin-bottom: 14px; flex-wrap: wrap; }
.head-left h2 { margin: 0 0 4px; font-size: 20px; }
.sub { color: #909399; font-size: 13px; }
.head-right { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }

.kpi-grid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 12px; margin-bottom: 12px; }
.kpi-card { background: #fff; border: 1px solid #ebeef5; border-radius: 8px; padding: 14px 18px; min-height: 108px; }
.kpi-label { color: #7a8599; font-size: 13px; }
.kpi-value { font-size: 24px; font-weight: 600; margin: 6px 0 6px; color: #1f2633; }
.kpi-value.over { color: #f56c6c; }
.kpi-foot { color: #7a8599; font-size: 12px; margin-top: 6px; }
.kpi-foot b { color: #303133; }
.kpi-foot .sep { margin: 0 4px; color: #c0c4cc; }

.type-grid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 12px; margin-bottom: 14px; }
.type-card { background: #fff; border: 1px solid #ebeef5; border-radius: 8px; padding: 12px 14px; cursor: pointer; transition: all .15s; }
.type-card:hover { border-color: #409eff; box-shadow: 0 2px 10px rgba(64, 158, 255, .12); }
.type-card.active { border-color: #409eff; box-shadow: 0 0 0 1px #409eff inset; }
.tc-head { display: flex; align-items: center; gap: 6px; margin-bottom: 8px; }
.tc-dot { width: 9px; height: 9px; border-radius: 50%; }
.tc-name { font-weight: 600; font-size: 15px; }
.tc-unit { color: #909399; font-size: 12px; flex: 1; }
.tc-rate { font-size: 12px; padding: 1px 7px; border-radius: 10px; background: #f4f4f5; color: #909399; }
.tc-rate.ok { background: #f0f9eb; color: #67c23a; }
.tc-rate.over { background: #fef0f0; color: #f56c6c; }
.tc-main { display: flex; justify-content: space-between; gap: 8px; margin-bottom: 6px; }
.tc-main > div { display: flex; flex-direction: column; gap: 2px; }
.tc-label { color: #909399; font-size: 12px; }
.tc-main b { font-size: 14px; }
.tc-sub { color: #7a8599; font-size: 12px; line-height: 1.6; }
.tc-foot { color: #7a8599; font-size: 12px; margin-top: 2px; border-top: 1px dashed #ebeef5; padding-top: 6px; }

.chart-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 12px; margin-bottom: 16px; }
.chart-card { background: #fff; border: 1px solid #ebeef5; border-radius: 8px; padding: 12px 14px 8px; }
.chart-card.span2 { grid-column: span 2; }
.chart-head { display: flex; justify-content: space-between; align-items: center; gap: 8px; margin-bottom: 4px; flex-wrap: wrap; }
.chart-title { font-weight: 600; font-size: 14px; }
.chart-sub { color: #909399; font-size: 12px; font-weight: 400; margin-left: 4px; }
.chart-box { position: relative; }
.chart-canvas { height: 268px; width: 100%; }
.chart-empty { position: absolute; inset: 0; background: rgba(255, 255, 255, .9); display: flex; align-items: center; justify-content: center; color: #909399; font-size: 13px; }

.card { background: #fff; border: 1px solid #ebeef5; border-radius: 8px; padding: 14px 16px; }
.card-title { font-weight: 600; font-size: 15px; margin-bottom: 10px; }
.card-sub { color: #909399; font-size: 12px; font-weight: 400; margin-left: 6px; }
.year-summary { display: flex; flex-wrap: wrap; gap: 8px 22px; background: #f7f9fc; border: 1px solid #edf0f5; border-radius: 6px; padding: 9px 12px; margin-bottom: 10px; font-size: 12px; }
.ys-item { display: flex; align-items: baseline; gap: 6px; color: #7a8599; }
.ys-item b { color: #1f2633; font-size: 13px; }
.cell-main { font-size: 13px; color: #1f2633; }
.cell-sub { font-size: 12px; color: #909399; margin-top: 1px; }
.muted { color: #b1b6c0; }
.up { color: #f56c6c; }
.down { color: #67c23a; }
.over { color: #f56c6c; font-weight: 600; }
.ok { color: #67c23a; font-weight: 600; }

:deep(.row-empty) { color: #b1b6c0; }
:deep(.row-empty td.el-table__cell) { background: #fafafa; }
:deep(.el-table .cell) { line-height: 1.5; }

@media (max-width: 1280px) {
  .kpi-grid, .type-grid { grid-template-columns: repeat(2, 1fr); }
  .chart-grid { grid-template-columns: 1fr; }
  .chart-card.span2 { grid-column: span 1; }
}
</style>
