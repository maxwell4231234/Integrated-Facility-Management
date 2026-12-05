<template>
  <el-drawer :model-value="modelValue" size="900px" :title="drawerTitle"
             @update:model-value="(v) => emit('update:modelValue', v)">
    <div v-if="plan" class="body" v-loading="loading">
      <!-- 计划信息 -->
      <el-descriptions :column="4" size="small" border class="desc">
        <el-descriptions-item label="培训编号">{{ plan.planNo || '-' }}</el-descriptions-item>
        <el-descriptions-item label="培训月份">{{ plan.year }} 年 {{ plan.monthsLabel || plan.planMonthLabel }}</el-descriptions-item>
        <el-descriptions-item label="培训形式">{{ plan.formLabel }}</el-descriptions-item>
        <el-descriptions-item label="讲师">{{ plan.trainer || '-' }}</el-descriptions-item>
        <el-descriptions-item label="培训对象" :span="2">{{ plan.target || '-' }}</el-descriptions-item>
        <el-descriptions-item label="状态" :span="2">
          <el-tag size="small" :type="statusTag(plan.status)" effect="plain">{{ plan.statusLabel }}</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="培训内容" :span="4">
          <div class="content-text">{{ plan.content || '（未填写）' }}</div>
        </el-descriptions-item>
      </el-descriptions>

      <!-- 课件 -->
      <div class="block">
        <div class="block-title">
          <span>培训课件</span>
          <el-upload v-if="canWrite" :show-file-list="false" :http-request="uploadMaterial">
            <el-button size="small" :icon="Upload">上传课件</el-button>
          </el-upload>
        </div>
        <div v-if="materials.length" class="attach-list">
          <div v-for="a in materials" :key="a.id" class="attach-item">
            <el-icon class="fm"><Document /></el-icon>
            <span class="fname" :title="a.fileName">{{ a.fileName }}</span>
            <span class="fsize">{{ a.sizeLabel }}</span>
            <el-button link type="primary" :disabled="!a.previewable" @click="preview(a)">预览</el-button>
            <el-button link type="primary" @click="download(a)">下载</el-button>
            <el-button v-if="canDelete" link type="danger" @click="removeAttach(a, loadMaterials)">删除</el-button>
          </div>
        </div>
        <div v-else class="muted">还没有上传课件</div>
      </div>

      <!-- 实施记录 -->
      <div class="block">
        <div class="block-title">
          <span>
            实施记录
            <span class="hint">一个计划可以登记多次（分批培训、补训）</span>
          </span>
          <el-button v-if="canWrite" type="primary" size="small" :icon="Plus"
                     :disabled="plan.status === 'CLOSED'" @click="openRecordForm(null)">登记实施</el-button>
        </div>

        <el-table :data="records" size="small" border empty-text="还没有实施记录" class="rec-tbl">
          <el-table-column type="expand">
            <template #default="{ row }">
              <div class="rec-expand">
                <div class="exp-title">
                  材料
                  <span class="hint">签到表、现场照片</span>
                  <template v-if="canWrite">
                    <el-upload :show-file-list="false" :http-request="(o) => uploadRecordFile(o, row, 'sign')">
                      <el-button link type="primary">上传签到表</el-button>
                    </el-upload>
                    <el-upload :show-file-list="false" :http-request="(o) => uploadRecordFile(o, row, 'photo')">
                      <el-button link type="primary">上传照片</el-button>
                    </el-upload>
                  </template>
                </div>
                <div v-if="row.attachments && row.attachments.length" class="attach-list">
                  <div v-for="a in row.attachments" :key="a.id" class="attach-item">
                    <el-tag size="small" type="info" effect="plain">{{ a.kindLabel }}</el-tag>
                    <span class="fname" :title="a.fileName">{{ a.fileName }}</span>
                    <span class="fsize">{{ a.sizeLabel }}</span>
                    <el-button link type="primary" :disabled="!a.previewable" @click="preview(a)">预览</el-button>
                    <el-button link type="primary" @click="download(a)">下载</el-button>
                    <el-button v-if="canDelete" link type="danger" @click="removeAttach(a, loadAll)">删除</el-button>
                  </div>
                </div>
                <div v-else class="muted">这条记录还没有材料</div>

                <div v-if="row.attendees && row.attendees.length" class="att-list">
                  <span class="exp-title">参训人员（{{ row.attendeeCount }} 人）</span>
                  <div class="att-chips">
                    <el-tag v-for="(p, i) in row.attendees" :key="i" size="small"
                            :type="p.signed ? 'success' : 'info'" effect="plain">
                      {{ p.name }}{{ p.dept ? `·${p.dept}` : '' }}{{ p.signed ? '' : '（未签到）' }}
                    </el-tag>
                  </div>
                </div>
              </div>
            </template>
          </el-table-column>
          <el-table-column prop="actualDate" label="实施日期" width="112" />
          <el-table-column label="参训人数" width="90" align="center">
            <template #default="{ row }">{{ row.attendeeCount || 0 }}</template>
          </el-table-column>
          <el-table-column label="培训小结" min-width="240" show-overflow-tooltip>
            <template #default="{ row }">{{ row.summary || '—' }}</template>
          </el-table-column>
          <el-table-column label="材料" width="76" align="center">
            <template #default="{ row }">
              <span :class="{ muted: !row.attachments || !row.attachments.length }">
                {{ (row.attachments || []).length }} 份
              </span>
            </template>
          </el-table-column>
          <el-table-column v-if="canWrite || canDelete" label="操作" width="120">
            <template #default="{ row }">
              <el-button v-if="canWrite" link type="primary" @click="openRecordForm(row)">编辑</el-button>
              <el-button v-if="canDelete" link type="danger" @click="onDeleteRecord(row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </div>

    <!-- 记录表单 -->
    <el-dialog v-model="recordFormVisible" :title="recordForm.id ? '编辑实施记录' : '登记实施记录'"
               width="700px" append-to-body :close-on-click-modal="false">
      <el-form :model="recordForm" label-width="96px">
        <el-row :gutter="12">
          <el-col :span="10">
            <el-form-item label="实施日期" required>
              <el-date-picker v-model="recordForm.actualDate" type="date" value-format="YYYY-MM-DD"
                              placeholder="选择日期" style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :span="14">
            <el-form-item label="参训人数">
              <span class="cnt">{{ validAttendees.length }} 人</span>
              <span class="hint">（填写姓名即计入）</span>
            </el-form-item>
          </el-col>
        </el-row>

        <el-form-item label="参训人员">
          <div class="att-editor">
            <el-table :data="recordForm.attendees" size="small" border>
              <el-table-column label="姓名" min-width="120">
                <template #default="{ row }">
                  <el-input v-model="row.name" placeholder="姓名" />
                </template>
              </el-table-column>
              <el-table-column label="部门" min-width="120">
                <template #default="{ row }">
                  <el-input v-model="row.dept" placeholder="部门" />
                </template>
              </el-table-column>
              <el-table-column label="签到" width="80" align="center">
                <template #default="{ row }">
                  <el-switch v-model="row.signed" />
                </template>
              </el-table-column>
              <el-table-column width="56" align="center">
                <template #default="{ $index }">
                  <el-button link type="danger" @click="recordForm.attendees.splice($index, 1)">删</el-button>
                </template>
              </el-table-column>
            </el-table>
            <div class="att-actions">
              <el-button size="small" :icon="Plus" @click="addAttendee">加一行</el-button>
              <el-button size="small" @click="addBulk">批量粘贴</el-button>
            </div>
          </div>
        </el-form-item>

        <el-form-item label="培训小结">
          <el-input v-model="recordForm.summary" type="textarea" :rows="3" maxlength="2000" show-word-limit
                    placeholder="培训效果、存在问题、后续要求" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="recordFormVisible = false">取消</el-button>
        <el-button type="primary" :loading="savingRecord" @click="submitRecord">保存</el-button>
      </template>
    </el-dialog>

    <!-- 预览 -->
    <el-dialog v-model="previewVisible" :title="previewName" width="960px" append-to-body destroy-on-close>
      <div class="preview-box">
        <img v-if="previewKind === 'image'" :src="previewUrl" alt="preview" />
        <iframe v-else :src="previewUrl" frameborder="0" />
      </div>
    </el-dialog>
  </el-drawer>
</template>

<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Document, Plus, Upload } from '@element-plus/icons-vue'
import {
  attachBlobUrl, attachDelete, attachDownload, attachList, attachUpload,
  recordCreate, recordDelete, recordList, recordUpdate
} from '@/api/training'
import { useUserStore } from '@/store/user'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  plan: { type: Object, default: null }
})
const emit = defineEmits(['update:modelValue', 'changed'])

const userStore = useUserStore()
const canWrite = computed(() => userStore.hasPerm('training', 'write'))
const canDelete = computed(() => userStore.hasPerm('training', 'delete'))

const loading = ref(false)
const records = ref([])
const materials = ref([])
const drawerTitle = computed(() => (props.plan ? `${props.plan.planNo || ''} ${props.plan.topic}`.trim() : '实施记录'))

watch(() => props.modelValue, async (v) => {
  if (v && props.plan) {
    await loadAll()
  }
})

async function loadAll() {
  loading.value = true
  try {
    records.value = (await recordList(props.plan.id)) || []
    await loadMaterials()
  } finally {
    loading.value = false
  }
}

async function loadMaterials() {
  materials.value = (await attachList(props.plan.id, 'material')) || []
}

function statusTag(s) {
  if (s === 'PUBLISHED') return 'success'
  if (s === 'CLOSED') return 'info'
  return 'warning'
}

// ---------------------------------------------------------------- 课件上传
async function uploadMaterial(options) {
  await attachUpload('PLAN', props.plan.id, [options.file], 'material')
  ElMessage.success('已上传课件')
  await loadMaterials()
  emit('changed')
}

async function uploadRecordFile(options, record, kind) {
  await attachUpload('RECORD', record.id, [options.file], kind)
  ElMessage.success(kind === 'sign' ? '已上传签到表' : '已上传照片')
  await loadAll()
  emit('changed')
}

async function removeAttach(a, reload) {
  await ElMessageBox.confirm(`确定删除「${a.fileName}」吗？`, '删除材料', { type: 'warning' })
  await attachDelete(a.id)
  ElMessage.success('已删除')
  await reload()
  emit('changed')
}

// ---------------------------------------------------------------- 预览 / 下载
const previewVisible = ref(false)
const previewUrl = ref('')
const previewName = ref('')
const previewKind = ref('image')

async function preview(a) {
  previewName.value = a.fileName
  previewKind.value = /\.(png|jpe?g|webp|gif|bmp)$/i.test(a.fileName || '') ? 'image' : 'pdf'
  previewUrl.value = await attachBlobUrl(a.id)
  previewVisible.value = true
}

async function download(a) {
  await attachDownload(a.id, a.fileName)
}

// ---------------------------------------------------------------- 实施记录
const recordFormVisible = ref(false)
const savingRecord = ref(false)
const recordForm = reactive({
  id: null,
  actualDate: '',
  attendees: [],
  summary: ''
})

const validAttendees = computed(() => recordForm.attendees.filter((a) => (a.name || '').trim()))

function openRecordForm(row) {
  recordForm.id = row?.id || null
  recordForm.actualDate = row?.actualDate || new Date().toISOString().slice(0, 10)
  recordForm.attendees = (row?.attendees || []).map((a) => ({
    name: a.name || '',
    dept: a.dept || '',
    signed: a.signed !== false
  }))
  if (!recordForm.attendees.length) {
    recordForm.attendees = [{ name: '', dept: '', signed: true }]
  }
  recordForm.summary = row?.summary || ''
  recordFormVisible.value = true
}

function addAttendee() {
  recordForm.attendees.push({ name: '', dept: '', signed: true })
}

/** 批量粘贴：每行一个「姓名 部门」，制表符/逗号/空格分隔都行 */
async function addBulk() {
  const { value } = await ElMessageBox.prompt(
    '每行一个人员，可写「姓名 部门」，也支持从 Excel 直接粘贴两列',
    '批量添加参训人员',
    { inputType: 'textarea', confirmButtonText: '添加', cancelButtonText: '取消' }
  )
  if (!value) return
  const lines = value.split(/\r?\n/).filter((l) => l.trim())
  for (const line of lines) {
    const parts = line.split(/[\t,，\s]+/).filter(Boolean)
    recordForm.attendees.push({ name: parts[0] || '', dept: parts[1] || '', signed: true })
  }
  recordForm.attendees = recordForm.attendees.filter((a) => (a.name || '').trim())
  ElMessage.success(`已添加 ${lines.length} 人`)
}

async function submitRecord() {
  if (!recordForm.actualDate) {
    ElMessage.warning('请选择实施日期')
    return
  }
  savingRecord.value = true
  try {
    const payload = {
      actualDate: recordForm.actualDate,
      attendees: validAttendees.value,
      summary: recordForm.summary
    }
    if (recordForm.id) {
      await recordUpdate(recordForm.id, payload)
    } else {
      await recordCreate(props.plan.id, payload)
    }
    ElMessage.success('已保存')
    recordFormVisible.value = false
    await loadAll()
    emit('changed')
  } finally {
    savingRecord.value = false
  }
}

async function onDeleteRecord(row) {
  await ElMessageBox.confirm(
    `删除后该记录的参训人员、签到表与照片都会一并删除，不可恢复。确定删除 ${row.actualDate} 的记录吗？`,
    '删除实施记录', { type: 'warning', confirmButtonText: '删除' }
  )
  await recordDelete(row.id)
  ElMessage.success('已删除')
  await loadAll()
  emit('changed')
}
</script>

<style scoped>
.body {
  padding-right: 4px;
}
.desc {
  margin-bottom: 14px;
}
.content-text {
  white-space: pre-wrap;
  line-height: 1.6;
}
.block {
  border: 1px solid #ebeef5;
  border-radius: 8px;
  padding: 12px 14px;
  margin-bottom: 12px;
}
.block-title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 14px;
  font-weight: 500;
  color: #303133;
  margin-bottom: 10px;
}
.hint {
  color: #909399;
  font-size: 12px;
  font-weight: 400;
  margin-left: 8px;
}
.attach-list {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.attach-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 4px 6px;
  border-radius: 4px;
}
.attach-item:hover {
  background: #f5f7fa;
}
.fm {
  color: #909399;
}
.fname {
  flex: 1;
  font-size: 13px;
  color: #303133;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.fsize {
  font-size: 12px;
  color: #909399;
}
.muted {
  color: #c0c4cc;
  font-size: 12px;
}
.rec-tbl {
  margin-top: 4px;
}
.rec-expand {
  padding: 8px 14px;
  background: #fafcff;
}
.exp-title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: #606266;
  margin-bottom: 6px;
}
.att-list {
  margin-top: 10px;
}
.att-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.att-editor {
  width: 100%;
}
.att-actions {
  margin-top: 6px;
  display: flex;
  gap: 8px;
}
.cnt {
  font-size: 13px;
  color: #303133;
}
.preview-box {
  height: 66vh;
  display: flex;
  align-items: center;
  justify-content: center;
}
.preview-box img {
  max-width: 100%;
  max-height: 100%;
  object-fit: contain;
}
.preview-box iframe {
  width: 100%;
  height: 100%;
}
</style>
