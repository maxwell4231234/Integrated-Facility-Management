<template>
  <div class="page">
    <h2 class="page-title">岗位覆盖需求</h2>
    <p class="page-desc">
      按岗位 + 班次 + 日期范围配置最少/最多人数；支持每日、工作日、周末、节假日、自定义星期周期模板批量生效。
      节假日与调休上班日在「节假日维护」中登记，影响周期展开与节假日可排判断。
    </p>

    <div class="toolbar">
      <el-select v-model="query.positionId" placeholder="全部岗位" clearable style="width: 170px" @change="load">
        <el-option v-for="p in positions" :key="p.id" :label="p.name" :value="p.id" />
      </el-select>
      <el-select v-model="query.active" placeholder="全部状态" clearable style="width: 120px" @change="load">
        <el-option label="启用" :value="1" />
        <el-option label="停用" :value="0" />
      </el-select>
      <el-button :icon="Search" @click="load">查询</el-button>
      <el-button v-if="canWrite" type="primary" :icon="Plus" @click="openForm()">新增需求</el-button>
      <el-button v-if="canImport" :icon="Download" @click="onTemplate">下载模板</el-button>
      <el-button v-if="canImport" :icon="Upload" @click="importVisible = true">Excel 导入</el-button>
      <el-button :icon="Calendar" @click="openHolidays">节假日维护</el-button>
      <div class="spacer" />
      <span class="hint">共 {{ rows.length }} 条需求</span>
    </div>

    <el-card shadow="never">
      <el-table :data="rows" v-loading="loading" stripe>
        <el-table-column prop="name" label="需求名称" min-width="160" show-overflow-tooltip />
        <el-table-column prop="positionName" label="岗位" width="130" />
        <el-table-column label="班次" width="150">
          <template #default="{ row }">
            <el-tag :style="{ borderColor: row.shiftColor, color: row.shiftColor }" effect="plain" size="small">{{ row.shiftName }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="timeLabel" label="时间段" width="170" />
        <el-table-column label="人数（少 / 多）" width="130" align="center">
          <template #default="{ row }">
            <b>{{ row.minCount }}</b> / {{ row.maxCount > 0 ? row.maxCount : '不限' }}
          </template>
        </el-table-column>
        <el-table-column prop="priority" label="优先级" width="80" align="center" />
        <el-table-column label="超配" width="70" align="center">
          <template #default="{ row }">
            <el-tag :type="row.allowOverstaff === 1 ? 'warning' : 'info'" size="small">{{ row.allowOverstaff === 1 ? '允许' : '禁止' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="周期模板" min-width="140">
          <template #default="{ row }">
            {{ row.templateTypeLabel }}
            <span v-if="row.templateType === 'CUSTOM' && row.weekdays" class="muted">（{{ weekdaysLabel(row.weekdays) }}）</span>
          </template>
        </el-table-column>
        <el-table-column label="生效日期" width="200">
          <template #default="{ row }">
            {{ row.dateFrom }} ~ {{ row.dateTo || '长期' }}
          </template>
        </el-table-column>
        <el-table-column label="状态" width="80" align="center">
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
    <el-dialog v-model="visible" :title="form.id ? '编辑覆盖需求' : '新增覆盖需求'" width="680px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="108px">
        <el-form-item label="需求名称">
          <el-input v-model="form.name" maxlength="60" placeholder="留空自动生成「岗位-班次」" />
        </el-form-item>
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="岗位" prop="positionId">
              <el-select v-model="form.positionId" filterable style="width: 100%">
                <el-option v-for="p in schedulablePositions" :key="p.id" :label="`${p.name}${p.teamName ? '（' + p.teamName + '）' : ''}`" :value="p.id" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="班次模板" prop="shiftTemplateId">
              <el-select v-model="form.shiftTemplateId" filterable style="width: 100%">
                <el-option v-for="s in activeShifts" :key="s.id" :label="`${s.name}（${s.timeLabel}）`" :value="s.id" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="最少人数" prop="minCount">
              <el-input-number v-model="form.minCount" :min="0" :max="999" controls-position="right" style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="最多人数">
              <el-input-number v-model="form.maxCount" :min="0" :max="999" controls-position="right" style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="优先级">
              <el-input-number v-model="form.priority" :min="0" :max="99" controls-position="right" style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="周期模板" prop="templateType">
              <el-select v-model="form.templateType" style="width: 100%">
                <el-option v-for="o in templateTypes" :key="o.value" :label="o.label" :value="o.value" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12" v-if="form.templateType === 'CUSTOM'">
            <el-form-item label="生效星期" prop="weekdays">
              <el-select v-model="form.weekdays" multiple style="width: 100%">
                <el-option v-for="w in weekdays" :key="w.value" :label="w.label" :value="w.value" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="开始日期" prop="dateFrom">
              <el-date-picker v-model="form.dateFrom" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="结束日期">
              <el-date-picker v-model="form.dateTo" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="允许超配">
              <el-switch v-model="form.allowOverstaff" :active-value="1" :inactive-value="0" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="启用">
              <el-switch v-model="form.active" :active-value="1" :inactive-value="0" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="200" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="visible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onSave">保存</el-button>
      </template>
    </el-dialog>

    <!-- 导入 -->
    <el-dialog v-model="importVisible" title="Excel 导入覆盖需求" width="560px" destroy-on-close>
      <el-alert type="info" :closable="false" show-icon style="margin-bottom: 12px">
        <template #title>按「需求名称 + 岗位 + 班次」判重。岗位/班次填名称；周期类型可填 每日/工作日/周末/节假日/自定义；自定义周期在「星期」列填 1-7（1=周一）。</template>
      </el-alert>
      <div class="toolbar">
        <el-button :icon="Download" @click="onTemplate">下载导入模板</el-button>
        <el-checkbox v-model="importOverwrite">覆盖已存在需求</el-checkbox>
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

    <!-- 节假日维护 -->
    <el-dialog v-model="holidayVisible" title="节假日 / 调休上班日维护" width="720px" destroy-on-close>
      <div class="toolbar">
        <el-date-picker v-model="holidayYear" type="year" value-format="YYYY" format="YYYY 年" :clearable="false" style="width: 140px" @change="loadHolidays" />
        <el-date-picker v-model="holidayForm.holidayDate" type="date" value-format="YYYY-MM-DD" placeholder="日期" style="width: 150px" />
        <el-input v-model="holidayForm.name" placeholder="名称，如 元旦 / 春节调休上班" style="width: 190px" maxlength="40" />
        <el-select v-model="holidayForm.holidayType" style="width: 130px">
          <el-option v-for="o in holidayTypes" :key="o.value" :label="o.label" :value="o.value" />
        </el-select>
        <el-button type="primary" :icon="Plus" @click="addHoliday">添加</el-button>
      </div>
      <el-table :data="holidays" size="small" border max-height="380" v-loading="holidayLoading">
        <el-table-column prop="holidayDate" label="日期" width="120" />
        <el-table-column prop="name" label="名称" min-width="160" />
        <el-table-column label="类型" width="120">
          <template #default="{ row }">
            <el-tag :type="row.holidayType === 'HOLIDAY' ? 'danger' : 'warning'" size="small" effect="plain">
              {{ row.holidayTypeLabel || (row.holidayType === 'HOLIDAY' ? '节假日' : '调休上班日') }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="remark" label="备注" min-width="140" show-overflow-tooltip />
        <el-table-column label="操作" width="70" align="center">
          <template #default="{ row }">
            <el-button link type="danger" @click="removeHoliday(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Calendar, Download, Plus, Search, Upload, UploadFilled } from '@element-plus/icons-vue'
import {
  demandList, demandCreate, demandUpdate, demandDelete, demandTemplate, demandImport,
  holidayList, holidayCreate, holidayDelete, getLabels, getMeta
} from '@/api/schedule'
import { useUserStore } from '@/store/user'

const userStore = useUserStore()
const canWrite = computed(() => userStore.hasPerm('schedule.demands', 'write'))
const canDelete = computed(() => userStore.hasPerm('schedule.demands', 'delete'))
const canImport = computed(() => userStore.hasPerm('schedule.demands', 'import'))

const loading = ref(false)
const saving = ref(false)
const rows = ref([])
const positions = ref([])
const shifts = ref([])
const templateTypes = ref([])
const weekdays = ref([])
const holidayTypes = ref([])
const query = reactive({ positionId: null, active: null })

const visible = ref(false)
const formRef = ref(null)
const form = reactive(emptyForm())
const rules = {
  positionId: [{ required: true, message: '请选择岗位', trigger: 'change' }],
  shiftTemplateId: [{ required: true, message: '请选择班次模板', trigger: 'change' }],
  minCount: [{ required: true, message: '请填写最少人数', trigger: 'blur' }],
  templateType: [{ required: true, message: '请选择周期模板', trigger: 'change' }],
  dateFrom: [{ required: true, message: '请选择开始日期', trigger: 'change' }]
}

const importVisible = ref(false)
const importing = ref(false)
const importOverwrite = ref(false)
const importResult = ref(null)

const holidayVisible = ref(false)
const holidayLoading = ref(false)
const holidayYear = ref(String(new Date().getFullYear()))
const holidays = ref([])
const holidayForm = reactive({ holidayDate: '', name: '', holidayType: 'HOLIDAY', remark: '' })

const schedulablePositions = computed(() => positions.value.filter((p) => p.schedulable === 1 && p.active !== 0))
const activeShifts = computed(() => shifts.value.filter((s) => s.active !== 0))

function emptyForm() {
  const now = new Date()
  const from = new Date(now.getFullYear(), now.getMonth(), 1)
  const to = new Date(now.getFullYear(), now.getMonth() + 1, 0)
  const fmt = (d) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
  return {
    id: null, name: '', positionId: null, shiftTemplateId: null, minCount: 1, maxCount: 0, priority: 1,
    allowOverstaff: 0, templateType: 'DAILY', weekdays: [], dateFrom: fmt(from), dateTo: fmt(to), active: 1, remark: ''
  }
}

function weekdaysLabel(text) {
  return String(text || '').split(',').filter(Boolean).map((n) => (weekdays.value.find((w) => String(w.value) === n) || {}).label || n).join('、')
}

async function load() {
  loading.value = true
  try {
    rows.value = await demandList({ positionId: query.positionId || undefined, active: query.active ?? undefined })
  } finally {
    loading.value = false
  }
}

function openForm(row) {
  Object.assign(form, emptyForm())
  if (row) {
    Object.assign(form, {
      id: row.id, name: row.name, positionId: row.positionId, shiftTemplateId: row.shiftTemplateId,
      minCount: row.minCount, maxCount: row.maxCount ?? 0, priority: row.priority ?? 1,
      allowOverstaff: row.allowOverstaff ?? 0, templateType: row.templateType || 'DAILY',
      weekdays: (row.weekdays || '').split(',').filter(Boolean).map(Number),
      dateFrom: row.dateFrom, dateTo: row.dateTo || null, active: row.active ?? 1, remark: row.remark || ''
    })
  }
  visible.value = true
}

async function onSave() {
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  if (form.templateType === 'CUSTOM' && !form.weekdays.length) {
    ElMessage.warning('自定义周期请选择生效星期')
    return
  }
  saving.value = true
  try {
    const payload = {
      name: form.name, positionId: form.positionId, shiftTemplateId: form.shiftTemplateId,
      minCount: form.minCount, maxCount: form.maxCount, priority: form.priority,
      allowOverstaff: form.allowOverstaff, templateType: form.templateType,
      weekdays: form.templateType === 'CUSTOM' ? form.weekdays.join(',') : null,
      dateFrom: form.dateFrom, dateTo: form.dateTo || null, active: form.active, remark: form.remark
    }
    if (form.id) await demandUpdate(form.id, payload)
    else await demandCreate(payload)
    ElMessage.success('已保存')
    visible.value = false
    await load()
  } finally {
    saving.value = false
  }
}

async function onDelete(row) {
  await ElMessageBox.confirm(`确定删除覆盖需求「${row.name}」？`, '删除确认', { type: 'warning' })
  await demandDelete(row.id)
  ElMessage.success('已删除')
  await load()
}

async function onTemplate() {
  await demandTemplate()
}

async function onImportUpload({ file }) {
  importing.value = true
  importResult.value = null
  try {
    importResult.value = await demandImport(file, importOverwrite.value)
    ElMessage.success(importResult.value.summary)
    await load()
  } finally {
    importing.value = false
  }
}

async function loadHolidays() {
  holidayLoading.value = true
  try {
    holidays.value = (await holidayList(Number(holidayYear.value))) || []
  } finally {
    holidayLoading.value = false
  }
}

function openHolidays() {
  holidayVisible.value = true
  loadHolidays()
}

async function addHoliday() {
  if (!holidayForm.holidayDate) {
    ElMessage.warning('请选择日期')
    return
  }
  if (!holidayForm.name?.trim()) {
    ElMessage.warning('请填写名称')
    return
  }
  await holidayCreate({ ...holidayForm, name: holidayForm.name.trim() })
  ElMessage.success('已添加')
  holidayForm.holidayDate = ''
  holidayForm.name = ''
  await loadHolidays()
}

async function removeHoliday(row) {
  await ElMessageBox.confirm(`确定删除 ${row.holidayDate}「${row.name}」？`, '删除确认', { type: 'warning' })
  await holidayDelete(row.id)
  await loadHolidays()
}

onMounted(async () => {
  const [lbl, meta] = await Promise.all([getLabels(), getMeta()])
  templateTypes.value = lbl?.templateTypes || []
  weekdays.value = lbl?.weekdays || []
  holidayTypes.value = lbl?.holidayTypes || [{ value: 'HOLIDAY', label: '节假日' }, { value: 'WORKDAY', label: '调休上班日' }]
  positions.value = meta?.positions || []
  shifts.value = meta?.shifts || []
  await load()
})
</script>

<style scoped>
.hint, .muted { color: #7a8599; font-size: 13px; }
.import-result { margin-top: 14px; font-size: 13px; }
.import-result .summary { font-weight: 600; margin-bottom: 6px; }
.import-result .errors { margin: 0; padding-left: 18px; color: #f56c6c; max-height: 180px; overflow: auto; line-height: 1.7; }
</style>
