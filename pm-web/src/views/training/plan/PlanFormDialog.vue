<template>
  <el-dialog :model-value="modelValue" :title="isEdit ? '编辑培训计划' : '新增培训计划'" width="780px"
             :close-on-click-modal="false" @update:model-value="close">
    <el-form ref="formRef" :model="form" :rules="rules" label-width="96px" size="default">
      <el-row :gutter="12">
        <el-col :span="8">
          <el-form-item label="计划年度">
            <el-select v-model="form.year" style="width: 100%">
              <el-option v-for="y in years" :key="y" :label="`${y} 年`" :value="y" />
            </el-select>
          </el-form-item>
        </el-col>
        <el-col :span="8">
          <el-form-item label="培训方式">
            <el-select v-model="form.form" style="width: 100%">
              <el-option v-for="f in forms" :key="f.value" :label="f.label" :value="f.value" />
            </el-select>
          </el-form-item>
        </el-col>
        <el-col :span="8">
          <el-form-item label="讲师">
            <el-input v-model="form.trainer" maxlength="64" placeholder="内部人员或外聘单位" />
          </el-form-item>
        </el-col>
      </el-row>

      <el-form-item label="培训月份" prop="months">
        <el-checkbox-group v-model="form.months" class="month-pick">
          <el-checkbox-button v-for="m in 12" :key="m" :value="m">{{ m }}月</el-checkbox-button>
        </el-checkbox-group>
        <div class="months-tip">
          可多选，比如 3 月和 9 月。保存后也能在矩阵里点格子加排或取消某个月。
        </div>
      </el-form-item>

      <el-form-item label="培训主题" prop="topic">
        <el-input v-model="form.topic" maxlength="200" show-word-limit
                  placeholder="如：消防器材使用与初期火灾处置" />
      </el-form-item>

      <el-form-item label="培训对象">
        <el-input v-model="form.target" maxlength="200" placeholder="如：全体工程人员 / 电梯班组" />
      </el-form-item>

      <el-form-item label="计划课时">
        <el-input-number v-model="form.hours" :min="0" :step="0.5" :precision="1"
                         controls-position="right" style="width: 180px" />
        <span class="months-tip" style="margin-left: 8px; display: inline">单位：小时</span>
      </el-form-item>

      <el-form-item label="培训内容">
        <el-input v-model="form.content" type="textarea" :rows="5" maxlength="2000" show-word-limit
                  placeholder="要点式写清培训内容，会带进导出表" />
      </el-form-item>

      <el-form-item label="备注">
        <el-input v-model="form.remark" maxlength="500" placeholder="选填" />
      </el-form-item>
    </el-form>

    <template #footer>
      <el-button @click="close(false)">取消</el-button>
      <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { planCreate, planUpdate } from '@/api/training'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  row: { type: Object, default: null },
  year: { type: Number, required: true },
  forms: { type: Array, default: () => [] }
})
const emit = defineEmits(['update:modelValue', 'saved'])

const formRef = ref(null)
const saving = ref(false)
const isEdit = computed(() => !!(props.row && props.row.id))

const years = computed(() => {
  const y = new Date().getFullYear()
  return [y - 1, y, y + 1, y + 2]
})

const form = reactive({
  year: props.year,
  months: [],
  topic: '',
  form: 'CENTER',
  hours: 1,
  target: '',
  trainer: '',
  content: '',
  remark: ''
})

const rules = {
  topic: [{ required: true, message: '请填写培训主题', trigger: 'blur' }],
  months: [{
    validator: (rule, value, cb) => {
      if (!value || !value.length) {
        cb(new Error('至少选一个培训月份'))
        return
      }
      cb()
    },
    trigger: 'change'
  }]
}

watch(() => props.modelValue, (v) => {
  if (!v) return
  const r = props.row
  form.year = r?.year || props.year
  // 老数据没有 months 时退回单个月份
  form.months = Array.isArray(r?.months) && r.months.length
    ? [...r.months]
    : [r?.planMonth || (new Date().getMonth() + 1)]
  form.topic = r?.topic || ''
  form.form = r?.form || 'CENTER'
  // 编辑时回填原课时，避免提交时把已有课时冲回默认 1
  form.hours = r?.hours != null ? Number(r.hours) : 1
  form.target = r?.target || ''
  form.trainer = r?.trainer || ''
  form.content = r?.content || ''
  form.remark = r?.remark || ''
  formRef.value?.clearValidate()
})

function close(v) {
  emit('update:modelValue', v === true)
}

async function submit() {
  await formRef.value.validate()
  saving.value = true
  try {
    const payload = { ...form, months: [...form.months].sort((a, b) => a - b) }
    if (isEdit.value) {
      await planUpdate(props.row.id, payload)
      ElMessage.success('已保存')
    } else {
      await planCreate(payload)
      ElMessage.success('已新增')
    }
    emit('saved')
    close(false)
  } finally {
    saving.value = false
  }
}
</script>

<style scoped>
.month-pick {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 0;
}
.month-pick :deep(.el-checkbox-button__inner) {
  padding: 8px 11px;
  font-size: 12px;
}
.months-tip {
  font-size: 12px;
  color: #909399;
  line-height: 1.6;
  margin-top: 6px;
}
</style>
