<template>
  <div class="page">
    <h2 class="page-title">班次模板</h2>
    <p class="page-desc">定义班次起止时间、跨天与夜班；支持多段班（如 08:00-12:00,13:00-17:00）。规则引擎按班次时间计算工时与休息间隔。</p>

    <div class="toolbar">
      <el-button v-if="canWrite" type="primary" :icon="Plus" @click="openForm()">新增班次</el-button>
      <el-button :icon="Refresh" @click="load">刷新</el-button>
      <div class="spacer" />
      <span class="hint">共 {{ rows.length }} 个班次</span>
    </div>

    <el-card shadow="never">
      <el-table :data="rows" v-loading="loading" stripe>
        <el-table-column prop="name" label="班次名称" min-width="150" />
        <el-table-column prop="shortName" label="简称" width="80" align="center" />
        <el-table-column label="颜色" width="80" align="center">
          <template #default="{ row }">
            <span class="swatch" :style="{ background: row.color || '#409eff' }" />
          </template>
        </el-table-column>
        <el-table-column prop="timeLabel" label="时间" min-width="200" />
        <el-table-column label="跨天" width="80" align="center">
          <template #default="{ row }">
            <el-tag :type="row.crossDay === 1 ? 'warning' : 'info'" size="small">{{ row.crossDay === 1 ? '是' : '否' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="夜班" width="80" align="center">
          <template #default="{ row }">
            <el-tag :type="row.night === 1 ? 'danger' : 'info'" size="small">{{ row.night === 1 ? '夜班' : '白班' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="durationHours" label="时长(h)" width="90" align="center" />
        <el-table-column prop="sortNo" label="排序" width="80" align="center" />
        <el-table-column label="状态" width="90" align="center">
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

    <el-dialog v-model="visible" :title="form.id ? '编辑班次' : '新增班次'" width="560px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="104px">
        <el-form-item label="班次名称" prop="name">
          <el-input v-model="form.name" maxlength="40" placeholder="如：白班 / 夜班" />
        </el-form-item>
        <el-form-item label="简称">
          <el-input v-model="form.shortName" maxlength="4" placeholder="如：白 / 夜（留空自动取前两字）" />
        </el-form-item>
        <el-form-item label="单段班时间">
          <div class="time-row">
            <el-time-picker v-model="form.startTime" value-format="HH:mm" format="HH:mm" placeholder="开始" :clearable="false" />
            <span class="sep">至</span>
            <el-time-picker v-model="form.endTime" value-format="HH:mm" format="HH:mm" placeholder="结束" :clearable="false" />
          </div>
        </el-form-item>
        <el-form-item label="多段班">
          <el-input v-model="form.segments" placeholder="可选，如 08:00-12:00,13:00-17:00（填了则优先按多段班）" />
          <div class="tip">多段班按先后顺序填写，用逗号分隔；不填则用上面的单段班时间。</div>
        </el-form-item>
        <el-form-item label="跨天">
          <el-switch v-model="form.crossDay" :active-value="1" :inactive-value="0" @change="onCrossChange" />
          <span class="tip inline">结束时间早于开始时间会自动判为跨天</span>
        </el-form-item>
        <el-form-item label="是否夜班">
          <el-radio-group v-model="form.night">
            <el-radio :value="null">自动推断</el-radio>
            <el-radio :value="1">夜班</el-radio>
            <el-radio :value="0">白班</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="颜色">
          <div class="color-row">
            <span
              v-for="c in colors"
              :key="c"
              class="swatch clickable"
              :class="{ active: form.color === c }"
              :style="{ background: c }"
              @click="form.color = c"
            />
          </div>
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="form.sortNo" :min="0" :max="999" />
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
import { shiftList, shiftCreate, shiftUpdate, shiftDelete, getLabels } from '@/api/schedule'
import { useUserStore } from '@/store/user'

const userStore = useUserStore()
const canWrite = computed(() => userStore.hasPerm('schedule.shifts', 'write'))
const canDelete = computed(() => userStore.hasPerm('schedule.shifts', 'delete'))

const loading = ref(false)
const saving = ref(false)
const rows = ref([])
const colors = ref(['#409eff', '#67c23a', '#e6a23c', '#f56c6c', '#909399', '#8e6ee6'])
const visible = ref(false)
const formRef = ref(null)
const form = reactive(emptyForm())
const rules = {
  name: [{ required: true, message: '请输入班次名称', trigger: 'blur' }]
}

function emptyForm() {
  return { id: null, name: '', shortName: '', startTime: '08:00', endTime: '16:00', segments: '', crossDay: 0, night: null, color: '', sortNo: 0, active: 1, remark: '' }
}

function onCrossChange(v) {
  if (v === 1 && form.endTime && form.startTime && form.endTime > form.startTime) {
    // 用户显式勾选跨天，保持值不变；规则层会按跨天处理
  }
}

async function load() {
  loading.value = true
  try {
    rows.value = await shiftList()
  } finally {
    loading.value = false
  }
}

function openForm(row) {
  Object.assign(form, row
    ? {
        id: row.id, name: row.name, shortName: row.shortName || '', startTime: row.startTime || '08:00',
        endTime: row.endTime || '16:00', segments: row.segments || '', crossDay: row.crossDay ?? 0,
        night: row.night ?? null, color: row.color || '', sortNo: row.sortNo ?? 0, active: row.active ?? 1, remark: row.remark || ''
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
      name: form.name, shortName: form.shortName, startTime: form.startTime, endTime: form.endTime,
      segments: form.segments, crossDay: form.crossDay, night: form.night, color: form.color,
      sortNo: form.sortNo, active: form.active, remark: form.remark
    }
    if (form.id) await shiftUpdate(form.id, payload)
    else await shiftCreate(payload)
    ElMessage.success('已保存')
    visible.value = false
    await load()
  } finally {
    saving.value = false
  }
}

async function onDelete(row) {
  await ElMessageBox.confirm(`确定删除班次「${row.name}」？`, '删除确认', { type: 'warning' })
  await shiftDelete(row.id)
  ElMessage.success('已删除')
  await load()
}

onMounted(async () => {
  const [lbl] = await Promise.all([getLabels(), load()])
  if (lbl?.colors?.length) colors.value = lbl.colors
})
</script>

<style scoped>
.hint { color: #7a8599; font-size: 13px; }
.swatch { display: inline-block; width: 18px; height: 18px; border-radius: 4px; vertical-align: middle; }
.swatch.clickable { cursor: pointer; margin-right: 6px; }
.swatch.active { outline: 2px solid #1f2633; outline-offset: 2px; }
.time-row { display: flex; align-items: center; gap: 8px; }
.sep { color: #7a8599; }
.tip { color: #7a8599; font-size: 12px; margin-top: 4px; line-height: 1.5; }
.tip.inline { margin: 0 0 0 10px; display: inline; }
</style>
