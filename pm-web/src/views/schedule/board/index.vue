<template>
  <div class="page board-page">
    <div class="board-head">
      <div>
        <h2 class="page-title">排班表</h2>
        <p class="page-desc" style="margin-bottom: 8px">
          按班组 / 岗位 / 人员筛选；点击单元格可手工调整班次、置休、锁定；锁定班次在重排中 100% 不被修改。
        </p>
      </div>
      <div class="toolbar" style="margin-bottom: 8px">
        <el-date-picker v-model="month" type="month" value-format="YYYY-MM" format="YYYY 年 M 月" :clearable="false" style="width: 140px" @change="onMonthChange" />
        <el-select v-model="planId" placeholder="选择版本" style="width: 190px" @change="load">
          <el-option v-for="p in plans" :key="p.id" :label="`v${p.versionNo} · ${p.statusLabel}${p.id === publishedId ? '（当前发布）' : ''}`" :value="p.id" />
        </el-select>
        <el-select v-model="filters.teamId" placeholder="班组" clearable style="width: 120px" @change="load">
          <el-option v-for="t in meta.teams" :key="t.id" :label="t.name" :value="t.id" />
        </el-select>
        <el-select v-model="filters.positionId" placeholder="岗位" clearable style="width: 130px" @change="load">
          <el-option v-for="p in meta.positions" :key="p.id" :label="p.name" :value="p.id" />
        </el-select>
        <el-select v-model="filters.personId" placeholder="人员" clearable filterable style="width: 130px" @change="load">
          <el-option v-for="p in meta.persons" :key="p.id" :label="p.name" :value="p.id" />
        </el-select>
        <el-button :icon="Refresh" @click="load">刷新</el-button>
      </div>
    </div>

    <div class="toolbar">
      <el-button v-if="canPlansWrite" type="primary" :icon="MagicStick" @click="goPlans">生成 / 版本管理</el-button>
      <el-button v-if="canBoardWrite && isDraft" :icon="Edit" @click="openCell()">手工调整</el-button>
      <el-button v-if="canBoardWrite && isDraft" :icon="Lock" @click="openLock()">批量锁定 / 解锁</el-button>
      <el-button :icon="CircleCheck" @click="onValidate">发布校验</el-button>
      <el-button v-if="canBoardExport && planId" :icon="Download" @click="onExport">导出 Excel</el-button>
      <div class="spacer" />
      <div class="stat-chips" v-if="boardData.plan">
        <el-tag :type="statusTag(boardData.plan.status)" effect="dark" size="large">{{ boardData.plan.statusLabel }}</el-tag>
        <span class="stat">版本 <b>v{{ boardData.plan.versionNo }}</b></span>
        <span class="stat">排班 <b>{{ stats.assignments ?? 0 }}</b> 条</span>
        <span class="stat">人员 <b>{{ stats.persons ?? 0 }}</b> 人</span>
        <span class="stat">需求位 <b>{{ stats.demandSlots ?? 0 }}</b></span>
        <span class="stat" :class="{ danger: (stats.gaps ?? 0) > 0 }">缺口 <b>{{ stats.gaps ?? 0 }}</b></span>
        <span class="stat" :class="{ warn: (stats.overstaff ?? 0) > 0 }">超配 <b>{{ stats.overstaff ?? 0 }}</b></span>
      </div>
    </div>

    <el-alert v-if="!boardData.plan" type="warning" :closable="false" show-icon style="margin-bottom: 10px">
      <template #title>
        {{ month }} 还没有排班版本。{{ canPlansWrite ? '请先到「排班计划与版本」生成排班。' : '请联系排班管理员生成排班。' }}
        <el-button v-if="canPlansWrite" link type="primary" @click="goPlans">去生成</el-button>
      </template>
    </el-alert>
    <el-alert v-else-if="!isDraft" type="info" :closable="false" show-icon style="margin-bottom: 10px">
      <template #title>
        当前查看 v{{ boardData.plan.versionNo }}（{{ boardData.plan.statusLabel }}），已发布/待审核/归档版本只读；
        如需调整请通过变更重排、调班审批或生成新草稿版本。
      </template>
    </el-alert>

    <el-card shadow="never" class="grid-card" v-loading="loading">
      <template #header>
        <div class="card-head">
          <span class="card-title">{{ boardData.year || year }} 年 {{ boardData.month || monthNum }} 月排班表</span>
          <span class="card-sub">每格显示班次简称与时间 · 锁 = 已锁定 · 固 = 已确认 · 假 = 请假 · 调 = 调班</span>
        </div>
      </template>

      <div v-if="!rows.length" class="empty-wrap">
        <el-empty :description="boardData.plan ? '该筛选条件下没有排班人员' : '暂无排班数据'" :image-size="80" />
      </div>
      <div v-else class="grid-wrap">
        <table class="grid">
          <thead>
            <tr>
              <th class="col-name">人员 / 班组 / 岗位</th>
              <th
                v-for="d in boardData.days"
                :key="d.date"
                class="col-day"
                :class="{ weekend: d.weekend, holiday: d.holiday }"
                :title="d.holidayName || ''"
              >
                <div class="d-num">{{ d.day }}</div>
                <div class="d-week">{{ d.holiday ? (d.holidayName ? d.holidayName.slice(0, 2) : '节') : d.weekdayLabel }}</div>
              </th>
              <th class="col-sum">班/时</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="row in rows" :key="row.personId">
              <td class="col-name">
                <div class="p-name">
                  {{ row.personName }}
                  <el-tag v-if="row.employmentStatus !== 'ACTIVE'" type="danger" size="small" effect="plain">
                    {{ row.employmentStatus === 'LEFT' ? '离职' : (row.employmentStatus === 'SECONDED' ? '借调' : '停用') }}
                  </el-tag>
                </div>
                <div class="p-sub">{{ row.teamName || '-' }} · {{ row.positionName || '-' }} · {{ row.staffNo || '' }}</div>
              </td>
              <td
                v-for="d in boardData.days"
                :key="d.date"
                class="cell"
                :class="cellClass(row, d)"
                @click="openCell(row, d)"
              >
                <template v-if="row.cells?.[d.date]">
                  <div class="chip" :style="chipStyle(row.cells[d.date])">
                    <span class="chip-shift">{{ row.cells[d.date].shortName || row.cells[d.date].shiftName }}</span>
                  </div>
                  <div class="chip-time">{{ shortTime(row.cells[d.date].timeLabel) }}</div>
                  <div class="chip-marks">
                    <span v-if="row.cells[d.date].locked === 1" class="mark lock" title="已锁定">锁</span>
                    <span v-if="row.cells[d.date].confirmed === 1" class="mark ok" title="员工已确认">固</span>
                    <span v-if="row.cells[d.date].status === 'LEAVE_CONFLICT'" class="mark danger" title="请假冲突">假</span>
                    <span v-if="row.cells[d.date].status === 'SWAP'" class="mark swap" title="调班">调</span>
                  </div>
                </template>
                <span v-else-if="row.leaveCells?.[d.date]" class="leave-text">假</span>
                <span v-else class="rest-text">休</span>
              </td>
              <td class="col-sum">
                <div>{{ row.workDays }}班 / {{ num(row.hours) }}h</div>
                <div class="sub">夜 {{ row.nightDays || 0 }} · 休 {{ row.leaveDays || 0 }}</div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </el-card>

    <el-card v-if="isDraft && coveragePreview" shadow="never" style="margin-top: 12px">
      <template #header>
        <div class="card-head">
          <span class="card-title">覆盖概览（按日）</span>
          <span class="card-sub">缺口 {{ gaps.length }} 项；红色 = 不足最少人数，橙色 = 超出最多人数</span>
        </div>
      </template>
      <div class="cov-scroll">
        <div v-for="d in boardData.days" :key="d.date" class="cov-day">
          <div class="cov-date" :class="{ weekend: d.weekend, holiday: d.holiday }">{{ d.day }}</div>
          <div
            v-for="c in coveragesByDay[d.date] || []"
            :key="c.positionId + '-' + c.shiftId"
            class="cov-item"
            :class="c.status.toLowerCase()"
            :title="`${c.positionName} ${c.shiftName}：需求 ${c.minCount}-${c.maxCount || '不限'}，已排 ${c.got}`"
          >
            {{ c.shiftShortName || c.shiftName }} {{ c.got }}/{{ c.minCount }}
          </div>
        </div>
      </div>
    </el-card>

    <el-card v-if="gaps.length || warnings.length" shadow="never" style="margin-top: 12px">
      <el-tabs v-model="gapTab">
        <el-tab-pane :label="`缺口清单（${gaps.length}）`" name="gaps">
          <el-table :data="gaps" size="small" border max-height="280" empty-text="没有覆盖缺口">
            <el-table-column prop="date" label="日期" width="105" />
            <el-table-column prop="positionName" label="岗位" width="120" />
            <el-table-column prop="shiftName" label="班次" width="110" />
            <el-table-column prop="timeLabel" label="时段" width="150" />
            <el-table-column label="需求(少-多)" width="110" align="center">
              <template #default="{ row }">{{ row.minCount }} - {{ row.maxCount || '不限' }}</template>
            </el-table-column>
            <el-table-column prop="got" label="已排" width="70" align="center" />
            <el-table-column prop="gap" label="缺口" width="70" align="center">
              <template #default="{ row }"><b class="danger">{{ row.gap }}</b></template>
            </el-table-column>
            <el-table-column prop="status" label="状态" width="90" align="center">
              <template #default="{ row }">
                <el-tag :type="row.status === 'SHORT' ? 'danger' : 'warning'" size="small">{{ row.status === 'SHORT' ? '不足' : '超配' }}</el-tag>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>
        <el-tab-pane :label="`覆盖明细（${boardData.coverages?.length || 0}）`" name="coverages">
          <el-table :data="boardData.coverages" size="small" border max-height="300">
            <el-table-column prop="date" label="日期" width="105" />
            <el-table-column prop="positionName" label="岗位" width="120" />
            <el-table-column prop="shiftName" label="班次" width="110" />
            <el-table-column label="需求(少-多)" width="110" align="center">
              <template #default="{ row }">{{ row.minCount }} - {{ row.maxCount || '不限' }}</template>
            </el-table-column>
            <el-table-column prop="got" label="已排" width="70" align="center" />
            <el-table-column prop="gap" label="差额" width="70" align="center" />
            <el-table-column label="状态" width="90" align="center">
              <template #default="{ row }">
                <el-tag :type="row.status === 'OK' ? 'success' : (row.status === 'SHORT' ? 'danger' : 'warning')" size="small">
                  {{ row.status === 'OK' ? '满足' : (row.status === 'SHORT' ? '不足' : '超配') }}
                </el-tag>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <!-- 单元格 / 手工调整 -->
    <el-dialog v-model="cellVisible" :title="cellTitle" width="520px" destroy-on-close>
      <el-alert v-if="cellTarget && !isDraft" type="warning" :closable="false" show-icon style="margin-bottom: 10px">
        <template #title>当前版本不是草稿，只读不可调整；请先生成草稿版本（变更重排 / 生成排班 / 调班审批都会生成草稿）。</template>
      </el-alert>
      <el-form label-width="92px" :disabled="!isDraft || !canBoardWrite">
        <el-form-item label="人员">
          <el-select v-model="cellForm.personId" filterable style="width: 100%" placeholder="选择人员" @change="onCellPersonChange">
            <el-option v-for="p in meta.persons" :key="p.id" :label="`${p.name}（${p.teamName || '-'} / ${p.primaryPositionName || '-'}）`" :value="p.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="日期">
          <el-date-picker v-model="cellForm.date" type="date" value-format="YYYY-MM-DD" style="width: 100%" :disabled="!!cellTarget" />
        </el-form-item>
        <el-form-item label="班次">
          <el-select v-model="cellForm.shiftId" clearable placeholder="不选 = 置休（清除当日班次）" style="width: 100%">
            <el-option v-for="s in boardData.shifts || []" :key="s.id" :label="`${s.name}（${s.timeLabel}）`" :value="s.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="岗位">
          <el-select v-model="cellForm.positionId" clearable placeholder="默认按主岗匹配" style="width: 100%">
            <el-option v-for="p in meta.positions" :key="p.id" :label="p.name" :value="p.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="锁定">
          <el-switch v-model="cellForm.locked" />
          <span class="tip">锁定后重排/调整不会修改该班次</span>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="cellForm.remark" maxlength="100" placeholder="如：与张三换班、原因说明" />
        </el-form-item>
        <el-alert v-if="cellExisting && cellForm.personId && cellForm.date" type="info" :closable="false" style="margin-bottom: 8px">
          <template #title>
            当前：{{ cellExisting.shiftName }} {{ cellExisting.timeLabel }}（{{ cellExisting.statusLabel }}{{ cellExisting.locked === 1 ? ' / 已锁定' : '' }}）
          </template>
        </el-alert>
        <div v-if="cellHints.length" class="hints">
          <el-alert v-for="(h, i) in cellHints" :key="i" :title="h" type="warning" :closable="false" show-icon style="margin-bottom: 6px" />
        </div>
      </el-form>
      <template #footer>
        <el-button @click="cellVisible = false">取消</el-button>
        <el-button v-if="isDraft && canBoardWrite" type="primary" :loading="savingCell" @click="saveCell">保存调整</el-button>
      </template>
    </el-dialog>

    <!-- 批量锁定 -->
    <el-dialog v-model="lockVisible" title="批量锁定 / 解锁（仅草稿版本）" width="520px" destroy-on-close>
      <el-form label-width="92px">
        <el-form-item label="操作">
          <el-radio-group v-model="lockForm.locked">
            <el-radio :value="true">锁定</el-radio>
            <el-radio :value="false">解锁</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="日期范围">
          <el-date-picker v-model="lockForm.range" type="daterange" value-format="YYYY-MM-DD" start-placeholder="开始日期" end-placeholder="结束日期" style="width: 100%" />
        </el-form-item>
        <el-form-item label="人员">
          <el-select v-model="lockForm.personId" clearable filterable placeholder="全部人员" style="width: 100%">
            <el-option v-for="p in meta.persons" :key="p.id" :label="p.name" :value="p.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="岗位">
          <el-select v-model="lockForm.positionId" clearable placeholder="全部岗位" style="width: 100%">
            <el-option v-for="p in meta.positions" :key="p.id" :label="p.name" :value="p.id" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="lockVisible = false">取消</el-button>
        <el-button type="primary" :loading="locking" @click="doLock">执行</el-button>
      </template>
    </el-dialog>

    <!-- 发布校验 -->
    <el-dialog v-model="validateVisible" title="发布前校验结果" width="720px" destroy-on-close>
      <template v-if="validateResult">
        <el-alert :type="validateResult.passed ? 'success' : 'error'" :closable="false" show-icon style="margin-bottom: 10px">
          <template #title>{{ validateResult.summary }}</template>
        </el-alert>
        <el-table v-if="validateResult.blockers?.length" :data="validateResult.blockers" size="small" border max-height="300">
          <el-table-column prop="code" label="编码" width="160" />
          <el-table-column prop="label" label="类型" width="110" />
          <el-table-column prop="message" label="说明" min-width="300" />
        </el-table>
        <el-alert v-if="validateResult.warnings?.length" type="warning" :closable="false" style="margin-top: 10px">
          <template #title>软约束提示 {{ validateResult.warnings.length }} 条（不阻止发布）：{{ validateResult.warnings.slice(0, 3).map((w) => w.message).join('；') }}{{ validateResult.warnings.length > 3 ? ' …' : '' }}</template>
        </el-alert>
      </template>
      <template #footer>
        <el-button @click="validateVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { CircleCheck, Download, Edit, Lock, MagicStick, Refresh } from '@element-plus/icons-vue'
import {
  board, boardSaveCell, boardLock, boardExport, planList, planValidate, getLabels, getMeta
} from '@/api/schedule'
import { useUserStore } from '@/store/user'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const canPlansWrite = computed(() => userStore.hasPerm('schedule.plans', 'write'))
const canBoardWrite = computed(() => userStore.hasPerm('schedule.schedules', 'write'))
const canBoardExport = computed(() => userStore.hasPerm('schedule.schedules', 'export') || userStore.hasPerm('schedule.plans', 'export'))

const now = new Date()
const ymNow = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`
const month = ref(route.query.month || ymNow)
const year = computed(() => Number(month.value.split('-')[0]))
const monthNum = computed(() => Number(month.value.split('-')[1]))
const boardData = ref({ plan: null, days: [], rows: [], coverages: [], gaps: [], shifts: [], stats: {} })
const rows = computed(() => boardData.value.rows || [])
const gaps = computed(() => boardData.value.gaps || [])
const stats = computed(() => boardData.value.stats || {})
const plans = ref([])
const planId = ref(null)
const loading = ref(false)
const filters = reactive({ teamId: null, positionId: null, personId: null })
const meta = reactive({ teams: [], positions: [], persons: [] })
const labelMaps = reactive({ assignStatuses: [] })
const gapTab = ref('gaps')
const coveragePreview = ref(false)
const warnings = ref([])

const isDraft = computed(() => boardData.value.plan?.status === 'DRAFT')
const publishedId = computed(() => (plans.value.find((p) => p.status === 'PUBLISHED') || {}).id)
const coveragesByDay = computed(() => {
  const m = {}
  for (const c of boardData.value.coverages || []) {
    ;(m[c.date] = m[c.date] || []).push(c)
  }
  return m
})

const cellVisible = ref(false)
const savingCell = ref(false)
const cellTarget = ref(null)
const cellHints = ref([])
const cellForm = reactive({ personId: null, date: '', shiftId: null, positionId: null, locked: false, remark: '' })
const cellExisting = computed(() => {
  if (!cellForm.personId || !cellForm.date) return null
  const row = rows.value.find((r) => String(r.personId) === String(cellForm.personId))
  return row?.cells?.[cellForm.date] || null
})
const cellTitle = computed(() => {
  if (cellTarget.value?.row) return `${cellTarget.value.row.personName} · ${cellTarget.value.day.date} 排班调整`
  return '手工调整排班'
})

const lockVisible = ref(false)
const locking = ref(false)
const lockForm = reactive({ locked: true, range: [], personId: null, positionId: null })

const validateVisible = ref(false)
const validateResult = ref(null)

function num(v) {
  const n = Number(v)
  return Number.isFinite(n) ? Math.round(n * 10) / 10 : 0
}

function statusTag(s) {
  return { DRAFT: 'info', PENDING: 'warning', PUBLISHED: 'success', ARCHIVED: '' }[s] || 'info'
}

function chipStyle(c) {
  const color = c.color || '#409eff'
  return { background: color + '1f', borderColor: color, color: color }
}

function shortTime(label) {
  if (!label) return ''
  return label.replace(/（.*?）/g, '')
}

function cellClass(row, d) {
  const c = row.cells?.[d.date]
  const cls = ['clickable-cell']
  if (d.weekend) cls.push('weekend')
  if (d.holiday) cls.push('holiday')
  if (!c) cls.push('rest')
  if (c?.status === 'LEAVE_CONFLICT') cls.push('conflict')
  if (c?.status === 'SWAP') cls.push('swapped')
  if (c?.locked === 1) cls.push('locked')
  return cls
}

async function loadPlans() {
  const [y, m] = month.value.split('-').map(Number)
  plans.value = await planList({ year: y, month: m })
}

async function load() {
  loading.value = true
  try {
    const params = { year: year.value, month: monthNum.value }
    if (planId.value) params.planId = planId.value
    if (filters.teamId) params.teamId = filters.teamId
    if (filters.positionId) params.positionId = filters.positionId
    if (filters.personId) params.personId = filters.personId
    const data = await board(params)
    boardData.value = data || { plan: null, days: [], rows: [], coverages: [], gaps: [], shifts: [], stats: {} }
    if (data?.plan?.id && !planId.value) planId.value = data.plan.id
    coveragePreview.value = true
    gapsVisibleHint()
  } finally {
    loading.value = false
  }
}

function gapsVisibleHint() {
  // 有缺口时默认展开缺口页签
  if (gaps.value.length) gapTab.value = 'gaps'
}

async function onMonthChange() {
  planId.value = null
  await loadPlans()
  await load()
}

function goPlans() {
  router.push({ path: '/schedule/plans', query: { month: month.value } })
}

function openCell(row, day) {
  cellHints.value = []
  if (row && day) {
    cellTarget.value = { row, day }
    const c = row.cells?.[day.date]
    Object.assign(cellForm, {
      personId: row.personId, date: day.date, shiftId: c?.shiftId ?? null,
      positionId: c?.positionId ?? null, locked: c?.locked === 1, remark: ''
    })
  } else {
    cellTarget.value = null
    Object.assign(cellForm, { personId: null, date: `${month.value}-01`, shiftId: null, positionId: null, locked: false, remark: '' })
  }
  cellVisible.value = true
}

function onCellPersonChange() {
  const row = rows.value.find((r) => String(r.personId) === String(cellForm.personId))
  if (row?.primaryPositionId) cellForm.positionId = row.primaryPositionId
}

async function saveCell() {
  if (!cellForm.personId) {
    ElMessage.warning('请选择人员')
    return
  }
  if (!cellForm.date) {
    ElMessage.warning('请选择日期')
    return
  }
  savingCell.value = true
  cellHints.value = []
  try {
    const res = await boardSaveCell({
      planId: planId.value, personId: cellForm.personId, date: cellForm.date,
      shiftId: cellForm.shiftId || null, positionId: cellForm.positionId || undefined,
      locked: cellForm.locked || undefined, remark: cellForm.remark || undefined
    })
    if (res?.softHints?.length) {
      cellHints.value = res.softHints
      ElMessage.warning('已保存，但触发软约束提示，请确认')
      await load()
    } else {
      ElMessage.success(res?.message || '已保存')
      cellVisible.value = false
      await load()
      await loadPlans()
    }
  } finally {
    savingCell.value = false
  }
}

function openLock() {
  Object.assign(lockForm, { locked: true, range: [], personId: filters.personId || null, positionId: filters.positionId || null })
  lockVisible.value = true
}

async function doLock() {
  if (!isDraft.value) {
    ElMessage.warning('只有草稿版本可以锁定/解锁')
    return
  }
  const payload = {
    planId: planId.value, locked: lockForm.locked,
    personId: lockForm.personId || undefined, positionId: lockForm.positionId || undefined
  }
  if (lockForm.range?.length) {
    payload.dateFrom = lockForm.range[0]
    payload.dateTo = lockForm.range[1]
  }
  locking.value = true
  try {
    const count = await boardLock(payload)
    ElMessage.success(`${lockForm.locked ? '锁定' : '解锁'} ${count ?? 0} 条排班`)
    lockVisible.value = false
    await load()
  } finally {
    locking.value = false
  }
}

async function onValidate() {
  if (!planId.value) {
    ElMessage.warning('请先选择排班版本')
    return
  }
  validateResult.value = await planValidate(planId.value)
  validateVisible.value = true
}

async function onExport() {
  if (!planId.value) return
  const plan = boardData.value.plan
  await boardExport(planId.value, `${plan?.name || '排班表'}-v${plan?.versionNo || ''}.xlsx`)
}

watch(
  () => route.query.planId,
  (v) => {
    if (v && String(v) !== String(planId.value)) {
      planId.value = Number(v)
      load()
    }
  }
)

onMounted(async () => {
  const [lbl, m] = await Promise.all([getLabels(), getMeta().catch(() => ({}))])
  labelMaps.assignStatuses = lbl?.assignmentStatuses || []
  meta.teams = m?.teams || []
  meta.positions = m?.positions || []
  meta.persons = m?.persons || []
  if (route.query.planId) planId.value = Number(route.query.planId)
  await loadPlans()
  await load()
})
</script>

<style scoped>
.board-page { padding-bottom: 32px; }
.board-head { display: flex; flex-wrap: wrap; justify-content: space-between; gap: 10px; }
.stat-chips { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 14px; }
.stat { font-size: 13px; color: #4b5565; }
.stat b { color: #1f2633; font-size: 15px; }
.stat.danger b { color: #f56c6c; }
.stat.warn b { color: #e6a23c; }
.grid-card :deep(.el-card__body) { padding: 0; }
.card-head { display: flex; flex-wrap: wrap; align-items: baseline; gap: 10px; }
.card-title { font-weight: 600; font-size: 15px; }
.card-sub { color: #7a8599; font-size: 12px; }
.empty-wrap { padding: 30px 0; }
.grid-wrap { overflow-x: auto; max-height: 70vh; overflow-y: auto; }
.grid { border-collapse: separate; border-spacing: 0; width: max-content; min-width: 100%; font-size: 12px; }
.grid th, .grid td { border-right: 1px solid #eef1f6; border-bottom: 1px solid #eef1f6; background: #fff; }
.grid thead th { position: sticky; top: 0; z-index: 3; background: #f7f9fc; padding: 6px 2px; text-align: center; font-weight: 600; color: #4b5565; }
.grid th.col-name, .grid td.col-name { position: sticky; left: 0; z-index: 2; background: #fff; min-width: 150px; max-width: 170px; padding: 6px 10px; text-align: left; border-right: 2px solid #e4e9f2; }
.grid thead th.col-name { z-index: 4; background: #f7f9fc; }
.grid .col-day { min-width: 46px; width: 46px; }
.grid .col-day.weekend { background: #f3f8ff; color: #2b6cb0; }
.grid .col-day.holiday { background: #fff4f4; color: #c45656; }
.grid .col-sum { min-width: 92px; padding: 4px 8px; text-align: center; color: #4b5565; position: sticky; right: 0; background: #fafbfd; z-index: 2; }
.grid thead .col-sum { z-index: 4; background: #f7f9fc; }
.p-name { font-weight: 600; font-size: 13px; color: #1f2633; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.p-sub { color: #8a94a6; font-size: 11px; margin-top: 2px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.cell { text-align: center; padding: 4px 2px; vertical-align: middle; min-height: 58px; height: 58px; }
.cell.weekend { background: #f8fbff; }
.cell.holiday { background: #fff8f8; }
.cell.background { background: #fff; }
.cell.clickable-cell { cursor: pointer; }
.cell.clickable-cell:hover { outline: 2px solid #409eff; outline-offset: -2px; }
.cell.conflict { background: #fff1f0; box-shadow: inset 0 0 0 2px #f56c6c; }
.cell.swapped { box-shadow: inset 0 0 0 2px #e6a23c; }
.cell.locked { background: #f0f7ff; }
.cell.rest { background: #fff; }
.cell.weekend.rest, .cell.holiday.rest { background: inherit; }
.chip { display: inline-block; min-width: 30px; padding: 1px 4px; border-radius: 4px; border: 1px solid #409eff; font-weight: 600; font-size: 12px; line-height: 18px; }
.chip-time { color: #8a94a6; font-size: 10px; margin-top: 2px; transform: scale(0.92); white-space: nowrap; }
.chip-marks { display: flex; justify-content: center; gap: 2px; margin-top: 2px; min-height: 12px; }
.mark { display: inline-block; font-size: 10px; line-height: 12px; padding: 0 2px; border-radius: 2px; }
.mark.lock { background: #409eff; color: #fff; }
.mark.ok { background: #67c23a; color: #fff; }
.mark.danger { background: #f56c6c; color: #fff; }
.mark.swap { background: #e6a23c; color: #fff; }
.rest-text { color: #c8cfda; }
.leave-text { color: #f56c6c; font-weight: 600; }
.cov-scroll { display: flex; gap: 6px; overflow-x: auto; padding-bottom: 6px; }
.cov-day { min-width: 72px; flex: 0 0 72px; border: 1px solid #eef1f6; border-radius: 6px; padding: 4px; }
.cov-date { text-align: center; font-weight: 600; font-size: 12px; color: #4b5565; padding-bottom: 3px; border-bottom: 1px solid #eef1f6; margin-bottom: 4px; }
.cov-date.weekend { color: #2b6cb0; }
.cov-date.holiday { color: #c45656; }
.cov-item { font-size: 11px; line-height: 18px; padding: 1px 4px; border-radius: 3px; margin-bottom: 2px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.cov-item.ok { background: #f0f9eb; color: #3d8b26; }
.cov-item.short { background: #fef0f0; color: #c45656; font-weight: 600; }
.cov-item.over { background: #fdf6ec; color: #b8761f; }
.tip { color: #7a8599; font-size: 12px; margin-left: 8px; }
.hints { margin-top: 4px; }
.sub { color: #8a94a6; font-size: 11px; }
.danger { color: #f56c6c; }
</style>
