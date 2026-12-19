<template>
  <div class="page">
    <div class="toolbar">
      <el-date-picker
        v-model="monthPicker"
        type="month"
        value-format="YYYY-MM"
        format="YYYY 年 M 月"
        :clearable="false"
        size="default"
        class="month-picker"
        @change="onMonthChange"
      />
      <el-button v-if="canDelete" type="primary" :icon="MagicStick" @click="openGenerate">自动排班</el-button>
      <el-button v-if="canWrite" :icon="Select" :disabled="!stats.cellCount" @click="onConfirm">确认排班</el-button>
      <el-button v-if="canDelete" :icon="Delete" :disabled="!stats.cellCount" @click="onReset">清空本月</el-button>
      <el-button v-if="canExport" :icon="Download" @click="onExport">导出排班表</el-button>
      <el-button v-if="canViewVersions" :icon="Clock" @click="openVersions">版本记录</el-button>
      <el-button :icon="Setting" @click="$router.push('/schedule/base')">基础资料</el-button>
      <div class="spacer" />
      <div class="stat-chips">
        <span class="stat">需求 <b>{{ stats.needTotal || 0 }}</b> 人天</span>
        <span class="stat">已排 <b>{{ stats.gotTotal || 0 }}</b> 人天</span>
        <span class="stat" :class="{ danger: stats.gapPeople > 0 }">缺口 <b>{{ stats.gapPeople || 0 }}</b></span>
        <span class="stat" :class="{ warn: stats.pendingSubstitute > 0 }">待替岗 <b>{{ stats.pendingSubstitute || 0 }}</b></span>
        <span class="stat">填充率 <b>{{ stats.fillRate || '-' }}</b></span>
        <span class="stat" title="相邻两个上班日班次不同的总次数，越低越好">倒班 <b>{{ stats.switchCount ?? 0 }}</b> 次</span>
      </div>
    </div>

    <div v-if="stats.pendingSubstitute > 0 || stats.gapPeople > 0" class="tip-bar">
      <el-icon class="tip-icon"><WarningFilled /></el-icon>
      <span v-if="stats.pendingSubstitute > 0">
        本月有 <b>{{ stats.pendingSubstitute }}</b> 处请假缺岗待人顶，
      </span>
      <span v-if="stats.gapPeople > 0">共缺 <b>{{ stats.gapPeople }}</b> 人次，</span>
      <el-button link type="primary" @click="openPending">安排替岗 / 看缺口明细</el-button>
    </div>

    <el-card shadow="never" class="grid-card" v-loading="loading">
      <template #header>
        <div class="card-head">
          <span class="card-title">{{ year }} 年 {{ month }} 月排班表</span>
          <span class="card-sub">
            每格「需要 / 在岗」· 点人员格子可换班或置休 · 周末底色区分
            <template v-if="distItems.length">
              · 班次分布 <b v-for="[k, n] in distItems" :key="k" class="dist-item">{{ k }} {{ n }}</b>
              · 均衡度 {{ stats.shiftStdDev }}（越小越均等）
            </template>
          </span>
        </div>
      </template>

      <div v-if="!rows.length" class="empty">
        <el-empty description="还没有排班人员，请先到「基础资料」维护岗位、人员和班次">
          <el-button type="primary" @click="$router.push('/schedule/base')">去维护基础资料</el-button>
        </el-empty>
      </div>

      <div v-else class="grid-wrap">
        <table class="grid">
          <thead>
            <tr>
              <th class="col-name">岗位 / 姓名</th>
              <th
                v-for="d in days"
                :key="d"
                class="col-day"
                :class="{ weekend: isWeekend(d) }"
              >
                <div class="d-num">{{ d }}</div>
                <div class="d-week">{{ weekday(d) }}</div>
              </th>
            </tr>
          </thead>
          <tbody>
            <template v-for="g in groups" :key="g.postId">
              <tr class="group-row">
                <td class="col-name group-name">
                  <div class="g-name">{{ g.postName }}</div>
                  <div class="g-meta">
                    {{ g.ruleLabel || '不参与排班' }}<template v-if="g.staffCount"> · {{ g.staffCount }} 人</template>
                  </div>
                </td>
                <td
                  v-for="d in days"
                  :key="d"
                  class="col-day group-cell"
                  :class="{ weekend: isWeekend(d), short: g.extra ? false : needOf(g, d) > gotOf(g, d), zero: !g.extra && !needOf(g, d) }"
                  @click="g.extra ? null : onGroupCellClick(g, d)"
                >
                  <template v-if="g.extra">
                    <span class="got">{{ gotOf(g, d) || '-' }}</span>
                  </template>
                  <template v-else>
                    <span class="need">{{ needOf(g, d) }}</span>
                    <span class="slash">/</span>
                    <span class="got" :class="{ bad: gotOf(g, d) < needOf(g, d) }">{{ gotOf(g, d) }}</span>
                  </template>
                </td>
              </tr>
              <tr v-for="row in g.rows" :key="row.staffId">
                <td class="col-name">
                  <div class="staff-line">
                    <span class="staff-name">{{ row.staffName }}</span>
                    <span class="work-days">出勤 {{ row.workDays }}</span>
                  </div>
                  <div class="leave-line" v-if="row.leaveDays">
                    请假 {{ row.leaveDays }} 天<template v-if="row.substituteDays"> · 替岗 {{ row.substituteDays }}</template>
                  </div>
                </td>
                <td
                  v-for="d in days"
                  :key="d"
                  class="col-day cell"
                  :class="{ weekend: isWeekend(d), 'is-off': !cellOf(row, d) }"
                  @click="onCellClick(row, d)"
                >
                  <span
                    v-if="cellOf(row, d)"
                    class="chip"
                    :class="{ sub: cellOf(row, d).isSubstitute === 1 }"
                    :style="{ background: cellOf(row, d).color || '#909399' }"
                    :title="cellTitle(row, d)"
                  >{{ cellOf(row, d).shortName }}</span>
                  <span v-else-if="isLeave(row, d)" class="leave-mark">假</span>
                </td>
              </tr>
            </template>
          </tbody>
        </table>
      </div>

      <div v-if="shifts.length" class="legend">
        <span class="legend-title">图例</span>
        <span v-for="s in shifts" :key="s.id" class="legend-item">
          <i :style="{ background: s.color }" />{{ s.shortName }} = {{ s.name }}
          <em v-if="s.timeLabel">{{ s.timeLabel }}</em>
        </span>
        <span class="legend-item"><i class="sub" />带圈 = 替岗</span>
        <span class="legend-item"><i class="blank" />空白 = 休息</span>
        <span class="legend-item">岗位行「需要/在岗」，红色 = 缺人</span>
      </div>
    </el-card>

    <!-- 换班 / 排班 -->
    <el-dialog v-model="cellVisible" :title="cellTitleText" width="460px">
      <div class="cell-body">
        <div class="cell-tip">选择要排的班次，或置休（清掉这天的班）</div>
        <el-radio-group v-model="cellShiftId" class="shift-radios">
          <el-radio
            v-for="s in shifts"
            :key="s.id"
            :value="s.id"
            border
            class="shift-radio"
          >
            <i class="dot" :style="{ background: s.color }" />
            {{ s.name }}
            <span class="tiny">{{ s.timeLabel }}</span>
          </el-radio>
          <el-radio :value="0" border class="shift-radio">
            <i class="dot blank" />置休
          </el-radio>
        </el-radio-group>
        <div v-if="cellWarning" class="warn-text">{{ cellWarning }}</div>
      </div>
      <template #footer>
        <el-button @click="cellVisible = false">取消</el-button>
        <el-button type="primary" :loading="cellSaving" @click="submitCell">确定</el-button>
      </template>
    </el-dialog>

    <!-- 缺口 / 待替岗 -->
    <el-dialog v-model="gapVisible" title="缺口与待替岗" width="760px" top="8vh">
      <el-alert
        type="info"
        :closable="false"
        show-icon
        title="请假的人当天不排班，需要你来指定替岗人；指定后这一格的缺口会自动消除"
        class="gap-alert"
      />
      <div class="gap-title">待替岗（{{ pending.length }}）</div>
      <el-table :data="pending" size="small" max-height="240" empty-text="没有待替岗">
        <el-table-column label="日期" width="90">
          <template #default="{ row }">{{ month }}-{{ pad(row.day) }}</template>
        </el-table-column>
        <el-table-column prop="postName" label="岗位" width="100" />
        <el-table-column prop="staffName" label="请假人" width="90" />
        <el-table-column label="岗位缺口" width="90">
          <template #default="{ row }">
            <el-tag size="small" type="danger">缺 {{ row.gap }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="110">
          <template #default="{ row }">
            <el-button link type="primary" :disabled="!canWrite" @click="openSubstitute(row)">安排替岗</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="gap-title">缺人明细（{{ gaps.length }}）</div>
      <el-table :data="gaps" size="small" max-height="300" empty-text="本月班次全部排满">
        <el-table-column label="日期" width="90">
          <template #default="{ row }">{{ month }}-{{ pad(row.day) }}</template>
        </el-table-column>
        <el-table-column prop="postName" label="岗位" width="100" />
        <el-table-column prop="shiftName" label="班次" width="90" />
        <el-table-column prop="need" label="需要" width="66" />
        <el-table-column prop="got" label="在岗" width="66" />
        <el-table-column label="缺" width="66">
          <template #default="{ row }">
            <el-tag size="small" type="danger">{{ row.gap }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="leaveNames" label="当天请假" min-width="140" show-overflow-tooltip />
      </el-table>
    </el-dialog>

    <!-- 替岗 -->
    <el-dialog v-model="subVisible" title="安排替岗" width="520px">
      <div class="sub-head">
        <div class="sub-line">
          <span class="sub-label">日期</span>{{ year }} 年 {{ month }} 月 {{ subTarget.day }} 日
        </div>
        <div class="sub-line">
          <span class="sub-label">被替人</span>
          <b>{{ subTarget.staffName }}</b>
          <span class="muted">（{{ subTarget.postName }}，当天请假）</span>
        </div>
        <div class="sub-line">
          <span class="sub-label">顶哪个班</span>
          <el-select v-model="subShiftId" size="small" style="width: 190px">
            <el-option v-for="s in shifts" :key="s.id" :label="`${s.name} ${s.timeLabel || ''}`" :value="s.id" />
          </el-select>
        </div>
        <div class="sub-line">
          <span class="sub-label">替岗人</span>
          <el-select
            v-model="subStaffId"
            size="small"
            filterable
            placeholder="选一个当天没排班的人"
            style="width: 260px"
          >
            <el-option
              v-for="c in substituteCandidates"
              :key="c.id"
              :label="`${c.name}（${c.postName}${c.samePost ? ' · 同岗位' : ''}）`"
              :value="c.id"
            />
          </el-select>
        </div>
        <div class="sub-tip">
          候选已排除：当天请假、当天已有排班的人。同岗位的人排在最前面，其次按本月出勤天数从少到多。
        </div>
      </div>
      <template #footer>
        <el-button @click="subVisible = false">取消</el-button>
        <el-button type="primary" :loading="subSaving" :disabled="!subStaffId" @click="submitSubstitute">确定替岗</el-button>
      </template>
    </el-dialog>

    <!-- 自动排班 -->
    <el-dialog v-model="genVisible" title="自动排班" width="560px">
      <el-form :model="genForm" label-width="112px">
        <el-form-item label="排班月份">
          <span class="static-value">{{ year }} 年 {{ month }} 月</span>
        </el-form-item>
        <el-form-item label="参与岗位">
          <el-select v-model="genForm.postIds" multiple collapse-tags placeholder="默认全部参与排班的岗位" clearable>
            <el-option v-for="p in posts" :key="p.postId" :label="p.postName" :value="p.postId" />
          </el-select>
        </el-form-item>
        <el-form-item label="使用班次">
          <el-select v-model="genForm.shiftIds" multiple collapse-tags placeholder="默认全部启用的班次" clearable>
            <el-option v-for="s in shifts" :key="s.id" :label="s.name" :value="s.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="连续上班上限">
          <el-input-number v-model="genForm.maxContinuous" :min="0" :max="31" />
          <span class="hint">天，0 = 不限制</span>
        </el-form-item>
        <el-form-item label="每周休息">
          <el-input-number v-model="genForm.weeklyRest" :min="0" :max="7" />
          <span class="hint">天，0 = 不校验</span>
        </el-form-item>
        <el-form-item label="避让请假">
          <el-switch v-model="genForm.respectLeave" />
          <span class="hint">请假的人当天不排，缺口留给你人工替岗</span>
        </el-form-item>
        <el-form-item label="覆盖重排">
          <el-switch v-model="genForm.overwrite" />
          <span class="hint">本月已有 {{ stats.cellCount || 0 }} 个排班格；只替换本次所选「岗位 × 班次」，范围外保留</span>
        </el-form-item>
        <el-divider content-position="left">运行岗轮转优化</el-divider>
        <el-form-item label="班次均衡 / 少倒班">
          <el-switch v-model="genForm.balanceShifts" />
          <span class="hint">同一个人连续上同一班次，块满后才轮到下一班</span>
        </el-form-item>
        <template v-if="genForm.balanceShifts">
          <el-form-item label="班次块大小">
            <el-input-number v-model="genForm.shiftBlockSize" :min="2" :max="15" />
            <span class="hint">天，建议 5：倒班少且白/中/夜最均等</span>
          </el-form-item>
        </template>
        <el-form-item label="参考上月排班">
          <el-input-number v-model="genForm.carryOverDays" :min="0" :max="31" />
          <span class="hint">参考上月最后几天，0 = 不参考；用于跨月连续上班、周休与班次延续</span>
        </el-form-item>
      </el-form>
      <el-alert
        type="info"
        :closable="false"
        show-icon
        title="生成规则"
        description="按「岗位 × 班次 × 星期」的需求人数逐天补人；同一岗位的人按休息规则轮转，规则说该休的人优先休息。开启轮转优化后，运行岗白/中/夜按月均等分配、每人倒班次数尽量少，并接着上月最后几天的班次继续排。请假的人直接空出，不自动找人顶班。"
      />
      <template #footer>
        <el-button @click="genVisible = false">取消</el-button>
        <el-button type="primary" :loading="genLoading" @click="submitGenerate">开始生成</el-button>
      </template>
    </el-dialog>

    <!-- 版本记录 -->
    <el-drawer v-model="versionVisible" title="排班版本记录" size="760px">
      <div class="ver-head">
        <span class="card-sub">{{ year }} 年 {{ month }} 月 · 每次生成/调整/确认都会留下版本，历史不会被覆盖</span>
      </div>
      <el-table :data="versions" size="small" empty-text="本月还没有版本记录">
        <el-table-column prop="versionNo" label="版本" width="58">
          <template #default="{ row }">v{{ row.versionNo }}</template>
        </el-table-column>
        <el-table-column prop="actionLabel" label="动作" width="64">
          <template #default="{ row }">
            <el-tag size="small" :type="actionTag(row.action)">{{ row.actionLabel }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="cellCount" label="班次" width="56" />
        <el-table-column prop="changeSummary" label="说明" min-width="180" show-overflow-tooltip />
        <el-table-column label="操作人" width="80" prop="createdByName" />
        <el-table-column label="时间" width="126">
          <template #default="{ row }">{{ fmt(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="104" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="onCompare(row)">对比</el-button>
            <el-button v-if="canRollback" link type="warning" @click="onRollback(row)">回滚</el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-divider v-if="compare">
        <span class="divider-text">
          v{{ compare.left.versionNo }} → v{{ compare.right.versionNo }} 差异（{{ compare.diffs.length }} 处）
        </span>
      </el-divider>
      <el-table v-if="compare" :data="compare.diffs" size="small" max-height="360" empty-text="两个版本完全一致">
        <el-table-column prop="staffName" label="人员" width="90" />
        <el-table-column label="日期" width="90">
          <template #default="{ row }">{{ month }}-{{ pad(row.day) }}</template>
        </el-table-column>
        <el-table-column prop="leftShift" label="原班次" min-width="100" />
        <el-table-column prop="rightShift" label="新班次" min-width="100" />
        <el-table-column label="类型" width="80">
          <template #default="{ row }">
            <el-tag size="small" :type="row.type === 'ADD' ? 'success' : row.type === 'REMOVE' ? 'danger' : 'warning'">
              {{ row.type === 'ADD' ? '新增' : row.type === 'REMOVE' ? '取消' : '变更' }}
            </el-tag>
          </template>
        </el-table-column>
      </el-table>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Clock, Delete, Download, MagicStick, Select, Setting, WarningFilled } from '@element-plus/icons-vue'
import { useUserStore } from '@/store/user'
import {
  confirmMonth, exportMonth, generate, matrix, meta, resetMonth,
  saveCell, substitute, versionCompare, versionList, versionRollback
} from '@/api/schedule'

const userStore = useUserStore()
const route = useRoute()
const router = useRouter()
// 与后端注解对齐：自动排班/清空走 schedules.delete（另需管理密码），导出走 schedules.export，
// 版本查看/回滚分别走 versions.view / versions.delete，换班/替岗/确认走 schedules.write
const canWrite = computed(() => userStore.hasPerm('schedule.schedules', 'write'))
const canDelete = computed(() => userStore.hasPerm('schedule.schedules', 'delete'))
const canExport = computed(() => userStore.hasPerm('schedule.schedules', 'export'))
const canViewVersions = computed(() => userStore.hasPerm('schedule.versions', 'view'))
const canRollback = computed(() => userStore.hasPerm('schedule.versions', 'delete'))

const now = new Date()
// 与后端 SchConstants.MIN_YEAR / MAX_YEAR 一致
const YEAR_MIN = 1900
const YEAR_MAX = 2999
const initial = (() => {
  const y = Number(route.query.year)
  const m = Number(route.query.month)
  if (y >= YEAR_MIN && y <= YEAR_MAX && m >= 1 && m <= 12) {
    return `${y}-${String(m).padStart(2, '0')}`
  }
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`
})()
const monthPicker = ref(initial)
// 容错：选择器被清空或异常值时回退当前年月，不让 slice 抛错
const year = computed(() => Number(monthPicker.value?.slice(0, 4)) || now.getFullYear())
const month = computed(() => Number(monthPicker.value?.slice(5, 7)) || now.getMonth() + 1)

/** 月份切换：非法年月给明确提示并回退，不把空值发给后端 */
function onMonthChange(v) {
  const okFormat = /^\d{4}-(0[1-9]|1[0-2])$/.test(v || '')
  const y = Number((v || '').slice(0, 4))
  if (!okFormat || y < YEAR_MIN || y > YEAR_MAX) {
    ElMessage.warning(`请选择有效的年月（${YEAR_MIN}-${YEAR_MAX}）`)
    monthPicker.value = initial
    return
  }
  reload()
}

/** 统一确认框：取消返回 false，不把 cancel rejection 抛到控制台 */
async function confirmAction(message, title, opts = {}) {
  try {
    await ElMessageBox.confirm(message, title, opts)
    return true
  } catch (e) {
    return false
  }
}

const loading = ref(false)
const days = ref([])
const rows = ref([])
const posts = ref([])
const shifts = ref([])
const gaps = ref([])
const pending = ref([])
const stats = ref({})
const staffs = ref([])

// 班次分布只列本月真正排了班的班次：后端会把「启用但 0 格」的班次也初始化进来，
// 全列会混入一堆 0 值项；班次名保持原样，不再按 "-" 裁剪（正式班次名可能含连字符）。
const distItems = computed(() =>
  Object.entries(stats.value.shiftDistribution || {})
    .filter(([, n]) => Number(n) > 0)
    .sort((a, b) => Number(b[1]) - Number(a[1]))
)

const WEEK_CN = ['日', '一', '二', '三', '四', '五', '六']
const weekday = (d) => WEEK_CN[new Date(year.value, month.value - 1, d).getDay()]
const isWeekend = (d) => {
  const w = new Date(year.value, month.value - 1, d).getDay()
  return w === 0 || w === 6
}
const pad = (v) => String(v).padStart(2, '0')
const cellOf = (row, d) => row.cells?.[d] || null
const isLeave = (row, d) => (row.leaveDays || 0) > 0 && leaveDaysOf(row).has(d)

const leaveCache = new Map()
function leaveDaysOf(row) {
  if (!leaveCache.has(row.staffId)) {
    const staff = staffs.value.find((s) => s.id === row.staffId)
    const set = new Set()
    if (staff?.leaveDates) {
      staff.leaveDates.split(',').map((x) => x.trim()).filter(Boolean).forEach((x) => {
        const hit = /^(\d{4})-(\d{2})-(\d{2})$/.exec(x)
        if (hit) {
          if (Number(hit[1]) === year.value && Number(hit[2]) === month.value) set.add(Number(hit[3]))
        } else {
          const short = /^(\d{2})-(\d{2})$/.exec(x)
          if (short && Number(short[1]) === month.value) set.add(Number(short[2]))
        }
      })
    }
    leaveCache.set(row.staffId, set)
  }
  return leaveCache.get(row.staffId)
}

// ---------------- 分组 ----------------
const groups = computed(() => {
  const byPost = new Map()
  for (const r of rows.value) {
    if (!byPost.has(r.postId)) byPost.set(r.postId, [])
    byPost.get(r.postId).push(r)
  }
  const list = []
  const seen = new Set()
  for (const p of posts.value) {
    seen.add(p.postId)
    list.push({ ...p, rows: byPost.get(p.postId) || [], extra: false })
  }
  for (const [postId, rs] of byPost) {
    if (seen.has(postId)) continue
    list.push({
      postId,
      postName: rs[0]?.postName || '未分组',
      ruleLabel: '',
      staffCount: rs.length,
      needByDay: {},
      gotByDay: {},
      rows: rs,
      extra: true
    })
  }
  return list
})
const needOf = (g, d) => g.needByDay?.[d] ?? 0
const gotOf = (g, d) => {
  if (g.extra) {
    return g.rows.filter((r) => cellOf(r, d)).length
  }
  return g.gotByDay?.[d] ?? 0
}

// ---------------- 加载 ----------------
async function reload() {
  loading.value = true
  leaveCache.clear()
  try {
    const data = await matrix(year.value, month.value)
    days.value = data.days || []
    rows.value = data.rows || []
    posts.value = data.posts || []
    shifts.value = data.shifts || []
    gaps.value = data.gaps || []
    pending.value = data.pendingSubstitutes || []
    stats.value = data.stats || {}
    router.replace({ query: { ...route.query, year: year.value, month: month.value } })
  } catch (e) {
    /* 非法年月/网络错误由请求拦截器提示，保留页面结构不白屏 */
  } finally {
    loading.value = false
  }
}

async function loadMeta() {
  const data = await meta()
  staffs.value = data.staffs || []
  if (!shifts.value.length) shifts.value = data.shifts || []
}

// ---------------- 换班 ----------------
const cellVisible = ref(false)
const cellSaving = ref(false)
const cellWarning = ref('')
const cellShiftId = ref(null)
const cellTarget = reactive({ staffId: null, staffName: '', day: null, postName: '' })
const cellTitleText = computed(() =>
  cellTarget.staffName ? `${cellTarget.staffName} · ${month.value} 月 ${cellTarget.day} 日` : '调整排班')

function cellTitle(row, d) {
  const cell = cellOf(row, d)
  if (!cell) return ''
  const base = `${row.staffName} ${month.value}-${d} ${cell.shiftName}`
  return cell.isSubstitute === 1 ? `${base}（替 ${cell.substituteForName || ''} 的班）` : base
}

function onCellClick(row, d) {
  if (!canWrite.value) {
    ElMessage.info('当前账号只有查看权限，调整排班需要「排班管理」维护权限')
    return
  }
  if (isLeave(row, d)) {
    ElMessage.info(`${row.staffName} 这天请假，不能排班；如需人顶班请用岗位行的「安排替岗」`)
    return
  }
  const cell = cellOf(row, d)
  cellTarget.staffId = row.staffId
  cellTarget.staffName = row.staffName
  cellTarget.postName = row.postName
  cellTarget.day = d
  cellShiftId.value = cell ? cell.shiftId : null
  cellWarning.value = ''
  cellVisible.value = true
}

async function submitCell() {
  const shiftId = cellShiftId.value === 0 ? null : cellShiftId.value
  if (cellShiftId.value === null) {
    ElMessage.warning('请选择班次或置休')
    return
  }
  cellSaving.value = true
  try {
    const ret = await saveCell({
      year: year.value, month: month.value, day: cellTarget.day,
      staffId: cellTarget.staffId, shiftId
    })
    if (ret.warning) {
      cellWarning.value = ret.warning
      ElMessage.warning(ret.warning)
    } else {
      ElMessage.success(ret.message || '已保存')
      cellVisible.value = false
    }
    await reload()
  } catch (e) {
    /* 拦截器已提示（含权限 1006 / 乐观锁 1009） */
  } finally {
    cellSaving.value = false
  }
}

// ---------------- 缺口 / 替岗 ----------------
const gapVisible = ref(false)

function openPending() {
  gapVisible.value = true
}

function onGroupCellClick(g, d) {
  if (!canWrite.value) {
    ElMessage.info('当前账号只有查看权限')
    return
  }
  const leaveNames = g.leaveByDay?.[d]
  if (needOf(g, d) > gotOf(g, d) && leaveNames) {
    const first = pending.value.find((p) => p.day === d && p.postId === g.postId)
    if (first) {
      openSubstitute(first)
      return
    }
  }
  gapVisible.value = true
}

const subVisible = ref(false)
const subSaving = ref(false)
const subShiftId = ref(null)
const subStaffId = ref(null)
const subTarget = reactive({ day: null, postId: null, postName: '', staffId: null, staffName: '' })

/** 替岗候选人：当天没请假、当天没排班的人；同岗位优先，其次本月出勤少的优先 */
const substituteCandidates = computed(() => {
  if (!subTarget.day) return []
  const busy = new Set()
  for (const r of rows.value) {
    if (cellOf(r, subTarget.day)) busy.add(r.staffId)
  }
  const workDays = new Map(rows.value.map((r) => [r.staffId, r.workDays || 0]))
  return staffs.value
    .filter((s) => s.active === 1)
    .filter((s) => s.id !== subTarget.staffId)
    .filter((s) => !busy.has(s.id))
    .filter((s) => !leaveDaysOf({ staffId: s.id }).has(subTarget.day))
    .map((s) => ({ ...s, samePost: s.postId === subTarget.postId, workDays: workDays.get(s.id) ?? 0 }))
    .sort((a, b) => {
      if (a.samePost !== b.samePost) return a.samePost ? -1 : 1
      return a.workDays - b.workDays
    })
})

function openSubstitute(item) {
  subTarget.day = item.day
  subTarget.postId = item.postId
  subTarget.postName = item.postName
  subTarget.staffId = item.staffId
  subTarget.staffName = item.staffName
  const row = rows.value.find((r) => r.staffId === item.staffId)
  const cell = row ? cellOf(row, item.day) : null
  subShiftId.value = cell ? cell.shiftId : (shifts.value[0]?.id || null)
  subStaffId.value = null
  gapVisible.value = false
  subVisible.value = true
}

async function submitSubstitute() {
  if (!subStaffId.value) {
    ElMessage.warning('请选择替岗人')
    return
  }
  subSaving.value = true
  try {
    const ret = await substitute({
      year: year.value, month: month.value, day: subTarget.day,
      staffId: subTarget.staffId, substituteStaffId: subStaffId.value, shiftId: subShiftId.value
    })
    if (ret.warning) ElMessage.warning(ret.warning)
    else ElMessage.success(ret.message || '已安排替岗')
    if (ret.gap > 0) ElMessage.info(`这一天该岗位还缺 ${ret.gap} 人`)
    subVisible.value = false
    await reload()
  } catch (e) {
    /* 拦截器已提示 */
  } finally {
    subSaving.value = false
  }
}

// ---------------- 自动排班 ----------------
const genVisible = ref(false)
const genLoading = ref(false)
const genForm = reactive({
  postIds: [], shiftIds: [], maxContinuous: 6, weeklyRest: 1, respectLeave: true, overwrite: false,
  balanceShifts: true, shiftBlockSize: 5, carryOverDays: 7
})

function openGenerate() {
  if (!canDelete.value) {
    ElMessage.info('自动排班需要「排班管理」删除权限')
    return
  }
  genForm.postIds = []
  genForm.shiftIds = []
  genForm.maxContinuous = 6
  genForm.weeklyRest = 1
  genForm.respectLeave = true
  genForm.overwrite = !stats.value.cellCount
  genForm.balanceShifts = true
  genForm.shiftBlockSize = 5
  genForm.carryOverDays = 7
  genVisible.value = true
}

async function submitGenerate() {
  if (!canDelete.value) return
  genLoading.value = true
  try {
    const ret = await generate({
      year: year.value,
      month: month.value,
      postIds: genForm.postIds,
      shiftIds: genForm.shiftIds,
      maxContinuous: genForm.maxContinuous,
      weeklyRest: genForm.weeklyRest,
      respectLeave: genForm.respectLeave,
      overwrite: genForm.overwrite,
      balanceShifts: genForm.balanceShifts,
      shiftBlockSize: genForm.shiftBlockSize,
      carryOverDays: genForm.carryOverDays
    })
    genVisible.value = false
    await reload()
    const rot = ret.rotation
    const rotText = rot ? `\n\n轮转优化：倒班 ${rot.switchCount} 次（人均 ${rot.avgSwitch}）· 班次均衡度 ${rot.shiftStdDev}`
      + `\n班次分布：${Object.entries(rot.shiftDistribution || {}).filter(([, v]) => Number(v) > 0).map(([k, v]) => `${k} ${v}`).join(' / ') || '无'}`
      + `\n${rot.carryOverApplied ? `已参考上月最后 ${rot.carryOverDays} 天（${rot.carryOverCells} 个班次）` : '本月未参考上月排班'}`
      : ''
    if (ret.gapPeople > 0) {
      ElMessageBox.alert(
        `${ret.message}${rotText}\n\n常见原因：① 当天有人请假；② 岗位人数不够（编制 < 需求）；③ 休息规则把人都排休了。\n可以点「待替岗」安排人顶班，或到基础资料里调需求人数。`,
        '已生成，但有缺口',
        { type: 'warning', confirmButtonText: '知道了' }
      )
    } else if (rot) {
      ElMessageBox.alert(`${ret.message}${rotText}`, '排班已生成',
        { type: 'success', confirmButtonText: '知道了' })
    } else {
      ElMessage.success(ret.message || '排班已生成')
    }
  } catch (e) {
    /* 拦截器已提示 */
  } finally {
    genLoading.value = false
  }
}

// ---------------- 确认 / 导出 ----------------
async function onConfirm() {
  if (!canWrite.value) return
  const okGo = await confirmAction(
    `确认 ${year.value} 年 ${month.value} 月排班后，会记录一个「确认」版本，供后续对比与回滚。确定继续吗？`,
    '确认排班',
    { type: 'warning' }
  )
  if (!okGo) return
  try {
    const ret = await confirmMonth(year.value, month.value)
    ElMessage.success(ret.message || '已确认')
    if (versionVisible.value) await loadVersions()
  } catch (e) {
    /* 拦截器已提示 */
  }
}

async function onExport() {
  if (!canExport.value) return
  try {
    await exportMonth(year.value, month.value)
    ElMessage.success('排班表已导出')
  } catch (e) {
    /* 拦截器已提示 */
  }
}

async function onReset() {
  if (!canDelete.value) return
  const okGo = await confirmAction(
    `清空会删掉 ${year.value} 年 ${month.value} 月当前全部排班格。清空前系统会自动记一个版本，需要时可在「版本记录」里回滚回来。确定清空吗？`,
    '清空本月排班',
    { type: 'warning', confirmButtonText: '确定清空' }
  )
  if (!okGo) return
  try {
    const ret = await resetMonth(year.value, month.value)
    ElMessage.success(ret.message || '已清空')
    await reload()
  } catch (e) {
    /* 拦截器已提示 */
  }
}

// ---------------- 版本 ----------------
const versionVisible = ref(false)
const versions = ref([])
const compare = ref(null)

async function loadVersions() {
  try {
    versions.value = await versionList(year.value, month.value)
  } catch (e) { /* 拦截器已提示 */ }
}

async function openVersions() {
  if (!canViewVersions.value) return
  compare.value = null
  await loadVersions()
  versionVisible.value = true
}

async function onCompare(row) {
  try {
    const other = versions.value.find((v) => v.id !== row.id && v.versionNo === row.versionNo - 1)
    const base = other || versions.value.find((v) => v.id !== row.id)
    if (!base) {
      ElMessage.info('本月只有这一个版本，没有可对比的对象')
      return
    }
    compare.value = await versionCompare(base.id, row.id)
  } catch (e) { /* 拦截器已提示 */ }
}

async function onRollback(row) {
  if (!canRollback.value) return
  const okGo = await confirmAction(
    `回滚会用 v${row.versionNo} 覆盖 ${month.value} 月当前排班，并额外记一个「回滚」版本。历史版本不会删除。确定回滚吗？`,
    '回滚版本',
    { type: 'warning' }
  )
  if (!okGo) return
  try {
    const ret = await versionRollback(row.id)
    ElMessage.success(ret.message || '已回滚')
    compare.value = null
    await reload()
    await loadVersions()
  } catch (e) {
    /* 拦截器已提示 */
  }
}

// ---------------- 工具 ----------------
const actionTag = (a) => (a === 'CONFIRM' ? 'success' : a === 'ROLLBACK' ? 'warning' : 'info')
const fmt = (v) => (v ? String(v).replace('T', ' ').slice(0, 16) : '-')

onMounted(async () => {
  await Promise.all([reload(), loadMeta()])
})
</script>

<style scoped>
.page {
  padding: 16px 18px 28px;
}

.toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 10px;
  flex-wrap: wrap;
}

.month-picker {
  width: 150px;
}

.spacer {
  flex: 1;
}

.stat-chips {
  display: flex;
  gap: 8px;
  font-size: 12px;
  color: #606266;
}

.stat-chips .stat {
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 14px;
  padding: 4px 12px;
  color: #606266;
}

.stat-chips .stat b {
  color: #303133;
  font-size: 13px;
}

.stat-chips .stat.danger b {
  color: #f56c6c;
}

.stat-chips .stat.warn b {
  color: #e6a23c;
}

.tip-bar {
  display: flex;
  align-items: center;
  gap: 6px;
  background: #fdf6ec;
  border: 1px solid #faecd8;
  color: #a57b2e;
  border-radius: 6px;
  padding: 7px 12px;
  font-size: 12px;
  margin-bottom: 10px;
}

.tip-bar b {
  color: #e6a23c;
}

.tip-icon {
  color: #e6a23c;
}

.grid-card :deep(.el-card__body) {
  padding: 0 0 4px;
}

.card-head {
  display: flex;
  align-items: baseline;
  gap: 12px;
}

.card-title {
  font-size: 15px;
  font-weight: 600;
}

.card-sub {
  font-size: 12px;
  color: #909399;
}

.dist-item {
  display: inline-block;
  margin: 0 6px;
  color: #606266;
  font-weight: 500;
}

.empty {
  padding: 30px 0;
}

.grid-wrap {
  overflow: auto;
  max-height: calc(100vh - 336px);
}

.grid {
  border-collapse: separate;
  border-spacing: 0;
  font-size: 12px;
  width: 100%;
}

.grid th,
.grid td {
  border-bottom: 1px solid #ebeef5;
  border-right: 1px solid #f0f2f5;
}

.grid thead th {
  position: sticky;
  top: 0;
  z-index: 1;
  background: #f7f9fc;
  color: #606266;
  font-weight: 500;
  padding: 5px 0;
  height: 40px;
}

.grid thead th.weekend {
  background: #fff4f4;
  color: #c45656;
}

.grid th.col-name,
.grid td.col-name {
  position: sticky;
  left: 0;
  z-index: 2;
  background: #fff;
  width: 142px;
  min-width: 142px;
  text-align: left;
  padding: 5px 10px;
}

.grid thead th.col-name {
  z-index: 3;
  background: #f7f9fc;
}

.d-num {
  font-size: 12px;
  line-height: 15px;
}

.d-week {
  font-size: 10px;
  color: #a8abb2;
  line-height: 13px;
}

.grid thead th.weekend .d-week {
  color: #e6a2a2;
}

/* 岗位需求行 */
.group-row td {
  background: #fbfcfe;
}

.group-row td.col-name {
  background: #f2f6fc;
}

.g-name {
  font-size: 13px;
  font-weight: 600;
  color: #1f4e8c;
}

.g-meta {
  font-size: 11px;
  color: #8a95a5;
}

td.group-cell {
  text-align: center;
  cursor: pointer;
  height: 34px;
}

td.group-cell .need {
  color: #606266;
  font-weight: 600;
}

td.group-cell .slash {
  color: #c0c4cc;
  margin: 0 1px;
}

td.group-cell .got {
  color: #67c23a;
}

td.group-cell .got.bad {
  color: #f56c6c;
  font-weight: 600;
}

td.group-cell.short {
  background: #fff1f1;
}

td.group-cell.zero {
  color: #dcdfe6;
}

td.group-cell.zero .need,
td.group-cell.zero .got {
  color: #dcdfe6;
  font-weight: 400;
}

.staff-line {
  display: flex;
  align-items: baseline;
  gap: 6px;
}

.staff-name {
  color: #303133;
  font-size: 13px;
  font-weight: 600;
}

.work-days {
  color: #a8abb2;
  font-size: 11px;
}

.leave-line {
  font-size: 10px;
  color: #e6a23c;
  line-height: 13px;
}

td.col-day {
  width: 31px;
  min-width: 31px;
  height: 34px;
  text-align: center;
  cursor: pointer;
  padding: 0;
}

td.col-day.weekend {
  background: #fffafa;
}

td.col-day:hover {
  background: #ecf5ff;
}

.chip {
  display: inline-block;
  min-width: 22px;
  height: 20px;
  line-height: 20px;
  padding: 0 4px;
  border-radius: 4px;
  color: #fff;
  font-size: 11px;
  white-space: nowrap;
}

.chip.sub {
  box-shadow: 0 0 0 2px #fff, 0 0 0 3px #e6a23c;
}

.leave-mark {
  color: #e6a23c;
  font-size: 11px;
}

.legend {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 14px;
  padding: 10px 14px;
  font-size: 12px;
  color: #606266;
}

.legend-title {
  color: #909399;
}

.legend-item {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}

.legend-item i {
  width: 12px;
  height: 12px;
  border-radius: 3px;
  display: inline-block;
}

.legend-item i.blank {
  background: #fff;
  border: 1px solid #dcdfe6;
}

.legend-item i.sub {
  background: #e6a23c;
  box-shadow: 0 0 0 2px #fff, 0 0 0 3px #e6a23c;
}

.legend-item em {
  color: #a8abb2;
  font-style: normal;
}

/* 弹窗 */
.cell-tip {
  color: #909399;
  font-size: 12px;
  margin-bottom: 10px;
}

.shift-radios {
  display: flex;
  flex-direction: column;
  gap: 8px;
  width: 100%;
}

.shift-radio {
  margin-right: 0 !important;
  width: 100%;
}

.dot {
  display: inline-block;
  width: 8px;
  height: 8px;
  border-radius: 50%;
  margin-right: 4px;
}

.dot.blank {
  background: #fff;
  border: 1px solid #c0c4cc;
}

.tiny {
  color: #a8abb2;
  font-size: 11px;
  margin-left: 4px;
}

.warn-text {
  margin-top: 10px;
  color: #e6a23c;
  font-size: 12px;
}

.static-value {
  color: #303133;
  font-weight: 600;
}

.hint {
  color: #a8abb2;
  font-size: 12px;
  margin-left: 8px;
}

.gap-alert {
  margin-bottom: 10px;
}

.gap-title {
  font-size: 13px;
  font-weight: 600;
  margin: 10px 0 6px;
}

.sub-head {
  font-size: 13px;
  color: #303133;
}

.sub-line {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}

.sub-label {
  width: 68px;
  color: #909399;
  font-size: 12px;
}

.sub-tip {
  color: #a8abb2;
  font-size: 12px;
  line-height: 18px;
}

.muted {
  color: #a8abb2;
}

.ver-head {
  margin-bottom: 10px;
}

.divider-text {
  font-size: 13px;
  color: #606266;
}
</style>
