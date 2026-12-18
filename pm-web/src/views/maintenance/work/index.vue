<template>
  <div class="page" v-loading="loading">
    <div class="page-head">
      <div class="head-left">
        <el-button link :icon="ArrowLeft" @click="$router.back()">返回</el-button>
        <h2>作业详情</h2>
        <el-tag v-if="work.status" :type="statusType" size="small">{{ work.statusLabel }}</el-tag>
        <el-tag v-if="work.overdue" type="danger" size="small" effect="plain">已逾期</el-tag>
      </div>
      <div class="head-right">
        <el-button :icon="Document" @click="openReport">维保报告</el-button>
        <el-button v-if="canWrite && work.status !== 'DONE'" type="success" @click="onComplete">标记完成</el-button>
        <el-button v-if="canWrite && work.status !== 'DONE'" type="warning" @click="onDelay">标记延期</el-button>
        <el-button v-if="canWrite && work.status === 'DONE'" type="info" @click="onUndo">撤销完成</el-button>
        <el-button v-if="canWrite" type="primary" :loading="saving" @click="save">保存登记</el-button>
      </div>
    </div>

    <div class="grid">
      <el-card shadow="never" class="card">
        <template #header><span class="card-title">作业信息</span></template>
        <div class="info">
          <div class="row"><span class="k">维保项目</span><span class="v strong">{{ work.itemName }}</span></div>
          <div class="row"><span class="k">所属系统</span><span class="v">{{ work.systemLabel }}</span></div>
          <div class="row"><span class="k">执行方式</span><span class="v">{{ work.modeLabel }}</span></div>
          <div class="row"><span class="k">维保周期</span><span class="v">{{ work.cycleLabel }}</span></div>
          <div class="row">
            <span class="k">计划日期</span>
            <span class="v">{{ work.planDate }} {{ work.weekLabel }}
              <em v-if="work.half">（{{ work.half }}）</em>
            </span>
          </div>
          <div class="row"><span class="k">执行责任方</span><span class="v">{{ work.owner || '-' }}</span></div>
          <div class="row" v-if="work.vendor"><span class="k">维保单位</span><span class="v">{{ work.vendor }}</span></div>
          <div class="row" v-if="work.contractNo"><span class="k">合同编号</span><span class="v">{{ work.contractNo }}</span></div>
          <div class="row content"><span class="k">维保内容</span><span class="v">{{ work.content || '-' }}</span></div>
        </div>
      </el-card>

      <el-card shadow="never" class="card">
        <template #header><span class="card-title">现场登记</span></template>
        <el-form label-width="86px">
          <el-form-item label="作业状态">
            <el-radio-group v-model="form.status" :disabled="!canWrite">
              <el-radio v-for="s in metaStore.statuses" :key="s.value" :value="s.value">{{ s.label }}</el-radio>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="完成日期">
            <el-date-picker v-model="form.doneDate" type="date" value-format="YYYY-MM-DD"
                            style="width: 100%" :disabled="!canWrite" />
          </el-form-item>
          <el-form-item label="维保人">
            <el-select v-model="form.inspector" filterable allow-create default-first-option clearable
                       style="width: 100%" :disabled="!canWrite"
                       placeholder="选择系统用户，或直接输入外部人员姓名"
                       @change="onInspectorChange">
              <el-option v-for="u in users" :key="u.id" :label="u.realName || ('用户' + u.id)" :value="u.realName" />
            </el-select>
          </el-form-item>
          <el-form-item label="工单号">
            <el-input v-model="form.workOrder" maxlength="32" :disabled="!canWrite" placeholder="选填" />
          </el-form-item>
          <el-form-item label="备注">
            <el-input v-model="form.note" type="textarea" :rows="3" maxlength="500" show-word-limit
                      :disabled="!canWrite" placeholder="异常情况、更换备件等" />
          </el-form-item>
        </el-form>
      </el-card>
    </div>

    <el-card shadow="never" class="card attach-card">
      <template #header>
        <div class="attach-head">
          <span class="card-title">现场照片与报告</span>
          <div v-if="canWrite" class="upload-actions">
            <el-radio-group v-model="kind" size="small">
              <el-radio-button v-for="k in metaStore.attachKinds" :key="k.value" :value="k.value">{{ k.label }}</el-radio-button>
            </el-radio-group>
            <el-upload :auto-upload="false" :show-file-list="false" multiple accept="image/*,.pdf,.doc,.docx,.xls,.xlsx"
                       :on-change="onPick">
              <el-button type="primary" size="small" :icon="Upload">上传</el-button>
            </el-upload>
          </div>
        </div>
      </template>

      <div v-if="!attachments.length" class="empty">还没有附件。现场拍完照直接上传，手机端同样可用。</div>
      <div class="attach-grid">
        <div v-for="a in attachments" :key="a.id" class="attach-item">
          <div class="thumb" @click="openPreview(a)">
            <img v-if="isImage(a)" :src="thumbs[a.id]" alt="" />
            <div v-else class="file-thumb">
              <el-icon><Document /></el-icon>
              <span>{{ (a.fileType || '').toUpperCase() }}</span>
            </div>
          </div>
          <div class="attach-meta">
            <div class="an" :title="a.fileName">{{ a.fileName }}</div>
            <div class="as">
              <el-tag size="small" effect="plain">{{ a.kindLabel }}</el-tag>
              <span class="sz">{{ a.sizeLabel }}</span>
            </div>
          </div>
          <div class="attach-ops">
            <el-button link type="primary" @click="download(a)">下载</el-button>
            <el-button v-if="canDelete" link type="danger" @click="removeAttach(a)">删除</el-button>
          </div>
        </div>
      </div>
    </el-card>

    <el-card shadow="never" class="card log-card">
      <template #header><span class="card-title">操作记录</span></template>
      <div v-if="!logs.length" class="empty">还没有操作记录。完成、延期、撤销或保存作业后会自动记一条。</div>
      <el-timeline v-else>
        <el-timeline-item v-for="l in logs" :key="l.id" :timestamp="fmtTime(l.createdAt)" placement="top">
          <div class="log-line">
            <el-tag size="small" effect="plain">{{ l.actionLabel }}</el-tag>
            <span class="log-status">{{ l.fromStatusLabel }} → {{ l.toStatusLabel }}</span>
            <span class="log-op">{{ l.operatorName || 'system' }}</span>
          </div>
          <div v-if="l.note" class="log-note">{{ l.note }}</div>
        </el-timeline-item>
      </el-timeline>
    </el-card>

    <el-dialog v-model="previewVisible" width="860px" top="5vh" destroy-on-close>
      <template #header>
        <span>{{ previewing?.fileName }}</span>
      </template>
      <img v-if="previewing && isImage(previewing)" :src="previewSrc" class="preview-img" alt="" />
      <iframe v-else-if="previewSrc" :src="previewSrc" class="preview-frame"></iframe>
      <div v-else class="empty">该格式暂不支持在线预览，请下载查看</div>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowLeft, Document, Upload } from '@element-plus/icons-vue'
import {
  attachBlobUrl, attachDelete, attachList, attachUpload, attachDownload,
  workComplete, workDelay, workGet, workLogs, workSave, workUndo
} from '@/api/maintenance'
import { userOptions as userOptionsApi } from '@/api/system'
import { useMaintMetaStore } from '@/store/meta'
import { useUserStore } from '@/store/user'

const route = useRoute()
const router = useRouter()
const metaStore = useMaintMetaStore()
const userStore = useUserStore()

const loading = ref(false)
const saving = ref(false)
const work = ref({})
const attachments = ref([])
const logs = ref([])
const thumbs = ref({})
const kind = ref('photo')
const previewVisible = ref(false)
const previewing = ref(null)
const previewSrc = ref('')

const users = ref([])
const form = reactive({ status: 'PENDING', doneDate: null, inspector: '', inspectorId: null, workOrder: '', note: '' })

/** 从下拉选了系统用户 → 记住用户 id；手填外部姓名（或清空）→ inspectorId 置空 */
function syncInspectorId() {
  const name = form.inspector || ''
  const u = users.value.find((x) => (x.realName || '') === name && name !== '')
  form.inspectorId = u ? u.id : null
}

function onInspectorChange() {
  syncInspectorId()
}

const canWrite = computed(() => userStore.hasPerm('maintenance', 'write'))
const canDelete = computed(() => userStore.hasPerm('maintenance', 'delete'))
const statusType = computed(() => {
  if (work.value.status === 'DONE') return 'success'
  if (work.value.status === 'DELAY') return 'warning'
  if (work.value.status === 'CANCEL') return 'info'
  return work.value.overdue ? 'danger' : 'info'
})

function fmtTime(t) {
  if (!t) return ''
  return String(t).replace('T', ' ').slice(0, 16)
}

function isImage(a) {
  return ['jpg', 'jpeg', 'png', 'webp', 'gif'].includes((a.fileType || '').toLowerCase())
}

async function load() {
  loading.value = true
  try {
    work.value = await workGet(route.params.id)
    logs.value = (await workLogs(route.params.id)) || []
    Object.assign(form, {
      status: work.value.status || 'PENDING',
      doneDate: work.value.doneDate || null,
      inspector: work.value.inspector || '',
      inspectorId: work.value.inspectorId ?? null,
      workOrder: work.value.workOrder || '',
      note: work.value.note || ''
    })
    await loadAttachments()
  } finally {
    loading.value = false
  }
}

async function loadAttachments() {
  attachments.value = await attachList(route.params.id)
  for (const a of attachments.value) {
    if (isImage(a) && !thumbs.value[a.id]) {
      try {
        thumbs.value[a.id] = await attachBlobUrl(a.id)
      } catch (e) {
        /* 忽略单张失败 */
      }
    }
  }
}

async function save() {
  syncInspectorId()
  saving.value = true
  try {
    await workSave(route.params.id, { ...form })
    ElMessage.success('已保存')
    await load()
  } finally {
    saving.value = false
  }
}

/** 从本作业新建一份维保报告：设备、项目、日期自动带出 */
function openReport() {
  router.push({ path: '/maintenance/reports/new', query: { workId: route.params.id } })
}

async function onComplete() {
  syncInspectorId()
  await workComplete(route.params.id, {
    doneDate: form.doneDate, inspector: form.inspector, inspectorId: form.inspectorId, note: form.note
  })
  ElMessage.success('已标记完成')
  await load()
}

async function onDelay() {
  const { value } = await ElMessageBox.prompt('填写延期原因', '标记延期', { inputValue: form.note || '' })
  await workDelay(route.params.id, { note: value || '' })
  ElMessage.success('已标记延期')
  await load()
}

async function onUndo() {
  await ElMessageBox.confirm('撤销后回到「未完成」状态', '撤销完成', { type: 'warning' })
  await workUndo(route.params.id)
  ElMessage.success('已撤销')
  await load()
}

async function onPick(uploadFile) {
  if (!uploadFile.raw) return
  const res = await attachUpload(route.params.id, [uploadFile.raw], kind.value)
  attachments.value = res
  await loadAttachments()
  ElMessage.success('上传成功')
}

async function removeAttach(a) {
  await ElMessageBox.confirm(`确定删除「${a.fileName}」吗？`, '删除附件', { type: 'warning' })
  await attachDelete(a.id)
  if (thumbs.value[a.id]) {
    URL.revokeObjectURL(thumbs.value[a.id])
    delete thumbs.value[a.id]
  }
  await loadAttachments()
  ElMessage.success('已删除')
}

function openPreview(a) {
  previewing.value = a
  previewSrc.value = thumbs.value[a.id] || ''
  previewVisible.value = true
  if (!previewSrc.value) {
    attachBlobUrl(a.id).then((url) => {
      previewSrc.value = url
    }).catch(() => {
      previewSrc.value = ''
    })
  }
}

function download(a) {
  attachDownload(a.id, a.fileName)
}

watch(() => route.params.id, (v) => {
  if (v) load()
})

onMounted(async () => {
  await metaStore.load()
  users.value = (await userOptionsApi()) || []
  await load()
})
</script>

<style scoped>
.page {
  padding: 14px 16px 24px;
}
.page-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}
.head-left {
  display: flex;
  align-items: center;
  gap: 10px;
}
.head-left h2 {
  margin: 0;
  font-size: 18px;
}
.head-right {
  display: flex;
  gap: 8px;
}
.grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
  margin-bottom: 12px;
}
.card {
  border: 1px solid #ebeef5;
  border-radius: 8px;
}
.card-title {
  font-weight: 600;
  font-size: 14px;
}
.info .row {
  display: flex;
  padding: 6px 0;
  font-size: 13px;
  border-bottom: 1px dashed #f0f2f5;
}
.info .row:last-child {
  border-bottom: none;
}
.info .k {
  width: 92px;
  color: #909399;
  flex-shrink: 0;
}
.info .v {
  color: #303133;
  flex: 1;
}
.info .v.strong {
  font-weight: 600;
}
.info .content .v {
  line-height: 1.6;
}
.info em {
  font-style: normal;
  color: #409eff;
}
.attach-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.upload-actions {
  display: flex;
  align-items: center;
  gap: 10px;
}
.attach-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(150px, 1fr));
  gap: 12px;
}
.attach-item {
  border: 1px solid #ebeef5;
  border-radius: 6px;
  overflow: hidden;
  background: #fff;
}
.thumb {
  height: 108px;
  background: #f5f7fa;
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  overflow: hidden;
}
.thumb img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}
.file-thumb {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  color: #909399;
  font-size: 12px;
}
.file-thumb .el-icon {
  font-size: 30px;
}
.attach-meta {
  padding: 6px 8px 0;
}
.an {
  font-size: 12px;
  color: #303133;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.as {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 3px;
}
.sz {
  font-size: 11px;
  color: #a8abb2;
}
.attach-ops {
  padding: 2px 8px 6px;
  display: flex;
  justify-content: flex-end;
}
.empty {
  color: #a8abb2;
  font-size: 13px;
  text-align: center;
  padding: 26px 0;
}
.log-card {
  margin-top: 12px;
}
.log-line {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
}
.log-status {
  color: #606266;
}
.log-op {
  color: #909399;
  font-size: 12px;
}
.log-note {
  margin-top: 4px;
  color: #606266;
  font-size: 12.5px;
  white-space: pre-wrap;
}
.preview-img {
  max-width: 100%;
  display: block;
  margin: 0 auto;
}
.preview-frame {
  width: 100%;
  height: 72vh;
  border: none;
}
</style>
