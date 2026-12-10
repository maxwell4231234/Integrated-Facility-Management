<template>
  <div class="page">
    <div class="page-head">
      <div class="head-left">
        <h2>点检项目库</h2>
        <span class="sub">标准条目的唯一来源；模板里存的是快照，改这里不影响已发布模板</span>
      </div>
      <div class="head-right">
        <el-button type="primary" :icon="Plus" @click="openCreate">新建项目</el-button>
      </div>
    </div>

    <div class="filter-bar">
      <el-input v-model="query.keyword" placeholder="编码 / 名称" clearable style="width: 200px"
                @keyup.enter="search" @clear="search" />
      <el-select v-model="query.itemType" placeholder="全部类型" clearable style="width: 140px" @change="search">
        <el-option v-for="(label, code) in dicts.itemTypes" :key="code" :label="label" :value="code" />
      </el-select>
      <el-select v-model="query.active" placeholder="全部状态" clearable style="width: 120px" @change="search">
        <el-option label="仅启用" :value="1" />
        <el-option label="仅停用" :value="0" />
      </el-select>
      <el-button :icon="Search" @click="search">查询</el-button>
    </div>

    <el-table v-loading="loading" :data="rows" border stripe>
      <el-table-column prop="code" label="编码" width="100" />
      <el-table-column prop="name" label="项目名称" min-width="180" show-overflow-tooltip />
      <el-table-column prop="itemTypeLabel" label="类型" width="130" />
      <el-table-column label="判定" min-width="150">
        <template #default="{ row }">
          <span>{{ row.judgeTypeLabel }}</span>
          <span v-if="row.judgeType === 'RANGE' && row.minVal !== null" class="range">
            {{ rangeText(row) }}
          </span>
        </template>
      </el-table-column>
      <el-table-column label="必填/拍照" width="120" align="center">
        <template #default="{ row }">
          <el-tag v-if="row.required === 1" size="small" type="warning">必填</el-tag>
          <el-tag v-if="row.photoRequired === 1" size="small" type="success">拍照</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="90" align="center">
        <template #default="{ row }">
          <el-tag :type="row.active === 1 ? 'success' : 'info'" size="small">
            {{ row.active === 1 ? '启用' : '停用' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="190" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
          <el-button v-if="row.active === 1" link type="warning" @click="disable(row)">停用</el-button>
          <el-button v-else link type="success" @click="enable(row)">启用</el-button>
          <el-button link type="danger" @click="remove(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination class="pager" background layout="total, sizes, prev, pager, next"
                   :total="total" :current-page="query.page" :page-size="query.size"
                   :page-sizes="[20, 50, 100]"
                   @current-change="(p) => { query.page = p; load() }"
                   @size-change="(s) => { query.size = s; query.page = 1; load() }" />

    <el-dialog v-model="dialog" :title="form.id ? '编辑项目' : '新建项目'" width="680px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="96px">
        <el-form-item label="项目编码">
          <el-input v-model="form.code" placeholder="留空自动生成 IP-0001" :disabled="!!form.id" />
        </el-form-item>
        <el-form-item label="项目名称" prop="name">
          <el-input v-model="form.name" maxlength="100" placeholder="如「配电柜指示灯」" />
        </el-form-item>
        <el-form-item label="项目类型" prop="itemType">
          <el-select v-model="form.itemType" style="width: 100%" @change="onTypeChange">
            <el-option v-for="(label, code) in dicts.itemTypes" :key="code" :label="label" :value="code" />
          </el-select>
        </el-form-item>
        <el-form-item label="判定方式">
          <el-select v-model="form.judgeType" style="width: 100%">
            <el-option v-for="(label, code) in judgeOptions" :key="code" :label="label" :value="code" />
          </el-select>
        </el-form-item>

        <template v-if="form.itemType === 'NUMBER'">
          <el-form-item label="单位">
            <el-input v-model="form.unit" maxlength="16" placeholder="℃ / MPa / A" style="width: 200px" />
          </el-form-item>
          <el-form-item label="小数位">
            <el-input-number v-model="form.numPrecision" :min="0" :max="4" />
          </el-form-item>
          <el-form-item v-if="form.judgeType === 'RANGE'" label="上下限" required>
            <el-input-number v-model="form.minVal" :precision="form.numPrecision" controls-position="right" style="width: 140px" />
            <span class="dash">~</span>
            <el-input-number v-model="form.maxVal" :precision="form.numPrecision" controls-position="right" style="width: 140px" />
            <span class="hint">含边界；超出判不合格</span>
          </el-form-item>
        </template>

        <el-form-item v-if="isOptionType" label="选项">
          <div class="opts">
            <div v-for="(o, i) in form.options" :key="i" class="opt-row">
              <el-input v-model="o.v" maxlength="50" placeholder="选项文本" style="width: 220px" />
              <el-checkbox v-model="o.ok">合格项</el-checkbox>
              <el-button link type="danger" @click="form.options.splice(i, 1)">删除</el-button>
            </div>
            <el-button link type="primary" :icon="Plus" @click="form.options.push({ v: '', ok: false })">
              添加选项
            </el-button>
          </div>
        </el-form-item>

        <el-form-item label="必填">
          <el-switch v-model="form.required" :active-value="1" :inactive-value="0" />
          <span class="hint">非必填时未填记为「不适用」，不参与合格率</span>
        </el-form-item>
        <el-form-item label="强制拍照">
          <el-switch v-model="form.photoRequired" :active-value="1" :inactive-value="0" />
          <span class="hint">现场没拍照提交会被服务端拦下</span>
        </el-form-item>
        <el-form-item label="排序号">
          <el-input-number v-model="form.sortNo" :min="1" :max="9999" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="500" show-word-limit />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Search } from '@element-plus/icons-vue'
import {
  insDicts, insItemCreate, insItemDelete, insItemDisable, insItemEnable, insItemGet, insItemPage, insItemUpdate
} from '@/api/inspection'

const loading = ref(false)
const saving = ref(false)
const dialog = ref(false)
const rows = ref([])
const total = ref(0)
const formRef = ref()
const dicts = ref({ itemTypes: {}, judgeTypes: {} })

const query = reactive({ keyword: '', itemType: null, active: null, page: 1, size: 20 })

const blank = () => ({
  id: null, code: '', name: '', itemType: 'CHECK', judgeType: 'NORMAL',
  unit: '', numPrecision: 0, minVal: null, maxVal: null, options: [],
  required: 1, photoRequired: 0, sortNo: 100, active: 1, remark: ''
})
const form = ref(blank())
const rules = {
  name: [{ required: true, message: '请输入项目名称', trigger: 'blur' }],
  itemType: [{ required: true, message: '请选择项目类型', trigger: 'change' }]
}

const isOptionType = computed(() => form.value.itemType === 'SINGLE' || form.value.itemType === 'MULTI')
/** 判定方式按类型收敛：数值只留「区间/不判定」，勾选/文本/拍照固定「无阈值」 */
const judgeOptions = computed(() => {
  const all = dicts.value.judgeTypes || {}
  if (form.value.itemType === 'NUMBER') {
    return { RANGE: all.RANGE, NONE: all.NONE }
  }
  if (isOptionType.value) {
    return { OPTION: all.OPTION, NONE: all.NONE }
  }
  return { NORMAL: all.NORMAL }
})

function rangeText(row) {
  const p = (v) => Number(v).toString()
  if (row.minVal !== null && row.maxVal !== null) return `${p(row.minVal)} ~ ${p(row.maxVal)}${row.unit || ''}`
  if (row.minVal !== null) return `≥ ${p(row.minVal)}${row.unit || ''}`
  return `≤ ${p(row.maxVal)}${row.unit || ''}`
}

async function load() {
  loading.value = true
  try {
    const data = await insItemPage(query)
    rows.value = data.list
    total.value = Number(data.total)
  } finally {
    loading.value = false
  }
}

function search() {
  query.page = 1
  load()
}

function onTypeChange() {
  const keys = Object.keys(judgeOptions.value)
  if (!keys.includes(form.value.judgeType)) {
    form.value.judgeType = keys[0]
  }
  if (isOptionType.value && form.value.options.length === 0) {
    form.value.options = [{ v: '', ok: false }]
  }
}

function openCreate() {
  form.value = blank()
  dialog.value = true
}

async function openEdit(row) {
  const d = await insItemGet(row.id)
  form.value = {
    id: d.id,
    code: d.code,
    name: d.name,
    itemType: d.itemType,
    judgeType: d.judgeType,
    unit: d.unit,
    numPrecision: d.numPrecision ?? 0,
    minVal: d.minVal === null ? null : Number(d.minVal),
    maxVal: d.maxVal === null ? null : Number(d.maxVal),
    options: (d.options || []).map((o) => ({ v: o.v, ok: !!o.ok })),
    required: d.required,
    photoRequired: d.photoRequired,
    sortNo: d.sortNo,
    active: d.active,
    remark: d.remark
  }
  dialog.value = true
}

async function submit() {
  await formRef.value.validate()
  saving.value = true
  try {
    const payload = { ...form.value }
    if (payload.itemType !== 'NUMBER') {
      payload.unit = null
      payload.numPrecision = 0
      payload.minVal = null
      payload.maxVal = null
    }
    if (!isOptionType.value) {
      payload.options = null
    }
    if (form.value.id) {
      await insItemUpdate(form.value.id, payload)
    } else {
      await insItemCreate(payload)
    }
    ElMessage.success('已保存')
    dialog.value = false
    load()
  } finally {
    saving.value = false
  }
}

async function disable(row) {
  const n = await insItemDisable(row.id)
  ElMessage.success(n > 0
    ? `已停用；${n} 个已发布版本里的快照不受影响`
    : '已停用')
  load()
}

async function enable(row) {
  await insItemEnable(row.id)
  ElMessage.success('已启用')
  load()
}

async function remove(row) {
  await ElMessageBox.confirm(`确定删除项目「${row.name}」？被模板引用时服务端会拒绝。`, '提示', { type: 'warning' })
  await insItemDelete(row.id)
  ElMessage.success('已删除')
  load()
}

onMounted(async () => {
  dicts.value = await insDicts()
  load()
})
</script>

<style scoped>
.range { margin-left: 6px; color: var(--el-text-color-secondary); font-size: 12px; }
.dash { margin: 0 8px; color: var(--el-text-color-secondary); }
.hint { margin-left: 8px; color: var(--el-text-color-secondary); font-size: 12px; }
.opts { width: 100%; }
.opt-row { display: flex; align-items: center; gap: 12px; margin-bottom: 6px; }
</style>
