<template>
  <el-dialog :model-value="modelValue" :title="isEdit ? '编辑维保项目' : '新增维保项目'" width="720px"
             :close-on-click-modal="false" @update:model-value="$emit('update:modelValue', false)"
             @open="onOpen">
    <el-form ref="formRef" :model="form" :rules="rules" label-width="92px" class="form">
      <el-form-item label="维保名称" prop="name">
        <el-input v-model="form.name" maxlength="200" placeholder="如：1#冷水机组年度保养" />
      </el-form-item>

      <div class="row-2">
        <el-form-item label="所属系统" prop="system">
          <el-select v-model="form.system" style="width: 100%">
            <el-option v-for="s in metaStore.systems" :key="s.value" :label="s.label" :value="s.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="执行方式" prop="mode">
          <el-radio-group v-model="form.mode">
            <el-radio v-for="m in metaStore.modes" :key="m.value" :value="m.value">{{ m.label }}</el-radio>
          </el-radio-group>
        </el-form-item>
      </div>

      <el-form-item label="维保内容">
        <el-input v-model="form.content" type="textarea" :rows="3" maxlength="2000" show-word-limit
                  placeholder="写清每次要做什么，月度维保计划会直接打印这段" />
      </el-form-item>

      <div class="row-2">
        <el-form-item label="执行责任方">
          <el-input v-model="form.owner" maxlength="64" placeholder="班组或个人，如：机电班" />
        </el-form-item>
        <el-form-item label="维保单位">
          <el-input v-model="form.vendor" maxlength="100" placeholder="委外时填写" :disabled="form.mode === 'SELF'" />
        </el-form-item>
      </div>

      <div class="row-2">
        <el-form-item label="合同编号">
          <el-input v-model="form.contractNo" maxlength="64" placeholder="委外时填写" />
        </el-form-item>
        <el-form-item label="合同期限">
          <el-date-picker v-model="contractRange" type="daterange" value-format="YYYY-MM-DD"
                          start-placeholder="开始" end-placeholder="到期" style="width: 100%" />
        </el-form-item>
      </div>

      <el-divider content-position="left">排程规则</el-divider>

      <div class="row-3">
        <el-form-item label="维保周期" prop="cycle">
          <el-select v-model="form.cycle" style="width: 100%" @change="refreshPreview">
            <el-option v-for="c in metaStore.cycles" :key="c.value" :label="c.label" :value="c.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="起始月">
          <el-select v-model="form.startMonth" style="width: 100%" @change="refreshPreview">
            <el-option v-for="m in 12" :key="m" :label="`${m} 月`" :value="m" />
          </el-select>
        </el-form-item>
        <el-form-item label="基准日">
          <el-input-number v-model="form.anchorDay" :min="1" :max="28" controls-position="right"
                           style="width: 100%" @change="refreshPreview" />
        </el-form-item>
      </div>

      <div class="preview" :class="{ empty: !preview.count }">
        <template v-if="preview.count">
          <div class="pv-title">
            {{ preview.year }} 年将生成
            <b>{{ preview.count }}</b> 次作业
            <span v-if="preview.emptyMonths.length" class="pv-note">
              （{{ preview.emptyMonths.join('、') }} 月不排）
            </span>
          </div>
          <div class="pv-months">
            <div v-for="m in preview.months" :key="m.month" class="pv-m" :class="{ on: m.count }">
              {{ m.month }}月<em v-if="m.count > 1">×{{ m.count }}</em>
            </div>
          </div>
        </template>
        <div v-else class="pv-title">选择周期后显示全年落点</div>
      </div>

      <div class="row-2">
        <el-form-item label="状态">
          <el-switch v-model="form.active" :active-value="1" :inactive-value="0"
                     active-text="启用" inactive-text="停用" inline-prompt />
        </el-form-item>
        <el-form-item label="保存后重排">
          <el-checkbox v-model="form.reschedule">按上面的规则重算该年度排程</el-checkbox>
        </el-form-item>
      </div>

      <el-form-item label="备注">
        <el-input v-model="form.remark" maxlength="500" placeholder="选填" />
      </el-form-item>
    </el-form>

    <template #footer>
      <el-button @click="$emit('update:modelValue', false)">取消</el-button>
      <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { itemCreate, itemUpdate, schedulePreview } from '@/api/maintenance'
import { useMaintMetaStore } from '@/store/meta'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  row: { type: Object, default: null },
  year: { type: Number, default: () => new Date().getFullYear() }
})
const emit = defineEmits(['update:modelValue', 'saved'])

const metaStore = useMaintMetaStore()
const formRef = ref()
const saving = ref(false)
const preview = ref({ count: 0, months: [], emptyMonths: [], year: props.year })
const contractRange = ref([])

const isEdit = computed(() => !!props.row?.id)

const form = reactive({
  id: null,
  name: '',
  system: 'HVAC',
  mode: 'SELF',
  cycle: 'MONTH',
  content: '',
  owner: '',
  vendor: '',
  contractNo: '',
  contractStart: null,
  contractEnd: null,
  startMonth: 1,
  anchorDay: 12,
  active: 1,
  remark: '',
  reschedule: true,
  year: props.year
})

const rules = {
  name: [{ required: true, message: '请填写维保名称', trigger: 'blur' }],
  system: [{ required: true, message: '请选择所属系统', trigger: 'change' }],
  mode: [{ required: true, message: '请选择执行方式', trigger: 'change' }],
  cycle: [{ required: true, message: '请选择维保周期', trigger: 'change' }]
}

watch(contractRange, (v) => {
  form.contractStart = v && v[0] ? v[0] : null
  form.contractEnd = v && v[1] ? v[1] : null
})

async function onOpen() {
  await metaStore.load()
  if (props.row) {
    Object.assign(form, {
      id: props.row.id,
      name: props.row.name,
      system: props.row.system,
      mode: props.row.mode,
      cycle: props.row.cycle,
      content: props.row.content || '',
      owner: props.row.owner || '',
      vendor: props.row.vendor || '',
      contractNo: props.row.contractNo || '',
      contractStart: props.row.contractStart || null,
      contractEnd: props.row.contractEnd || null,
      startMonth: props.row.startMonth || 1,
      anchorDay: props.row.anchorDay || 12,
      active: props.row.active ?? 1,
      remark: props.row.remark || '',
      reschedule: true,
      year: props.year
    })
    contractRange.value = props.row.contractStart && props.row.contractEnd
      ? [props.row.contractStart, props.row.contractEnd]
      : []
  } else {
    Object.assign(form, {
      id: null,
      name: '',
      system: 'HVAC',
      mode: 'SELF',
      cycle: 'MONTH',
      content: '',
      owner: '',
      vendor: '',
      contractNo: '',
      startMonth: 1,
      anchorDay: metaStore.defaultAnchor || 12,
      active: 1,
      remark: '',
      reschedule: true,
      year: props.year
    })
    contractRange.value = []
  }
  await refreshPreview()
}

let timer = null
function refreshPreview() {
  clearTimeout(timer)
  timer = setTimeout(async () => {
    try {
      preview.value = await schedulePreview({
        year: form.year,
        cycle: form.cycle,
        startMonth: form.startMonth,
        anchorDay: form.anchorDay
      })
    } catch (e) {
      preview.value = { count: 0, months: [], emptyMonths: [] }
    }
  }, 200)
}

async function submit() {
  await formRef.value.validate()
  if (form.contractStart && form.contractEnd && form.contractEnd < form.contractStart) {
    ElMessage.error('合同到期日不能早于开始日')
    return
  }
  saving.value = true
  try {
    const payload = { ...form, year: props.year }
    if (isEdit.value) {
      await itemUpdate(form.id, payload)
    } else {
      await itemCreate(payload)
    }
    ElMessage.success('已保存')
    emit('update:modelValue', false)
    emit('saved')
  } finally {
    saving.value = false
  }
}
</script>

<style scoped>
.form {
  padding-right: 6px;
}
.row-2 {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0 16px;
}
.row-3 {
  display: grid;
  grid-template-columns: 1fr 1fr 1fr;
  gap: 0 16px;
}
.preview {
  background: #f5f7fa;
  border-radius: 6px;
  padding: 10px 14px;
  margin-bottom: 14px;
}
.preview.empty {
  color: #a8abb2;
  font-size: 13px;
}
.pv-title {
  font-size: 13px;
  color: #606266;
}
.pv-title b {
  color: #409eff;
  font-size: 15px;
  margin: 0 2px;
}
.pv-note {
  color: #a8abb2;
  font-size: 12px;
}
.pv-months {
  display: flex;
  gap: 6px;
  margin-top: 8px;
  flex-wrap: wrap;
}
.pv-m {
  width: 46px;
  text-align: center;
  font-size: 11px;
  padding: 4px 0;
  border-radius: 3px;
  background: #fff;
  color: #c0c4cc;
  border: 1px solid #ebeef5;
}
.pv-m.on {
  background: #ecf5ff;
  color: #409eff;
  border-color: #b3d8ff;
}
.pv-m em {
  font-style: normal;
  font-size: 10px;
  margin-left: 1px;
}
</style>
