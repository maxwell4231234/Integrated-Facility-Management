<template>
  <div class="page">
    <div class="page-head">
      <div class="head-left">
        <h2>年度培训计划</h2>
        <span class="sub">台账 + 12 个月排期在一张表里；点格子改颜色</span>
      </div>
      <div class="head-right">
        <el-select v-model="query.year" style="width: 108px" @change="reloadAll">
          <el-option v-for="y in years" :key="y" :label="`${y} 年`" :value="y" />
        </el-select>
        <el-button v-if="canImport" @click="openImport">Excel 导入</el-button>
        <el-button v-if="canImport" @click="onTemplate">下载模板</el-button>
        <el-button v-if="canExport" @click="onExport">导出</el-button>
        <el-button v-if="canWrite" type="primary" :icon="Plus" @click="openForm(null)">新增计划</el-button>
      </div>
    </div>

    <div class="stat-row">
      <div v-for="s in statCards" :key="s.key" class="stat-card" :class="s.cls">
        <div class="stat-label">{{ s.label }}</div>
        <div class="stat-value">{{ s.value }}<span v-if="s.unit" class="unit">{{ s.unit }}</span></div>
        <div class="stat-foot">{{ s.extra }}</div>
      </div>
    </div>

    <div class="filter-bar">
      <el-input v-model="query.keyword" placeholder="主题 / 编号 / 讲师 / 对象" clearable style="width: 210px" />
      <el-select v-model="query.form" placeholder="全部形式" clearable style="width: 118px">
        <el-option v-for="f in forms" :key="f.value" :label="f.label" :value="f.value" />
      </el-select>
      <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 110px">
        <el-option v-for="s in statuses" :key="s.value" :label="s.label" :value="s.value" />
      </el-select>
      <el-select v-model="query.implemented" placeholder="实施情况" clearable style="width: 110px">
        <el-option label="已实施" :value="true" />
        <el-option label="未实施" :value="false" />
      </el-select>
      <el-button @click="onReset">重置</el-button>

      <div class="legend">
        <span class="lg"><i class="dot s-done"></i>完成 <b>{{ data.done || 0 }}</b></span>
        <span class="lg"><i class="dot s-pending"></i>待开始 <b>{{ data.pending || 0 }}</b></span>
        <span class="lg"><i class="dot s-overdue"></i>逾期 <b>{{ data.overdue || 0 }}</b></span>
        <span class="lg"><i class="dot s-off"></i>不排期</span>
      </div>
    </div>

    <el-table :data="rows" v-loading="loading" size="small" border class="tbl" height="calc(100vh - 316px)"
              :header-cell-class-name="headerClass"
              :row-class-name="({ row }) => (row.status === 'CLOSED' ? 'row-off' : '')"
              empty-text="该年度还没有培训计划，点右上角新增或用 Excel 导入">
      <el-table-column type="index" label="编号" width="52" align="center" fixed class-name="idx-col" />

      <el-table-column label="培训主题" min-width="210" fixed>
        <template #default="{ row }">
          <div class="nm">{{ row.topic }}</div>
          <div class="ct" :title="row.content">{{ row.content || '—' }}</div>
        </template>
      </el-table-column>

      <el-table-column label="培训对象" width="96" show-overflow-tooltip>
        <template #default="{ row }">{{ row.target || '—' }}</template>
      </el-table-column>

      <el-table-column label="讲师" width="92" show-overflow-tooltip>
        <template #default="{ row }">{{ row.trainer || '—' }}</template>
      </el-table-column>

      <el-table-column label="培训方式" width="92" align="center">
        <template #default="{ row }">
          <el-tag size="small" effect="plain"
                  :type="row.form === 'ONSITE' ? 'warning' : (row.form === 'ONLINE' ? 'info' : 'primary')">
            {{ row.formLabel }}
          </el-tag>
        </template>
      </el-table-column>

      <el-table-column v-for="m in 12" :key="m" :label="m + '月'" width="36" align="center">
        <template #header>
          <div class="mh">
            <span>{{ m }}月</span>
            <span class="mh-sub">{{ monthLabel(m) }}</span>
          </div>
        </template>
        <template #default="{ row }">
          <div class="m-cell"
               :class="[cellOf(row, m).hit ? clsOf(cellOf(row, m)) : 'off', { manual: cellOf(row, m).manual }]"
               :title="cellTip(row, m)" @click="openPick($event, row, m)"></div>
        </template>
      </el-table-column>

      <el-table-column label="操作" width="136" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openRecords(row)">记录</el-button>
          <el-button v-if="canWrite" link type="primary" @click="openForm(row)">编辑</el-button>
          <el-dropdown v-if="canWrite || canDelete" trigger="click" style="margin-left: 6px"
                       @command="(c) => onAction(c, row)">
            <el-button link type="primary">更多</el-button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item v-if="row.status === 'DRAFT'" command="publish">发布</el-dropdown-item>
                <el-dropdown-item v-if="row.status === 'PUBLISHED'" command="close">关闭</el-dropdown-item>
                <el-dropdown-item v-if="canDelete && row.status === 'PUBLISHED'" command="unpublish">撤回草稿</el-dropdown-item>
                <el-dropdown-item v-if="canDelete" command="delete" divided>删除</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </template>
      </el-table-column>
    </el-table>

    <!-- 点格子选颜色 -->
    <el-popover :visible="pickVisible" :virtual-ref="pickEl" virtual-triggering
                placement="bottom" :width="176" popper-class="sw-pop">
      <div class="sw-head">{{ pickMonth }} 月 · {{ pickRow?.topic }}</div>
      <div class="sw-row">
        <span v-for="o in TRACKS" :key="o.value" class="sw" :class="[o.cls, { on: pickStatus === o.value }]"
              :title="o.label" @click="applyPick(o.value)"></span>
      </div>
      <div class="sw-foot">
        <span v-if="pickArranged" class="sw-auto" @click="applyPick('')">恢复自动</span>
        <span v-else class="sw-hint">点颜色即排到该月</span>
        <span v-if="pickArranged" class="sw-del" @click="removeMonth">取消该月</span>
        <span v-else class="sw-now">未安排</span>
      </div>
    </el-popover>

    <PlanFormDialog v-model="formVisible" :row="editRow" :year="query.year" :forms="forms"
                    @saved="reloadAll" />
    <RecordDrawer v-model="drawerVisible" :plan="recordPlan" @changed="load" />

    <!-- 导入 -->
    <el-dialog v-model="importVisible" title="导入年度培训计划" width="660px" :close-on-click-modal="false">
      <div class="import-tip">
        按「月份 / 培训主题 / 培训形式 / 培训对象 / 讲师 / 培训内容 / 备注」识别列。
        月份必填且可写多个月，比如「3、9」或「3月、9月」；无法识别或超出 1-12 会记为行错误，不会默认按 1 月落库。
        同年度同名计划视为同一条：不勾选覆盖则跳过；覆盖导入仅对「草稿」计划生效，已发布/已关闭计划会被拒绝并跳过；文件内重复主题只处理首行。
        不合法的行会返回行号与原因，其余合法行正常入库。
      </div>
      <el-upload drag :auto-upload="false" :show-file-list="false" :on-change="onFileChange" accept=".xlsx,.xls">
        <el-icon class="up-icon"><UploadFilled /></el-icon>
        <div class="el-upload__text">把 Excel 拖到这里，或<em>点击选择</em></div>
      </el-upload>
      <div v-if="importFile" class="picked">已选择：{{ importFile.name }}</div>
      <el-checkbox v-model="importOverwrite" class="ov">覆盖同年度同名计划（不勾选则跳过）</el-checkbox>

      <div v-if="importResult" class="import-result">
        <div class="res-line">
          共 {{ importResult.total }} 行 ·
          <span class="ok">新增 {{ importResult.created }}</span> ·
          <span class="warn">覆盖 {{ importResult.updated }}</span> ·
          <span class="skip">跳过 {{ importResult.skipped }}</span>
        </div>
        <el-table v-if="importResult.errors && importResult.errors.length" :data="importResult.errors"
                  size="small" border max-height="220" class="err-tbl">
          <el-table-column prop="row" label="行号" width="70" />
          <el-table-column prop="field" label="字段" width="110" />
          <el-table-column prop="message" label="原因" min-width="260" />
        </el-table>
      </div>

      <template #footer>
        <el-button @click="importVisible = false">关闭</el-button>
        <el-button type="primary" :loading="importing" :disabled="!importFile" @click="doImport">开始导入</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref, shallowRef } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, UploadFilled } from '@element-plus/icons-vue'
import {
  dashboard, meta, planClose, planDelete, planExport, planImport, planMatrix,
  planPublish, planRemoveMonth, planTemplate, planUnpublish, planUpdateMonthStatus
} from '@/api/training'
import { useUserStore } from '@/store/user'
import PlanFormDialog from './PlanFormDialog.vue'
import RecordDrawer from './RecordDrawer.vue'

const userStore = useUserStore()
const route = useRoute()

const loading = ref(false)
const data = ref({})
const stats = ref({})
const forms = ref([])
const statuses = ref([])

const formVisible = ref(false)
const editRow = ref(null)
const drawerVisible = ref(false)
const recordPlan = ref(null)

/** 从矩阵/门户跳过来时可以带 year */
const query = reactive({
  year: /^\d{4}$/.test(route.query.year || '') ? Number(route.query.year) : new Date().getFullYear(),
  keyword: '',
  form: '',
  status: '',
  implemented: null
})

const years = computed(() => {
  const y = new Date().getFullYear()
  return [y - 1, y, y + 1, y + 2]
})
const canWrite = computed(() => userStore.hasPerm('training', 'write'))
const canDelete = computed(() => userStore.hasPerm('training', 'delete'))
const canImport = computed(() => userStore.hasPerm('training', 'import'))
const canExport = computed(() => userStore.hasPerm('training', 'export'))

/** 筛选在本地做：一个年度的计划本来就不多，打字即时生效，不用来回请求 */
const rows = computed(() => {
  const all = data.value.rows || []
  const kw = query.keyword.trim().toLowerCase()
  return all.filter((r) => {
    if (query.form && r.form !== query.form) return false
    if (query.status && r.status !== query.status) return false
    if (query.implemented !== null && query.implemented !== '' && !!r.implemented !== query.implemented) return false
    if (kw) {
      const hay = [r.topic, r.planNo, r.trainer, r.target, r.content].filter(Boolean).join(' ').toLowerCase()
      if (!hay.includes(kw)) return false
    }
    return true
  })
})

/** 所有计划一共排了多少个月次（一门课多月份就多算几次） */
const plannedMonthCount = computed(() =>
  (data.value.rows || []).reduce((n, r) => n + (r.months?.length || 1), 0)
)

const statCards = computed(() => [
  { key: 'total', label: '计划总数', value: stats.value.total ?? 0, unit: '项', cls: '',
    extra: `共排 ${plannedMonthCount.value} 个月次` },
  { key: 'published', label: '已发布', value: stats.value.published ?? 0, unit: '项', cls: 'ok',
    extra: `草稿 ${stats.value.draft ?? 0} 项` },
  { key: 'implemented', label: '已实施', value: stats.value.implemented ?? 0, unit: '项', cls: 'ok',
    extra: `未实施 ${stats.value.pending ?? 0} 项` },
  { key: 'rate', label: '完成率', value: stats.value.rateLabel ?? '-', unit: '', cls: 'warn',
    extra: `已发布 ${stats.value.rateBase ?? 0} 项 · 累计参训 ${stats.value.attendeeTotal ?? 0} 人次` },
  { key: 'due', label: '本月应培训', value: (stats.value.monthDue || []).length, unit: '项', cls: 'danger',
    extra: '仅当前年度 · 已发布且尚未实施' }
])

// ---------------------------------------------------------------- 月份格
const CLS = { DONE: 's-done', PENDING: 's-pending', OVERDUE: 's-overdue' }

const TRACKS = [
  { value: 'DONE', label: '完成（绿）', cls: 's-done' },
  { value: 'PENDING', label: '待开始（蓝）', cls: 's-pending' },
  { value: 'OVERDUE', label: '逾期（黄）', cls: 's-overdue' }
]

function cellOf(row, m) {
  return (row.cells && row.cells[m - 1]) || { hit: false, added: false, status: '', statusLabel: '', manual: false, recordCount: 0 }
}

function clsOf(c) {
  return CLS[c.status] || 'off'
}

function cellTip(row, m) {
  const c = cellOf(row, m)
  if (!c.hit) return `${m} 月未安排，点击可排到该月`
  const by = c.manual ? '人工设定' : '按培训月份自动推导'
  const rec = c.recordCount ? `，该月 ${c.recordCount} 条实施记录` : ''
  return `${m} 月 · ${c.statusLabel}（${by}${rec}）`
}

function monthLabel(m) {
  const hit = (data.value.months || [])[m - 1]
  if (!hit || !hit.total) return ''
  return `${hit.done}/${hit.total}`
}

function headerClass({ columnIndex }) {
  // 编号 / 主题 / 实施情况 / 状态 之后是 12 个月
  return columnIndex >= 4 && columnIndex <= 15 ? 'month-head' : ''
}

// ---------------------------------------------------------------- 数据
async function load() {
  loading.value = true
  try {
    data.value = (await planMatrix({ year: query.year })) || {}
  } finally {
    loading.value = false
  }
}

async function loadStats() {
  try {
    stats.value = (await dashboard(query.year)) || {}
  } catch (e) {
    stats.value = {}
  }
}

async function reloadAll() {
  await Promise.all([load(), loadStats()])
}

function onReset() {
  query.keyword = ''
  query.form = ''
  query.status = ''
  query.implemented = null
}

// ---------------------------------------------------------------- 排期 / 改颜色
const pickVisible = ref(false)
const pickEl = shallowRef(null)
const pickRow = ref(null)
const pickMonth = ref(1)
const pickStatus = ref('')
const pickArranged = ref(false)
/** 打开气泡时的快照：用来判断「值没变就不发请求」，以及区分「恢复自动」和「取消安排」 */
const pickOrigin = ref({ status: '', manual: false, hit: false, added: false })

function labelOf(v) {
  const t = TRACKS.find((x) => x.value === v)
  return t ? t.label.split('（')[0] : v
}

function openPick(e, row, m) {
  if (!canWrite.value) {
    ElMessage.info('当前账号无培训管理权限')
    return
  }
  const c = cellOf(row, m)
  pickRow.value = row
  pickMonth.value = m
  pickArranged.value = !!c.hit
  pickStatus.value = c.hit ? c.status : ''
  pickOrigin.value = { status: c.hit ? c.status : '', manual: !!c.manual, hit: !!c.hit, added: !!c.added }
  pickEl.value = e.currentTarget
  pickVisible.value = true
}

async function applyPick(status) {
  pickVisible.value = false
  const row = pickRow.value
  const month = pickMonth.value
  const o = pickOrigin.value
  // 值没变就不写库，避免把系统推导的结果固化成人工设定
  if (status === o.status || (status === '' && !o.manual)) {
    ElMessage.info('状态没有变化')
    return
  }
  loading.value = true
  try {
    await planUpdateMonthStatus(row.id, { month, status, remark: '' })
    if (!status) {
      ElMessage.success(o.added ? `${month} 月已取消安排` : '已恢复自动推导')
    } else if (!o.hit) {
      ElMessage.success(`已排到 ${month} 月 · ${labelOf(status)}`)
    } else {
      ElMessage.success(`已改为${labelOf(status)}`)
    }
    await load()
  } finally {
    loading.value = false
  }
}

/** 把该月从这项培训里摘掉（矩阵上回到浅灰） */
async function removeMonth() {
  pickVisible.value = false
  const row = pickRow.value
  const month = pickMonth.value
  loading.value = true
  try {
    await planRemoveMonth(row.id, month)
    ElMessage.success(`${month} 月已取消安排`)
    await load()
  } finally {
    loading.value = false
  }
}

function onDocDown(e) {
  if (!pickVisible.value) return
  if (e.target.closest && (e.target.closest('.sw-pop') || e.target.closest('.m-cell'))) return
  pickVisible.value = false
}

// ---------------------------------------------------------------- 行操作
function openForm(row) {
  editRow.value = row
  formVisible.value = true
}

function openRecords(row) {
  recordPlan.value = row
  drawerVisible.value = true
}

async function onAction(cmd, row) {
  if (cmd === 'publish') return onPublish(row)
  if (cmd === 'close') return onClose(row)
  if (cmd === 'unpublish') return onUnpublish(row)
  if (cmd === 'delete') return onDelete(row)
}

async function onPublish(row) {
  await ElMessageBox.confirm(
    `发布后状态为「已发布」，并会把 ${query.year} 年全部培训计划归档为 Excel。确定发布「${row.topic}」吗？`,
    '发布培训计划', { type: 'warning' }
  )
  const res = await planPublish(row.id)
  ElMessage.success(res && res.archived ? `已发布，已归档：${res.archived}` : '已发布')
  await reloadAll()
}

async function onClose(row) {
  await ElMessageBox.confirm(
    '关闭后不能再登记实施记录，请确认本年度的培训已完成。确定关闭吗？',
    '关闭培训计划', { type: 'warning' }
  )
  await planClose(row.id)
  ElMessage.success('已关闭')
  await reloadAll()
}

async function onUnpublish(row) {
  await ElMessageBox.confirm(
    '撤回后状态回到草稿。已有实施记录的计划不能撤回。确定撤回吗？',
    '撤回为草稿', { type: 'warning' }
  )
  await planUnpublish(row.id)
  ElMessage.success('已撤回')
  await reloadAll()
}

async function onDelete(row) {
  await ElMessageBox.confirm(
    `删除后不可恢复。若该计划已有实施记录，系统会拒绝删除。确定删除「${row.topic}」吗？`,
    '删除培训计划', { type: 'warning', confirmButtonText: '删除' }
  )
  await planDelete(row.id)
  ElMessage.success('已删除')
  await reloadAll()
}

function onExport() {
  planExport({ year: query.year, form: query.form, status: query.status, keyword: query.keyword })
}

function onTemplate() {
  planTemplate()
}

// ---------------------------------------------------------------- 导入
const importVisible = ref(false)
const importFile = ref(null)
const importOverwrite = ref(false)
const importing = ref(false)
const importResult = ref(null)

function openImport() {
  importFile.value = null
  importResult.value = null
  importOverwrite.value = false
  importVisible.value = true
}

function onFileChange(file) {
  importFile.value = file.raw || null
  importResult.value = null
}

async function doImport() {
  if (!importFile.value) return
  importing.value = true
  try {
    importResult.value = await planImport(importFile.value, query.year, importOverwrite.value)
    ElMessage.success(`导入完成：新增 ${importResult.value.created}，覆盖 ${importResult.value.updated}，跳过 ${importResult.value.skipped}`)
    await reloadAll()
  } finally {
    importing.value = false
  }
}

onMounted(async () => {
  document.addEventListener('mousedown', onDocDown, true)
  try {
    const m = await meta()
    forms.value = m.forms || []
    statuses.value = m.statuses || []
  } catch (e) {
    forms.value = []
    statuses.value = []
  }
  if (!forms.value.length) {
    forms.value = [
      { value: 'CENTER', label: '集中授课' },
      { value: 'ONSITE', label: '现场实操' },
      { value: 'ONLINE', label: '线上学习' }
    ]
    statuses.value = [
      { value: 'DRAFT', label: '草稿' },
      { value: 'PUBLISHED', label: '已发布' },
      { value: 'CLOSED', label: '已关闭' }
    ]
  }
  await reloadAll()
})

onBeforeUnmount(() => {
  document.removeEventListener('mousedown', onDocDown, true)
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
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 10px;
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
}
.stat-row {
  display: grid;
  grid-template-columns: repeat(5, 1fr);
  gap: 12px;
  margin-bottom: 12px;
}
.stat-card {
  background: #fff;
  border-radius: 8px;
  padding: 12px 16px;
  border-left: 3px solid #409eff;
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.04);
}
.stat-card.ok {
  border-left-color: #67c23a;
}
.stat-card.warn {
  border-left-color: #e6a23c;
}
.stat-card.danger {
  border-left-color: #f56c6c;
}
.stat-label {
  color: #909399;
  font-size: 13px;
}
.stat-value {
  font-size: 24px;
  font-weight: 600;
  color: #303133;
  line-height: 1.45;
}
.stat-value .unit {
  font-size: 12px;
  font-weight: 400;
  color: #909399;
  margin-left: 3px;
}
.stat-foot {
  font-size: 12px;
  color: #a8abb2;
}
.filter-bar {
  display: flex;
  gap: 8px;
  align-items: center;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 8px;
  padding: 10px 14px;
  margin-bottom: 10px;
  flex-wrap: wrap;
}
.legend {
  margin-left: auto;
  display: flex;
  gap: 14px;
  font-size: 12px;
  color: #909399;
  white-space: nowrap;
}
.lg {
  display: flex;
  align-items: center;
  gap: 5px;
}
.lg b {
  color: #303133;
  font-weight: 600;
}
.dot {
  width: 11px;
  height: 11px;
  border-radius: 3px;
  display: inline-block;
}
.dot.s-done {
  background: #67c23a;
}
.dot.s-pending {
  background: #409eff;
}
.dot.s-overdue {
  background: #e6a23c;
}
.dot.s-off {
  background: #f5f7fa;
  border: 1px solid #e4e7ed;
}

/* ---------------- 表格 ---------------- */
.tbl :deep(.el-table__cell) {
  padding: 4px 0;
}
.tbl :deep(.el-table__header th .cell) {
  white-space: nowrap;
  font-size: 12px;
  padding: 0 4px;
}
/* Element 默认给 .cell 左右各 12px 内边距，36px 的月份列会被挤没 */
.tbl :deep(.el-table__body .cell) {
  padding: 0 2px;
}
/* 编号对齐首行，别掉到三行文字的中间去 */
.tbl :deep(.idx-col .cell) {
  padding-top: 3px;
}
.tbl :deep(.row-off) {
  background: #fafafa;
}
.tbl :deep(.el-button.is-link) {
  font-size: 12px;
}
.nm {
  font-size: 13px;
  color: #303133;
  line-height: 1.35;
}
.ct {
  font-size: 11px;
  color: #909399;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

/* 月份格子：只有颜色，不写字 */
.m-cell {
  height: 20px;
  margin: 1px 1px;
  border-radius: 3px;
  cursor: pointer;
  border: 1px solid transparent;
  transition: transform 0.12s, border-color 0.12s;
  position: relative;
}
.m-cell:hover {
  transform: scale(1.15);
  border-color: #303133;
  z-index: 2;
}
.m-cell.s-done {
  background: #67c23a;
  border-color: #529b2e;
}
.m-cell.s-pending {
  background: #409eff;
  border-color: #337ecc;
}
.m-cell.s-overdue {
  background: #e6a23c;
  border-color: #b88230;
}
.m-cell.off {
  background: #f7f8fa;
  border-color: #eef0f3;
}
/* 空格子也能点：点一下就把这项培训排到该月 */
.m-cell.off:hover {
  background: #e8ecf2;
  border-color: #a8abb2;
  transform: scale(1.15);
}
/* 人工设过的：右上角一个小三角，方便和系统推导区分 */
.m-cell.manual::after {
  content: '';
  position: absolute;
  top: 0;
  right: 0;
  width: 0;
  height: 0;
  border-top: 5px solid #303133;
  border-left: 5px solid transparent;
  opacity: 0.5;
}
.mh {
  line-height: 1.2;
}
.mh-sub {
  display: block;
  font-size: 9px;
  color: #a8abb2;
  font-weight: 400;
}

/* ---------------- 导入弹窗 ---------------- */
.import-tip {
  font-size: 12px;
  color: #909399;
  line-height: 1.7;
  margin-bottom: 10px;
}
.up-icon {
  font-size: 34px;
  color: #c0c4cc;
}
.picked {
  font-size: 12px;
  color: #409eff;
  margin-top: 8px;
}
.ov {
  margin-top: 6px;
}
.import-result {
  margin-top: 12px;
}
.res-line {
  font-size: 13px;
  color: #303133;
}
.res-line .ok {
  color: #67c23a;
}
.res-line .warn {
  color: #e6a23c;
}
.res-line .skip {
  color: #909399;
}
.err-tbl {
  margin-top: 8px;
}
</style>

<!-- 颜色选择气泡是 teleport 到 body 的，scoped 管不到，单独写一份全局样式 -->
<style>
.sw-pop {
  padding: 10px 12px !important;
}
.sw-head {
  font-size: 12px;
  color: #606266;
  font-weight: 600;
  margin-bottom: 9px;
  max-width: 152px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.sw-row {
  display: flex;
  gap: 10px;
  align-items: center;
}
.sw {
  width: 30px;
  height: 26px;
  border-radius: 4px;
  cursor: pointer;
  border: 2px solid transparent;
  box-sizing: border-box;
  transition: transform 0.12s;
}
.sw:hover {
  transform: scale(1.1);
}
.sw.s-done {
  background: #67c23a;
}
.sw.s-pending {
  background: #409eff;
}
.sw.s-overdue {
  background: #e6a23c;
}
.sw.on {
  border-color: #fff;
  box-shadow: 0 0 0 2px #303133;
}
.sw-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 10px;
  padding-top: 8px;
  border-top: 1px solid #f0f2f5;
}
.sw-hint {
  font-size: 11px;
  color: #b1b3b8;
}
.sw-auto {
  font-size: 12px;
  color: #909399;
  cursor: pointer;
}
.sw-auto:hover {
  color: #409eff;
}
.sw-now {
  font-size: 11px;
  color: #c0c4cc;
}
.sw-del {
  font-size: 12px;
  color: #c0c4cc;
  cursor: pointer;
}
.sw-del:hover {
  color: #f56c6c;
}
</style>
