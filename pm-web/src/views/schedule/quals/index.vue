<template>
  <div class="page">
    <h2 class="page-title">资质管理</h2>
    <p class="page-desc">岗位要求持证时，人员须持有有效资质才可排班；到期前 30 天自动发站内信提醒。</p>

    <div class="toolbar">
      <el-button v-if="canWrite" type="primary" :icon="Plus" @click="openForm()">新增资质</el-button>
      <el-button :icon="Refresh" @click="load">刷新</el-button>
      <div class="spacer" />
      <span class="hint">共 {{ rows.length }} 种资质</span>
    </div>

    <el-card shadow="never">
      <el-table :data="rows" v-loading="loading" stripe>
        <el-table-column prop="code" label="编码" width="120" />
        <el-table-column prop="name" label="资质名称" min-width="180" />
        <el-table-column prop="validMonths" label="默认有效期(月)" width="130" align="center">
          <template #default="{ row }">{{ row.validMonths || '-' }}</template>
        </el-table-column>
        <el-table-column prop="holderCount" label="持证人数" width="100" align="center">
          <template #default="{ row }">{{ row.holderCount || 0 }}</template>
        </el-table-column>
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

    <el-dialog v-model="visible" :title="form.id ? '编辑资质' : '新增资质'" width="520px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="116px">
        <el-form-item label="资质编码" prop="code">
          <el-input v-model="form.code" maxlength="30" placeholder="如：DG 电工证" />
        </el-form-item>
        <el-form-item label="资质名称" prop="name">
          <el-input v-model="form.name" maxlength="60" placeholder="如：低压电工作业证" />
        </el-form-item>
        <el-form-item label="默认有效期(月)">
          <el-input-number v-model="form.validMonths" :min="0" :max="600" />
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
import { qualList, qualCreate, qualUpdate, qualDelete } from '@/api/schedule'
import { useUserStore } from '@/store/user'

const userStore = useUserStore()
const canWrite = computed(() => userStore.hasPerm('schedule.qualifications', 'write'))
const canDelete = computed(() => userStore.hasPerm('schedule.qualifications', 'delete'))

const loading = ref(false)
const saving = ref(false)
const rows = ref([])
const visible = ref(false)
const formRef = ref(null)
const form = reactive({ id: null, code: '', name: '', validMonths: 36, active: 1, remark: '' })
const rules = {
  code: [{ required: true, message: '请输入资质编码', trigger: 'blur' }],
  name: [{ required: true, message: '请输入资质名称', trigger: 'blur' }]
}

async function load() {
  loading.value = true
  try {
    rows.value = await qualList()
  } finally {
    loading.value = false
  }
}

function openForm(row) {
  Object.assign(form, row
    ? { id: row.id, code: row.code, name: row.name, validMonths: row.validMonths ?? 36, active: row.active ?? 1, remark: row.remark || '' }
    : { id: null, code: '', name: '', validMonths: 36, active: 1, remark: '' })
  visible.value = true
}

async function onSave() {
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    const payload = { code: form.code, name: form.name, validMonths: form.validMonths, active: form.active, remark: form.remark }
    if (form.id) await qualUpdate(form.id, payload)
    else await qualCreate(payload)
    ElMessage.success('已保存')
    visible.value = false
    await load()
  } finally {
    saving.value = false
  }
}

async function onDelete(row) {
  await ElMessageBox.confirm(`确定删除资质「${row.name}」？`, '删除确认', { type: 'warning' })
  await qualDelete(row.id)
  ElMessage.success('已删除')
  await load()
}

onMounted(load)
</script>

<style scoped>
.hint { color: #7a8599; font-size: 13px; }
</style>
