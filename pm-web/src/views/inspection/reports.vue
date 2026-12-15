<template>
  <div class="page">
    <div class="page-head">
      <div class="head-left">
        <h2>点检报表</h2>
        <span class="sub">完成率、及时率、异常统计、超时漏检、人员工作量；口径固定，数字与列表可对上</span>
      </div>
      <div class="head-right">
        <el-date-picker v-model="dateRange" type="daterange" value-format="YYYY-MM-DD"
                        start-placeholder="业务日从" end-placeholder="到" unlink-panels
                        :clearable="false" style="width: 250px" @change="onRangeChange" />
        <el-button :icon="Search" :loading="loading" @click="search">查询</el-button>
        <el-button v-if="canExport" type="primary" plain :icon="Download" :loading="exporting" @click="doExport">
          导出 Excel
        </el-button>
      </div>
    </div>

    <el-tabs v-model="activeTab" class="report-tabs" @tab-change="onTabChange">
      <el-tab-pane v-for="t in TABS" :key="t.type" :label="t.label" :name="t.type">
        <template v-if="dataByType[t.type]">
          <div class="summary-bar">
            <el-tag v-for="(v, k) in dataByType[t.type].summary" :key="k" size="large"
                    :type="String(k).includes('率') ? 'success' : 'info'" effect="plain">
              {{ k }}：<b>{{ v }}</b>
            </el-tag>
            <span class="range-hint">{{ rangeText(dataByType[t.type]) }}</span>
          </div>
          <el-table v-loading="loading && activeTab === t.type" :data="dataByType[t.type].rows"
                    border stripe max-height="560" :empty-text="'所选区间没有数据'">
            <el-table-column v-for="c in dataByType[t.type].columns" :key="c.key" :prop="c.key"
                             :label="c.label" min-width="112" show-overflow-tooltip />
          </el-table>
          <div class="foot-hint">
            导出的列与上表一致；口径：完成率 = 实检 / 有效任务（不含作废），及时率 = 及时 / 实检（按时间窗结束时刻），
            异常率按检查项（统计只算未修订的最新记录）。
          </div>
        </template>
        <el-skeleton v-else :rows="5" animated />
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { Download, Search } from '@element-plus/icons-vue'
import { insReport, insReportExport } from '@/api/inspection'
import { useUserStore } from '@/store/user'

const userStore = useUserStore()
const canExport = computed(() => userStore.hasPerm('inspection.reports', 'export'))

const TABS = [
  { type: 'completion', label: '点检完成率' },
  { type: 'timeliness', label: '及时率' },
  { type: 'abnormal', label: '异常统计' },
  { type: 'timeout', label: '超时与漏检明细' },
  { type: 'staff', label: '人员工作量' }
]

/** 本地日期格式化：不能用 toISOString（UTC 会把东八区凌晨算成前一天） */
function fmtDate(d) {
  const y = d.getFullYear()
  const m = String(d.getMonth() + 1).padStart(2, '0')
  const dd = String(d.getDate()).padStart(2, '0')
  return `${y}-${m}-${dd}`
}

function defaultRange() {
  const now = new Date()
  const from = new Date(now.getFullYear(), now.getMonth(), now.getDate() - 6)
  const to = new Date(now.getFullYear(), now.getMonth(), now.getDate())
  return [fmtDate(from), fmtDate(to)]
}

const dateRange = ref(defaultRange())
const activeTab = ref('completion')
const loading = ref(false)
const exporting = ref(false)
/** 按报表类型缓存：切 Tab 不重复请求，改日期/点查询才清空重取 */
const dataByType = reactive({})

function queryParams() {
  const r = dateRange.value || defaultRange()
  return { dateFrom: r[0], dateTo: r[1] }
}

function rangeText(data) {
  return `${data?.dateFrom || ''} ~ ${data?.dateTo || ''}`
}

async function loadType(type, force = false) {
  if (!force && dataByType[type]) return
  loading.value = true
  try {
    dataByType[type] = await insReport(type, queryParams())
  } finally {
    loading.value = false
  }
}

function onTabChange(name) {
  // 已缓存的 Tab 不再请求；首次切到才拉
  loadType(name)
}

function onRangeChange() {
  Object.keys(dataByType).forEach((k) => delete dataByType[k])
  loadType(activeTab.value, true)
}

function search() {
  Object.keys(dataByType).forEach((k) => delete dataByType[k])
  loadType(activeTab.value, true)
}

async function doExport() {
  exporting.value = true
  try {
    const tab = TABS.find((t) => t.type === activeTab.value)
    await insReportExport(activeTab.value, queryParams(), `${tab?.label || '点检报表'}.xlsx`)
  } finally {
    exporting.value = false
  }
}

onMounted(() => loadType(activeTab.value))
</script>

<style scoped>
.page-head { display: flex; justify-content: space-between; align-items: flex-start; margin-bottom: 8px; }
.head-right { display: flex; gap: 8px; align-items: center; }
.head-left h2 { margin: 0 0 4px; font-size: 18px; }
.sub { color: #909399; font-size: 12px; }
.report-tabs { margin-top: 4px; }
.summary-bar { display: flex; gap: 8px; align-items: center; flex-wrap: wrap; margin: 2px 0 12px; }
.summary-bar b { font-weight: 600; }
.range-hint { color: #909399; font-size: 12px; margin-left: 4px; }
.foot-hint { margin-top: 10px; color: #909399; font-size: 12px; line-height: 1.7; }
</style>
