<template>
  <el-dialog :model-value="modelValue" title="年度维保计划 Excel 导入" width="980px" top="6vh"
             :close-on-click-modal="false" @update:model-value="close" @closed="reset">
    <el-steps :active="step" align-center finish-status="success" class="steps">
      <el-step title="选择文件" description="上传年度维保计划表" />
      <el-step title="核对预览" description="确认项目与排程落点" />
      <el-step title="导入完成" description="写入项目库与作业" />
    </el-steps>

    <!-- 第一步 -->
    <div v-if="step === 0" class="step-body">
      <el-upload drag :auto-upload="false" :show-file-list="false" accept=".xlsx,.xls"
                 :on-change="onFileChange">
        <el-icon class="up-icon"><UploadFilled /></el-icon>
        <div class="up-text">
          <div class="up-main">把文件拖到这里，或点击选择</div>
          <div class="up-sub">支持 xlsx / xls；表头可以不在第一行，识别「维保名称」列定位</div>
        </div>
      </el-upload>

      <div v-if="file" class="file-row">
        <el-icon><Document /></el-icon>
        <span class="file-name">{{ file.name }}</span>
        <span class="file-size">{{ (file.size / 1024).toFixed(0) }} KB</span>
        <el-button link type="danger" @click="file = null">移除</el-button>
      </div>

      <el-form label-width="96px" class="opt-form">
        <el-form-item label="导入年度">
          <el-select v-model="year" style="width: 140px">
            <el-option v-for="y in years" :key="y" :label="`${y} 年`" :value="y" />
          </el-select>
          <span class="hint">排程写入该年度的作业表</span>
        </el-form-item>
      </el-form>
    </div>

    <!-- 第二步 -->
    <div v-else-if="step === 1" class="step-body">
      <div class="pv-head">
        <div class="pv-sum">
          <div class="pv-item"><span>识别项目</span><b>{{ preview.itemCount }}</b></div>
          <div class="pv-item"><span>新增</span><b class="ok">{{ preview.newCount }}</b></div>
          <div class="pv-item"><span>更新已有</span><b>{{ preview.updateCount }}</b></div>
          <div class="pv-item"><span>生成作业</span><b>{{ preview.workCount }}</b></div>
          <div class="pv-item"><span>冲突格</span><b class="warn">{{ preview.conflictCount }}</b></div>
        </div>
        <div class="pv-meta">
          <div>工作表：{{ preview.sheetName }}（表头第 {{ preview.headerRow }} 行）</div>
          <div>文件：{{ preview.fileName }}</div>
        </div>
      </div>

      <el-alert v-if="(preview.conflicts || []).length" type="warning" :closable="false" class="alert">
        <template #title>
          发现 {{ preview.conflicts.length }} 处冲突（文件内重名行，或周期与落月不一致的格子）
        </template>
        <div class="conflict-list">
          <div v-for="(c, i) in preview.conflicts.slice(0, 6)" :key="i" class="conflict-item">{{ c.msg }}</div>
          <div v-if="preview.conflicts.length > 6" class="conflict-more">
            还有 {{ preview.conflicts.length - 6 }} 处…
          </div>
        </div>
      </el-alert>

      <div v-if="(preview.warnings || []).length" class="warn-list">
        <div v-for="(w, i) in preview.warnings" :key="i">· {{ w }}</div>
      </div>
      <div v-if="(preview.noSchedule || []).length" class="warn-list">
        <div>· 以下项目在表里没有任何月份标记，只导入项目不排程：{{ preview.noSchedule.join('、') }}</div>
      </div>

      <el-table :data="preview.items" size="small" border height="300" class="pv-table">
        <el-table-column prop="row" label="行" width="52" />
        <el-table-column prop="name" label="维保项目" min-width="200" show-overflow-tooltip />
        <el-table-column prop="systemLabel" label="系统" width="104" />
        <el-table-column prop="modeLabel" label="方式" width="86" />
        <el-table-column prop="cycleLabel" label="周期" width="76" />
        <el-table-column label="月份落点" min-width="240">
          <template #default="{ row }">
            <span v-for="(code, m) in row.months" :key="m" class="m-chip" :class="code.toLowerCase()">
              {{ m }}月
            </span>
            <span v-if="!Object.keys(row.months).length" class="m-empty">未排</span>
          </template>
        </el-table-column>
        <el-table-column prop="workCount" label="次数" width="60" align="center" />
        <el-table-column label="状态" width="82" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.duplicate" size="small" type="danger">重名</el-tag>
            <el-tag v-else-if="row.hasConflict" size="small" type="warning">有冲突</el-tag>
            <el-tag v-else-if="row.exists" size="small" type="info">更新</el-tag>
            <el-tag v-else size="small" type="success">新增</el-tag>
          </template>
        </el-table-column>
      </el-table>

      <div class="opt-row">
        <el-checkbox v-model="strict">严格模式：跳过周期与落月不一致的格子；文件内重名行整行跳过</el-checkbox>
        <el-checkbox v-model="clearYear">先清理该年度空白未完成作业（默认不勾）</el-checkbox>
      </div>
      <div class="danger-tip" v-if="clearYear">
        注意：只清理「尚未开始登记」的空白未完成作业；已完成、延期、已填维保人/备注或带附件的作业都会保留。
      </div>
    </div>

    <!-- 第三步 -->
    <div v-else class="step-body done">
      <el-icon class="done-icon"><CircleCheckFilled /></el-icon>
      <div class="done-title">导入完成</div>
      <div class="done-grid">
        <div><span>项目</span><b>{{ result.items }}</b></div>
        <div><span>新增</span><b>{{ result.newItems }}</b></div>
        <div><span>更新</span><b>{{ result.updateItems }}</b></div>
        <div><span>作业</span><b>{{ result.works }}</b></div>
        <div><span>清理空白</span><b>{{ result.cleared || 0 }}</b></div>
        <div><span>保留</span><b>{{ result.kept || 0 }}</b></div>
        <div><span>跳过</span><b>{{ result.skipped }}</b></div>
      </div>
      <div class="done-tip">可以到「年度维保计划」查看落点，或到「月度维保计划」开始登记。</div>
    </div>

    <template #footer>
      <el-button @click="close(false)">关闭</el-button>
      <el-button v-if="step === 0" type="primary" :loading="loading" :disabled="!file" @click="onPreview">
        解析并预览
      </el-button>
      <el-button v-if="step === 1" @click="step = 0">上一步</el-button>
      <el-button v-if="step === 1" type="primary" :loading="loading" @click="onCommit">确认导入</el-button>
      <el-button v-if="step === 2" type="primary" @click="close(true)">完成</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { CircleCheckFilled, Document, UploadFilled } from '@element-plus/icons-vue'
import { importCommit, importPreview } from '@/api/maintenance'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  year: { type: Number, default: () => new Date().getFullYear() }
})
const emit = defineEmits(['update:modelValue', 'done'])

const step = ref(0)
const loading = ref(false)
const file = ref(null)
const year = ref(props.year)
const preview = ref({ items: [], conflicts: [], warnings: [], noSchedule: [] })
const result = ref({})
const strict = ref(true)
const clearYear = ref(false)

const years = computed(() => {
  const y = new Date().getFullYear()
  return [y - 1, y, y + 1, y + 2]
})

function onFileChange(uploadFile) {
  file.value = uploadFile.raw
}

async function onPreview() {
  loading.value = true
  try {
    preview.value = await importPreview(file.value, year.value)
    step.value = 1
  } finally {
    loading.value = false
  }
}

async function onCommit() {
  loading.value = true
  try {
    result.value = await importCommit({
      token: preview.value.token,
      year: year.value,
      strict: strict.value,
      clearYear: clearYear.value
    })
    step.value = 2
    emit('done')
    ElMessage.success(`导入完成：${result.value.works} 次作业`)
  } finally {
    loading.value = false
  }
}

function close(refresh) {
  emit('update:modelValue', false)
  if (refresh === true) {
    emit('done')
  }
}

function reset() {
  step.value = 0
  file.value = null
  preview.value = { items: [], conflicts: [], warnings: [], noSchedule: [] }
  result.value = {}
  strict.value = true
  clearYear.value = false
}
</script>

<style scoped>
.steps {
  margin-bottom: 18px;
}
.step-body {
  min-height: 260px;
}
.up-icon {
  font-size: 44px;
  color: #c0c4cc;
  margin-top: 26px;
}
.up-text {
  margin-bottom: 26px;
}
.up-main {
  font-size: 14px;
  color: #606266;
}
.up-sub {
  font-size: 12px;
  color: #a8abb2;
  margin-top: 4px;
}
.file-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 10px;
  padding: 8px 12px;
  background: #f5f7fa;
  border-radius: 6px;
  font-size: 13px;
}
.file-name {
  color: #303133;
}
.file-size {
  color: #909399;
  font-size: 12px;
}
.opt-form {
  margin-top: 14px;
}
.hint {
  margin-left: 10px;
  color: #a8abb2;
  font-size: 12px;
}
.pv-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  background: #f5f7fa;
  border-radius: 8px;
  padding: 10px 14px;
  margin-bottom: 10px;
}
.pv-sum {
  display: flex;
  gap: 20px;
}
.pv-item span {
  color: #909399;
  font-size: 12px;
  margin-right: 4px;
}
.pv-item b {
  font-size: 16px;
}
.pv-item b.ok {
  color: #67c23a;
}
.pv-item b.warn {
  color: #e6a23c;
}
.pv-meta {
  font-size: 12px;
  color: #909399;
  text-align: right;
  line-height: 1.5;
}
.alert {
  margin-bottom: 10px;
}
.conflict-list {
  margin-top: 6px;
  font-size: 12px;
  line-height: 1.7;
}
.conflict-item {
  color: #b88230;
}
.conflict-more {
  color: #a8abb2;
}
.warn-list {
  font-size: 12px;
  color: #909399;
  line-height: 1.7;
  margin-bottom: 8px;
}
.pv-table {
  margin-bottom: 10px;
}
.m-chip {
  display: inline-block;
  padding: 0 5px;
  margin: 1px 3px 1px 0;
  border-radius: 3px;
  font-size: 11px;
  background: #ecf5ff;
  color: #409eff;
}
.m-chip.half {
  background: #fdf6ec;
  color: #e6a23c;
}
.m-empty {
  color: #c0c4cc;
  font-size: 12px;
}
.opt-row {
  display: flex;
  gap: 24px;
  font-size: 13px;
}
.danger-tip {
  margin-top: 6px;
  font-size: 12px;
  color: #f56c6c;
}
.done {
  text-align: center;
  padding-top: 20px;
}
.done-icon {
  font-size: 56px;
  color: #67c23a;
}
.done-title {
  font-size: 17px;
  font-weight: 600;
  margin: 10px 0 18px;
}
.done-grid {
  display: flex;
  justify-content: center;
  gap: 30px;
  margin-bottom: 16px;
}
.done-grid span {
  color: #909399;
  font-size: 12px;
  margin-right: 5px;
}
.done-grid b {
  font-size: 18px;
}
.done-tip {
  color: #909399;
  font-size: 13px;
}
</style>
