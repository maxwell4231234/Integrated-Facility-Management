<template>
  <div class="page">
    <div class="page-head">
      <div class="head-left">
        <h2>点检计划</h2>
        <span class="sub">一条计划 = 一个目标 × 一个模板 × 一套周期 × 一组班次；同目标同模板同周期同窗口只能有一条</span>
      </div>
      <div class="head-right">
        <el-button :icon="Refresh" :loading="generating" @click="generateNow">补跑今日任务</el-button>
        <el-button type="primary" :icon="Plus" @click="openCreate">新建计划</el-button>
      </div>
    </div>

    <div class="filter-bar">
      <el-input v-model="query.keyword" placeholder="计划名称" clearable style="width: 180px"
                @keyup.enter="search" @clear="search" />
      <el-select v-model="query.targetType" placeholder="全部目标" clearable style="width: 130px" @change="search">
        <el-option v-for="(label, code) in dicts.targetTypes" :key="code" :label="label" :value="code" />
      </el-select>
      <el-select v-model="query.cycleType" placeholder="全部周期" clearable style="width: 180px" @change="search">
        <el-option v-for="(label, code) in dicts.cycleTypes" :key="code" :label="label" :value="code" />
      </el-select>
      <el-select v-model="query.active" placeholder="全部状态" clearable style="width: 120px" @change="search">
        <el-option label="仅启用" :value="1" />
        <el-option label="仅停用" :value="0" />
      </el-select>
      <el-button :icon="Search" @click="search">查询</el-button>
    </div>

    <el-table v-loading="loading" :data="rows" border stripe>
      <el-table-column prop="name" label="计划名称" min-width="170" show-overflow-tooltip />
      <el-table-column label="目标" min-width="180" show-overflow-tooltip>
        <template #default="{ row }">
          <span>{{ row.targetName || '—' }}</span>
          <el-tag size="small" type="info" class="ml4">{{ row.targetTypeLabel }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="模板" min-width="150" show-overflow-tooltip>
        <template #default="{ row }">
          {{ row.tplName || '—' }}
          <span v-if="row.tplVerNo" class="ver">v{{ row.tplVerNo }}</span>
        </template>
      </el-table-column>
      <el-table-column prop="cycleText" label="周期" min-width="150" show-overflow-tooltip />
      <el-table-column label="班次 / 窗口" min-width="160">
        <template #default="{ row }">
          <span>{{ (row.runTimes || []).join('、') || '—' }}</span>
          <div class="win">
            {{ row.windowStart }}–{{ row.windowEnd }}
            <el-tag v-if="row.crossDay === 1" size="small" type="warning">跨天</el-tag>
          </div>
        </template>
      </el-table-column>
      <el-table-column label="执行人" min-width="150" show-overflow-tooltip>
        <template #default="{ row }">
          <span>{{ row.assigneeName || '—' }}</span>
          <div v-if="row.fallbackGroupName" class="win">兜底：{{ row.fallbackGroupName }}</div>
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
          <el-button v-if="row.active === 1" link type="warning" @click="toggle(row, 0)">停用</el-button>
          <el-button v-else link type="success" @click="toggle(row, 1)">启用</el-button>
          <el-button link type="danger" @click="remove(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination class="pager" background layout="total, sizes, prev, pager, next"
                   :total="total" :current-page="query.page" :page-size="query.size"
                   :page-sizes="[20, 50, 100]"
                   @current-change="(p) => { query.page = p; load() }"
                   @size-change="(s) => { query.size = s; query.page = 1; load() }" />

    <el-dialog v-model="dialog" :title="form.id ? '编辑计划' : '新建计划'" width="760px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="110px">
        <el-form-item label="计划名称" prop="name">
          <el-input v-model="form.name" maxlength="100" placeholder="如 冷水机组每日点检" />
        </el-form-item>

        <el-form-item label="目标类型" prop="targetType">
          <el-radio-group v-model="form.targetType" @change="onTargetTypeChange">
            <el-radio v-for="(label, code) in dicts.targetTypes" :key="code" :value="code">{{ label }}</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="目标" prop="targetId">
          <el-select v-if="form.targetType === 'ASSET'" v-model="form.targetId" filterable remote clearable
                     :remote-method="searchAssets" :loading="assetLoading" placeholder="输入设备名 / 编号搜索"
                     style="width: 100%">
            <el-option v-for="a in assetOptions" :key="a.id" :label="`${a.name}（${a.eqpNo || a.id}）`" :value="a.id" />
          </el-select>
          <el-tree-select v-else v-model="form.targetId" :data="categoryTree" check-strictly
                          :props="{ label: 'name', value: 'id', children: 'children' }"
                          placeholder="选择分类（含子分类）" style="width: 100%" />
        </el-form-item>
        <el-form-item label="模板" prop="tplId">
          <el-select v-model="form.tplId" placeholder="只列有已发布版本的模板" style="width: 100%">
            <el-option v-for="t in tplOptions" :key="t.id" :value="t.id"
                       :label="t.publishedVerNo ? `${t.name}（v${t.publishedVerNo}）` : t.name" />
          </el-select>
        </el-form-item>

        <el-form-item label="周期" prop="cycleType">
          <el-radio-group v-model="form.cycleType">
            <el-radio v-for="(label, code) in dicts.cycleTypes" :key="code" :value="code">{{ label }}</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="form.cycleType === 'WEEK'" label="星期几">
          <el-checkbox-group v-model="cycle.weekDays">
            <el-checkbox v-for="d in 7" :key="d" :value="d">{{ weekName(d) }}</el-checkbox>
          </el-checkbox-group>
        </el-form-item>
        <el-form-item v-if="form.cycleType === 'MONTH'" label="每月几号">
          <el-input-number v-model="cycle.monthDay" :min="1" :max="dicts.monthMaxDay || 28" />
          <span class="hint">只能 1–28：29/30/31 在小月会漏跑</span>
        </el-form-item>
        <el-form-item v-if="form.cycleType === 'QUARTER'" label="季度首月 / 日">
          <el-checkbox-group v-model="cycle.quarterMonths">
            <el-checkbox v-for="m in 12" :key="m" :value="m">{{ m }} 月</el-checkbox>
          </el-checkbox-group>
          <el-input-number v-model="cycle.quarterDay" :min="1" :max="dicts.monthMaxDay || 28" class="ml8" />
        </el-form-item>
        <el-form-item v-if="form.cycleType === 'CUSTOM_DAYS'" label="每 N 天">
          <el-input-number v-model="cycle.customDays" :min="1" :max="365" />
          <span class="hint">从生效日期起算，第 0 天就执行</span>
        </el-form-item>
        <el-form-item v-if="form.cycleType === 'HALF_MONTH'" label="说明">
          <span class="hint">固定每月 1 号与 16 号，无需填写</span>
        </el-form-item>

        <el-form-item label="班次时间">
          <div class="times">
            <div v-for="(t, i) in form.runTimes" :key="i" class="time-row">
              <el-time-select v-model="form.runTimes[i]" start="00:00" step="00:30" end="23:30"
                              placeholder="执行时间" style="width: 130px" />
              <el-button link type="danger" @click="form.runTimes.splice(i, 1)">删除</el-button>
            </div>
            <el-button link type="primary" :icon="Plus" @click="form.runTimes.push('08:00')">添加班次</el-button>
            <div class="hint">多个班次共用同一时间窗，序号即 slot；要不同窗口请建两条计划</div>
          </div>
        </el-form-item>

        <el-form-item label="时间窗">
          <el-time-select v-model="form.windowStart" start="00:00" step="00:30" end="23:30"
                          placeholder="开始" style="width: 130px" />
          <span class="ml8">至</span>
          <el-time-select v-model="form.windowEnd" start="00:00" step="00:30" end="23:30"
                          placeholder="结束" style="width: 130px" class="ml8" />
          <el-tag v-if="crossesDay" size="small" type="warning" class="ml8">跨天：任务归开始日</el-tag>
        </el-form-item>

        <el-form-item label="执行人">
          <el-radio-group v-model="form.assigneeType">
            <el-radio v-for="(label, code) in dicts.assigneeTypes" :key="code" :value="code">{{ label }}</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="form.assigneeType === 'USER'" label="指定人员">
          <el-select v-model="form.assigneeUserId" filterable placeholder="选择人员" style="width: 260px">
            <el-option v-for="u in userOptions" :key="u.id" :label="u.realName || u.username" :value="u.id" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="form.assigneeType === 'GROUP'" label="指定分组">
          <el-select v-model="form.assigneeGroupId" filterable placeholder="选择分组" style="width: 260px">
            <el-option v-for="g in groupOptions" :key="g.id" :label="g.name" :value="g.id" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="form.assigneeType === 'KEEPER'" label="兜底分组">
          <el-select v-model="form.fallbackGroupId" clearable filterable placeholder="设备责任人缺失时派给该组"
                     style="width: 260px">
            <el-option v-for="g in groupOptions" :key="g.id" :label="g.name" :value="g.id" />
          </el-select>
          <span class="hint">兜底分组也留空 → 任务落「待认领」</span>
        </el-form-item>

        <el-form-item label="提前 / 延后">
          <el-input-number v-model="form.advanceDays" :min="0" :max="30" />
          <span class="hint ml8">天提前生成</span>
          <el-input-number v-model="form.delayDays" :min="0" :max="30" class="ml16" />
          <span class="hint ml8">天延后期（超时判定用）</span>
        </el-form-item>

        <el-form-item label="生效区间">
          <el-date-picker v-model="form.effectiveFrom" type="date" value-format="YYYY-MM-DD"
                          placeholder="生效日期" style="width: 150px" />
          <span class="ml8">至</span>
          <el-date-picker v-model="form.effectiveTo" type="date" value-format="YYYY-MM-DD"
                          placeholder="长期有效" style="width: 150px" class="ml8" />
        </el-form-item>
        <el-form-item label="跳过周末">
          <el-switch v-model="form.skipWeekend" :active-value="1" :inactive-value="0" />
        </el-form-item>
        <el-form-item label="启用">
          <el-switch v-model="form.active" :active-value="1" :inactive-value="0" />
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
import { Plus, Refresh, Search } from '@element-plus/icons-vue'
import {
  insDicts, insGroupOptions, insPlanCreate, insPlanDelete, insPlanGet, insPlanPage,
  insPlanSetActive, insPlanUpdate, insTaskGenerate, insTemplateOptions
} from '@/api/inspection'
import { assetOptions as assetOptionsApi, categoryTree as categoryTreeApi } from '@/api/equipment'
import { userOptions as userOptionsApi } from '@/api/system'

const loading = ref(false)
const saving = ref(false)
const generating = ref(false)
const assetLoading = ref(false)
const dialog = ref(false)
const rows = ref([])
const total = ref(0)
const formRef = ref()
const dicts = ref({ targetTypes: {}, cycleTypes: {}, assigneeTypes: {}, monthMaxDay: 28 })
const groupOptions = ref([])
const tplOptions = ref([])
const userOptions = ref([])
const assetOptions = ref([])
const categoryTree = ref([])

const query = reactive({ keyword: '', targetType: null, cycleType: null, active: null, page: 1, size: 20 })

const cycle = reactive({ weekDays: [1], monthDay: 15, quarterMonths: [1, 4, 7, 10], quarterDay: 10, customDays: 3 })

const blank = () => ({
  id: null, name: '', targetType: 'CATEGORY', targetId: null, tplId: null,
  cycleType: 'DAY', runTimes: ['08:00'], windowStart: '08:00', windowEnd: '10:00',
  advanceDays: 0, delayDays: 0, assigneeType: 'KEEPER',
  assigneeUserId: null, assigneeGroupId: null, fallbackGroupId: null,
  skipWeekend: 0, effectiveFrom: today(), effectiveTo: null, active: 1, remark: ''
})
const form = ref(blank())

const rules = {
  name: [{ required: true, message: '请输入计划名称', trigger: 'blur' }],
  targetType: [{ required: true, message: '请选择目标类型', trigger: 'change' }],
  targetId: [{ required: true, message: '请选择目标', trigger: 'change' }],
  tplId: [{ required: true, message: '请选择模板', trigger: 'change' }],
  cycleType: [{ required: true, message: '请选择周期', trigger: 'change' }]
}

const WEEK_NAMES = ['', '周一', '周二', '周三', '周四', '周五', '周六', '周日']
const weekName = (d) => WEEK_NAMES[d]

/** 窗口是否跨天：与后端同一判据（end <= start），保存时后端会再校验一遍 */
const crossesDay = computed(() => {
  const parse = (s) => {
    const [h, m] = String(s || '00:00').split(':').map(Number)
    return h * 60 + m
  }
  return parse(form.value.windowEnd) <= parse(form.value.windowStart)
})

function today() {
  const d = new Date()
  const p = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`
}

function onTargetTypeChange() {
  form.value.targetId = null
  assetOptions.value = []
}

async function searchAssets(kw) {
  if (!kw) return
  assetLoading.value = true
  try {
    assetOptions.value = (await assetOptionsApi(kw)) || []
  } finally {
    assetLoading.value = false
  }
}

async function load() {
  loading.value = true
  try {
    const data = await insPlanPage(query)
    rows.value = data.list || []
    total.value = Number(data.total || 0)
  } finally {
    loading.value = false
  }
}

function search() {
  query.page = 1
  load()
}

/** cycle_value 与表单控件互转：WEEK 1,3,5 / MONTH 15 / QUARTER 1,4,7,10@10 / CUSTOM_DAYS 3 */
function parseCycleValue(type, value) {
  const v = value == null ? '' : String(value)
  if (type === 'WEEK') {
    cycle.weekDays = v ? v.split(',').map(Number) : [1]
  } else if (type === 'MONTH') {
    cycle.monthDay = v ? Number(v) : 15
  } else if (type === 'QUARTER') {
    const [months, day] = v.split('@')
    cycle.quarterMonths = months ? months.split(',').map(Number) : [1, 4, 7, 10]
    cycle.quarterDay = day ? Number(day) : 10
  } else if (type === 'CUSTOM_DAYS') {
    cycle.customDays = v ? Number(v) : 3
  }
}

function buildCycleValue() {
  const t = form.value.cycleType
  if (t === 'WEEK') {
    return cycle.weekDays.length ? cycle.weekDays.slice().sort((a, b) => a - b).join(',') : null
  }
  if (t === 'MONTH') return String(cycle.monthDay)
  if (t === 'QUARTER') {
    const ms = cycle.quarterMonths.slice().sort((a, b) => a - b).join(',')
    return ms ? `${ms}@${cycle.quarterDay}` : null
  }
  if (t === 'CUSTOM_DAYS') return String(cycle.customDays)
  return null
}

async function openCreate() {
  form.value = blank()
  parseCycleValue('DAY', null)
  dialog.value = true
}

async function openEdit(row) {
  const d = await insPlanGet(row.id)
  form.value = {
    id: d.id, name: d.name, targetType: d.targetType, targetId: Number(d.targetId),
    tplId: Number(d.tplId), cycleType: d.cycleType,
    runTimes: (d.runTimes && d.runTimes.length ? d.runTimes : ['08:00']),
    windowStart: d.windowStart || '08:00', windowEnd: d.windowEnd || '10:00',
    advanceDays: d.advanceDays || 0, delayDays: d.delayDays || 0,
    assigneeType: d.assigneeType || 'KEEPER',
    assigneeUserId: d.assigneeType === 'USER' ? Number(d.assigneeId) : null,
    assigneeGroupId: d.assigneeType === 'GROUP' ? Number(d.assigneeId) : null,
    fallbackGroupId: d.fallbackGroupId ? Number(d.fallbackGroupId) : null,
    skipWeekend: d.skipWeekend || 0,
    effectiveFrom: d.effectiveFrom, effectiveTo: d.effectiveTo || null,
    active: d.active === 1 ? 1 : 0, remark: d.remark || ''
  }
  parseCycleValue(d.cycleType, d.cycleValue)
  if (d.targetType === 'ASSET' && d.targetName) {
    assetOptions.value = [{ id: Number(d.targetId), name: d.targetName, eqpNo: '' }]
  }
  dialog.value = true
}

function payload() {
  const f = form.value
  const assigneeId = f.assigneeType === 'USER' ? f.assigneeUserId
    : f.assigneeType === 'GROUP' ? f.assigneeGroupId : null
  return {
    name: f.name.trim(),
    targetType: f.targetType,
    targetId: f.targetId,
    tplId: f.tplId,
    cycleType: f.cycleType,
    cycleValue: buildCycleValue(),
    runTimes: f.runTimes.filter((x) => x).join(','),
    windowStart: f.windowStart,
    windowEnd: f.windowEnd,
    crossDay: crossesDay.value ? 1 : 0,
    advanceDays: f.advanceDays,
    delayDays: f.delayDays,
    assigneeType: f.assigneeType,
    assigneeId,
    fallbackGroupId: f.assigneeType === 'KEEPER' ? f.fallbackGroupId : null,
    skipWeekend: f.skipWeekend,
    skipHoliday: 0,
    effectiveFrom: f.effectiveFrom,
    effectiveTo: f.effectiveTo,
    active: f.active,
    remark: f.remark
  }
}

async function submit() {
  await formRef.value.validate()
  const body = payload()
  if (!body.runTimes) {
    ElMessage.warning('至少填一个班次时间')
    return
  }
  saving.value = true
  try {
    if (form.value.id) {
      await insPlanUpdate(form.value.id, body)
    } else {
      await insPlanCreate(body)
    }
    ElMessage.success('已保存')
    dialog.value = false
    load()
  } finally {
    saving.value = false
  }
}

async function toggle(row, active) {
  await insPlanSetActive(row.id, active)
  ElMessage.success(active === 1 ? '已启用' : '已停用（之后不再生成任务）')
  load()
}

async function remove(row) {
  await ElMessageBox.confirm(
    '删除后历史任务仍保留，但报表按计划统计会断档。已生成过任务的计划建议改为停用。',
    '确认删除', { type: 'warning' })
  await insPlanDelete(row.id)
  ElMessage.success('已删除')
  load()
}

/** 手工补跑：定时任务是 00:05，现场要立刻重跑就走这里（幂等，重复点不会多建） */
async function generateNow() {
  generating.value = true
  try {
    const r = await insTaskGenerate(today())
    ElMessage.success(`已生成：新建 ${r.created}，刷新 ${r.refreshed}，当日共 ${r.existing} 条`)
    load()
  } finally {
    generating.value = false
  }
}

onMounted(async () => {
  dicts.value = await insDicts()
  const [groups, tpls, users, tree] = await Promise.all([
    insGroupOptions(), insTemplateOptions(), userOptionsApi(), categoryTreeApi(true)
  ])
  groupOptions.value = groups || []
  tplOptions.value = tpls || []
  userOptions.value = users || []
  categoryTree.value = tree || []
  load()
})
</script>

<style scoped>
.page-head { display: flex; justify-content: space-between; align-items: flex-start; margin-bottom: 12px; }
.head-left h2 { margin: 0 0 4px; font-size: 18px; }
.sub { color: #909399; font-size: 12px; }
.filter-bar { display: flex; gap: 8px; margin-bottom: 12px; }
.pager { margin-top: 12px; justify-content: flex-end; }
.ver { color: #909399; font-size: 12px; margin-left: 4px; }
.win { color: #909399; font-size: 12px; }
.hint { color: #909399; font-size: 12px; margin-left: 8px; }
.ml4 { margin-left: 4px; }
.ml8 { margin-left: 8px; }
.ml16 { margin-left: 16px; }
.times .time-row { display: flex; align-items: center; gap: 8px; margin-bottom: 6px; }
</style>
