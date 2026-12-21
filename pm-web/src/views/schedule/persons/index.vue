<template>
  <div class="page">
    <h2 class="page-title">排班人员</h2>
    <p class="page-desc">维护人员档案、可任岗位、资质证书与个人规则；可绑定登录账号供员工自助使用。支持 Excel 批量导入。</p>

    <div class="toolbar">
      <el-input v-model="query.keyword" placeholder="姓名 / 工号 / 手机号" clearable style="width: 200px" @keyup.enter="load" />
      <el-select v-model="query.teamId" placeholder="全部班组" clearable style="width: 150px" @change="load">
        <el-option v-for="t in teams" :key="t.id" :label="t.name" :value="t.id" />
      </el-select>
      <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 130px" @change="load">
        <el-option v-for="o in statusOptions" :key="o.value" :label="o.label" :value="o.value" />
      </el-select>
      <el-button :icon="Search" @click="load">查询</el-button>
      <el-button v-if="canWrite" type="primary" :icon="Plus" @click="openForm()">新增人员</el-button>
      <el-button v-if="canImport" :icon="Download" @click="onTemplate">下载导入模板</el-button>
      <el-button v-if="canImport" :icon="Upload" @click="importVisible = true">Excel 导入</el-button>
      <div class="spacer" />
      <span class="hint">共 {{ rows.length }} 人</span>
    </div>

    <el-card shadow="never">
      <el-table :data="rows" v-loading="loading" stripe>
        <el-table-column prop="name" label="姓名" width="110" fixed />
        <el-table-column prop="staffNo" label="工号" width="110">
          <template #default="{ row }">{{ row.staffNo || '-' }}</template>
        </el-table-column>
        <el-table-column prop="teamName" label="班组" width="120">
          <template #default="{ row }">{{ row.teamName || '-' }}</template>
        </el-table-column>
        <el-table-column label="岗位" min-width="170">
          <template #default="{ row }">
            <el-tag v-for="n in row.positionNames || []" :key="n" size="small" effect="plain" style="margin: 2px 4px 2px 0">{{ n }}</el-tag>
            <span v-if="!row.positionNames?.length" class="muted">-</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="90" align="center">
          <template #default="{ row }">
            <el-tag :type="statusTag(row.employmentStatus)" size="small">{{ row.employmentStatusLabel }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="资质" min-width="200">
          <template #default="{ row }">
            <template v-if="row.quals?.length">
              <el-tooltip v-for="q in row.quals" :key="q.id" :content="`${q.qualificationName} ${q.certNo || ''} 有效期至 ${q.validTo || '-'}${q.expired ? '（已失效）' : ''}`">
                <el-tag :type="q.expired ? 'danger' : (q.daysToExpire !== null && Number(q.daysToExpire) <= 30 ? 'warning' : 'success')" size="small" style="margin: 2px 4px 2px 0">
                  {{ q.qualificationName }}{{ q.expired ? '·失效' : '' }}
                </el-tag>
              </el-tooltip>
            </template>
            <span v-else class="muted">无</span>
          </template>
        </el-table-column>
        <el-table-column label="夜间/节假日" width="110" align="center">
          <template #default="{ row }">
            {{ row.allowNight === 1 ? '可夜' : '不夜' }} / {{ row.holidayWork === 1 ? '可排' : '不排' }}
          </template>
        </el-table-column>
        <el-table-column label="登录账号" width="110">
          <template #default="{ row }">{{ row.userName || '-' }}</template>
        </el-table-column>
        <el-table-column label="启用" width="80" align="center">
          <template #default="{ row }">
            <el-tag :type="row.active === 1 ? 'success' : 'info'" size="small">{{ row.active === 1 ? '启用' : '停用' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="140" fixed="right">
          <template #default="{ row }">
            <el-button v-if="canWrite" link type="primary" @click="openForm(row)">编辑</el-button>
            <el-button v-if="canDelete" link type="danger" @click="onDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <!-- 新增 / 编辑 -->
    <el-dialog v-model="visible" :title="form.id ? '编辑人员' : '新增人员'" width="760px" destroy-on-close top="5vh">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="112px">
        <el-divider content-position="left">基本信息</el-divider>
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="姓名" prop="name"><el-input v-model="form.name" maxlength="30" /></el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="工号"><el-input v-model="form.staffNo" maxlength="30" /></el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="手机号"><el-input v-model="form.phone" maxlength="20" /></el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="所属班组">
              <el-select v-model="form.teamId" clearable style="width: 100%">
                <el-option v-for="t in teams" :key="t.id" :label="t.name" :value="t.id" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="主岗位" prop="primaryPositionId">
              <el-select v-model="form.primaryPositionId" style="width: 100%" @change="onPrimaryChange">
                <el-option v-for="p in positions" :key="p.id" :label="`${p.name}${p.teamName ? '（' + p.teamName + '）' : ''}`" :value="p.id" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="在职状态">
              <el-select v-model="form.employmentStatus" style="width: 100%">
                <el-option v-for="o in statusOptions" :key="o.value" :label="o.label" :value="o.value" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="兼任岗位">
              <el-select v-model="form.positionIds" multiple collapse-tags style="width: 100%" placeholder="可多选">
                <el-option v-for="p in positions" :key="p.id" :label="p.name" :value="p.id" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="关联登录账号">
              <el-select v-model="form.userId" clearable filterable placeholder="不关联则无法使用员工自助" style="width: 100%">
                <el-option v-for="u in userOpts" :key="u.id" :label="`${u.realName || u.username}（${u.username}）`" :value="u.id" />
              </el-select>
            </el-form-item>
          </el-col>
        </el-row>

        <el-divider content-position="left">排班偏好与个人规则（留空则沿用上级规则）</el-divider>
        <el-row :gutter="12">
          <el-col :span="8">
            <el-form-item label="允许夜班"><el-switch v-model="form.allowNight" :active-value="1" :inactive-value="0" /></el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="节假日可排"><el-switch v-model="form.holidayWork" :active-value="1" :inactive-value="0" /></el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="偏好班次">
              <el-select v-model="form.preferredShiftId" clearable style="width: 100%">
                <el-option v-for="s in shifts" :key="s.id" :label="s.name" :value="s.id" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="最大周工时"><el-input-number v-model="form.maxWeeklyHours" :min="0" :max="168" :value-on-clear="null" controls-position="right" style="width: 100%" /></el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="最大连续天数"><el-input-number v-model="form.maxContinuousDays" :min="0" :max="31" :value-on-clear="null" controls-position="right" style="width: 100%" /></el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="最小休息(h)"><el-input-number v-model="form.minRestHours" :min="0" :max="72" :value-on-clear="null" controls-position="right" style="width: 100%" /></el-form-item>
          </el-col>
        </el-row>

        <el-divider content-position="left">资质证书</el-divider>
        <el-table :data="form.quals" size="small" border empty-text="暂无资质，可点下方按钮添加">
          <el-table-column label="资质类型" min-width="150">
            <template #default="{ row }">
              <el-select v-model="row.qualificationId" placeholder="选择资质" size="small" style="width: 100%">
                <el-option v-for="q in quals" :key="q.id" :label="q.name" :value="q.id" />
              </el-select>
            </template>
          </el-table-column>
          <el-table-column label="证书编号" min-width="130">
            <template #default="{ row }"><el-input v-model="row.certNo" size="small" maxlength="40" /></template>
          </el-table-column>
          <el-table-column label="有效期起" width="150">
            <template #default="{ row }"><el-date-picker v-model="row.validFrom" type="date" value-format="YYYY-MM-DD" size="small" style="width: 100%" /></template>
          </el-table-column>
          <el-table-column label="有效期至" width="150">
            <template #default="{ row }"><el-date-picker v-model="row.validTo" type="date" value-format="YYYY-MM-DD" size="small" style="width: 100%" /></template>
          </el-table-column>
          <el-table-column label="状态" width="110">
            <template #default="{ row }">
              <el-select v-model="row.status" size="small">
                <el-option label="有效" value="VALID" />
                <el-option label="已吊销" value="REVOKED" />
              </el-select>
            </template>
          </el-table-column>
          <el-table-column label="" width="56" align="center">
            <template #default="{ $index }">
              <el-button link type="danger" :icon="Delete" @click="form.quals.splice($index, 1)" />
            </template>
          </el-table-column>
        </el-table>
        <el-button size="small" :icon="Plus" style="margin-top: 8px" @click="addQual">添加资质</el-button>

        <el-row :gutter="12" style="margin-top: 12px">
          <el-col :span="8">
            <el-form-item label="排序"><el-input-number v-model="form.sortNo" :min="0" :max="9999" controls-position="right" /></el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="启用"><el-switch v-model="form.active" :active-value="1" :inactive-value="0" /></el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item label="备注"><el-input v-model="form.remark" type="textarea" :rows="2" maxlength="200" /></el-form-item>
          </el-col>
        </el-row>
      </el-form>
      <template #footer>
        <el-button @click="visible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onSave">保存</el-button>
      </template>
    </el-dialog>

    <!-- 导入 -->
    <el-dialog v-model="importVisible" title="Excel 导入排班人员" width="560px" destroy-on-close>
      <el-alert type="info" :closable="false" show-icon style="margin-bottom: 12px">
        <template #title>按「工号」判重：不勾覆盖时已存在的工号会跳过；勾选覆盖则用表格中的非空列更新人员信息。班组/岗位/资质填系统中已有的名称。</template>
      </el-alert>
      <div class="toolbar">
        <el-button :icon="Download" @click="onTemplate">下载导入模板</el-button>
        <el-checkbox v-model="importOverwrite">覆盖已存在人员</el-checkbox>
      </div>
      <el-upload drag :show-file-list="false" :http-request="onImportUpload" :disabled="importing" accept=".xlsx,.xls">
        <el-icon class="el-icon--upload"><UploadFilled /></el-icon>
        <div class="el-upload__text">拖拽 Excel 到此处，或<em>点击上传</em></div>
        <div class="el-upload__tip">支持 .xlsx / .xls（需管理员管理密码）</div>
      </el-upload>
      <div v-if="importResult" class="import-result">
        <div class="summary">{{ importResult.summary }}</div>
        <ul v-if="importResult.errors?.length" class="errors">
          <li v-for="(e, i) in importResult.errors" :key="i">{{ e }}</li>
        </ul>
      </div>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Delete, Download, Plus, Refresh, Search, Upload, UploadFilled } from '@element-plus/icons-vue'
import {
  personList, personGet, personCreate, personUpdate, personDelete, userOptions, personTemplate, personImport,
  teamList, positionList, qualList, shiftList, getLabels
} from '@/api/schedule'
import { useUserStore } from '@/store/user'

const userStore = useUserStore()
const canWrite = computed(() => userStore.hasPerm('schedule.persons', 'write'))
const canDelete = computed(() => userStore.hasPerm('schedule.persons', 'delete'))
const canImport = computed(() => userStore.hasPerm('schedule.persons', 'import'))

const loading = ref(false)
const saving = ref(false)
const rows = ref([])
const teams = ref([])
const positions = ref([])
const quals = ref([])
const shifts = ref([])
const userOpts = ref([])
const statusOptions = ref([])
const query = reactive({ keyword: '', teamId: null, status: '' })
const visible = ref(false)
const formRef = ref(null)
const form = reactive(emptyForm())
const rules = {
  name: [{ required: true, message: '请输入姓名', trigger: 'blur' }],
  primaryPositionId: [{ required: true, message: '请选择主岗位', trigger: 'change' }]
}

const importVisible = ref(false)
const importing = ref(false)
const importOverwrite = ref(false)
const importResult = ref(null)

function emptyForm() {
  return {
    id: null, name: '', staffNo: '', phone: '', teamId: null, primaryPositionId: null, employmentStatus: 'ACTIVE',
    hireDate: null, allowNight: 1, preferredShiftId: null, holidayWork: 1, maxWeeklyHours: null, maxContinuousDays: null,
    minRestHours: null, userId: null, sortNo: 0, active: 1, remark: '', positionIds: [], quals: []
  }
}

function statusTag(s) {
  if (s === 'ACTIVE') return 'success'
  if (s === 'SECONDED') return 'warning'
  return 'danger'
}

async function load() {
  loading.value = true
  try {
    rows.value = await personList({ keyword: query.keyword || undefined, teamId: query.teamId || undefined, status: query.status || undefined })
  } finally {
    loading.value = false
  }
}

function openForm(row) {
  if (row) {
    Object.assign(form, {
      id: row.id, name: row.name, staffNo: row.staffNo || '', phone: row.phone || '', teamId: row.teamId ?? null,
      primaryPositionId: row.primaryPositionId ?? null, employmentStatus: row.employmentStatus || 'ACTIVE',
      hireDate: row.hireDate || null, allowNight: row.allowNight ?? 1, preferredShiftId: row.preferredShiftId ?? null,
      holidayWork: row.holidayWork ?? 1, maxWeeklyHours: row.maxWeeklyHours ?? null,
      maxContinuousDays: row.maxContinuousDays ?? null, minRestHours: row.minRestHours ?? null,
      userId: row.userId ?? null, sortNo: row.sortNo ?? 0, active: row.active ?? 1, remark: row.remark || '',
      positionIds: (row.positionIds || []).map(Number),
      quals: (row.quals || []).map((q) => ({
        qualificationId: q.qualificationId, certNo: q.certNo || '', validFrom: q.validFrom || null,
        validTo: q.validTo || null, status: q.status || 'VALID', remark: q.remark || ''
      }))
    })
  } else {
    Object.assign(form, emptyForm())
  }
  visible.value = true
}

function onPrimaryChange(v) {
  if (v && !form.positionIds.includes(v)) form.positionIds.push(v)
}

function addQual() {
  form.quals.push({ qualificationId: null, certNo: '', validFrom: null, validTo: null, status: 'VALID', remark: '' })
}

async function onSave() {
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  for (const q of form.quals) {
    if (!q.qualificationId) {
      ElMessage.warning('资质证书请选择资质类型（或删除空行）')
      return
    }
  }
  saving.value = true
  try {
    const payload = {
      name: form.name, staffNo: form.staffNo, phone: form.phone, teamId: form.teamId,
      primaryPositionId: form.primaryPositionId, employmentStatus: form.employmentStatus, hireDate: form.hireDate,
      allowNight: form.allowNight, preferredShiftId: form.preferredShiftId, holidayWork: form.holidayWork,
      maxWeeklyHours: form.maxWeeklyHours, maxContinuousDays: form.maxContinuousDays, minRestHours: form.minRestHours,
      userId: form.userId, sortNo: form.sortNo, active: form.active, remark: form.remark,
      positionIds: form.primaryPositionId ? [...new Set([...form.positionIds, form.primaryPositionId].map(Number))] : form.positionIds,
      quals: form.quals.map((q) => ({ ...q }))
    }
    if (form.id) await personUpdate(form.id, payload)
    else await personCreate(payload)
    ElMessage.success('已保存')
    visible.value = false
    await load()
  } finally {
    saving.value = false
  }
}

async function onDelete(row) {
  await ElMessageBox.confirm(`确定删除人员「${row.name}」？已有排班记录的人员请改为离职/停用。`, '删除确认', { type: 'warning' })
  await personDelete(row.id)
  ElMessage.success('已删除')
  await load()
}

async function onTemplate() {
  await personTemplate()
}

async function onImportUpload({ file }) {
  importing.value = true
  importResult.value = null
  try {
    importResult.value = await personImport(file, importOverwrite.value)
    ElMessage.success(importResult.value.summary)
    await load()
  } finally {
    importing.value = false
  }
}

onMounted(async () => {
  const [lbl, t, p, q, s, u] = await Promise.all([
    getLabels().catch(() => ({})),
    teamList().catch(() => []),
    positionList().catch(() => []),
    qualList().catch(() => []),
    shiftList().catch(() => []),
    userOptions().catch(() => [])
  ])
  statusOptions.value = lbl?.employmentStatus || []
  teams.value = t || []
  positions.value = p || []
  quals.value = q || []
  shifts.value = s || []
  userOpts.value = u || []
  await load()
})
</script>

<style scoped>
.hint, .muted { color: #7a8599; font-size: 13px; }
.import-result { margin-top: 14px; font-size: 13px; }
.import-result .summary { font-weight: 600; margin-bottom: 6px; }
.import-result .errors { margin: 0; padding-left: 18px; color: #f56c6c; max-height: 180px; overflow: auto; line-height: 1.7; }
</style>
