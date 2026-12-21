<template>
  <div class="page">
    <h2 class="page-title">岗位管理</h2>
    <p class="page-desc">岗位归属班组；参与排班的岗位可配置人数编制、持证要求与夜班/休息默认参数（人员、岗位、班组、全局四级规则按优先级覆盖）。</p>

    <div class="toolbar">
      <el-button v-if="canWrite" type="primary" :icon="Plus" @click="openForm()">新增岗位</el-button>
      <el-button :icon="Refresh" @click="load">刷新</el-button>
      <div class="spacer" />
      <span class="hint">共 {{ rows.length }} 个岗位</span>
    </div>

    <el-card shadow="never">
      <el-table :data="rows" v-loading="loading" stripe>
        <el-table-column prop="name" label="岗位名称" min-width="150" />
        <el-table-column prop="teamName" label="所属班组" width="130">
          <template #default="{ row }">{{ row.teamName || '-' }}</template>
        </el-table-column>
        <el-table-column prop="headcount" label="编制" width="80" align="center" />
        <el-table-column label="参与排班" width="90" align="center">
          <template #default="{ row }">
            <el-tag :type="row.schedulable === 1 ? 'success' : 'info'" size="small">{{ row.schedulable === 1 ? '是' : '否' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="持证要求" min-width="150">
          <template #default="{ row }">
            <span v-if="row.requireCert === 1">需持证 <el-tag size="small" type="warning" effect="plain">{{ row.qualificationName || '未指定资质' }}</el-tag></span>
            <span v-else class="muted">不限</span>
          </template>
        </el-table-column>
        <el-table-column label="允许兼岗" width="90" align="center">
          <template #default="{ row }">{{ row.allowMultiPosition === 1 ? '是' : '否' }}</template>
        </el-table-column>
        <el-table-column prop="maxNightStreak" label="连续夜班上限" width="110" align="center">
          <template #default="{ row }">{{ row.maxNightStreak ?? '-' }}</template>
        </el-table-column>
        <el-table-column prop="minRestHours" label="最小休息(h)" width="100" align="center">
          <template #default="{ row }">{{ row.minRestHours ?? '-' }}</template>
        </el-table-column>
        <el-table-column prop="personCount" label="在岗人数" width="90" align="center">
          <template #default="{ row }">{{ row.personCount || 0 }}</template>
        </el-table-column>
        <el-table-column label="操作" width="140" fixed="right">
          <template #default="{ row }">
            <el-button v-if="canWrite" link type="primary" @click="openForm(row)">编辑</el-button>
            <el-button v-if="canDelete" link type="danger" @click="onDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="visible" :title="form.id ? '编辑岗位' : '新增岗位'" width="600px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="120px">
        <el-form-item label="岗位名称" prop="name">
          <el-input v-model="form.name" maxlength="60" placeholder="如：维修工 / 弱电管理员 / 电梯管理员" />
        </el-form-item>
        <el-form-item label="所属班组">
          <el-select v-model="form.teamId" clearable placeholder="选择班组" style="width: 100%">
            <el-option v-for="t in teams" :key="t.id" :label="t.name" :value="t.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="编制人数">
          <el-input-number v-model="form.headcount" :min="0" :max="999" />
        </el-form-item>
        <el-form-item label="参与排班">
          <el-switch v-model="form.schedulable" :active-value="1" :inactive-value="0" />
          <span class="tip inline">关闭后该岗位不会被排班与覆盖需求选中</span>
        </el-form-item>
        <el-form-item label="要求持证">
          <el-switch v-model="form.requireCert" :active-value="1" :inactive-value="0" />
        </el-form-item>
        <el-form-item v-if="form.requireCert === 1" label="所需资质">
          <el-select v-model="form.qualificationId" placeholder="选择资质" style="width: 100%">
            <el-option v-for="q in quals" :key="q.id" :label="q.name" :value="q.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="允许兼岗">
          <el-switch v-model="form.allowMultiPosition" :active-value="1" :inactive-value="0" />
        </el-form-item>
        <el-form-item label="连续夜班上限">
          <el-input-number v-model="form.maxNightStreak" :min="0" :max="30" />
          <span class="tip inline">0 表示不限制</span>
        </el-form-item>
        <el-form-item label="最小休息(h)">
          <el-input-number v-model="form.minRestHours" :min="0" :max="72" />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="form.sortNo" :min="0" :max="9999" />
        </el-form-item>
        <el-form-item label="状态">
          <el-switch v-model="form.active" :active-value="1" :inactive-value="0" active-text="启用" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="200" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="visible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onSave">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Refresh } from '@element-plus/icons-vue'
import { positionList, positionCreate, positionUpdate, positionDelete, teamList, qualList } from '@/api/schedule'
import { useUserStore } from '@/store/user'

const userStore = useUserStore()
const canWrite = computed(() => userStore.hasPerm('schedule.positions', 'write'))
const canDelete = computed(() => userStore.hasPerm('schedule.positions', 'delete'))

const loading = ref(false)
const saving = ref(false)
const rows = ref([])
const teams = ref([])
const quals = ref([])
const visible = ref(false)
const formRef = ref(null)
const form = reactive(emptyForm())
const rules = {
  name: [{ required: true, message: '请输入岗位名称', trigger: 'blur' }]
}

function emptyForm() {
  return {
    id: null, name: '', teamId: null, headcount: 1, schedulable: 1, requireCert: 0, qualificationId: null,
    allowMultiPosition: 0, maxNightStreak: 0, minRestHours: 11, sortNo: 0, active: 1, remark: ''
  }
}

async function load() {
  loading.value = true
  try {
    rows.value = await positionList()
  } finally {
    loading.value = false
  }
}

function openForm(row) {
  Object.assign(form, row
    ? {
        id: row.id, name: row.name, teamId: row.teamId ?? null, headcount: row.headcount ?? 0,
        schedulable: row.schedulable ?? 1, requireCert: row.requireCert ?? 0, qualificationId: row.qualificationId ?? null,
        allowMultiPosition: row.allowMultiPosition ?? 0, maxNightStreak: row.maxNightStreak ?? 0,
        minRestHours: row.minRestHours ?? 11, sortNo: row.sortNo ?? 0, active: row.active ?? 1, remark: row.remark || ''
      }
    : emptyForm())
  visible.value = true
}

async function onSave() {
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    const payload = {
      name: form.name, teamId: form.teamId, headcount: form.headcount, schedulable: form.schedulable,
      requireCert: form.requireCert, qualificationId: form.requireCert === 1 ? form.qualificationId : null,
      allowMultiPosition: form.allowMultiPosition, maxNightStreak: form.maxNightStreak,
      minRestHours: form.minRestHours, sortNo: form.sortNo, active: form.active, remark: form.remark
    }
    if (form.id) await positionUpdate(form.id, payload)
    else await positionCreate(payload)
    ElMessage.success('已保存')
    visible.value = false
    await load()
  } finally {
    saving.value = false
  }
}

async function onDelete(row) {
  await ElMessageBox.confirm(`确定删除岗位「${row.name}」？`, '删除确认', { type: 'warning' })
  await positionDelete(row.id)
  ElMessage.success('已删除')
  await load()
}

onMounted(async () => {
  const [t, q] = await Promise.all([teamList(), qualList()])
  teams.value = t || []
  quals.value = q || []
  await load()
})
</script>

<style scoped>
.hint, .muted { color: #7a8599; font-size: 13px; }
.tip { color: #7a8599; font-size: 12px; }
.tip.inline { margin-left: 10px; }
</style>
