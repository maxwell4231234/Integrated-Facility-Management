<template>
  <div class="page">
    <h2 class="page-title">班组管理</h2>
    <p class="page-desc">维修 / 运行 / 电梯 / 弱电等班组；岗位、人员与工作休息规则都挂到班组上。</p>

    <div class="toolbar">
      <el-button v-if="canWrite" type="primary" :icon="Plus" @click="openForm()">新增班组</el-button>
      <el-button :icon="Refresh" @click="load">刷新</el-button>
      <div class="spacer" />
      <span class="hint">共 {{ rows.length }} 个班组</span>
    </div>

    <el-card shadow="never">
      <el-table :data="rows" v-loading="loading" stripe>
        <el-table-column prop="name" label="班组名称" min-width="180" />
        <el-table-column prop="teamTypeLabel" label="类型" width="120">
          <template #default="{ row }">
            <el-tag effect="plain" size="small">{{ row.teamTypeLabel || row.teamType }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="leaderName" label="负责人" width="120">
          <template #default="{ row }">{{ row.leaderName || '-' }}</template>
        </el-table-column>
        <el-table-column prop="memberCount" label="成员数" width="90" align="center">
          <template #default="{ row }">{{ row.memberCount || 0 }}</template>
        </el-table-column>
        <el-table-column prop="sortNo" label="排序" width="80" align="center" />
        <el-table-column label="状态" width="90" align="center">
          <template #default="{ row }">
            <el-tag :type="row.active === 1 ? 'success' : 'info'" size="small">
              {{ row.active === 1 ? '启用' : '停用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="remark" label="备注" min-width="160" show-overflow-tooltip />
        <el-table-column label="操作" width="140" fixed="right">
          <template #default="{ row }">
            <el-button v-if="canWrite" link type="primary" @click="openForm(row)">编辑</el-button>
            <el-button v-if="canDelete" link type="danger" @click="onDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="visible" :title="form.id ? '编辑班组' : '新增班组'" width="520px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="96px">
        <el-form-item label="班组名称" prop="name">
          <el-input v-model="form.name" maxlength="60" placeholder="如：维修班组" />
        </el-form-item>
        <el-form-item label="班组类型" prop="teamType">
          <el-select v-model="form.teamType" style="width: 100%">
            <el-option v-for="o in teamTypes" :key="o.value" :label="o.label" :value="o.value" />
          </el-select>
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
import { teamList, teamCreate, teamUpdate, teamDelete, getLabels } from '@/api/schedule'
import { useUserStore } from '@/store/user'

const userStore = useUserStore()
const canWrite = computed(() => userStore.hasPerm('schedule.teams', 'write'))
const canDelete = computed(() => userStore.hasPerm('schedule.teams', 'delete'))

const loading = ref(false)
const saving = ref(false)
const rows = ref([])
const teamTypes = ref([])
const visible = ref(false)
const formRef = ref(null)
const form = reactive({ id: null, name: '', teamType: 'MAINT', sortNo: 0, active: 1, remark: '' })
const rules = {
  name: [{ required: true, message: '请输入班组名称', trigger: 'blur' }],
  teamType: [{ required: true, message: '请选择班组类型', trigger: 'change' }]
}

async function load() {
  loading.value = true
  try {
    rows.value = await teamList()
  } finally {
    loading.value = false
  }
}

function openForm(row) {
  Object.assign(form, row
    ? { id: row.id, name: row.name, teamType: row.teamType || 'MAINT', sortNo: row.sortNo ?? 0, active: row.active ?? 1, remark: row.remark || '' }
    : { id: null, name: '', teamType: 'MAINT', sortNo: 0, active: 1, remark: '' })
  visible.value = true
}

async function onSave() {
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    const payload = { name: form.name, teamType: form.teamType, sortNo: form.sortNo, active: form.active, remark: form.remark }
    if (form.id) await teamUpdate(form.id, payload)
    else await teamCreate(payload)
    ElMessage.success('已保存')
    visible.value = false
    await load()
  } finally {
    saving.value = false
  }
}

async function onDelete(row) {
  await ElMessageBox.confirm(`确定删除班组「${row.name}」？`, '删除确认', { type: 'warning' })
  await teamDelete(row.id)
  ElMessage.success('已删除')
  await load()
}

onMounted(async () => {
  const [lbl] = await Promise.all([getLabels(), load()])
  teamTypes.value = lbl?.teamTypes || []
})
</script>

<style scoped>
.hint { color: #7a8599; font-size: 13px; }
</style>
