<template>
  <div class="page">
    <div class="page-head">
      <div class="head-left">
        <h2>任务管理</h2>
        <span class="sub">工程运维重要任务：谁做、何时做、进度多少、交什么交付物</span>
      </div>
      <div class="head-right">
        <el-button v-if="canImport" @click="openImport">Excel 导入</el-button>
        <el-button v-if="canImport" @click="onTemplate">下载模板</el-button>
        <el-button v-if="canExport" @click="onExport">导出</el-button>
        <el-button v-if="canWrite" type="primary" :icon="Plus" @click="openForm(null)">新增任务</el-button>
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
      <el-input v-model="query.keyword" placeholder="名称 / 编号 / 责任人 / 描述" clearable style="width: 210px" @keyup.enter="reload" />
      <el-select v-model="query.taskType" placeholder="全部类型" clearable style="width: 120px">
        <el-option v-for="t in types" :key="t.value" :label="t.label" :value="t.value" />
      </el-select>
      <el-select v-model="query.priority" placeholder="全部优先级" clearable style="width: 110px">
        <el-option v-for="p in priorities" :key="p.value" :label="p.label" :value="p.value" />
      </el-select>
      <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 110px">
        <el-option v-for="s in statuses" :key="s.value" :label="s.label" :value="s.value" />
      </el-select>
      <el-checkbox v-model="query.overdueOnly">只看逾期</el-checkbox>
      <el-checkbox v-model="query.missingDeliverableOnly">只看交付物不全</el-checkbox>
      <el-button @click="onReset">重置</el-button>
    </div>

    <el-table :data="rows" v-loading="loading" size="small" border class="tbl" height="calc(100vh - 300px)"
              empty-text="还没有任务，点右上角新增或用 Excel 导入">
      <el-table-column label="编号" width="52" align="center" fixed class-name="idx-col" type="index" />
      <el-table-column label="任务" min-width="200" fixed>
        <template #default="{ row }">
          <div class="nm">
            <span class="no">{{ row.taskNo }}</span>
            <span class="nm-t">{{ row.name }}</span>
          </div>
          <div class="ct" :title="row.description">{{ row.description || '—' }}</div>
        </template>
      </el-table-column>
      <el-table-column label="类型" width="92" align="center">
        <template #default="{ row }">
          <el-tag size="small" effect="plain">{{ row.taskTypeLabel }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="优先级" width="80" align="center">
        <template #default="{ row }">
          <span :class="['pri', 'pri-' + row.priority]">{{ row.priority }}</span>
        </template>
      </el-table-column>
      <el-table-column label="责任人" width="90" show-overflow-tooltip>
        <template #default="{ row }">{{ row.ownerName || '—' }}</template>
      </el-table-column>
      <el-table-column label="计划时间" width="170">
        <template #default="{ row }">
          <div class="dt">{{ row.planStart || '未定' }} ~ {{ row.planEnd }}</div>
        </template>
      </el-table-column>
      <el-table-column label="进度" width="130">
        <template #default="{ row }">
          <el-progress :percentage="row.progress || 0" :stroke-width="8"
                       :color="row.progress >= 100 ? '#67c23a' : '#409eff'" />
        </template>
      </el-table-column>
      <el-table-column label="状态" width="90" align="center">
        <template #default="{ row }">
          <el-tag size="small" :type="statusTag(row)">{{ statusText(row) }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="交付物" width="88" align="center">
        <template #default="{ row }">
          <span v-if="row.missingCount > 0" class="miss">缺 {{ row.missingCount }} 项</span>
          <span v-else class="ok">齐全 {{ row.deliverableCount }} 项</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="200" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openDetail(row)">详情</el-button>
          <el-button v-if="canWrite && row.status === 'TODO'" link type="primary" @click="onStart(row)">开始</el-button>
          <el-button v-if="canWrite && !isTerminal(row.status)" link type="primary" @click="openProgress(row)">上报</el-button>
          <el-dropdown v-if="canWrite || canDelete" trigger="click" style="margin-left: 4px" @command="(c) => onAction(c, row)">
            <el-button link type="primary">更多</el-button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item v-if="canWrite && !isTerminal(row.status)" command="complete">完成</el-dropdown-item>
                <el-dropdown-item v-if="canWrite && row.status !== 'CANCELLED'" command="rollback">进度调整</el-dropdown-item>
                <el-dropdown-item v-if="canWrite && !isTerminal(row.status)" command="edit">编辑</el-dropdown-item>
                <el-dropdown-item v-if="canDelete && !isTerminal(row.status)" command="cancel" divided>取消任务</el-dropdown-item>
                <el-dropdown-item v-if="canDelete" command="delete" divided>删除</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </template>
      </el-table-column>
    </el-table>

    <div class="pager">
      <el-pagination background layout="total, prev, pager, next, sizes" :total="total"
                     v-model:current-page="query.page" v-model:page-size="query.size"
                     :page-sizes="[20, 50, 100]" @current-change="load" @size-change="onSizeChange" />
    </div>

    <!-- 详情抽屉 -->
    <el-drawer v-model="detailVisible" :title="detail?.taskNo + ' · ' + detail?.name" size="640px">
      <div v-if="detail" class="detail">
        <el-descriptions :column="2" border size="small">
          <el-descriptions-item label="状态">{{ statusText(detail) }}</el-descriptions-item>
          <el-descriptions-item label="进度">{{ detail.progress || 0 }}%</el-descriptions-item>
          <el-descriptions-item label="类型">{{ detail.taskTypeLabel }}</el-descriptions-item>
          <el-descriptions-item label="优先级">{{ detail.priorityLabel }}</el-descriptions-item>
          <el-descriptions-item label="责任人">{{ detail.ownerName }}</el-descriptions-item>
          <el-descriptions-item label="计划时间">{{ detail.planStart || '未定' }} ~ {{ detail.planEnd }}</el-descriptions-item>
          <el-descriptions-item label="实际开始">{{ fmt(detail.actualStart) || '—' }}</el-descriptions-item>
          <el-descriptions-item label="实际完成">{{ fmt(detail.actualEnd) || '—' }}</el-descriptions-item>
          <el-descriptions-item label="关联工程">{{ detail.projectName || '—' }}</el-descriptions-item>
          <el-descriptions-item label="关联设备">{{ detail.eqpName || '—' }}</el-descriptions-item>
          <el-descriptions-item label="关联维保" :span="2">{{ detail.itemName || '—' }}</el-descriptions-item>
          <el-descriptions-item label="任务描述" :span="2">{{ detail.description || '—' }}</el-descriptions-item>
          <el-descriptions-item label="备注" :span="2">{{ detail.remark || '—' }}</el-descriptions-item>
        </el-descriptions>

        <div class="d-head">
          <span>进度历史</span>
          <el-button v-if="canWrite && !isTerminal(detail.status)" size="small" type="primary" plain @click="openProgress(detail)">上报进度</el-button>
        </div>
        <el-timeline v-if="detail.progressList && detail.progressList.length" class="timeline">
          <el-timeline-item v-for="p in detail.progressList" :key="p.id" :type="p.rollbackFlag ? 'warning' : (p.progress >= 100 ? 'success' : 'primary')"
                            :timestamp="p.reportDate + (p.submittedBy ? ' · ' + p.submittedBy : '')">
            <div>
              <b>{{ p.progress }}%</b>
              <span v-if="p.rollbackFlag" class="rb">进度调整：{{ p.rollbackReason }}</span>
              <span v-else>{{ p.note || '' }}</span>
            </div>
          </el-timeline-item>
        </el-timeline>
        <el-empty v-else description="还没有进度记录" :image-size="60" />

        <div class="d-head">
          <span>交付物</span>
          <el-button v-if="canDeliverableWrite && !isTerminal(detail.status)" size="small" type="primary" plain @click="openDeliverable(null)">新增交付物</el-button>
        </div>
        <el-table :data="detail.deliverables || []" size="small" border empty-text="暂无交付物">
          <el-table-column prop="name" label="名称" min-width="140" />
          <el-table-column label="类型" width="70" align="center">
            <template #default="{ row }">{{ row.deliverableTypeLabel }}</template>
          </el-table-column>
          <el-table-column label="必备" width="56" align="center">
            <template #default="{ row }">{{ row.requiredFlag ? '是' : '否' }}</template>
          </el-table-column>
          <el-table-column label="状态" width="80" align="center">
            <template #default="{ row }">
              <el-tag size="small" :type="delStatusTag(row.status)">{{ row.statusLabel }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="180" fixed="right">
            <template #default="{ row }">
              <template v-if="canDeliverableWrite && !isTerminal(detail.status)">
                <el-button v-if="row.status !== 'ACCEPTED'" link type="primary" @click="onDelSubmit(row)">提交</el-button>
                <el-button v-if="row.status === 'SUBMITTED'" link type="success" @click="onDelAccept(row)">验收</el-button>
                <el-button v-if="row.status === 'SUBMITTED'" link type="warning" @click="onDelReject(row)">驳回</el-button>
                <el-button link type="primary" @click="openDeliverable(row)">编辑</el-button>
                <el-button link type="danger" @click="onDelDelete(row)">删</el-button>
              </template>
              <template v-else-if="row.fileName">
                <el-button link type="primary" @click="onDelPreview(row)">预览</el-button>
                <el-button link type="primary" @click="onDelDownload(row)">下载</el-button>
              </template>
              <span v-else>—</span>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </el-drawer>

    <!-- 新增/编辑弹窗 -->
    <el-dialog v-model="formVisible" :title="editRow ? '编辑任务' : '新增任务'" width="640px" :close-on-click-modal="false">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="96px">
        <el-form-item label="任务名称" prop="name">
          <el-input v-model="form.name" maxlength="200" placeholder="如：冬季供暖前中央空调系统全面检修" />
        </el-form-item>
        <el-form-item label="任务类型">
          <el-select v-model="form.taskType" style="width: 100%">
            <el-option v-for="t in types" :key="t.value" :label="t.label" :value="t.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="优先级">
          <el-radio-group v-model="form.priority">
            <el-radio-button v-for="p in priorities" :key="p.value" :value="p.value">{{ p.label }}</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="责任人" prop="ownerName">
          <el-input v-model="form.ownerName" maxlength="64" placeholder="姓名或班组" />
        </el-form-item>
        <el-form-item label="计划时间" prop="planEnd">
          <div class="range">
            <el-date-picker v-model="form.planStart" type="date" value-format="YYYY-MM-DD" placeholder="开始" style="width: 45%" />
            <span class="sep">~</span>
            <el-date-picker v-model="form.planEnd" type="date" value-format="YYYY-MM-DD" placeholder="结束" style="width: 45%" />
          </div>
        </el-form-item>
        <el-form-item label="关联工程">
          <el-input v-model="form.projectName" maxlength="200" placeholder="工程名称（可选）" />
        </el-form-item>
        <el-form-item label="关联设备">
          <el-input v-model="form.eqpName" maxlength="200" placeholder="设备名称（可选）" />
        </el-form-item>
        <el-form-item label="关联维保">
          <el-input v-model="form.itemName" maxlength="200" placeholder="维保项目名称（可选）" />
        </el-form-item>
        <el-form-item label="任务描述">
          <el-input v-model="form.description" type="textarea" :rows="3" maxlength="2000" placeholder="干什么、做到什么程度" />
        </el-form-item>
        <el-form-item label="成果小结">
          <el-input v-model="form.resultSummary" maxlength="500" placeholder="可选，完成后填写成果/结论" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" maxlength="500" />
        </el-form-item>
        <el-form-item v-if="!editRow" label="初始交付物">
          <div class="del-list">
            <div v-for="(d, i) in form.deliverables" :key="i" class="del-row">
              <el-input v-model="d.name" maxlength="200" placeholder="交付物名称，如：检修报告" />
              <el-select v-model="d.deliverableType" style="width: 110px">
                <el-option v-for="t in deliverableTypes" :key="t.value" :label="t.label" :value="t.value" />
              </el-select>
              <el-checkbox v-model="d.requiredFlag" :true-value="1" :false-value="0">必备</el-checkbox>
              <el-button link type="danger" @click="form.deliverables.splice(i, 1)">移除</el-button>
            </div>
            <el-button link type="primary" @click="addDeliverableRow">+ 添加交付物</el-button>
            <div class="del-tip">名称留空的交付物不会创建；必备交付物全部验收后才能上报 100% / 完成任务。</div>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onSave">保存</el-button>
      </template>
    </el-dialog>

    <!-- 进度上报弹窗 -->
    <el-dialog v-model="progressVisible" title="上报进度" width="460px" :close-on-click-modal="false">
      <el-form label-width="80px">
        <el-form-item label="进度">
          <el-slider v-model="progressForm.progress" :min="Number(progressRow?.progress || 0)" :max="100" show-input />
        </el-form-item>
        <el-form-item label="日期">
          <el-date-picker v-model="progressForm.reportDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="progressForm.note" type="textarea" :rows="2" maxlength="1000" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="progressVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onProgressSave">提交</el-button>
      </template>
    </el-dialog>

    <!-- 进度回退弹窗 -->
    <el-dialog v-model="rollbackVisible" title="进度调整（需管理密码）" width="460px" :close-on-click-modal="false">
      <div class="tip">下调进度需管理密码授权，且会记录原因。已完成的任务回退到 100% 以下会回到「进行中」并清空实际完成时间；回退目标最高 99%，要完成任务请走「完成」或上报 100%。</div>
      <el-form label-width="80px">
        <el-form-item label="新进度">
          <el-slider v-model="rollbackForm.progress" :min="0" :max="99" show-input />
        </el-form-item>
        <el-form-item label="原因" required>
          <el-input v-model="rollbackForm.reason" type="textarea" :rows="2" maxlength="500" placeholder="必填" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="rollbackVisible = false">取消</el-button>
        <el-button type="warning" :loading="saving" @click="onRollbackSave">确认调整</el-button>
      </template>
    </el-dialog>

    <!-- 交付物弹窗 -->
    <el-dialog v-model="deliverableVisible" :title="editDeliverable ? '编辑交付物' : '新增交付物'" width="460px" :close-on-click-modal="false">
      <el-form label-width="80px">
        <el-form-item label="名称" required>
          <el-input v-model="deliverableForm.name" maxlength="200" placeholder="如：检修报告" />
        </el-form-item>
        <el-form-item label="类型">
          <el-select v-model="deliverableForm.deliverableType" style="width: 100%">
            <el-option v-for="t in deliverableTypes" :key="t.value" :label="t.label" :value="t.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="是否必备">
          <el-switch v-model="deliverableForm.requiredFlag" :active-value="1" :inactive-value="0" />
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="deliverableForm.remark" maxlength="500" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="deliverableVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onDeliverableSave">保存</el-button>
      </template>
    </el-dialog>

    <!-- 提交交付物（隐藏的文件选择） -->
    <input ref="delFileInput" type="file" style="display: none" @change="onDelFileChange" />

    <!-- 导入弹窗 -->
    <el-dialog v-model="importVisible" title="导入任务" width="660px" :close-on-click-modal="false">
      <div class="import-tip">
        按「任务编号 / 任务名称 / 任务类型 / 优先级 / 责任人 / 计划开始 / 计划结束 / 任务描述 / 备注」识别列（请使用下载的导入模板）。
        任务编号留空自动生成；填写则按编号匹配（编号含已删除均不可复用）。
        未填编号按「任务名称 + 责任人」匹配；不勾选覆盖则跳过，已完成/已取消任务不能覆盖。
        进度与状态由系统流程推进，不在导入列中；不合法的行会返回行号与原因，其余行正常入库。
      </div>
      <el-upload drag :auto-upload="false" :show-file-list="false" :on-change="onFileChange" accept=".xlsx,.xls">
        <el-icon class="up-icon"><UploadFilled /></el-icon>
        <div class="el-upload__text">把 Excel 拖到这里，或<em>点击选择</em></div>
      </el-upload>
      <div v-if="importFile" class="picked">已选择：{{ importFile.name }}</div>
      <el-checkbox v-model="importOverwrite" class="ov">覆盖同名任务（已完成/已取消会被跳过，其余同名任务的字段会被覆盖）</el-checkbox>
      <div v-if="importResult" class="import-result">
        <div class="res-line">
          共 {{ importResult.total }} 行 ·
          <span class="ok">新增 {{ importResult.created }}</span> ·
          <span class="warn">覆盖 {{ importResult.updated }}</span> ·
          <span class="skip">跳过 {{ importResult.skipped }}</span>
        </div>
        <el-table v-if="importResult.errors && importResult.errors.length" :data="importResult.errors" size="small" border max-height="220" class="err-tbl">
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
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, UploadFilled } from '@element-plus/icons-vue'
import {
  dashboard, deliverableAccept, deliverableBlobUrl, deliverableCreate, deliverableDelete,
  deliverableDownload, deliverableReject, deliverableSubmit, deliverableUpdate, meta,
  taskCancel, taskComplete, taskCreate, taskDelete, taskExport, taskGet, taskImport,
  taskPage, taskProgress, taskRollback, taskStart, taskTemplate, taskUpdate
} from '@/api/task'
import { useUserStore } from '@/store/user'

const userStore = useUserStore()
// 任务与交付物是后端两个独立子模块权限：分别判定，避免只授一个却露出另一组写按钮
const canWrite = computed(() => userStore.hasPerm('task.tasks', 'write'))
const canDelete = computed(() => userStore.hasPerm('task.tasks', 'delete'))
const canImport = computed(() => userStore.hasPerm('task.tasks', 'import'))
const canExport = computed(() => userStore.hasPerm('task.tasks', 'export'))
const canDeliverableWrite = computed(() => userStore.hasPerm('task.deliverables', 'write'))

const isTerminal = (status) => status === 'DONE' || status === 'CANCELLED'

/** 本地日期 YYYY-MM-DD（不用 toISOString：UTC+8 凌晨会变成前一天） */
function todayStr() {
  const d = new Date()
  const pad = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}

/** 确认框取消不抛未捕获 rejection */
async function confirmAction(message, title, opts = {}) {
  try {
    await ElMessageBox.confirm(message, title, { type: 'warning', ...opts })
    return true
  } catch (e) {
    return false
  }
}

const loading = ref(false)
const saving = ref(false)
const rows = ref([])
const total = ref(0)
const stats = ref({})

const types = ref([])
const priorities = ref([])
const statuses = ref([])
const deliverableTypes = ref([])

const query = reactive({
  page: 1, size: 20, keyword: '', taskType: '', priority: '', status: '',
  overdueOnly: false, missingDeliverableOnly: false
})

const statCards = computed(() => [
  { key: 'total', label: '任务总数', value: stats.value.total ?? 0, unit: '项', cls: '', extra: '完成率 ' + (stats.value.doneRateLabel || '-') },
  { key: 'doing', label: '进行中', value: stats.value.doing ?? 0, unit: '项', cls: '', extra: `已完成 ${stats.value.done ?? 0} 项` },
  { key: 'overdue', label: '已逾期', value: stats.value.overdue ?? 0, unit: '项', cls: 'danger', extra: '计划结束已过且未完成' },
  { key: 'expiring', label: '近 7 天到期', value: stats.value.expiring7 ?? 0, unit: '项', cls: 'warn', extra: '含今天起 7 天内' },
  { key: 'done', label: '已完成', value: stats.value.done ?? 0, unit: '项', cls: 'ok', extra: '进度 100% 或手动完成' }
])

function statusText(row) {
  if (row.overdue) return '已逾期'
  return row.statusLabel || row.status
}

function statusTag(row) {
  if (row.overdue) return 'danger'
  if (row.status === 'DONE') return 'success'
  if (row.status === 'DOING') return 'primary'
  if (row.status === 'CANCELLED') return 'info'
  return 'info'
}

function delStatusTag(status) {
  if (status === 'ACCEPTED') return 'success'
  if (status === 'SUBMITTED') return 'primary'
  if (status === 'REJECTED') return 'danger'
  return 'info'
}

function fmt(s) {
  if (!s) return ''
  return String(s).replace('T', ' ').substring(0, 16)
}

async function load() {
  loading.value = true
  try {
    const data = await taskPage(query)
    rows.value = data.list || []
    total.value = data.total || 0
  } finally {
    loading.value = false
  }
}

async function loadStats() {
  try {
    stats.value = (await dashboard()) || {}
  } catch (e) {
    stats.value = {}
  }
}

async function reload() {
  query.page = 1
  await Promise.all([load(), loadStats()])
}

function onReset() {
  query.keyword = ''
  query.taskType = ''
  query.priority = ''
  query.status = ''
  query.overdueOnly = false
  query.missingDeliverableOnly = false
  reload()
}

function onSizeChange() {
  query.page = 1
  load()
}

// ---------------------------------------------------------------- 详情
const detailVisible = ref(false)
const detail = ref(null)

async function openDetail(row) {
  detailVisible.value = true
  detail.value = null
  try {
    detail.value = await taskGet(row.id)
  } catch (e) {
    detailVisible.value = false
  }
}

// ---------------------------------------------------------------- 表单
const formVisible = ref(false)
const editRow = ref(null)
const formRef = ref(null)
const form = reactive({
  name: '', taskType: 'OTHER', priority: 'P2', ownerName: '',
  planStart: '', planEnd: '', projectName: '', eqpName: '', itemName: '',
  description: '', resultSummary: '', remark: '',
  // 关联 ID 不进输入框但必须随编辑回传，否则后端 apply 会把关联清空
  ownerUserId: null, projectId: null, eqpId: null, itemId: null,
  deliverables: []
})
const emptyDeliverable = () => ({ name: '', deliverableType: 'OTHER', requiredFlag: 1 })
function addDeliverableRow() {
  form.deliverables.push(emptyDeliverable())
}
const rules = {
  name: [{ required: true, message: '请填写任务名称', trigger: 'blur' }],
  ownerName: [{ required: true, message: '请填写责任人', trigger: 'blur' }],
  planEnd: [{ required: true, message: '请选择计划结束日期', trigger: 'change' }]
}

function openForm(row) {
  editRow.value = row
  if (row) {
    Object.assign(form, {
      name: row.name, taskType: row.taskType, priority: row.priority, ownerName: row.ownerName,
      planStart: row.planStart, planEnd: row.planEnd, projectName: row.projectName,
      eqpName: row.eqpName, itemName: row.itemName, description: row.description,
      resultSummary: row.resultSummary || '', remark: row.remark,
      ownerUserId: row.ownerUserId ?? null, projectId: row.projectId ?? null,
      eqpId: row.eqpId ?? null, itemId: row.itemId ?? null,
      deliverables: []
    })
  } else {
    Object.assign(form, {
      name: '', taskType: 'OTHER', priority: 'P2', ownerName: '',
      planStart: '', planEnd: '', projectName: '', eqpName: '', itemName: '',
      description: '', resultSummary: '', remark: '',
      ownerUserId: null, projectId: null, eqpId: null, itemId: null,
      deliverables: []
    })
  }
  formVisible.value = true
}

async function onSave() {
  try {
    await formRef.value.validate()
  } catch (e) {
    return
  }
  saving.value = true
  try {
    const body = { ...form }
    // 编辑不提交交付物清单（后端 update 不处理 deliverables）
    if (editRow.value) delete body.deliverables
    else body.deliverables = form.deliverables.filter((d) => (d.name || '').trim())
    if (editRow.value) {
      await taskUpdate(editRow.value.id, body)
      ElMessage.success('已保存')
    } else {
      await taskCreate(body)
      ElMessage.success('已创建')
    }
    formVisible.value = false
    await reload()
  } catch (e) {
    /* 请求拦截器已提示 */
  } finally {
    saving.value = false
  }
}

// ---------------------------------------------------------------- 行操作
async function onStart(row) {
  try {
    await taskStart(row.id)
    ElMessage.success('已开始')
    await reload()
  } catch (e) { /* 请求拦截器已提示 */ }
}

const progressVisible = ref(false)
const progressRow = ref(null)
const progressForm = reactive({ progress: 0, reportDate: '', note: '' })

function openProgress(row) {
  progressRow.value = row
  progressForm.progress = row.progress || 0
  progressForm.reportDate = todayStr()
  progressForm.note = ''
  progressVisible.value = true
}

async function onProgressSave() {
  saving.value = true
  try {
    await taskProgress(progressRow.value.id, progressForm)
    ElMessage.success('已上报进度')
    progressVisible.value = false
    if (detailVisible.value) await openDetail(progressRow.value)
    await reload()
  } catch (e) {
    /* 请求拦截器已提示 */
  } finally {
    saving.value = false
  }
}

const rollbackVisible = ref(false)
const rollbackRow = ref(null)
const rollbackForm = reactive({ progress: 0, reason: '' })

async function onAction(cmd, row) {
  if (cmd === 'complete') return onComplete(row)
  if (cmd === 'rollback') return openRollback(row)
  if (cmd === 'edit') return openForm(row)
  if (cmd === 'cancel') return onCancel(row)
  if (cmd === 'delete') return onDelete(row)
}

async function onComplete(row) {
  if (!(await confirmAction(
    `完成任务前会校验必备交付物是否已验收。确定完成「${row.name}」吗？`, '完成任务'))) return
  try {
    const res = await taskComplete(row.id)
    ElMessage.success('已完成')
    if (detailVisible.value) detail.value = res
    await reload()
  } catch (e) { /* 请求拦截器已提示 */ }
}

function openRollback(row) {
  rollbackRow.value = row
  // 回退目标最高 99%（后端也拒绝 100%：要完成请走完成或上报）
  rollbackForm.progress = Math.min(Number(row.progress || 0), 99)
  rollbackForm.reason = ''
  rollbackVisible.value = true
}

async function onRollbackSave() {
  if (!rollbackForm.reason.trim()) {
    ElMessage.warning('请填写回退原因')
    return
  }
  saving.value = true
  try {
    await taskRollback(rollbackRow.value.id, rollbackForm)
    ElMessage.success('已调整进度')
    rollbackVisible.value = false
    if (detailVisible.value) await openDetail(rollbackRow.value)
    await reload()
  } catch (e) {
    /* 请求拦截器已提示 */
  } finally {
    saving.value = false
  }
}

async function onCancel(row) {
  let value = ''
  try {
    const res = await ElMessageBox.prompt('取消后不可恢复，请填写取消原因', '取消任务', {
      confirmButtonText: '确认取消', inputPlaceholder: '取消原因（必填）',
      inputValidator: (v) => (v && v.trim() ? true : '原因不能为空')
    })
    value = res.value
  } catch (e) {
    return
  }
  try {
    await taskCancel(row.id, value)
    ElMessage.success('已取消')
    await reload()
  } catch (e) { /* 请求拦截器已提示 */ }
}

async function onDelete(row) {
  if (!(await confirmAction(
    `删除「${row.name}」后交付物与进度一并删除，不可恢复。确定删除吗？`, '删除任务',
    { confirmButtonText: '删除' }))) return
  try {
    await taskDelete(row.id)
    ElMessage.success('已删除')
    await reload()
  } catch (e) { /* 请求拦截器已提示 */ }
}

async function onExport() {
  try {
    await taskExport(query)
  } catch (e) { /* 请求拦截器已提示 */ }
}

async function onTemplate() {
  try {
    await taskTemplate()
  } catch (e) { /* 请求拦截器已提示 */ }
}

// ---------------------------------------------------------------- 交付物
const deliverableVisible = ref(false)
const editDeliverable = ref(null)
const deliverableForm = reactive({ name: '', deliverableType: 'OTHER', requiredFlag: 1, remark: '' })
const delFileInput = ref(null)
const submittingDeliverable = ref(null)

function openDeliverable(row) {
  editDeliverable.value = row
  if (row) {
    Object.assign(deliverableForm, {
      name: row.name, deliverableType: row.deliverableType, requiredFlag: row.requiredFlag, remark: row.remark
    })
  } else {
    Object.assign(deliverableForm, { name: '', deliverableType: 'OTHER', requiredFlag: 1, remark: '' })
  }
  deliverableVisible.value = true
}

async function onDeliverableSave() {
  if (!deliverableForm.name.trim()) {
    ElMessage.warning('请填写交付物名称')
    return
  }
  saving.value = true
  try {
    if (editDeliverable.value) {
      await deliverableUpdate(editDeliverable.value.id, deliverableForm)
    } else {
      await deliverableCreate(detail.value.id, deliverableForm)
    }
    ElMessage.success('已保存')
    deliverableVisible.value = false
    detail.value = await taskGet(detail.value.id)
  } catch (e) {
    /* 请求拦截器已提示 */
  } finally {
    saving.value = false
  }
}

function onDelSubmit(row) {
  submittingDeliverable.value = row
  delFileInput.value.value = ''
  delFileInput.value.click()
}

async function onDelFileChange(e) {
  const file = e.target.files && e.target.files[0]
  if (!file || !submittingDeliverable.value) return
  try {
    await deliverableSubmit(submittingDeliverable.value.id, file)
    ElMessage.success('已提交交付物')
    detail.value = await taskGet(detail.value.id)
  } catch (err) {
    /* 请求拦截器已提示 */
  } finally {
    submittingDeliverable.value = null
    e.target.value = ''
  }
}

async function onDelAccept(row) {
  try {
    await deliverableAccept(row.id)
    ElMessage.success('已验收')
    detail.value = await taskGet(detail.value.id)
  } catch (e) { /* 请求拦截器已提示 */ }
}

async function onDelReject(row) {
  try {
    await deliverableReject(row.id)
    ElMessage.success('已驳回')
    detail.value = await taskGet(detail.value.id)
  } catch (e) { /* 请求拦截器已提示 */ }
}

async function onDelDelete(row) {
  if (!(await confirmAction(`确定删除交付物「${row.name}」吗？`, '删除交付物', { confirmButtonText: '删除' }))) return
  try {
    await deliverableDelete(row.id)
    ElMessage.success('已删除')
    detail.value = await taskGet(detail.value.id)
  } catch (e) { /* 请求拦截器已提示 */ }
}

async function onDelPreview(row) {
  try {
    const url = await deliverableBlobUrl(row.id)
    window.open(url, '_blank')
  } catch (e) { /* 请求拦截器已提示 */ }
}

async function onDelDownload(row) {
  try {
    await deliverableDownload(row.id, row.fileName || 'deliverable')
  } catch (e) { /* 请求拦截器已提示 */ }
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
  if (importOverwrite.value) {
    const go = await confirmAction(
      '已勾选覆盖同名任务：已完成/已取消的任务会被跳过并记错误，其余同名同责任人的任务字段会被本次表格覆盖（进度与状态保留）。确定继续导入吗？',
      '覆盖导入确认')
    if (!go) return
  }
  importing.value = true
  try {
    importResult.value = await taskImport(importFile.value, importOverwrite.value)
    ElMessage.success(`导入完成：新增 ${importResult.value.created}，覆盖 ${importResult.value.updated}，跳过 ${importResult.value.skipped}`)
    await reload()
  } catch (e) {
    /* 请求拦截器已提示 */
  } finally {
    importing.value = false
  }
}

onMounted(async () => {
  try {
    const m = await meta()
    types.value = m.types || []
    priorities.value = m.priorities || []
    statuses.value = (m.statuses || []).filter((s) => s.value !== 'OVERDUE')
    deliverableTypes.value = m.deliverableTypes || []
  } catch (e) {
    /* ignore */
  }
  await reload()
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
.tbl :deep(.el-table__cell) {
  padding: 4px 0;
}
.nm {
  display: flex;
  gap: 6px;
  align-items: baseline;
}
.no {
  color: #909399;
  font-size: 11px;
  white-space: nowrap;
}
.nm-t {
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
.dt {
  font-size: 12px;
  color: #606266;
}
.pri {
  font-weight: 700;
}
.pri-P0 {
  color: #f56c6c;
}
.pri-P1 {
  color: #e6a23c;
}
.pri-P2 {
  color: #409eff;
}
.pri-P3 {
  color: #909399;
}
.miss {
  color: #f56c6c;
  font-size: 12px;
}
.ok {
  color: #67c23a;
  font-size: 12px;
}
.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 10px;
}
.detail {
  padding: 0 4px;
}
.d-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin: 18px 0 10px;
  font-weight: 600;
}
.timeline {
  padding-left: 4px;
}
.rb {
  color: #e6a23c;
}
.range {
  display: flex;
  gap: 8px;
  align-items: center;
  width: 100%;
}
.sep {
  color: #909399;
}
.tip {
  font-size: 12px;
  color: #909399;
  line-height: 1.7;
  margin-bottom: 12px;
}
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
.del-list {
  width: 100%;
}
.del-row {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 6px;
}
.del-tip {
  font-size: 12px;
  color: #909399;
  line-height: 1.5;
}
</style>
