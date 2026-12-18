<template>
  <div class="page">
    <div class="page-head no-print">
      <div class="head-left">
        <h2>月度维保计划</h2>
        <span class="sub">按周下达，现场照单作业，回来一行登记</span>
      </div>
      <div class="head-right">
        <el-date-picker v-model="ym" type="month" format="YYYY 年 M 月" value-format="YYYY-M"
                        :clearable="false" style="width: 148px" @change="load" />
        <el-select v-model="query.system" placeholder="全部系统" clearable style="width: 132px" @change="load">
          <el-option v-for="s in metaStore.systems" :key="s.value" :label="s.label" :value="s.value" />
        </el-select>
        <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 118px" @change="load">
          <el-option v-for="s in metaStore.statuses" :key="s.value" :label="s.label" :value="s.value" />
        </el-select>
        <el-input v-model="query.keyword" placeholder="项目 / 内容 / 责任方" clearable style="width: 180px"
                  @keyup.enter="load" @clear="load" />
        <el-button :icon="Search" @click="load">查询</el-button>
        <el-button :icon="Printer" @click="onPrint">打印</el-button>
        <el-button @click="onExport">导出</el-button>
      </div>
    </div>

    <div class="overview no-print">
      <div class="ov"><span>本月作业</span><b>{{ data.total || 0 }}</b></div>
      <div class="ov"><span>已完成</span><b class="ok">{{ data.done || 0 }}</b></div>
      <div class="ov"><span>待完成</span><b class="warn">{{ data.pending || 0 }}</b></div>
      <div class="ov"><span>完成率</span><b>{{ data.rateLabel || '-' }}</b></div>
      <div class="progress">
        <el-progress :percentage="rateNum" :stroke-width="12" :show-text="false" />
      </div>
    </div>

    <el-table :data="data.rows || []" size="small" border class="tbl no-print" height="calc(100vh - 262px)"
              :row-class-name="rowClass" empty-text="本月没有排程">
      <el-table-column type="index" label="编号" width="48" align="center" fixed />
      <el-table-column label="计划时间" width="104" align="center">
        <template #default="{ row }">
          <el-select :model-value="row.planWeek" size="small" class="week-select"
                     :disabled="row.status === 'DONE' || row.status === 'CANCEL'"
                     :title="row.weekRange" @change="(v) => onMoveWeek(row, v)">
            <el-option v-for="w in 4" :key="w" :label="`第${w}周`" :value="w" />
          </el-select>
          <div class="week-range">{{ row.weekRange }}</div>
        </template>
      </el-table-column>
      <el-table-column label="维保项目" min-width="180">
        <template #default="{ row }">
          <div class="name-line">
            <span class="nm">{{ row.itemName }}</span>
            <el-tag v-if="row.half" size="small" effect="plain">{{ row.half }}</el-tag>
          </div>
          <div class="sub-line">
            <span>{{ row.systemLabel }}</span>
            <span class="dot">·</span>
            <span>{{ row.modeLabel }}</span>
            <span v-if="row.owner" class="dot">·</span>
            <span v-if="row.owner">{{ row.owner }}</span>
          </div>
        </template>
      </el-table-column>
      <el-table-column prop="content" label="维保内容" min-width="188" show-overflow-tooltip />
      <el-table-column label="备注" min-width="134">
        <template #default="{ row }">
          <span class="note-cell" :title="row.note || '点击填写备注'" @click="editNote(row)">
            {{ row.note || '＋ 备注' }}
          </span>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="82" align="center">
        <template #default="{ row }">
          <el-tag :type="statusType(row)" size="small" effect="light">
            {{ row.overdue && row.status !== 'DELAY' ? '已逾期' : row.statusLabel }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="完成日期" width="84" align="center">
        <template #default="{ row }">{{ row.doneDate || '-' }}</template>
      </el-table-column>
      <el-table-column label="维保人" width="78" align="center">
        <template #default="{ row }">{{ row.inspector || '-' }}</template>
      </el-table-column>
      <el-table-column label="附件" width="58" align="center">
        <template #default="{ row }">
          <el-badge :value="row.attachCount || 0" :hidden="!row.attachCount" type="primary">
            <el-icon class="clip" @click="$router.push(`/maintenance/works/${row.id}`)"><Paperclip /></el-icon>
          </el-badge>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="160" fixed="right">
        <template #default="{ row }">
          <el-button v-if="row.status !== 'DONE'" link type="success" @click="openDone(row)">完成</el-button>
          <el-button v-if="row.status !== 'DONE'" link type="warning" @click="onDelay(row)">延期</el-button>
          <el-button v-if="row.status === 'DONE'" link type="info" @click="onUndo(row)">撤销</el-button>
          <el-button link type="primary" @click="$router.push(`/maintenance/works/${row.id}`)">详情</el-button>
        </template>
      </el-table-column>
    </el-table>

    <!-- 打印区：只打印计划，不含完成情况与签字栏 -->
    <div class="print-area">
      <div class="print-head">
        <h1>{{ data.year }} 年 {{ data.month }} 月维保计划</h1>
        <div class="print-meta">
          <span>共 {{ data.total || 0 }} 项</span>
          <span>打印时间：{{ today }}</span>
        </div>
      </div>
      <table class="print-table">
        <thead>
          <tr>
            <th style="width: 40px">序号</th>
            <th style="width: 110px">计划时间</th>
            <th style="width: 150px">维保项目</th>
            <th style="width: 78px">系统</th>
            <th>维保内容</th>
            <th style="width: 84px">责任方</th>
            <th style="width: 110px">备注</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="(row, i) in printRows" :key="row.id">
            <td class="c">{{ i + 1 }}</td>
            <td v-if="row.weekSpan" class="c" :rowspan="row.weekSpan">
              {{ row.planWeekLabel }}<br /><span class="pw">{{ row.weekRange }}</span>
            </td>
            <td>{{ row.itemName }}{{ row.half ? `（${row.half}）` : '' }}</td>
            <td>{{ row.systemLabel }}</td>
            <td class="content-cell">{{ row.content }}</td>
            <td>{{ row.owner || '' }}</td>
            <td>{{ row.note || '' }}</td>
          </tr>
        </tbody>
      </table>
    </div>

    <!-- 完成登记 -->
    <el-dialog v-model="doneVisible" title="完成登记" width="440px">
      <div class="dlg-item">{{ current?.itemName }}</div>
      <div class="dlg-sub">{{ current?.planWeekLabel }}（{{ current?.weekRange }}）· {{ current?.planDate }} · {{ current?.systemLabel }}</div>
      <el-form label-width="80px" class="dlg-form">
        <el-form-item label="完成日期">
          <el-date-picker v-model="form.doneDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
        </el-form-item>
        <el-form-item label="维保人">
          <el-select v-model="form.inspector" filterable allow-create default-first-option clearable
                     style="width: 100%" placeholder="选择系统用户，或直接输入外部人员姓名"
                     @change="onInspectorChange">
            <el-option v-for="u in users" :key="u.id" :label="u.realName || ('用户' + u.id)" :value="u.realName" />
          </el-select>
        </el-form-item>
        <el-form-item label="工单号">
          <el-input v-model="form.workOrder" placeholder="选填，如 WO-0001" maxlength="32" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.note" type="textarea" :rows="2" maxlength="200" show-word-limit />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="doneVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitDone">确认完成</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Paperclip, Printer, Search } from '@element-plus/icons-vue'
import { monthWorks, workComplete, workDelay, workExport, workMoveWeek, workSave, workUndo } from '@/api/maintenance'
import { userOptions as userOptionsApi } from '@/api/system'
import { useMaintMetaStore } from '@/store/meta'

const metaStore = useMaintMetaStore()
const route = useRoute()
const now = new Date()
/** 支持 ?ym=2027-1 直接打开某个月，便于从概览/矩阵跳转 */
const initialYm = /^\d{4}-\d{1,2}$/.test(route.query.ym || '')
  ? route.query.ym
  : `${now.getFullYear()}-${now.getMonth() + 1}`
const ym = ref(initialYm)
const data = ref({})
const loading = ref(false)
const saving = ref(false)
const doneVisible = ref(false)
const current = ref(null)
const users = ref([])
const form = reactive({ doneDate: '', inspector: '', inspectorId: null, workOrder: '', note: '' })
const query = reactive({ system: '', status: '', keyword: '' })

/** 选了系统用户 → 记住用户 id；手填外部姓名（或清空）→ inspectorId 置空 */
function syncInspectorId() {
  const name = form.inspector || ''
  const u = users.value.find((x) => (x.realName || '') === name && name !== '')
  form.inspectorId = u ? u.id : null
}

function onInspectorChange() {
  syncInspectorId()
}

const today = now.toLocaleDateString('zh-CN')

/** 打印区按周合并单元格：同一周只在首行输出计划周 */
const printRows = computed(() => {
  const rows = data.value.rows || []
  const out = []
  rows.forEach((r, i) => {
    if (i > 0 && rows[i - 1].planWeek === r.planWeek) {
      out.push({ ...r, weekSpan: 0 })
      return
    }
    let n = 1
    while (i + n < rows.length && rows[i + n].planWeek === r.planWeek) n++
    out.push({ ...r, weekSpan: n })
  })
  return out
})

const rateNum = computed(() => {
  const total = data.value.total || 0
  return total ? Math.round(((data.value.done || 0) / total) * 100) : 0
})

function parseYm() {
  const [y, m] = String(ym.value).split('-')
  return { year: Number(y), month: Number(m) }
}

async function load() {
  const { year, month } = parseYm()
  loading.value = true
  try {
    data.value = await monthWorks({ year, month, ...query })
  } finally {
    loading.value = false
  }
}

function statusType(row) {
  if (row.status === 'DONE') return 'success'
  if (row.status === 'DELAY') return 'warning'
  if (row.status === 'CANCEL') return 'info'
  return row.overdue ? 'danger' : 'info'
}

function rowClass({ row, rowIndex }) {
  const list = data.value.rows || []
  const first = rowIndex === 0 || list[rowIndex - 1]?.planWeek !== row.planWeek
  const base = row.status === 'DONE' ? 'row-done' : (row.overdue ? 'row-overdue' : '')
  return [base, first ? 'row-week-start' : ''].filter(Boolean).join(' ')
}

function openDone(row) {
  current.value = row
  Object.assign(form, {
    doneDate: row.doneDate || '',
    inspector: row.inspector || '',
    inspectorId: row.inspectorId ?? null,
    workOrder: row.workOrder || '',
    note: row.note || ''
  })
  doneVisible.value = true
}

async function submitDone() {
  if (!current.value) return
  syncInspectorId()
  saving.value = true
  try {
    await workComplete(current.value.id, {
      doneDate: form.doneDate || null,
      inspector: form.inspector,
      inspectorId: form.inspectorId,
      workOrder: form.workOrder,
      note: form.note
    })
    doneVisible.value = false
    ElMessage.success('已标记完成')
    await load()
  } finally {
    saving.value = false
  }
}

/** 改计划周：后端按「保持星期偏移」重算日期，再整表重排 */
async function onMoveWeek(row, week) {
  if (!week || week === row.planWeek) return
  saving.value = true
  try {
    const res = await workMoveWeek(row.id, week)
    ElMessage.success(`已改为${res.planWeekLabel}（${res.planDate}）`)
    await load()
  } finally {
    saving.value = false
  }
}

async function editNote(row) {
  const { value } = await ElMessageBox.prompt('备注会带进月度计划与导出表，给执行方看的说明。', '编辑备注', {
    inputType: 'textarea',
    inputValue: row.note || '',
    inputPlaceholder: '如：与停电检修窗口同步 / 需甲方陪同'
  })
  await workSave(row.id, { note: value || '' })
  ElMessage.success('备注已保存')
  await load()
}

async function onDelay(row) {
  const { value } = await ElMessageBox.prompt('填写延期原因', '标记延期', {
    inputPlaceholder: '如：等停机窗口 / 备件未到',
    inputValue: row.note || ''
  })
  await workDelay(row.id, { note: value || '' })
  ElMessage.success('已标记延期')
  await load()
}

async function onUndo(row) {
  await ElMessageBox.confirm('撤销后该作业回到「未完成」，完成日期与维保人保留供修改。', '撤销完成', {
    type: 'warning'
  })
  await workUndo(row.id)
  ElMessage.success('已撤销')
  await load()
}

function onPrint() {
  window.print()
}

async function onExport() {
  const { year, month } = parseYm()
  await workExport({ year, month })
}

onMounted(async () => {
  await metaStore.load()
  users.value = (await userOptionsApi()) || []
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
  flex-wrap: wrap;
}
.overview {
  display: flex;
  align-items: center;
  gap: 24px;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 8px;
  padding: 10px 16px;
  margin-bottom: 10px;
}
.ov span {
  color: #909399;
  font-size: 12px;
  margin-right: 5px;
}
.ov b {
  font-size: 17px;
}
.ov b.ok {
  color: #67c23a;
}
.ov b.warn {
  color: #e6a23c;
}
.progress {
  flex: 1;
  max-width: 320px;
  margin-left: auto;
}
.week-select {
  width: 88px;
}
.week-range {
  font-size: 10px;
  color: #a8abb2;
  margin-top: 2px;
  line-height: 1.1;
}
.name-line {
  display: flex;
  align-items: center;
  gap: 5px;
}
.nm {
  font-size: 13px;
  color: #303133;
}
.sub-line {
  font-size: 11px;
  color: #909399;
  margin-top: 2px;
}
.dot {
  margin: 0 3px;
}
.clip {
  cursor: pointer;
  color: #409eff;
  font-size: 15px;
}
.tbl :deep(.row-done) {
  background: #fafcf8;
}
.note-cell {
  font-size: 12px;
  color: #606266;
  cursor: pointer;
  display: inline-block;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  vertical-align: middle;
}
.note-cell:hover {
  color: #409eff;
  text-decoration: underline;
}
.tbl :deep(.row-week-start) td {
  border-top: 2px solid #dcdfe6;
}
.print-table .pw {
  font-size: 11px;
  color: #666;
}
.tbl :deep(.row-overdue) .name-line .nm {
  color: #f56c6c;
}
.dlg-item {
  font-size: 15px;
  font-weight: 600;
}
.dlg-sub {
  font-size: 12px;
  color: #909399;
  margin: 3px 0 14px;
}
.print-area {
  display: none;
}
@media print {
  :global(body *) {
    visibility: hidden;
  }
  .print-area,
  .print-area * {
    visibility: visible;
  }
  .print-area {
    display: block;
    position: absolute;
    left: 0;
    top: 0;
    width: 100%;
    padding: 8mm 10mm;
    color: #000;
  }
  .print-head h1 {
    font-size: 18px;
    text-align: center;
    margin: 0 0 6px;
  }
  .print-meta {
    display: flex;
    justify-content: space-between;
    font-size: 11px;
    margin-bottom: 6px;
  }
  .print-table {
    width: 100%;
    border-collapse: collapse;
    font-size: 11px;
  }
  .print-table th,
  .print-table td {
    border: 1px solid #333;
    padding: 4px 5px;
    vertical-align: middle;
  }
  .print-table th {
    background: #eee;
  }
  .print-table td.c {
    text-align: center;
  }
  .content-cell {
    line-height: 1.35;
  }
}
</style>
