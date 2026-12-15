<template>
  <div class="page">
    <div class="page-head">
      <div class="head-left">
        <h2>异常处理</h2>
        <span class="sub">
          从受理到关闭的全链路，每次流转留痕
          <template v-if="rows.length">（本页 {{ rows.length }} 条，其中未关闭 {{ openOnPage }} 条）</template>
        </span>
      </div>
      <div class="head-right">
        <el-button :icon="Refresh" @click="load">刷新</el-button>
        <el-button v-if="canWrite" type="primary" :icon="Plus" @click="openCreate">人工上报</el-button>
      </div>
    </div>

    <div class="filter-bar">
      <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 130px" @change="search">
        <el-option v-for="(label, code) in STATUS_LABELS" :key="code" :label="label" :value="code" />
      </el-select>
      <el-select v-model="query.level" placeholder="全部等级" clearable style="width: 120px" @change="search">
        <el-option v-for="(label, code) in LEVEL_LABELS" :key="code" :label="label" :value="code" />
      </el-select>
      <el-select v-model="query.source" placeholder="全部来源" clearable style="width: 140px" @change="search">
        <el-option v-for="(label, code) in SOURCE_LABELS" :key="code" :label="label" :value="code" />
      </el-select>
      <el-date-picker v-model="dateRange" type="daterange" value-format="YYYY-MM-DD"
                      start-placeholder="建单日从" end-placeholder="到"
                      unlink-panels style="width: 250px" @change="search" />
      <el-input v-model="query.keyword" placeholder="单号 / 标题 / 设备 / 处理人" clearable style="width: 220px"
                @keyup.enter="search" @clear="search" />
      <el-button :icon="Search" @click="search">查询</el-button>
    </div>

    <el-table v-loading="loading" :data="rows" border stripe :row-class-name="rowClass">
      <el-table-column label="异常单号" width="158">
        <template #default="{ row }">
          <span>{{ row.issueNo }}</span>
          <el-tag v-if="row.escalatedAt" size="small" type="danger" effect="plain" class="ml4">超期</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="来源" width="86">
        <template #default="{ row }">{{ row.sourceLabel || '—' }}</template>
      </el-table-column>
      <el-table-column label="设备 / 任务" min-width="150" show-overflow-tooltip>
        <template #default="{ row }">
          <div>{{ row.targetName || '—' }}</div>
          <div class="sub2">{{ row.taskNo || '—' }}</div>
        </template>
      </el-table-column>
      <el-table-column label="异常标题" min-width="180" show-overflow-tooltip>
        <template #default="{ row }">
          <div>{{ row.title }}</div>
          <div v-if="row.description" class="sub2">{{ row.description }}</div>
        </template>
      </el-table-column>
      <el-table-column label="等级" width="66" align="center">
        <template #default="{ row }">
          <el-tag :type="levelTag(row.level)" size="small"
                  :effect="row.level === 'URGENT' ? 'dark' : 'light'">{{ row.levelLabel }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="84" align="center">
        <template #default="{ row }">
          <el-tag :type="statusTag(row.status)" size="small"
                  :effect="row.status === 'OPEN' ? 'dark' : 'light'">{{ row.statusLabel }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="处理人" width="84" show-overflow-tooltip>
        <template #default="{ row }">{{ row.assigneeName || '—' }}</template>
      </el-table-column>
      <el-table-column label="要求完成" width="146">
        <template #default="{ row }">
          <div :class="{ 'overdue-text': row.overdue }">{{ dateTimeOf(row.deadline) }}</div>
          <div v-if="row.overdue" class="sub2 overdue-text">已超期</div>
        </template>
      </el-table-column>
      <el-table-column label="建单时间" width="146">
        <template #default="{ row }">{{ dateTimeOf(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="68" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openDetail(row)">详情</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination class="pager" background layout="total, sizes, prev, pager, next"
                   :total="total" :current-page="query.page" :page-size="query.size"
                   :page-sizes="[20, 50, 100]"
                   @current-change="(p) => { query.page = p; load() }"
                   @size-change="(s) => { query.size = s; query.page = 1; load() }" />

    <!-- 详情抽屉：基本信息 + 处理时间轴 + 当前状态可执行的动作 -->
    <el-drawer v-model="detailDrawer" title="异常单详情" size="720px" destroy-on-close>
      <template v-if="detail">
        <el-descriptions :column="2" border size="small">
          <el-descriptions-item label="异常单号">
            {{ detail.issueNo }}
            <el-tag v-if="detail.escalatedAt" size="small" type="danger" effect="plain" class="ml4">超期</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="状态">
            <el-tag :type="statusTag(detail.status)" size="small"
                    :effect="detail.status === 'OPEN' ? 'dark' : 'light'">{{ detail.statusLabel }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="来源">{{ detail.sourceLabel || '—' }}</el-descriptions-item>
          <el-descriptions-item label="等级">
            <el-tag :type="levelTag(detail.level)" size="small">{{ detail.levelLabel }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="设备">{{ detail.targetName || '—' }}</el-descriptions-item>
          <el-descriptions-item label="任务号">{{ detail.taskNo || '—' }}</el-descriptions-item>
          <el-descriptions-item label="处理人">{{ detail.assigneeName || '—' }}</el-descriptions-item>
          <el-descriptions-item label="建单时间">{{ dateTimeOf(detail.createdAt) }}</el-descriptions-item>
          <el-descriptions-item label="要求完成">
            <span :class="{ 'overdue-text': detail.overdue }">{{ dateTimeOf(detail.deadline) }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="受理时间">{{ dateTimeOf(detail.ackAt) }}</el-descriptions-item>
          <el-descriptions-item label="处理完成">{{ dateTimeOf(detail.resolvedAt) }}</el-descriptions-item>
          <el-descriptions-item label="关闭时间">{{ dateTimeOf(detail.closedAt) }}</el-descriptions-item>
          <el-descriptions-item v-if="detail.escalatedAt" label="超期打标" :span="2">
            {{ dateTimeOf(detail.escalatedAt) }}
          </el-descriptions-item>
          <el-descriptions-item v-if="detail.closeNote" label="关闭意见" :span="2">
            {{ detail.closeNote }}
          </el-descriptions-item>
          <el-descriptions-item label="异常标题" :span="2">{{ detail.title }}</el-descriptions-item>
          <el-descriptions-item v-if="detail.description" label="异常描述" :span="2">
            {{ detail.description }}
          </el-descriptions-item>
        </el-descriptions>

        <div class="section-title">处理时间轴（{{ detail.logs?.length || 0 }} 条）</div>
        <el-timeline v-if="detail.logs?.length" class="log-line">
          <el-timeline-item v-for="l in detail.logs" :key="l.id" :timestamp="dateTimeOf(l.createdAt)"
                            placement="top" :type="timelineType(l)">
            <div class="log-head">
              <el-tag size="small" :type="actionTag(l.action)">{{ l.actionLabel || l.action }}</el-tag>
              <template v-if="l.fromStatus && l.fromStatus !== l.toStatus">
                <span class="arrow">→</span>
                <el-tag size="small" type="info">{{ l.toStatusLabel }}</el-tag>
              </template>
              <span class="ct ml8">操作人：{{ l.operatorName || '—' }}</span>
            </div>
            <div class="log-note">{{ l.note || '—' }}</div>
          </el-timeline-item>
        </el-timeline>
        <el-empty v-else description="暂无处理记录" :image-size="60" />

        <div class="drawer-foot">
          <template v-if="canWrite">
            <el-button v-if="detail.status === 'OPEN'" type="primary" @click="openAction('ack')">受理</el-button>
            <el-button v-if="detail.status === 'ACK'" type="primary" @click="openAction('start')">开始处理</el-button>
            <el-button v-if="detail.status === 'PROCESSING'" type="primary" @click="openAction('resolve')">
              处理完成
            </el-button>
            <el-button v-if="detail.status === 'RESOLVED'" type="warning" @click="openAction('reject')">
              驳回重做
            </el-button>
            <el-button v-if="['OPEN', 'ACK', 'PROCESSING'].includes(detail.status)" plain
                       @click="openAction('cancel')">取消</el-button>
          </template>
          <!-- 关闭需要 audit 权限：无此权限时按钮直接不出现，避免点了才报 1006 -->
          <el-button v-if="canAudit && detail.status === 'RESOLVED'" type="success" @click="openAction('close')">
            关闭
          </el-button>
          <span v-if="detail.status === 'RESOLVED' && !canAudit" class="sub2 ml8">关闭异常单需 audit 权限</span>
          <span v-if="['CLOSED', 'CANCELLED'].includes(detail.status)" class="sub2">该单已结束</span>
        </div>
      </template>
    </el-drawer>

    <!-- 状态动作弹窗：按动作切标题/说明/是否必填 -->
    <el-dialog v-model="actionDialog.visible" :title="actionDialog.title" width="460px" destroy-on-close>
      <el-form label-width="88px">
        <el-form-item v-if="actionDialog.action === 'ack'" label="预计完成">
          <el-date-picker v-model="actionForm.deadline" type="datetime" value-format="YYYY-MM-DD HH:mm:ss"
                          placeholder="留空沿用建单默认时限" style="width: 100%" />
        </el-form-item>
        <el-form-item :label="actionDialog.noteLabel" :required="actionDialog.noteRequired">
          <el-input v-model="actionForm.note" type="textarea" :rows="3"
                    maxlength="1000" show-word-limit :placeholder="actionDialog.notePlaceholder" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="actionDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitAction">确定</el-button>
      </template>
    </el-dialog>

    <!-- 人工上报 -->
    <el-dialog v-model="createDialog.visible" title="人工上报异常" width="520px" destroy-on-close>
      <el-form ref="createRef" :model="createForm" :rules="createRules" label-width="88px">
        <el-form-item label="设备" prop="targetId">
          <el-select v-model="createForm.targetId" filterable remote clearable
                     :remote-method="searchAssets" :loading="assetLoading"
                     placeholder="输入设备名 / 编号搜索" style="width: 100%">
            <el-option v-for="a in assetOptions" :key="a.id"
                       :label="`${a.name}（${a.eqpNo || a.id}）`" :value="a.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="标题" prop="title">
          <el-input v-model="createForm.title" maxlength="200" placeholder="如「冷水机组异响，点检项无异常」" />
        </el-form-item>
        <el-form-item label="描述">
          <el-input v-model="createForm.description" type="textarea" :rows="3" maxlength="1000" show-word-limit
                    placeholder="现场现象、位置、可能原因（选填）" />
        </el-form-item>
        <el-form-item label="等级" prop="level">
          <el-select v-model="createForm.level" style="width: 160px">
            <el-option v-for="(label, code) in LEVEL_LABELS" :key="code" :label="label" :value="code" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createDialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitCreate">上报</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Plus, Refresh, Search } from '@element-plus/icons-vue'
import {
  insIssueAck, insIssueCancel, insIssueClose, insIssueCreate, insIssueGet, insIssuePage,
  insIssueReject, insIssueResolve, insIssueStart
} from '@/api/inspection'
import { assetOptions as assetOptionsApi } from '@/api/equipment'
import { useUserStore } from '@/store/user'

const userStore = useUserStore()
const canWrite = computed(() => userStore.hasPerm('inspection.issues', 'write'))
const canAudit = computed(() => userStore.hasPerm('inspection.issues', 'audit'))

const STATUS_LABELS = { OPEN: '待受理', ACK: '已受理', PROCESSING: '处理中', RESOLVED: '已处理', CLOSED: '已关闭', CANCELLED: '已取消' }
const LEVEL_LABELS = { LOW: '低', MEDIUM: '中', HIGH: '高', URGENT: '紧急' }
const SOURCE_LABELS = { RECORD: '点检不合格', TIMEOUT: '点检超时', CONSECUTIVE: '连续不合格', MANUAL: '人工上报' }

const loading = ref(false)
const saving = ref(false)
const assetLoading = ref(false)
const rows = ref([])
const total = ref(0)
const dateRange = ref(null)
const assetOptions = ref([])

const query = reactive({ status: null, level: null, source: null, keyword: '', page: 1, size: 20 })

const detailDrawer = ref(false)
const detail = ref(null)

const actionDialog = reactive({
  visible: false, action: '', title: '', noteLabel: '说明', noteRequired: false, notePlaceholder: ''
})
const actionForm = reactive({ note: '', deadline: null })

const createDialog = reactive({ visible: false })
const createRef = ref()
const createForm = reactive({ targetId: null, title: '', description: '', level: 'MEDIUM' })
const createRules = {
  targetId: [{ required: true, message: '请选择设备', trigger: 'change' }],
  title: [{ required: true, message: '请填写异常标题', trigger: 'blur' }]
}

const openOnPage = computed(() => rows.value.filter((r) => !['CLOSED', 'CANCELLED'].includes(r.status)).length)

// ---------------------------------------------------------------- 展示口径

function dateTimeOf(v) {
  if (!v) return '—'
  return String(v).replace('T', ' ').slice(0, 16)
}

const LEVEL_TAG = { LOW: 'info', MEDIUM: 'warning', HIGH: 'danger', URGENT: 'danger' }
const STATUS_TAG = { OPEN: 'danger', ACK: 'warning', PROCESSING: 'primary', RESOLVED: 'success', CLOSED: 'info', CANCELLED: 'info' }
const ACTION_TAG = { CREATE: 'info', ACK: 'warning', START: 'primary', RESOLVE: 'success', CLOSE: 'success', REJECT: 'warning', CANCEL: 'info', ESCALATE: 'danger' }

const levelTag = (v) => LEVEL_TAG[v] || 'info'
const statusTag = (v) => STATUS_TAG[v] || 'info'
const actionTag = (v) => ACTION_TAG[v] || 'info'

function timelineType(l) {
  if (l.action === 'CLOSE' || l.action === 'RESOLVE') return 'success'
  if (l.action === 'ESCALATE' || l.action === 'REJECT') return 'danger'
  if (l.action === 'CANCEL') return 'info'
  return 'primary'
}

function rowClass({ row }) {
  if (['CLOSED', 'CANCELLED'].includes(row.status)) return 'history-row'
  return row.overdue ? 'overdue-row' : ''
}

// ---------------------------------------------------------------- 列表

async function load() {
  loading.value = true
  try {
    const params = { ...query }
    if (dateRange.value && dateRange.value.length === 2) {
      params.dateFrom = dateRange.value[0]
      params.dateTo = dateRange.value[1]
    }
    const data = await insIssuePage(params)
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

async function openDetail(row) {
  detailDrawer.value = true
  detail.value = null
  detail.value = await insIssueGet(row.id)
}

async function reloadDetail(id) {
  detail.value = await insIssueGet(id)
}

// ---------------------------------------------------------------- 状态动作

async function openAction(kind) {
  const meta = {
    ack: { title: '受理异常单', noteLabel: '受理说明', noteRequired: false, notePlaceholder: '如「已联系工程部，预计今天内处理」（选填）' },
    start: { title: '开始处理', noteLabel: '说明', noteRequired: false, notePlaceholder: '选填' },
    resolve: { title: '处理完成', noteLabel: '处理结果', noteRequired: true, notePlaceholder: '必填：怎么处理的、换了什么件、结果如何' },
    close: { title: '关闭异常单', noteLabel: '确认意见', noteRequired: true, notePlaceholder: '必填：复核结论 / 验收情况' },
    reject: { title: '驳回重做', noteLabel: '驳回原因', noteRequired: true, notePlaceholder: '必填：退回处理人重新处理的原因' },
    cancel: { title: '取消异常单', noteLabel: '取消原因', noteRequired: false, notePlaceholder: '选填：误报 / 重复上报' }
  }[kind]
  if (kind === 'start') {
    // 开始处理没有必填项，不弹窗，直接调接口
    await runAction(kind, {})
    return
  }
  actionDialog.action = kind
  actionDialog.title = meta.title
  actionDialog.noteLabel = meta.noteLabel
  actionDialog.noteRequired = meta.noteRequired
  actionDialog.notePlaceholder = meta.notePlaceholder
  actionForm.note = ''
  actionForm.deadline = null
  actionDialog.visible = true
}

async function runAction(kind, payload) {
  if (!detail.value) return
  saving.value = true
  try {
    const calls = {
      ack: insIssueAck, start: insIssueStart, resolve: insIssueResolve,
      close: insIssueClose, reject: insIssueReject, cancel: insIssueCancel
    }
    await calls[kind](detail.value.id, payload)
    ElMessage.success('操作成功')
    actionDialog.visible = false
    await reloadDetail(detail.value.id)
    await load()
  } finally {
    saving.value = false
  }
}

async function submitAction() {
  const { action, noteRequired } = actionDialog
  const note = actionForm.note?.trim() || ''
  if (noteRequired && !note) {
    ElMessage.warning(`请填写${actionDialog.noteLabel}`)
    return
  }
  const payload = { note: note || null }
  if (action === 'ack') {
    payload.deadline = actionForm.deadline || null
  }
  await runAction(action, payload)
}

// ---------------------------------------------------------------- 人工上报

function openCreate() {
  createForm.targetId = null
  createForm.title = ''
  createForm.description = ''
  createForm.level = 'MEDIUM'
  createDialog.visible = true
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

async function submitCreate() {
  if (!createRef.value) return
  await createRef.value.validate(async (ok) => {
    if (!ok) return
    saving.value = true
    try {
      const created = await insIssueCreate({
        targetId: createForm.targetId,
        title: createForm.title.trim(),
        description: createForm.description?.trim() || null,
        level: createForm.level
      })
      ElMessage.success('已上报异常单 ' + (created?.issueNo || ''))
      createDialog.visible = false
      await load()
    } finally {
      saving.value = false
    }
  })
}

onMounted(load)
</script>

<style scoped>
.page-head { display: flex; justify-content: space-between; align-items: flex-start; margin-bottom: 12px; }
.head-right { display: flex; gap: 8px; align-items: center; }
.head-left h2 { margin: 0 0 4px; font-size: 18px; }
.sub { color: #909399; font-size: 12px; }
.sub2 { color: #909399; font-size: 12px; }
.filter-bar { display: flex; gap: 8px; align-items: center; margin-bottom: 12px; flex-wrap: wrap; }
.pager { margin-top: 12px; justify-content: flex-end; }
.ml4 { margin-left: 4px; }
.ml8 { margin-left: 8px; }
.section-title { margin: 18px 0 10px; font-weight: 600; font-size: 14px; }
.drawer-foot { margin-top: 18px; padding-top: 12px; border-top: 1px solid #ebeef5; text-align: right; }
.overdue-text { color: #f56c6c; font-weight: 600; }
.log-line { padding-left: 4px; margin-top: 4px; }
.log-head { display: flex; align-items: center; gap: 4px; flex-wrap: wrap; }
.log-head .arrow { color: #909399; }
.log-head .ct { color: #909399; font-size: 12px; }
.log-note { margin-top: 4px; color: #606266; font-size: 13px; line-height: 1.6; white-space: pre-wrap; }

/* 超期未关闭整行淡红（左红条），已结束整行灰 */
:deep(.overdue-row) > td { background-color: #fef0f0 !important; }
:deep(.overdue-row) > td:first-child { box-shadow: inset 3px 0 0 #f56c6c; }
:deep(.history-row) > td { color: #a8abb2; background-color: #fafafa !important; }
</style>
