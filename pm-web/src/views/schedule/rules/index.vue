<template>
  <div class="page">
    <h2 class="page-title">工作休息规则</h2>
    <p class="page-desc">
      规则可绑定到人员 / 岗位 / 班组 / 全局，生效优先级：<b>人员 &gt; 岗位 &gt; 班组 &gt; 全局</b>；未配置的字段逐项继承上级。
      每条约束可标记硬约束（违反阻止发布）或软约束（计入优化得分）。提供规则测试器预览人员可用班次。
    </p>

    <div class="toolbar">
      <el-select v-model="scopeFilter" placeholder="全部作用域" clearable style="width: 150px" @change="load">
        <el-option v-for="o in ruleScopes" :key="o.value" :label="o.label" :value="o.value" />
      </el-select>
      <el-button v-if="canWrite" type="primary" :icon="Plus" @click="openForm()">新增规则</el-button>
      <el-button :icon="Trophy" @click="openWeights">软约束权重</el-button>
      <el-button :icon="MagicStick" @click="openTest">规则测试器</el-button>
      <div class="spacer" />
      <span class="hint">生效顺序：人员 → 岗位 → 班组 → 全局；同级唯一，重复配置会被拦截</span>
    </div>

    <el-card shadow="never">
      <el-table :data="rows" v-loading="loading" stripe>
        <el-table-column label="作用域" width="100">
          <template #default="{ row }">
            <el-tag :type="scopeTag(row.scope)" effect="plain" size="small">{{ row.scopeLabel }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="归属对象" min-width="130">
          <template #default="{ row }">{{ row.scope === 'GLOBAL' ? '全部人员' : (row.scopeName || '-') }}</template>
        </el-table-column>
        <el-table-column label="工作休息参数" min-width="330">
          <template #default="{ row }">
            <span class="kv">每日最多 <b>{{ row.maxShiftsPerDay }}</b> 班</span>
            <span class="kv">周工时 ≤ <b>{{ row.maxWeeklyHours }}</b>h</span>
            <span class="kv">周工作 ≤ <b>{{ row.maxWeeklyDays }}</b> 天</span>
            <span class="kv">连续工作 ≤ <b>{{ row.maxContinuousDays }}</b> 天</span>
            <span class="kv">休息间隔 ≥ <b>{{ row.minRestHours }}</b>h</span>
            <span class="kv">夜班后强制休息 <b>{{ row.nightRest === 1 ? '是' : '否' }}</b></span>
            <span class="kv">连续夜班 ≤ <b>{{ row.maxNightStreak }}</b></span>
            <span class="kv">节假日可排 <b>{{ row.holidayWorkAllowed === 1 ? '是' : '否' }}</b></span>
            <span class="kv">固定休息 <b>{{ row.fixedRestWeekdaysLabel || '无' }}</b></span>
            <span class="kv">允许调班 <b>{{ row.allowSwap === 1 ? '是' : '否' }}</b></span>
          </template>
        </el-table-column>
        <el-table-column label="约束级别" min-width="220">
          <template #default="{ row }">
            <el-tag v-for="c in row.hardCodeList || []" :key="c" type="danger" effect="plain" size="small" style="margin: 2px 4px 2px 0">
              硬·{{ ruleItemLabel(c) }}
            </el-tag>
            <el-tag v-for="c in softCodes(row)" :key="c" type="info" effect="plain" size="small" style="margin: 2px 4px 2px 0">
              软·{{ ruleItemLabel(c) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="remark" label="备注" min-width="120" show-overflow-tooltip />
        <el-table-column label="操作" width="140" fixed="right">
          <template #default="{ row }">
            <el-button v-if="canWrite" link type="primary" @click="openForm(row)">编辑</el-button>
            <el-button v-if="canDelete" link type="danger" @click="onDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <!-- 新增 / 编辑 -->
    <el-dialog v-model="visible" :title="form.id ? '编辑规则' : '新增规则'" width="760px" destroy-on-close top="5vh">
      <el-form ref="formRef" :model="form" :rules="formRules" label-width="132px">
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="作用域" prop="scope">
              <el-select v-model="form.scope" style="width: 100%" :disabled="!!form.id" @change="form.scopeId = null">
                <el-option v-for="o in ruleScopes" :key="o.value" :label="o.label" :value="o.value" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item v-if="form.scope !== 'GLOBAL'" label="归属对象" prop="scopeId">
              <el-select v-model="form.scopeId" filterable style="width: 100%" placeholder="请选择">
                <el-option v-for="o in scopeTargets" :key="o.id" :label="o.name" :value="o.id" />
              </el-select>
            </el-form-item>
          </el-col>
        </el-row>

        <el-divider content-position="left">工作休息参数</el-divider>
        <el-row :gutter="12">
          <el-col :span="8"><el-form-item label="每日最多班次数"><el-input-number v-model="form.maxShiftsPerDay" :min="1" :max="10" controls-position="right" style="width: 100%" /></el-form-item></el-col>
          <el-col :span="8"><el-form-item label="每周最大工时"><el-input-number v-model="form.maxWeeklyHours" :min="0" :max="168" controls-position="right" style="width: 100%" /></el-form-item></el-col>
          <el-col :span="8"><el-form-item label="每周最大工作天数"><el-input-number v-model="form.maxWeeklyDays" :min="0" :max="7" controls-position="right" style="width: 100%" /></el-form-item></el-col>
          <el-col :span="8"><el-form-item label="最大连续工作天数"><el-input-number v-model="form.maxContinuousDays" :min="0" :max="366" controls-position="right" style="width: 100%" /></el-form-item></el-col>
          <el-col :span="8"><el-form-item label="班次间最小休息(h)"><el-input-number v-model="form.minRestHours" :min="0" :max="72" controls-position="right" style="width: 100%" /></el-form-item></el-col>
          <el-col :span="8"><el-form-item label="连续夜班上限"><el-input-number v-model="form.maxNightStreak" :min="0" :max="60" controls-position="right" style="width: 100%" /></el-form-item></el-col>
          <el-col :span="8">
            <el-form-item label="夜班后强制休息">
              <el-switch v-model="form.nightRest" :active-value="1" :inactive-value="0" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="节假日/周末可排">
              <el-switch v-model="form.holidayWorkAllowed" :active-value="1" :inactive-value="0" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="允许调班">
              <el-switch v-model="form.allowSwap" :active-value="1" :inactive-value="0" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="允许连班">
              <el-switch v-model="form.allowConsecutive" :active-value="1" :inactive-value="0" />
            </el-form-item>
          </el-col>
          <el-col :span="16">
            <el-form-item label="固定休息日">
              <el-select v-model="form.restDays" multiple placeholder="不固定" style="width: 100%">
                <el-option v-for="w in weekdays" :key="w.value" :label="w.label" :value="w.value" />
              </el-select>
            </el-form-item>
          </el-col>
        </el-row>

        <el-divider content-position="left">约束级别（硬约束违反阻止发布；软约束计入优化得分）</el-divider>
        <div class="rule-items">
          <div v-for="item in ruleItems" :key="item.value" class="rule-item">
            <span class="ri-label">{{ item.label }}</span>
            <el-radio-group v-model="form.hardMap[item.value]" size="small">
              <el-radio-button :value="true">硬约束</el-radio-button>
              <el-radio-button :value="false">软约束</el-radio-button>
            </el-radio-group>
          </div>
        </div>
        <el-form-item label="备注" style="margin-top: 12px">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="200" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="visible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onSave">保存</el-button>
      </template>
    </el-dialog>

    <!-- 规则测试器 -->
    <el-dialog v-model="testVisible" title="规则测试器：预览人员可用班次" width="900px" destroy-on-close top="5vh">
      <div class="toolbar">
        <el-select v-model="testForm.personId" filterable placeholder="选择人员" style="width: 200px">
          <el-option v-for="p in persons" :key="p.id" :label="`${p.name}（${p.teamName || '-'} / ${p.primaryPositionName || '-'}）`" :value="p.id" />
        </el-select>
        <el-date-picker v-model="testForm.dateRange" type="daterange" value-format="YYYY-MM-DD" start-placeholder="开始日期" end-placeholder="结束日期" />
        <el-button type="primary" :loading="testing" @click="runTest">测试</el-button>
      </div>
      <template v-if="testResult">
        <el-alert type="info" :closable="false" style="margin-bottom: 10px">
          <template #title>
            {{ testResult.personName }}（{{ testResult.positionName || '未设主岗' }}）生效规则：
            每日最多 {{ testResult.effectiveRule?.maxShiftsPerDay }} 班 · 周工时 ≤ {{ testResult.effectiveRule?.maxWeeklyHours }}h ·
            连续工作 ≤ {{ testResult.effectiveRule?.maxContinuousDays }} 天 · 休息 ≥ {{ testResult.effectiveRule?.minRestHours }}h ·
            夜班后休息 {{ testResult.effectiveRule?.nightRest === 1 ? '强制' : '不强制' }} · 连续夜班 ≤ {{ testResult.effectiveRule?.maxNightStreak }}
          </template>
        </el-alert>
        <div v-if="testResult.ruleSources && Object.keys(testResult.ruleSources).length" class="sources">
          <span class="muted">规则来源：</span>
          <el-tag v-for="(v, k) in testResult.ruleSources" :key="k" size="small" effect="plain" style="margin: 2px 4px 2px 0">{{ k }} ← {{ v }}</el-tag>
        </div>
        <el-table :data="testResult.days" size="small" max-height="420" border>
          <el-table-column prop="date" label="日期" width="110" />
          <el-table-column label="星期" width="80">
            <template #default="{ row }">{{ row.weekdayLabel }}{{ row.weekend ? '·周末' : '' }}</template>
          </el-table-column>
          <el-table-column label="节假日/请假" width="130">
            <template #default="{ row }">
              <el-tag v-if="row.holiday" type="warning" size="small">{{ row.holidayName || '节假日' }}</el-tag>
              <el-tag v-if="row.onLeave" type="danger" size="small" style="margin-left: 4px">请假：{{ row.leaveText }}</el-tag>
              <span v-if="!row.holiday && !row.onLeave" class="muted">-</span>
            </template>
          </el-table-column>
          <el-table-column label="可用班次">
            <template #default="{ row }">
              <div v-for="s in row.shifts" :key="s.shiftId" class="shift-line">
                <el-tag :type="s.available ? 'success' : 'danger'" size="small" effect="plain">
                  {{ s.available ? '可排' : '不可排' }} · {{ s.shiftName }} {{ s.timeLabel }}
                </el-tag>
                <span v-if="s.reasons?.length" class="reason">{{ s.reasons.join('；') }}</span>
                <span v-if="s.softHints?.length" class="soft">（软：{{ s.softHints.join('；') }}）</span>
              </div>
            </template>
          </el-table-column>
        </el-table>
      </template>
      <el-empty v-else description="选择人员与日期范围后点击「测试」" :image-size="60" />
    </el-dialog>

    <!-- 软约束权重 -->
    <el-dialog v-model="weightsVisible" title="软约束权重（0-100，越大越优先满足）" width="520px" destroy-on-close>
      <el-form label-width="140px">
        <el-form-item label="公平性（工时/夜班/节假日）"><el-input-number v-model="weights.fairness" :min="0" :max="100" /></el-form-item>
        <el-form-item label="班次偏好"><el-input-number v-model="weights.preference" :min="0" :max="100" /></el-form-item>
        <el-form-item label="班次连续性（少倒班）"><el-input-number v-model="weights.continuity" :min="0" :max="100" /></el-form-item>
        <el-form-item label="工时均衡"><el-input-number v-model="weights.overtime" :min="0" :max="100" /></el-form-item>
        <el-form-item label="夜班后休息"><el-input-number v-model="weights.nightRest" :min="0" :max="100" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="weightsVisible = false">取消</el-button>
        <el-button v-if="canWrite" type="primary" :loading="saving" @click="saveWeights">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { MagicStick, Plus, Trophy } from '@element-plus/icons-vue'
import {
  ruleList, ruleCreate, ruleUpdate, ruleDelete, ruleTest, ruleWeights, ruleWeightsSave,
  getLabels, getMeta
} from '@/api/schedule'
import { useUserStore } from '@/store/user'

const userStore = useUserStore()
const canWrite = computed(() => userStore.hasPerm('schedule.rules', 'write'))
const canDelete = computed(() => userStore.hasPerm('schedule.rules', 'delete'))

const loading = ref(false)
const saving = ref(false)
const rows = ref([])
const scopeFilter = ref('')
const ruleScopes = ref([])
const weekdays = ref([])
const ruleItems = ref([])
const persons = ref([])
const targetMap = reactive({ TEAM: [], POSITION: [], PERSON: [] })

const visible = ref(false)
const formRef = ref(null)
const form = reactive(emptyForm())
const formRules = {
  scope: [{ required: true, message: '请选择作用域', trigger: 'change' }],
  scopeId: [{ required: true, message: '请选择归属对象', trigger: 'change' }]
}

const testVisible = ref(false)
const testing = ref(false)
const testForm = reactive({ personId: null, dateRange: [] })
const testResult = ref(null)

const weightsVisible = ref(false)
const weights = reactive({ fairness: 5, preference: 3, continuity: 2, overtime: 2, nightRest: 2 })

function emptyForm() {
  const hardMap = {}
  ruleItems.value.forEach((it) => { hardMap[it.value] = true })
  return {
    id: null, scope: 'GLOBAL', scopeId: null, maxShiftsPerDay: 1, maxWeeklyHours: 40, maxWeeklyDays: 6,
    maxContinuousDays: 6, minRestHours: 11, nightRest: 1, maxNightStreak: 3, holidayWorkAllowed: 1,
    allowSwap: 1, allowConsecutive: 1, restDays: [], hardMap, remark: ''
  }
}

const scopeTargets = computed(() => {
  if (form.scope === 'GLOBAL') return []
  return targetMap[form.scope] || []
})

function ruleItemLabel(code) {
  return (ruleItems.value.find((i) => i.value === code) || {}).label || code
}

function softCodes(row) {
  const hard = new Set(row.hardCodeList || [])
  return ruleItems.value.map((i) => i.value).filter((c) => !hard.has(c))
}

function scopeTag(scope) {
  return { PERSON: 'danger', POSITION: 'warning', TEAM: 'success', GLOBAL: 'info' }[scope] || 'info'
}

async function load() {
  loading.value = true
  try {
    rows.value = await ruleList(scopeFilter.value || undefined)
  } finally {
    loading.value = false
  }
}

function openForm(row) {
  Object.assign(form, emptyForm())
  if (row) {
    const hard = new Set(row.hardCodeList || [])
    const hardMap = {}
    ruleItems.value.forEach((it) => { hardMap[it.value] = hard.has(it.value) })
    Object.assign(form, {
      id: row.id, scope: row.scope, scopeId: row.scope === 'GLOBAL' ? null : row.scopeId,
      maxShiftsPerDay: row.maxShiftsPerDay, maxWeeklyHours: row.maxWeeklyHours, maxWeeklyDays: row.maxWeeklyDays,
      maxContinuousDays: row.maxContinuousDays, minRestHours: row.minRestHours, nightRest: row.nightRest,
      maxNightStreak: row.maxNightStreak, holidayWorkAllowed: row.holidayWorkAllowed, allowSwap: row.allowSwap,
      allowConsecutive: row.allowConsecutive,
      restDays: (row.fixedRestWeekdays || '').split(',').filter(Boolean).map(Number),
      hardMap, remark: row.remark || ''
    })
  }
  visible.value = true
}

function payloadOf() {
  const hardCodes = ruleItems.value.filter((it) => form.hardMap[it.value]).map((it) => it.value)
  return {
    scope: form.scope, scopeId: form.scope === 'GLOBAL' ? null : form.scopeId,
    maxShiftsPerDay: form.maxShiftsPerDay, maxWeeklyHours: form.maxWeeklyHours, maxWeeklyDays: form.maxWeeklyDays,
    maxContinuousDays: form.maxContinuousDays, minRestHours: form.minRestHours, nightRest: form.nightRest,
    maxNightStreak: form.maxNightStreak, holidayWorkAllowed: form.holidayWorkAllowed, allowSwap: form.allowSwap,
    allowConsecutive: form.allowConsecutive, fixedRestWeekdays: form.restDays.join(','),
    hardCodes: hardCodes.join(','), remark: form.remark
  }
}

async function onSave() {
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  saving.value = true
  try {
    const payload = payloadOf()
    if (form.id) await ruleUpdate(form.id, payload)
    else await ruleCreate(payload)
    ElMessage.success('已保存')
    visible.value = false
    await load()
  } finally {
    saving.value = false
  }
}

async function onDelete(row) {
  await ElMessageBox.confirm(`确定删除「${row.scopeLabel}${row.scope === 'GLOBAL' ? '' : ' · ' + (row.scopeName || '')}」的规则？`, '删除确认', { type: 'warning' })
  await ruleDelete(row.id)
  ElMessage.success('已删除')
  await load()
}

function openTest() {
  testResult.value = null
  testVisible.value = true
}

async function runTest() {
  if (!testForm.personId) {
    ElMessage.warning('请选择人员')
    return
  }
  if (!testForm.dateRange?.length) {
    ElMessage.warning('请选择日期范围')
    return
  }
  testing.value = true
  try {
    testResult.value = await ruleTest({
      personId: testForm.personId, dateFrom: testForm.dateRange[0], dateTo: testForm.dateRange[1]
    })
  } finally {
    testing.value = false
  }
}

async function openWeights() {
  Object.assign(weights, await ruleWeights())
  weightsVisible.value = true
}

async function saveWeights() {
  saving.value = true
  try {
    await ruleWeightsSave({ ...weights })
    ElMessage.success('权重已保存')
    weightsVisible.value = false
  } finally {
    saving.value = false
  }
}

onMounted(async () => {
  const [lbl, meta] = await Promise.all([getLabels(), getMeta()])
  ruleScopes.value = lbl?.ruleScopes || []
  weekdays.value = lbl?.weekdays || []
  ruleItems.value = lbl?.ruleItems || []
  targetMap.TEAM = meta?.teams || []
  targetMap.POSITION = meta?.positions || []
  targetMap.PERSON = meta?.persons || []
  persons.value = (meta?.persons || []).filter((p) => p.employmentStatus === 'ACTIVE')
  await load()
})
</script>

<style scoped>
.hint, .muted { color: #7a8599; font-size: 13px; }
.kv { display: inline-block; margin-right: 12px; color: #4b5565; font-size: 12px; line-height: 22px; }
.kv b { color: #1f2633; }
.rule-items { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 8px 24px; }
.rule-item { display: flex; align-items: center; justify-content: space-between; padding: 4px 10px; border: 1px solid #ebeef5; border-radius: 6px; }
.ri-label { font-size: 13px; }
.sources { margin-bottom: 8px; font-size: 12px; }
.shift-line { display: flex; flex-wrap: wrap; align-items: center; gap: 6px; line-height: 24px; }
.reason { color: #f56c6c; font-size: 12px; }
.soft { color: #e6a23c; font-size: 12px; }
</style>
