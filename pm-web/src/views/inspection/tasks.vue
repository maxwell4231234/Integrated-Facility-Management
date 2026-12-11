<template>
  <div class="page">
    <div class="page-head">
      <div class="head-left">
        <h2>点检任务</h2>
        <span class="sub">认领、开始、转派、作废、释放；超时与设备作废由定时任务标记</span>
      </div>
      <div class="head-right">
        <el-button :icon="Refresh" :loading="generating" @click="generate">补跑生成</el-button>
        <el-dropdown v-if="canAudit" trigger="click" @command="runJob">
          <el-button :icon="Cpu" :loading="jobRunning">
            立即执行作业<el-icon class="el-icon--right"><ArrowDown /></el-icon>
          </el-button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="overdue">标记超时（每 10 分钟的作业）</el-dropdown-item>
              <el-dropdown-item command="sweep">设备状态巡检（每天 00:20 的作业）</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
        <el-button type="primary" :icon="Plus" @click="openManual">手工发起任务</el-button>
      </div>
    </div>

    <div class="filter-bar">
      <el-date-picker v-model="query.bizDate" type="date" value-format="YYYY-MM-DD" placeholder="业务日"
                      clearable style="width: 150px" @change="search" />
      <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 130px" @change="search">
        <el-option v-for="(label, code) in dicts.taskStatuses" :key="code" :label="label" :value="code" />
      </el-select>
      <el-select v-model="query.source" placeholder="全部来源" clearable style="width: 150px" @change="search">
        <el-option v-for="(label, code) in dicts.taskSources" :key="code" :label="label" :value="code" />
      </el-select>
      <el-input v-model="query.keyword" placeholder="任务号 / 设备名" clearable style="width: 180px"
                @keyup.enter="search" @clear="search" />
      <el-checkbox v-model="onlyMine" @change="search">只看我的</el-checkbox>
      <el-button :icon="Search" @click="search">查询</el-button>
      <el-button :icon="Download" @click="exportCsv">导出</el-button>
    </div>

    <el-table v-loading="loading" :data="rows" border stripe>
      <el-table-column prop="taskNo" label="任务号" width="160" />
      <el-table-column label="业务日 / 班次" width="128">
        <template #default="{ row }">
          <div>{{ row.bizDate }}</div>
          <div class="sub2">第 {{ (row.slot ?? 0) + 1 }} 班</div>
        </template>
      </el-table-column>
      <el-table-column label="设备" min-width="180" show-overflow-tooltip>
        <template #default="{ row }">
          <span>{{ row.targetName || '—' }}</span>
          <el-tag v-if="row.source === 'MANUAL'" size="small" type="warning" class="ml4">手工</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="计划" min-width="160" show-overflow-tooltip>
        <template #default="{ row }">{{ row.planName || '—' }}</template>
      </el-table-column>
      <el-table-column label="时间窗" width="150">
        <template #default="{ row }">
          <span>{{ timeOf(row.windowStartAt) }}–{{ timeOf(row.windowEndAt) }}</span>
          <el-tag v-if="row.lateFlag === 1" size="small" type="danger" class="ml4">逾期</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="执行人" min-width="130" show-overflow-tooltip>
        <template #default="{ row }">
          <span v-if="row.unassigned" class="todo">待认领</span>
          <span v-else>{{ row.assigneeName || '—' }}</span>
          <div v-if="row.assigneeTypeLabel" class="sub2">{{ row.assigneeTypeLabel }}</div>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="100" align="center">
        <template #default="{ row }">
          <el-tag :type="statusTag(row.status)" size="small">
            {{ row.statusLabel }}
          </el-tag>
          <div v-if="row.voidReasonLabel" class="sub2">{{ row.voidReasonLabel }}</div>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="210" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openDetail(row)">详情</el-button>
          <template v-if="canExecute">
            <el-button v-if="row.status === 'PENDING' && row.unassigned" link type="success"
                       @click="claim(row)">认领</el-button>
            <el-button v-if="row.status === 'PENDING'" link type="primary" @click="start(row)">开始</el-button>
            <el-button v-if="row.status === 'PENDING'" link type="warning" @click="openTransfer(row)">转派</el-button>
          </template>
          <template v-if="canWrite">
            <!-- 作废与释放互斥：释放只对「已有人认领的待执行」有意义 -->
            <el-button v-if="row.status === 'PENDING' || row.status === 'IN_PROGRESS'" link type="danger"
                       @click="voidTask(row)">作废</el-button>
            <el-button v-if="row.status === 'PENDING' && !row.unassigned" link type="info"
                       @click="release(row)">释放</el-button>
          </template>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination class="pager" background layout="total, sizes, prev, pager, next"
                   :total="total" :current-page="query.page" :page-size="query.size"
                   :page-sizes="[20, 50, 100]"
                   @current-change="(p) => { query.page = p; load() }"
                   @size-change="(s) => { query.size = s; query.page = 1; load() }" />

    <!-- 详情：带 ins_task_log 操作轨迹 -->
    <el-drawer v-model="detailDrawer" title="任务详情" size="560px" destroy-on-close>
      <template v-if="detail">
        <el-descriptions :column="2" border size="small">
          <el-descriptions-item label="任务号">{{ detail.taskNo }}</el-descriptions-item>
          <el-descriptions-item label="状态">
            <el-tag :type="statusTag(detail.status)" size="small">{{ detail.statusLabel }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="设备">{{ detail.targetName || '—' }}</el-descriptions-item>
          <el-descriptions-item label="计划">{{ detail.planName || '—' }}</el-descriptions-item>
          <el-descriptions-item label="业务日">{{ detail.bizDate }}（第 {{ (detail.slot ?? 0) + 1 }} 班）</el-descriptions-item>
          <el-descriptions-item label="来源">{{ detail.sourceLabel }}</el-descriptions-item>
          <el-descriptions-item label="时间窗">
            {{ detail.windowStartAt }} ~ {{ detail.windowEndAt }}
          </el-descriptions-item>
          <el-descriptions-item label="执行人">
            {{ detail.unassigned ? '待认领' : detail.assigneeName }}
          </el-descriptions-item>
          <el-descriptions-item v-if="detail.voidReasonLabel" label="作废原因" :span="2">
            {{ detail.voidReasonLabel }}
          </el-descriptions-item>
        </el-descriptions>

        <div class="section-title">操作轨迹</div>
        <el-empty v-if="!(detail.logs || []).length" description="暂无操作记录" :image-size="60" />
        <el-timeline v-else>
          <el-timeline-item v-for="log in detail.logs" :key="log.id" :timestamp="log.createdAt" placement="top">
            <div class="log-line">
              <b>{{ log.actionLabel }}</b>
              <span v-if="log.fromStatusLabel || log.toStatusLabel" class="sub2">
                {{ log.fromStatusLabel || '—' }} → {{ log.toStatusLabel || '—' }}
              </span>
              <span class="sub2">操作人：{{ log.operatorName || '系统' }}</span>
            </div>
            <div v-if="log.note" class="sub2">{{ log.note }}</div>
          </el-timeline-item>
        </el-timeline>
      </template>
    </el-drawer>

    <!-- 转派 -->
    <el-dialog v-model="transferDialog" title="转派任务" width="420px" destroy-on-close>
      <el-form label-width="80px">
        <el-form-item label="任务">
          <span>{{ transferRow?.taskNo }} · {{ transferRow?.targetName }}</span>
        </el-form-item>
        <el-form-item label="转给">
          <el-select v-model="transferForm.toUserId" filterable placeholder="选择人员" style="width: 100%">
            <el-option v-for="u in userOptions" :key="u.id" :label="u.realName || u.username" :value="u.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="transferForm.note" type="textarea" :rows="2" maxlength="200"
                    placeholder="如：原执行人临时请假" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="transferDialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitTransfer">确定转派</el-button>
      </template>
    </el-dialog>

    <!-- 手工发起 -->
    <el-dialog v-model="manualDialog" title="手工发起任务" width="560px" destroy-on-close>
      <el-form ref="manualRef" :model="manual" :rules="manualRules" label-width="100px">
        <el-form-item label="设备" prop="targetId">
          <el-select v-model="manual.targetId" filterable remote clearable
                     :remote-method="searchAssets" :loading="assetLoading"
                     placeholder="输入设备名 / 编号搜索" style="width: 100%">
            <el-option v-for="a in assetOptions" :key="a.id" :label="`${a.name}（${a.eqpNo || a.id}）`" :value="a.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="模板" prop="tplId">
          <el-select v-model="manual.tplId" placeholder="只列有已发布版本的模板" style="width: 100%">
            <el-option v-for="t in tplOptions" :key="t.id" :value="t.id"
                       :label="t.publishedVerNo ? `${t.name}（v${t.publishedVerNo}）` : t.name" />
          </el-select>
        </el-form-item>
        <el-form-item label="业务日">
          <el-date-picker v-model="manual.bizDate" type="date" value-format="YYYY-MM-DD"
                          placeholder="留空为今天" style="width: 180px" />
        </el-form-item>
        <el-form-item label="时间窗">
          <el-time-select v-model="manual.windowStart" start="00:00" step="00:30" end="23:30"
                          placeholder="开始" style="width: 130px" />
          <span class="ml8">至</span>
          <el-time-select v-model="manual.windowEnd" start="00:00" step="00:30" end="23:30"
                          placeholder="结束" style="width: 130px; margin-left: 8px" />
        </el-form-item>
        <el-form-item label="执行人">
          <el-select v-model="manual.assigneeId" filterable clearable placeholder="留空为当前用户" style="width: 220px">
            <el-option v-for="u in userOptions" :key="u.id" :label="u.realName || u.username" :value="u.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="manual.note" type="textarea" :rows="2" maxlength="500"
                    placeholder="如：领导巡场要求现场确认冷凝水是否外溢" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="manualDialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitManual">创建任务</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowDown, Cpu, Download, Plus, Refresh, Search } from '@element-plus/icons-vue'
import {
  insDicts, insJobRunDeviceSweep, insJobRunOverdue, insTaskClaim, insTaskCreate, insTaskGenerate,
  insTaskGet, insTaskPage, insTaskRelease, insTaskStart, insTaskTransfer, insTaskVoid,
  insTemplateOptions
} from '@/api/inspection'
import { assetOptions as assetOptionsApi } from '@/api/equipment'
import { userOptions as userOptionsApi } from '@/api/system'
import { useUserStore } from '@/store/user'

const userStore = useUserStore()
const canAudit = computed(() => userStore.hasPerm('inspection', 'audit'))
const canWrite = computed(() => userStore.hasPerm('inspection', 'write'))
const canExecute = computed(() => userStore.hasPerm('inspection', 'execute'))
const myId = computed(() => {
  const id = userStore.profile?.userId
  return id == null ? null : Number(id)
})

const loading = ref(false)
const saving = ref(false)
const generating = ref(false)
const jobRunning = ref(false)
const assetLoading = ref(false)
const rows = ref([])
const total = ref(0)
const dicts = ref({ taskStatuses: {}, taskSources: {}, targetTypes: {} })
const tplOptions = ref([])
const userOptions = ref([])
const assetOptions = ref([])
const onlyMine = ref(false)

const query = reactive({ bizDate: null, status: null, source: null, keyword: '', page: 1, size: 20 })

const detailDrawer = ref(false)
const detail = ref(null)

const transferDialog = ref(false)
const transferRow = ref(null)
const transferForm = reactive({ toUserId: null, note: '' })

const manualDialog = ref(false)
const manualRef = ref()
const manual = ref(blankManual())
const manualRules = {
  targetId: [{ required: true, message: '请选择设备', trigger: 'change' }],
  tplId: [{ required: true, message: '请选择模板', trigger: 'change' }]
}

function blankManual() {
  return { targetId: null, tplId: null, bizDate: null, windowStart: '', windowEnd: '', assigneeId: null, note: '' }
}

/** 后端返回 yyyy-MM-dd HH:mm:ss，列表里只显示时间 */
function timeOf(v) {
  if (!v) return '—'
  const s = String(v).replace('T', ' ')
  return s.length >= 16 ? s.slice(11, 16) : s
}

const STATUS_TAG = { PENDING: 'warning', IN_PROGRESS: 'primary', DONE: 'success', TIMEOUT: 'danger', VOID: 'info' }
const statusTag = (s) => STATUS_TAG[s] || 'info'

async function load() {
  loading.value = true
  try {
    const params = { ...query }
    if (onlyMine.value && myId.value != null) params.assigneeId = myId.value
    const data = await insTaskPage(params)
    rows.value = data.list || []
    total.value = Number(data.total || 0)
  } finally {
    loading.value = false
  }
}

function search() {
  query.page = 1
  load()
}

async function loadMeta() {
  dicts.value = (await insDicts()) || dicts.value
  tplOptions.value = (await insTemplateOptions()) || []
  userOptions.value = (await userOptionsApi()) || []
}

async function searchAssets(kw) {
  if (!kw) return
  assetLoading.value = true
  try {
    assetOptions.value = (await assetOptionsApi(kw)) || []
  } finally {
    assetLoading.value = false
  }
}

async function openDetail(row) {
  detailDrawer.value = true
  detail.value = null
  detail.value = await insTaskGet(row.id)
}

async function claim(row) {
  await insTaskClaim(row.id)
  ElMessage.success('已认领')
  load()
}

async function start(row) {
  await insTaskStart(row.id)
  ElMessage.success('已开始执行')
  load()
}

function openTransfer(row) {
  transferRow.value = row
  transferForm.toUserId = row.assigneeId || null
  transferForm.note = ''
  transferDialog.value = true
}

async function submitTransfer() {
  if (!transferForm.toUserId) {
    ElMessage.warning('请选择要转给谁')
    return
  }
  saving.value = true
  try {
    await insTaskTransfer(transferRow.value.id, transferForm.toUserId, transferForm.note || undefined)
    ElMessage.success('已转派')
    transferDialog.value = false
    load()
  } finally {
    saving.value = false
  }
}

async function voidTask(row) {
  const { value } = await ElMessageBox.prompt('作废后该任务不再计入及时率，且不可恢复。请填写作废原因：', '作废任务', {
    confirmButtonText: '确定作废',
    cancelButtonText: '取消',
    inputPlaceholder: '如：设备已停用，无需点检',
    inputValidator: (v) => (v && v.trim() ? true : '作废原因不能为空')
  })
  await insTaskVoid(row.id, value.trim())
  ElMessage.success('已作废')
  load()
}

async function release(row) {
  await ElMessageBox.confirm('释放后任务回到待认领，已填写的草稿不会保留。继续？', '释放任务', { type: 'warning' })
  await insTaskRelease(row.id)
  ElMessage.success('已释放')
  load()
}

async function generate() {
  generating.value = true
  try {
    const stat = await insTaskGenerate(query.bizDate || undefined)
    ElMessage.success(`生成完成：新建 ${stat.created} 条，刷新 ${stat.refreshed} 条，跳过 ${stat.skipped} 条`)
    load()
  } finally {
    generating.value = false
  }
}

async function runJob(name) {
  jobRunning.value = true
  try {
    const r = name === 'overdue' ? await insJobRunOverdue() : await insJobRunDeviceSweep()
    ElMessage.success(name === 'overdue' ? `已标记超时 ${r.marked} 条` : `已作废 ${r.voided} 条`)
    load()
  } finally {
    jobRunning.value = false
  }
}

function openManual() {
  manual.value = blankManual()
  manualDialog.value = true
}

async function submitManual() {
  await manualRef.value.validate()
  saving.value = true
  try {
    const id = await insTaskCreate({
      ...manual.value,
      windowStart: manual.value.windowStart || null,
      windowEnd: manual.value.windowEnd || null,
      bizDate: manual.value.bizDate || null
    })
    ElMessage.success(`任务已创建（id ${id}）`)
    manualDialog.value = false
    load()
  } finally {
    saving.value = false
  }
}

/** 导出当前页：前端直接拼 CSV，避免为一个报表接口再开后端 */
function exportCsv() {
  const head = ['任务号', '业务日', '班次', '设备', '计划', '窗口开始', '窗口结束', '执行人', '状态', '来源']
  const lines = rows.value.map((r) => [
    r.taskNo, r.bizDate, (r.slot ?? 0) + 1, r.targetName, r.planName,
    r.windowStartAt, r.windowEndAt, r.unassigned ? '待认领' : r.assigneeName, r.statusLabel, r.sourceLabel
  ].map((c) => `"${String(c ?? '').replace(/"/g, '""')}"`).join(','))
  const blob = new Blob(['\ufeff' + [head.join(','), ...lines].join('\r\n')], { type: 'text/csv;charset=utf-8' })
  const a = document.createElement('a')
  a.href = URL.createObjectURL(blob)
  a.download = `点检任务-${query.bizDate || '全部'}.csv`
  a.click()
  URL.revokeObjectURL(a.href)
}

onMounted(async () => {
  await loadMeta()
  load()
})
</script>

<style scoped>
.page-head { display: flex; justify-content: space-between; align-items: flex-start; margin-bottom: 12px; }
.head-right { display: flex; gap: 8px; }
.head-left h2 { margin: 0 0 4px; font-size: 18px; }
.sub { color: #909399; font-size: 12px; }
.sub2 { color: #909399; font-size: 12px; }
.filter-bar { display: flex; gap: 8px; align-items: center; margin-bottom: 12px; flex-wrap: wrap; }
.pager { margin-top: 12px; justify-content: flex-end; }
.ml4 { margin-left: 4px; }
.ml8 { margin-left: 8px; }
.todo { color: #e6a23c; }
.section-title { margin: 18px 0 10px; font-weight: 600; font-size: 14px; }
.log-line { display: flex; gap: 10px; align-items: baseline; flex-wrap: wrap; }
</style>
