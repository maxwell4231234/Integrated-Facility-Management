<template>
  <div class="page">
    <h2 class="page-title">排班计划与版本</h2>
    <p class="page-desc">
      按月份管理排班版本：生成（全量 / 增量 / 局部重排）→ 草稿 → 校验 → 待审核 → 发布 → 归档。
      硬约束违反数必须为 0 才允许发布；已发布版本只读，调班、变更重排与手工调整都会生成新版本草稿。
    </p>

    <div class="toolbar">
      <el-date-picker v-model="month" type="month" value-format="YYYY-MM" format="YYYY 年 M 月" :clearable="false" style="width: 150px" @change="load" />
      <el-select v-model="statusFilter" placeholder="全部状态" clearable style="width: 130px" @change="load">
        <el-option v-for="o in planStatuses" :key="o.value" :label="o.label" :value="o.value" />
      </el-select>
      <el-button :icon="Refresh" @click="load">刷新</el-button>
      <el-button v-if="canWrite" type="primary" :icon="MagicStick" @click="openGenerate()">生成排班</el-button>
      <el-button v-if="canView" :icon="Calendar" @click="goBoard()">查看排班表</el-button>
      <el-button :icon="Switch" @click="openDiff()">版本对比</el-button>
      <div class="spacer" />
      <span class="hint">共 {{ rows.length }} 个版本</span>
    </div>

    <el-card shadow="never">
      <el-table :data="rows" v-loading="loading" stripe>
        <el-table-column label="版本" width="80" align="center">
          <template #default="{ row }"><b>v{{ row.versionNo }}</b></template>
        </el-table-column>
        <el-table-column prop="name" label="名称" min-width="170" show-overflow-tooltip />
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="statusTag(row.status)" size="small">{{ row.statusLabel }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="求解结果" width="140">
          <template #default="{ row }">
            <el-tag v-if="row.solveStatus" :type="row.solveStatus === 'FEASIBLE' ? 'success' : (row.solveStatus === 'INFEASIBLE' ? 'danger' : 'warning')" size="small" effect="plain">
              {{ solveLabel(row.solveStatus) }}
            </el-tag>
            <span v-else class="muted">-</span>
          </template>
        </el-table-column>
        <el-table-column label="排班数 / 缺口 / 阻断" width="160" align="center">
          <template #default="{ row }">
            {{ row.assignmentCount ?? 0 }} /
            <span :class="{ danger: (row.gapCount ?? 0) > 0 }">{{ row.gapCount ?? 0 }}</span> /
            <span :class="{ danger: (row.blockerCount ?? 0) > 0 }">{{ row.blockerCount ?? 0 }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="softScore" label="软得分" width="90" align="center">
          <template #default="{ row }">{{ row.softScore ?? '-' }}</template>
        </el-table-column>
        <el-table-column label="策略" width="100">
          <template #default="{ row }">{{ strategyLabel(row.strategy) }}</template>
        </el-table-column>
        <el-table-column label="生成" width="170">
          <template #default="{ row }">
            <div>{{ fmtTime(row.generatedAt) }}</div>
            <div class="sub">{{ row.generatedByName || '-' }}</div>
          </template>
        </el-table-column>
        <el-table-column label="发布" width="170">
          <template #default="{ row }">
            <template v-if="row.publishedAt">
              <div>{{ fmtTime(row.publishedAt) }}</div>
              <div class="sub">{{ row.publishedByName || '-' }}</div>
            </template>
            <span v-else class="muted">未发布</span>
          </template>
        </el-table-column>
        <el-table-column prop="summary" label="说明" min-width="200" show-overflow-tooltip />
        <el-table-column label="操作" width="260" fixed="right">
          <template #default="{ row }">
            <div class="ops">
              <el-button link type="primary" @click="goBoard(row)">排班表</el-button>
              <el-button v-if="canWrite" link type="primary" @click="onValidate(row)">校验</el-button>
              <el-button v-if="canExport" link type="primary" @click="onExport(row)">导出</el-button>
              <el-button v-if="canWrite && row.status === 'DRAFT'" link type="primary" @click="onSubmit(row)">提交审核</el-button>
              <el-button v-if="canWrite && row.status === 'PENDING'" link type="warning" @click="onApprove(row)">审核</el-button>
              <el-button v-if="canWrite && (row.status === 'DRAFT' || row.status === 'PENDING')" link type="success" @click="onPublish(row)">发布</el-button>
              <el-button v-if="canWrite && row.status === 'PUBLISHED'" link type="info" @click="onArchive(row)">归档</el-button>
              <el-button v-if="canDelete && (row.status === 'DRAFT' || row.status === 'PENDING')" link type="danger" @click="onDelete(row)">删除</el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>
      <el-empty v-if="!loading && !rows.length" description="该月份还没有排班版本，点击「生成排班」开始" :image-size="80" />
    </el-card>

    <!-- 生成排班 -->
    <el-dialog v-model="genVisible" :title="genResult ? '排班生成结果' : '生成排班'" width="860px" destroy-on-close top="4vh">
      <template v-if="!genResult">
        <el-form label-width="112px">
          <el-row :gutter="12">
            <el-col :span="12">
              <el-form-item label="月份">
                <el-date-picker v-model="genForm.month" type="month" value-format="YYYY-MM" format="YYYY 年 M 月" :clearable="false" style="width: 100%" />
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item label="生成模式">
                <el-select v-model="genForm.mode" style="width: 100%">
                  <el-option label="全量生成（保留锁定，其余重排）" value="FULL" />
                  <el-option label="增量生成（保留全部已有，只补空缺）" value="INCREMENTAL" />
                  <el-option label="局部重排（指定范围/岗位/人员）" value="PARTIAL" />
                </el-select>
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item label="排班策略">
                <el-select v-model="genForm.strategy" style="width: 100%">
                  <el-option label="均衡优先 BALANCE" value="BALANCE" />
                  <el-option label="公平优先 FAIR" value="FAIR" />
                  <el-option label="尽量不变 PRESERVE" value="PRESERVE" />
                  <el-option label="连续优先 COMPACT" value="COMPACT" />
                </el-select>
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item label="写入草稿">
                <el-select v-model="genForm.planId" clearable placeholder="自动（最新草稿或新建版本）" style="width: 100%">
                  <el-option v-for="p in draftPlans" :key="p.id" :label="`v${p.versionNo} ${p.name}（${p.assignmentCount || 0} 条）`" :value="p.id" />
                </el-select>
              </el-form-item>
            </el-col>
            <template v-if="genForm.mode === 'PARTIAL'">
              <el-col :span="12">
                <el-form-item label="重排开始日期">
                  <el-date-picker v-model="genForm.scopeFrom" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
                </el-form-item>
              </el-col>
              <el-col :span="12">
                <el-form-item label="重排结束日期">
                  <el-date-picker v-model="genForm.scopeTo" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
                </el-form-item>
              </el-col>
              <el-col :span="12">
                <el-form-item label="限定班组">
                  <el-select v-model="genForm.teamIds" multiple collapse-tags style="width: 100%" placeholder="不限">
                    <el-option v-for="t in meta.teams" :key="t.id" :label="t.name" :value="t.id" />
                  </el-select>
                </el-form-item>
              </el-col>
              <el-col :span="12">
                <el-form-item label="限定岗位">
                  <el-select v-model="genForm.positionIds" multiple collapse-tags style="width: 100%" placeholder="不限">
                    <el-option v-for="p in meta.positions" :key="p.id" :label="p.name" :value="p.id" />
                  </el-select>
                </el-form-item>
              </el-col>
              <el-col :span="12">
                <el-form-item label="限定人员">
                  <el-select v-model="genForm.personIds" multiple collapse-tags filterable style="width: 100%" placeholder="不限">
                    <el-option v-for="p in meta.persons" :key="p.id" :label="p.name" :value="p.id" />
                  </el-select>
                </el-form-item>
              </el-col>
            </template>
            <el-col :span="12">
              <el-form-item label="版本名称">
                <el-input v-model="genForm.name" maxlength="60" placeholder="留空沿用默认「YYYY年MM月排班表」" />
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item label="求解时限(秒)">
                <el-input-number v-model="genForm.timeLimitSeconds" :min="1" :max="300" controls-position="right" style="width: 100%" />
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item label="随机种子">
                <el-input v-model="genForm.seed" placeholder="留空用系统默认；相同种子结果可复现" />
              </el-form-item>
            </el-col>
          </el-row>
          <el-collapse style="margin-bottom: 8px">
            <el-collapse-item title="软约束权重（留空使用全局权重配置）" name="w">
              <el-row :gutter="12">
                <el-col :span="8"><el-form-item label="公平"><el-input-number v-model="genForm.weightFairness" :min="0" :max="100" :value-on-clear="null" controls-position="right" style="width: 100%" /></el-form-item></el-col>
                <el-col :span="8"><el-form-item label="偏好"><el-input-number v-model="genForm.weightPreference" :min="0" :max="100" :value-on-clear="null" controls-position="right" style="width: 100%" /></el-form-item></el-col>
                <el-col :span="8"><el-form-item label="连续性"><el-input-number v-model="genForm.weightContinuity" :min="0" :max="100" :value-on-clear="null" controls-position="right" style="width: 100%" /></el-form-item></el-col>
                <el-col :span="8"><el-form-item label="工时"><el-input-number v-model="genForm.weightOvertime" :min="0" :max="100" :value-on-clear="null" controls-position="right" style="width: 100%" /></el-form-item></el-col>
                <el-col :span="8"><el-form-item label="夜班后休息"><el-input-number v-model="genForm.weightNightRest" :min="0" :max="100" :value-on-clear="null" controls-position="right" style="width: 100%" /></el-form-item></el-col>
              </el-row>
            </el-collapse-item>
          </el-collapse>
          <el-alert v-if="genForm.mode === 'PARTIAL'" type="info" :closable="false" style="margin-bottom: 8px">
            <template #title>局部重排只清理范围内未锁定排班，并按限定条件重新求解；范围外与锁定的排班保持不变。</template>
          </el-alert>
          <el-alert v-if="genForm.mode === 'INCREMENTAL'" type="info" :closable="false" style="margin-bottom: 8px">
            <template #title>增量生成不删除任何已有排班，只为未满足的覆盖需求补排人员。</template>
          </el-alert>
        </el-form>
      </template>

      <template v-else>
        <el-alert :type="genResult.solveStatus === 'FEASIBLE' ? 'success' : (genResult.solveStatus === 'INFEASIBLE' ? 'error' : 'warning')" :closable="false" show-icon style="margin-bottom: 10px">
          <template #title>
            {{ genResult.year }} 年 {{ genResult.month }} 月 · v{{ genResult.versionNo }}（{{ genResult.planStatus }}）·
            {{ solveLabel(genResult.solveStatus) }} · 新增 {{ genResult.assignmentsCreated }} 条 / 保留 {{ genResult.keptCount }} 条 ·
            缺口 {{ genResult.unfilledCount }} 项 · 软得分 {{ genResult.softScore }} · 耗时 {{ genResult.elapsedMs }}ms
          </template>
        </el-alert>
        <div v-if="genResult.explanations?.length" class="explanations">
          <div v-for="(e, i) in genResult.explanations" :key="i">· {{ e }}</div>
        </div>
        <div v-if="genResult.unfilled?.length" class="unfilled-wrap">
          <div class="section-title">未满足需求（缺口）与原因</div>
          <el-table :data="genResult.unfilled" size="small" border max-height="260">
            <el-table-column prop="date" label="日期" width="100" />
            <el-table-column prop="positionName" label="岗位" width="110" />
            <el-table-column prop="shiftName" label="班次" width="110" />
            <el-table-column label="时段" width="150">
              <template #default="{ row }">{{ row.start }} - {{ row.end }}</template>
            </el-table-column>
            <el-table-column label="需求/已排/缺" width="110" align="center">
              <template #default="{ row }">{{ row.required }} / {{ row.got }} / <b class="danger">{{ row.missing }}</b></template>
            </el-table-column>
            <el-table-column prop="reason" label="原因" min-width="200" />
          </el-table>
        </div>
      </template>
      <template #footer>
        <template v-if="!genResult">
          <el-button @click="genVisible = false">取消</el-button>
          <el-button type="primary" :loading="generating" @click="onGenerate">开始求解</el-button>
        </template>
        <template v-else>
          <el-button @click="genVisible = false">关闭</el-button>
          <el-button type="primary" @click="goBoard({ id: genResult.planId })">查看排班表</el-button>
        </template>
      </template>
    </el-dialog>

    <!-- 校验结果 -->
    <el-dialog v-model="validateVisible" title="发布前校验结果" width="720px" destroy-on-close>
      <template v-if="validateResult">
        <el-alert :type="validateResult.passed ? 'success' : 'error'" :closable="false" show-icon style="margin-bottom: 10px">
          <template #title>{{ validateResult.summary }}</template>
        </el-alert>
        <template v-if="validateResult.blockers?.length">
          <div class="section-title">阻断项（硬约束违反 / 覆盖缺口）</div>
          <el-table :data="validateResult.blockers" size="small" border max-height="260">
            <el-table-column prop="code" label="编码" width="150" />
            <el-table-column prop="label" label="类型" width="100" />
            <el-table-column prop="message" label="说明" min-width="300" />
          </el-table>
        </template>
        <template v-if="validateResult.warnings?.length">
          <div class="section-title">软约束提示</div>
          <el-table :data="validateResult.warnings" size="small" border max-height="180">
            <el-table-column prop="code" label="编码" width="150" />
            <el-table-column prop="message" label="说明" min-width="300" />
          </el-table>
        </template>
      </template>
      <template #footer>
        <el-button @click="validateVisible = false">关闭</el-button>
        <el-button v-if="canWrite && validateResult?.passed && validatePlanId" type="success" @click="doPublish(validatePlanId)">立即发布</el-button>
      </template>
    </el-dialog>

    <!-- 版本对比 -->
    <el-dialog v-model="diffVisible" title="版本差异对比" width="820px" destroy-on-close>
      <div class="toolbar">
        <el-select v-model="diffLeft" placeholder="旧版本" style="width: 240px">
          <el-option v-for="p in rows" :key="p.id" :label="`v${p.versionNo} ${p.name}（${p.statusLabel}）`" :value="p.id" />
        </el-select>
        <span class="muted">对比</span>
        <el-select v-model="diffRight" placeholder="新版本" style="width: 240px">
          <el-option v-for="p in rows" :key="p.id" :label="`v${p.versionNo} ${p.name}（${p.statusLabel}）`" :value="p.id" />
        </el-select>
        <el-button type="primary" :loading="diffLoading" :disabled="!diffLeft || !diffRight" @click="runDiff">对比</el-button>
      </div>
      <template v-if="diffResult">
        <el-alert type="info" :closable="false" style="margin-bottom: 10px">
          <template #title>
            {{ diffResult.leftLabel }} → {{ diffResult.rightLabel }}：{{ diffResult.summary }}（新增 {{ diffResult.added }}，取消 {{ diffResult.removed }}，调整 {{ diffResult.changed }}）
          </template>
        </el-alert>
        <el-table :data="diffResult.items" size="small" border max-height="380">
          <el-table-column prop="date" label="日期" width="105" />
          <el-table-column prop="personName" label="人员" width="110" />
          <el-table-column prop="positionName" label="岗位" width="110" />
          <el-table-column label="变化" width="90">
            <template #default="{ row }">
              <el-tag :type="row.type === 'ADDED' ? 'success' : (row.type === 'REMOVED' ? 'danger' : 'warning')" size="small">
                {{ row.type === 'ADDED' ? '新增' : (row.type === 'REMOVED' ? '取消' : '调整') }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="变更前" min-width="170">
            <template #default="{ row }">{{ row.before || '休' }}</template>
          </el-table-column>
          <el-table-column label="变更后" min-width="170">
            <template #default="{ row }">{{ row.after || '休' }}</template>
          </el-table-column>
        </el-table>
      </template>
      <el-empty v-else description="选择两个版本后点击「对比」" :image-size="60" />
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Calendar, MagicStick, Refresh, Switch } from '@element-plus/icons-vue'
import {
  planList, planGenerate, planValidate, planSubmit, planApprove, planPublish, planArchive,
  planDelete, planDiff, planExport, getLabels, getMeta, board
} from '@/api/schedule'
import { useUserStore } from '@/store/user'

const router = useRouter()
const userStore = useUserStore()
const canWrite = computed(() => userStore.hasPerm('schedule.plans', 'write'))
const canDelete = computed(() => userStore.hasPerm('schedule.plans', 'delete'))
const canExport = computed(() => userStore.hasPerm('schedule.plans', 'export'))
const canView = computed(() => userStore.hasPerm('schedule.schedules', 'view'))

const now = new Date()
const ym = (d) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`
const month = ref(ym(now))
const statusFilter = ref('')
const rows = ref([])
const loading = ref(false)
const planStatuses = ref([])
const meta = reactive({ teams: [], positions: [], persons: [] })

const genVisible = ref(false)
const generating = ref(false)
const genResult = ref(null)
const genForm = reactive(emptyGen())
const draftPlans = computed(() => rows.value.filter((p) => p.status === 'DRAFT'))

const validateVisible = ref(false)
const validateResult = ref(null)
const validatePlanId = ref(null)

const diffVisible = ref(false)
const diffLeft = ref(null)
const diffRight = ref(null)
const diffLoading = ref(false)
const diffResult = ref(null)

function emptyGen() {
  const [y, m] = month.value.split('-').map(Number)
  const last = new Date(y, m, 0).getDate()
  return {
    month: month.value, mode: 'FULL', strategy: 'BALANCE', planId: null,
    scopeFrom: `${month.value}-01`, scopeTo: `${month.value}-${String(last).padStart(2, '0')}`,
    teamIds: [], positionIds: [], personIds: [], name: '', timeLimitSeconds: 30, seed: '',
    weightFairness: null, weightPreference: null, weightContinuity: null, weightOvertime: null, weightNightRest: null
  }
}

function statusTag(s) {
  return { DRAFT: 'info', PENDING: 'warning', PUBLISHED: 'success', ARCHIVED: '' }[s] || 'info'
}

function solveLabel(s) {
  return { FEASIBLE: '可行解', PARTIAL: '部分可行', INFEASIBLE: '不可行' }[s] || s
}

function strategyLabel(s) {
  return { BALANCE: '均衡优先', FAIR: '公平优先', PRESERVE: '尽量不变', COMPACT: '连续优先' }[s] || (s || '-')
}

function fmtTime(t) {
  return t ? String(t).replace('T', ' ').slice(0, 16) : '-'
}

function parseMonth() {
  const [year, m] = month.value.split('-').map(Number)
  return { year, month: m }
}

async function load() {
  loading.value = true
  try {
    const { year, month: m } = parseMonth()
    rows.value = await planList({ year, month: m, status: statusFilter.value || undefined })
  } finally {
    loading.value = false
  }
}

function goBoard(row) {
  if (row && row.id) router.push({ path: '/schedule/board', query: { month: month.value, planId: row.id } })
  else router.push({ path: '/schedule/board', query: { month: month.value } })
}

function openGenerate() {
  Object.assign(genForm, emptyGen())
  genResult.value = null
  genVisible.value = true
}

async function onGenerate() {
  const [y, m] = genForm.month.split('-').map(Number)
  const payload = {
    year: y, month: m, mode: genForm.mode, strategy: genForm.strategy, planId: genForm.planId || undefined,
    name: genForm.name || undefined, timeLimitSeconds: genForm.timeLimitSeconds || undefined,
    seed: genForm.seed ? Number(genForm.seed) : undefined
  }
  if (genForm.mode === 'PARTIAL') {
    payload.scopeFrom = genForm.scopeFrom || undefined
    payload.scopeTo = genForm.scopeTo || undefined
    if (genForm.teamIds?.length) payload.teamIds = genForm.teamIds
    if (genForm.positionIds?.length) payload.positionIds = genForm.positionIds
    if (genForm.personIds?.length) payload.personIds = genForm.personIds
  }
  for (const k of ['weightFairness', 'weightPreference', 'weightContinuity', 'weightOvertime', 'weightNightRest']) {
    if (genForm[k] !== null && genForm[k] !== undefined) payload[k] = genForm[k]
  }
  generating.value = true
  try {
    genResult.value = await planGenerate(payload)
    if (genForm.month !== month.value) month.value = genForm.month
    await load()
  } finally {
    generating.value = false
  }
}

async function onValidate(row) {
  validatePlanId.value = row.id
  validateResult.value = await planValidate(row.id)
  validateVisible.value = true
  await load()
}

async function onSubmit(row) {
  await ElMessageBox.confirm(`提交 v${row.versionNo} 进入待审核？`, '提交审核', { type: 'info' })
  await planSubmit(row.id)
  ElMessage.success('已提交审核')
  await load()
}

async function onApprove(row) {
  const action = await ElMessageBox.prompt(`审核 v${row.versionNo}：填写审核意见（留空则通过并直接发布）`, '审核排班版本', {
    confirmButtonText: '通过并发布', cancelButtonText: '驳回',
    distinguishCancelAndClose: true, inputPlaceholder: '审核意见（可选）'
  }).catch((e) => e)
  if (action === 'close') return
  if (action === 'cancel') {
    const reason = await ElMessageBox.prompt('请填写驳回原因', '驳回', { inputValidator: (v) => !!v?.trim() || '请填写驳回原因' })
    await planApprove(row.id, { approved: false, remark: reason.value })
    ElMessage.success('已驳回，版本退回草稿')
  } else {
    await planApprove(row.id, { approved: true, remark: action.value || '' })
    ElMessage.success('审核通过并已发布')
  }
  await load()
}

async function onPublish(row) {
  const v = await planValidate(row.id)
  if (!v.passed) {
    validatePlanId.value = row.id
    validateResult.value = v
    validateVisible.value = true
    await load()
    return
  }
  await doPublish(row.id)
}

async function doPublish(id) {
  await ElMessageBox.confirm('校验通过。发布后该版本进入只读并通知已排人员，旧发布版本自动归档。确定发布？', '发布排班', { type: 'warning' })
  await planPublish(id, {})
  ElMessage.success('已发布')
  validateVisible.value = false
  await load()
}

async function onArchive(row) {
  await ElMessageBox.confirm(`确定归档 v${row.versionNo}？归档后员工自助不再看到该版本。`, '归档确认', { type: 'warning' })
  await planArchive(row.id)
  ElMessage.success('已归档')
  await load()
}

async function onDelete(row) {
  await ElMessageBox.confirm(`确定删除草稿 v${row.versionNo}？该操作不可恢复。`, '删除确认', { type: 'warning' })
  await planDelete(row.id)
  ElMessage.success('已删除')
  await load()
}

async function onExport(row) {
  await planExport(row.id, `${row.name || '排班表'}-v${row.versionNo}.xlsx`)
}

function openDiff() {
  diffResult.value = null
  diffLeft.value = null
  diffRight.value = null
  if (rows.value.length >= 2) {
    const sorted = [...rows.value].sort((a, b) => a.versionNo - b.versionNo)
    diffLeft.value = sorted[sorted.length - 2].id
    diffRight.value = sorted[sorted.length - 1].id
  }
  diffVisible.value = true
}

async function runDiff() {
  diffLoading.value = true
  try {
    diffResult.value = await planDiff(diffLeft.value, diffRight.value)
  } finally {
    diffLoading.value = false
  }
}

onMounted(async () => {
  const [lbl, m] = await Promise.all([getLabels(), getMeta()])
  planStatuses.value = lbl?.planStatuses || []
  meta.teams = m?.teams || []
  meta.positions = m?.positions || []
  meta.persons = m?.persons || []
  await load()
})
</script>

<style scoped>
.hint, .muted, .sub { color: #7a8599; font-size: 13px; }
.sub { font-size: 12px; }
.danger { color: #f56c6c; font-weight: 600; }
.ops { display: flex; flex-wrap: wrap; gap: 2px 10px; }
.ops .el-button { margin-left: 0; }
.explanations { background: #f7f9fc; border-radius: 6px; padding: 8px 12px; margin-bottom: 10px; font-size: 13px; color: #4b5565; line-height: 1.8; max-height: 150px; overflow: auto; }
.section-title { font-weight: 600; margin: 8px 0 6px; }
.unfilled-wrap { max-height: 300px; }
</style>
