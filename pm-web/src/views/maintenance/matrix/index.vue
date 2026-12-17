<template>
  <div class="page" v-loading="loading">
    <div class="page-head">
      <div class="head-left">
        <h2>年度维保计划</h2>
        <span class="sub">点格改排程，改完立刻反映到月度维保计划</span>
      </div>
      <div class="head-right">
        <el-select v-model="query.year" style="width: 108px" @change="load">
          <el-option v-for="y in years" :key="y" :label="`${y} 年`" :value="y" />
        </el-select>
        <el-select v-model="query.system" placeholder="全部系统" clearable style="width: 132px" @change="load">
          <el-option v-for="s in metaStore.systems" :key="s.value" :label="s.label" :value="s.value" />
        </el-select>
        <el-select v-model="query.mode" placeholder="全部方式" clearable style="width: 122px" @change="load">
          <el-option v-for="m in metaStore.modes" :key="m.value" :label="m.label" :value="m.value" />
        </el-select>
        <el-input v-model="query.keyword" placeholder="项目名称 / 内容" clearable style="width: 180px"
                  @keyup.enter="load" @clear="load" />
        <el-button :icon="Search" @click="load">查询</el-button>
        <el-button v-if="canWrite" :icon="Refresh" @click="onAuto">重算排程</el-button>
        <el-button v-if="canImport" @click="importVisible = true">Excel 导入</el-button>
        <el-button v-if="canExport" @click="onExport">导出</el-button>
      </div>
    </div>

    <div class="overview">
      <div class="ov-item">
        <span class="ov-label">全年作业</span>
        <span class="ov-value">{{ data.total || 0 }}</span>
      </div>
      <div class="ov-item">
        <span class="ov-label">已完成</span>
        <span class="ov-value ok">{{ data.done || 0 }}</span>
      </div>
      <div class="ov-item">
        <span class="ov-label">延期</span>
        <span class="ov-value warn">{{ data.delayed || 0 }}</span>
      </div>
      <div class="ov-item">
        <span class="ov-label">逾期</span>
        <span class="ov-value danger">{{ data.overdue || 0 }}</span>
      </div>
      <div class="ov-item">
        <span class="ov-label">完成率</span>
        <span class="ov-value">{{ data.rateLabel || '-' }}</span>
      </div>
      <div class="legend">
        <span class="lg"><i class="dot done"></i>已完成</span>
        <span class="lg"><i class="dot part"></i>部分完成</span>
        <span class="lg"><i class="dot delay"></i>延期</span>
        <span class="lg"><i class="dot overdue"></i>逾期</span>
        <span class="lg"><i class="dot open"></i>待执行</span>
        <span class="lg"><i class="dot none"></i>未排程</span>
      </div>
    </div>

    <el-table :data="data.rows || []" size="small" border class="matrix" height="calc(100vh - 250px)"
              :header-cell-class-name="headerClass" empty-text="还没有项目，先去项目库新增或用 Excel 导入">
      <el-table-column type="index" label="编号" width="40" align="center" fixed />
      <el-table-column label="维保项目" min-width="136" fixed>
        <template #default="{ row }">
          <div class="item-cell">
            <div class="item-name" :class="{ off: row.active === 0 }">
              {{ row.name }}
              <el-tag v-if="row.active === 0" size="small" type="info" effect="plain">停用</el-tag>
            </div>

          </div>
        </template>
      </el-table-column>
      <el-table-column label="系统" width="76">
        <template #default="{ row }">
          <span class="sys-cell">{{ row.systemLabel }}</span>
        </template>
      </el-table-column>
      <el-table-column label="维保频次" width="78" align="center">
        <template #default="{ row }">
          <span class="cycle-tag">{{ row.cycleShort || row.cycleLabel }}</span>
        </template>
      </el-table-column>
      <el-table-column label="维保内容" width="66" align="center">
        <template #default="{ row }">
          <el-button link type="primary" size="small" @click="openDetail(row)">详情</el-button>
        </template>
      </el-table-column>
      <el-table-column label="责任方" width="70" align="center">
        <template #default="{ row }">
          <span class="duty" :class="row.mode === 'OUT' ? 'out' : 'self'">{{ row.modeLabel }}</span>
        </template>
      </el-table-column>

      <el-table-column v-for="m in 12" :key="m" :label="m + '月'" width="46" align="center">
        <template #header>
          <div class="mh">
            <span>{{ m }}月</span>
            <span class="mh-sub">{{ monthLabel(m) }}</span>
          </div>
        </template>
        <template #default="{ row }">
          <div class="m-cell" :class="[cellOf(row, m).cls, { combo: isCombo(row, m) }]"
               :title="cellTip(row, m)" @click="openCell(row, m)">
            <span v-if="isCombo(row, m)" class="mark combo2">
              <span v-for="(part, i) in cellOf(row, m).mark.split('/')" :key="i">{{ part }}</span>
            </span>
            <span v-else class="mark">{{ cellOf(row, m).mark }}</span>
            <span v-if="!isCombo(row, m) && cellOf(row, m).total > 1" class="cnt">
              {{ cellOf(row, m).done }}/{{ cellOf(row, m).total }}
            </span>
          </div>
        </template>
      </el-table-column>

      <el-table-column label="计划/完成" width="76" align="center" fixed="right">
        <template #default="{ row }">
          <span class="sum" :class="{ full: row.planTotal > 0 && row.doneTotal >= row.planTotal }">
            {{ row.doneTotal }}/{{ row.planTotal }}
          </span>
          <span class="rate">{{ row.rateLabel }}</span>
        </template>
      </el-table-column>
    </el-table>

    <!-- 改单格 -->
    <el-dialog v-model="cellVisible" title="调整该月排程" width="420px">
      <div class="cell-dialog-info">
        <div class="cd-name">{{ cellRow?.name }}</div>
        <div class="cd-sub">{{ cellRow?.systemLabel }} · {{ cellMonth }} 月 · 当前 {{ curCell.total || 0 }} 次</div>
      </div>
      <el-radio-group v-model="cellCode" class="cell-options">
        <el-radio value="" border>不排（清空该月）</el-radio>
        <el-radio v-for="o in cellOptions" :key="o.value" :value="o.value" border>
          {{ o.label }}
        </el-radio>
      </el-radio-group>
      <el-checkbox v-if="!cellCode.includes(',')" v-model="syncItemCycle" class="sync-check">
        同时把项目周期改为所选值（影响以后重算）
      </el-checkbox>
      <template #footer>
        <el-button @click="cellVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveCell">确定</el-button>
      </template>
    </el-dialog>

    <!-- 维保内容详情 -->
    <el-dialog v-model="detailVisible" title="维保项目详情" width="560px">
      <div class="dt-name">{{ detailRow?.name }}</div>
      <div class="dt-tags">
        <el-tag size="small" effect="plain">{{ detailRow?.systemLabel }}</el-tag>
        <el-tag size="small" effect="plain" type="warning">{{ detailRow?.modeLabel }}</el-tag>
        <el-tag size="small" effect="plain" type="success">{{ detailRow?.cycleLabel }} · 全年 {{ detailRow?.planTotal || 0 }} 次</el-tag>
      </div>
      <div class="dt-block">
        <div class="dt-label">维保内容</div>
        <div class="dt-text">{{ detailRow?.content || '（未填写）' }}</div>
      </div>
      <div class="dt-block">
        <div class="dt-label">备注</div>
        <div class="dt-text">{{ detailRow?.remark || '（无）' }}</div>
      </div>
      <template #footer>
        <el-button @click="detailVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <ImportWizard v-model="importVisible" :year="query.year" @done="load" />
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh, Search } from '@element-plus/icons-vue'
import { autoSchedule, clearCell, itemExport, matrix, updateCell } from '@/api/maintenance'
import { useMaintMetaStore } from '@/store/meta'
import { useUserStore } from '@/store/user'
import ImportWizard from '@/components/ImportWizard.vue'

const metaStore = useMaintMetaStore()
const userStore = useUserStore()
const route = useRoute()

const loading = ref(false)
const saving = ref(false)
const data = ref({})
const importVisible = ref(false)
const query = reactive({
  /** 支持 ?year=2027 直接打开某一年 */
  year: /^\d{4}$/.test(route.query.year || '') ? Number(route.query.year) : new Date().getFullYear(),
  system: '',
  mode: '',
  keyword: ''
})

const years = computed(() => {
  const y = new Date().getFullYear()
  return [y - 1, y, y + 1, y + 2]
})
const canWrite = computed(() => userStore.hasPerm('maintenance', 'write'))
const canImport = computed(() => userStore.hasPerm('maintenance', 'import'))
const canExport = computed(() => userStore.hasPerm('maintenance', 'export'))

const cellVisible = ref(false)
const cellRow = ref(null)
const cellMonth = ref(1)
const cellCode = ref('')
const syncItemCycle = ref(false)

const detailVisible = ref(false)
const detailRow = ref(null)

function openDetail(row) {
  detailRow.value = row
  detailVisible.value = true
}

const curCell = computed(() => (cellRow.value ? cellOf(cellRow.value, cellMonth.value) : { total: 0 }))

/** 一格两次时可选「半月/季度」这类组合；单次仍按单个周期 */
const cellOptions = [
  { value: 'HALF,HALF', label: '半月/半月（2 次）' },
  { value: 'HALF,QUARTER', label: '半月/季度（2 次）' },
  { value: 'HALF,HALF_YEAR', label: '半月/半年（2 次）' },
  { value: 'HALF,YEAR', label: '半月/年度（2 次）' },
  { value: 'MONTH', label: '月度（1 次）' },
  { value: 'QUARTER', label: '季度（1 次）' },
  { value: 'HALF_YEAR', label: '半年（1 次）' },
  { value: 'YEAR', label: '年度（1 次）' }
]

/** 一格两次且频次不同（或同为半月）时，文字更长，单独调字号 */
function isCombo(row, m) {
  return (cellOf(row, m).mark || '').includes('/')
}

function cellOf(row, m) {
  return (row.cells && row.cells[m - 1]) || { cls: 'none', mark: '', total: 0, done: 0 }
}

function cellTip(row, m) {
  const c = cellOf(row, m)
  if (!c.total) return `${m} 月未排程`
  return `${c.codeLabel || ''}｜计划 ${c.total} 次，已完成 ${c.done} 次`
}

function monthLabel(m) {
  const hit = (data.value.months || [])[m - 1]
  return hit ? `${hit.done}/${hit.total}` : ''
}

function headerClass({ columnIndex }) {
  // 编号 / 项目 / 系统 / 频次 / 内容 / 责任方 之后是 12 个月
  return columnIndex >= 6 && columnIndex <= 17 ? 'month-head' : ''
}

async function load() {
  loading.value = true
  try {
    data.value = await matrix({ ...query })
  } finally {
    loading.value = false
  }
}

function openCell(row, m) {
  if (!canWrite.value) {
    ElMessage.info('当前账号无维保管理权限')
    return
  }
  if (row.active === 0) {
    ElMessage.info('项目已停用，请先在项目库启用')
    return
  }
  cellRow.value = row
  cellMonth.value = m
  const c = cellOf(row, m)
  cellCode.value = (c.codes && c.codes.length > 1) ? c.codes.join(',') : (c.code || '')
  syncItemCycle.value = false
  cellVisible.value = true
}

async function saveCell() {
  saving.value = true
  try {
    const base = { year: query.year, itemId: cellRow.value.itemId, month: cellMonth.value }
    let res
    if (!cellCode.value) {
      res = await clearCell(base)
      ElMessage.success(`已清空该月排程${res.kept ? `，保留 ${res.kept} 条已登记/已完成作业` : ''}`)
    } else {
      const combo = cellCode.value.includes(',')
      res = await updateCell({
        ...base,
        code: combo ? '' : cellCode.value,
        codes: combo ? cellCode.value.split(',') : [],
        syncItemCycle: !combo && syncItemCycle.value
      })
      ElMessage.success(`已排 ${res.works} 次作业${res.kept ? `，保留 ${res.kept} 条已登记/已完成作业` : ''}`)
    }
    cellVisible.value = false
    await load()
  } finally {
    saving.value = false
  }
}

async function onAuto() {
  await ElMessageBox.confirm(
    `将按各项目的「周期 + 起始月 + 基准日」重算 ${query.year} 年全部排程。已完成的作业会保留，未登记的空槽位会重新生成。`,
    '重算年度排程',
    { type: 'warning', confirmButtonText: '开始重算' }
  )
  loading.value = true
  try {
    const res = await autoSchedule({ year: query.year })
    ElMessage.success(`已重算 ${res.items} 个项目，共 ${res.works} 次作业`)
    await load()
  } finally {
    loading.value = false
  }
}

async function onExport() {
  await itemExport({ ...query })
}

onMounted(async () => {
  await metaStore.load()
  await load()
})
</script>

<style scoped>
.page {
  padding: 14px 16px 20px;
}
.page-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
  flex-wrap: wrap;
  gap: 8px;
}
.page-head h2 {
  margin: 0;
  font-size: 18px;
}
.sub {
  color: #909399;
  font-size: 12px;
  margin-left: 10px;
}
.head-right {
  display: flex;
  gap: 8px;
  align-items: center;
  flex-wrap: wrap;
}
.overview {
  display: flex;
  align-items: center;
  gap: 22px;
  background: #fff;
  border-radius: 8px;
  padding: 10px 16px;
  margin-bottom: 10px;
  border: 1px solid #ebeef5;
  flex-wrap: wrap;
}
.ov-item {
  display: flex;
  align-items: baseline;
  gap: 6px;
}
.ov-label {
  color: #909399;
  font-size: 12px;
}
.ov-value {
  font-size: 17px;
  font-weight: 600;
}
.ov-value.ok {
  color: #67c23a;
}
.ov-value.warn {
  color: #e6a23c;
}
.ov-value.danger {
  color: #f56c6c;
}
.legend {
  margin-left: auto;
  display: flex;
  gap: 12px;
  font-size: 12px;
  color: #909399;
}
.lg {
  display: flex;
  align-items: center;
  gap: 4px;
}
.dot {
  width: 10px;
  height: 10px;
  border-radius: 2px;
  display: inline-block;
}
.dot.done {
  background: #67c23a;
}
.dot.part {
  background: #79bbff;
}
.dot.delay {
  background: #e6a23c;
}
.dot.overdue {
  background: #f56c6c;
}
.dot.open {
  background: #fff;
  border: 1px solid #c0c4cc;
}
.dot.none {
  background: #f5f7fa;
  border: 1px solid #ebeef5;
}
.matrix :deep(.el-table__cell) {
  padding: 4px 0;
}
.item-cell {
  line-height: 1.3;
}
.item-name {
  font-size: 13px;
  color: #303133;
  display: flex;
  align-items: center;
  gap: 4px;
}
.item-name.off {
  color: #c0c4cc;
}
.item-meta {
  display: flex;
  gap: 6px;
  font-size: 11px;
  margin-top: 2px;
}
.sys {
  color: #909399;
}
.mode {
  padding: 0 4px;
  border-radius: 2px;
}
.mode.self {
  background: #ecf5ff;
  color: #409eff;
}
.mode.out {
  background: #fdf6ec;
  color: #e6a23c;
}
.cycle-tag {
  font-size: 12px;
  color: #606266;
}
.owner {
  font-size: 12px;
  color: #606266;
}
.owner-sub {
  font-size: 11px;
  color: #a8abb2;
}
.duty {
  font-size: 11px;
  padding: 1px 4px;
  border-radius: 3px;
  white-space: nowrap;
}
.duty.self {
  background: #ecf5ff;
  color: #409eff;
}
.duty.out {
  background: #fdf6ec;
  color: #b88230;
}
.m-cell {
  height: 26px;
  white-space: nowrap;
  overflow: hidden;
  border-radius: 3px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  font-size: 12px;
  transition: all 0.15s;
  border: 1px solid transparent;
}
.m-cell:hover {
  transform: scale(1.08);
  border-color: #409eff;
}
.matrix :deep(.el-table__header th .cell) {
  white-space: nowrap;
  font-size: 12px;
  padding: 0 4px;
}
.m-cell .combo2 {
  display: flex;
  flex-direction: column;
  align-items: center;
  font-size: 9px;
  line-height: 1.05;
  letter-spacing: -0.2px;
}
.m-cell .mark {
  font-size: 10px;
  line-height: 1;
  letter-spacing: -0.3px;
  padding: 0 1px;
}
.m-cell .cnt {
  font-size: 9px;
  line-height: 1;
}
.m-cell.done {
  background: #67c23a;
  color: #fff;
  border-color: #529b2e;
  font-weight: 600;
}
.m-cell.part {
  background: #ecf5ff;
  color: #409eff;
  border-color: #b3d8ff;
}
.m-cell.delay {
  background: #fdf6ec;
  color: #b88230;
  border-color: #f5dab1;
}
.m-cell.overdue {
  background: #fef0f0;
  color: #f56c6c;
  border-color: #fbc4c4;
}
.m-cell.open {
  background: #fff;
  color: #909399;
  border-color: #dcdfe6;
}
.m-cell.none {
  background: #fafafa;
  color: #dcdfe6;
}
.sum {
  font-size: 12px;
  color: #303133;
}
.sum.full {
  color: #529b2e;
  font-weight: 600;
}
.sys-cell {
  font-size: 12px;
  color: #606266;
}
.dt-name {
  font-size: 16px;
  font-weight: 600;
  margin-bottom: 8px;
}
.dt-tags {
  display: flex;
  gap: 6px;
  margin-bottom: 12px;
}
.dt-desc {
  margin-bottom: 12px;
}
.dt-block {
  margin-top: 10px;
}
.dt-label {
  font-size: 12px;
  color: #909399;
  margin-bottom: 4px;
}
.dt-text {
  font-size: 13px;
  line-height: 1.7;
  color: #303133;
  background: #fafafa;
  border: 1px solid #ebeef5;
  border-radius: 4px;
  padding: 8px 10px;
  white-space: pre-wrap;
}
.rate {
  display: block;
  font-size: 11px;
  color: #909399;
}
.mh {
  line-height: 1.2;
}
.mh-sub {
  display: block;
  font-size: 10px;
  color: #a8abb2;
  font-weight: 400;
}
.cell-dialog-info {
  margin-bottom: 12px;
}
.cd-name {
  font-size: 15px;
  font-weight: 600;
}
.cd-sub {
  font-size: 12px;
  color: #909399;
  margin-top: 2px;
}
.cell-options {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 8px;
}
.cell-options :deep(.el-radio) {
  margin-right: 0;
}
.sync-check {
  margin-top: 12px;
  font-size: 13px;
}
</style>
