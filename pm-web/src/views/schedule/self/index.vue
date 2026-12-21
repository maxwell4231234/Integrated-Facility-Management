<template>
  <div class="page self-page">
    <div class="self-head">
      <div>
        <h2 class="page-title">员工自助</h2>
        <p class="page-desc" style="margin-bottom: 0">查看本人排班、确认排班、提交请假与调班申请、查看通知与个人资质（适配手机浏览器）。</p>
      </div>
      <el-tag v-if="profile?.linked" type="success" effect="plain">已关联人员档案</el-tag>
    </div>

    <el-alert v-if="profile && !profile.linked" type="warning" :closable="false" show-icon style="margin-bottom: 12px">
      <template #title>{{ profile.hint || '当前账号未关联排班人员档案，请联系排班管理员在「排班人员」中绑定本登录账号。' }}</template>
    </el-alert>

    <template v-if="profile?.linked">
      <el-card shadow="never" class="person-card">
        <div class="person-top">
          <div class="avatar">{{ (profile.person?.name || '员').slice(0, 1) }}</div>
          <div class="who">
            <div class="who-name">
              {{ profile.person?.name }}
              <el-tag :type="profile.person?.employmentStatus === 'ACTIVE' ? 'success' : 'warning'" size="small">{{ profile.person?.employmentStatusLabel }}</el-tag>
            </div>
            <div class="who-sub">{{ profile.person?.teamName || '-' }} · {{ profile.person?.primaryPositionName || '-' }} · 工号 {{ profile.person?.staffNo || '-' }}</div>
          </div>
          <div class="rule-brief">
            <div class="rb-title">生效工作休息规则</div>
            <div class="rb-text">
              每日最多 {{ profile.effectiveRule?.maxShiftsPerDay ?? '-' }} 班 · 周工时 ≤ {{ profile.effectiveRule?.maxWeeklyHours ?? '-' }}h ·
              连续工作 ≤ {{ profile.effectiveRule?.maxContinuousDays ?? '-' }} 天 · 休息 ≥ {{ profile.effectiveRule?.minRestHours ?? '-' }}h
            </div>
          </div>
        </div>
      </el-card>

      <el-tabs v-model="tab" class="self-tabs">
        <!-- ================= 我的排班 ================= -->
        <el-tab-pane label="我的排班" name="schedules">
          <div class="toolbar">
            <el-date-picker v-model="month" type="month" value-format="YYYY-MM" format="YYYY 年 M 月" :clearable="false" style="width: 140px" @change="loadSchedules" />
            <el-button :icon="Refresh" @click="loadSchedules">刷新</el-button>
            <template v-if="myBoard?.plan">
              <el-tag :type="myBoard.plan.status === 'PUBLISHED' ? 'success' : 'info'" size="small">{{ myBoard.plan.statusLabel }} · v{{ myBoard.plan.versionNo }}</el-tag>
              <el-button type="primary" :icon="CircleCheck" :loading="confirming" @click="confirmAll">确认本月全部排班</el-button>
            </template>
            <div class="spacer" />
            <span v-if="myRow" class="stat-inline">
              本月 <b>{{ myRow.workDays }}</b> 班 · <b>{{ round1(myRow.hours) }}</b> 小时 · 夜班 <b>{{ myRow.nightDays }}</b> 天 · 请假 <b>{{ myRow.leaveDays }}</b> 天
            </span>
          </div>

          <el-alert v-if="!myBoard?.plan" type="info" :closable="false" show-icon style="margin-bottom: 10px">
            <template #title>{{ myBoard?.hint || '该月暂无已发布排班' }}</template>
          </el-alert>

          <div v-if="myBoard?.plan" class="my-grid">
            <div
              v-for="d in myBoard.days"
              :key="d.date"
              class="my-day"
              :class="{ weekend: d.weekend, holiday: d.holiday, rest: !myRow?.cells?.[d.date] }"
            >
              <div class="md-head">
                <span class="md-date">{{ d.day }}日</span>
                <span class="md-week">{{ d.weekdayLabel }}{{ d.holiday ? '·' + (d.holidayName || '节') : '' }}</span>
              </div>
              <template v-if="myRow?.cells?.[d.date]">
                <div class="md-shift" :style="shiftStyle(myRow.cells[d.date])">{{ myRow.cells[d.date].shiftName }}</div>
                <div class="md-time">{{ myRow.cells[d.date].timeLabel }}</div>
                <div class="md-tags">
                  <el-tag v-if="myRow.cells[d.date].locked === 1" size="small" type="primary" effect="plain">锁定</el-tag>
                  <el-tag v-if="myRow.cells[d.date].status === 'SWAP'" size="small" type="warning" effect="plain">调班</el-tag>
                  <el-tag v-if="myRow.cells[d.date].status === 'LEAVE_CONFLICT'" size="small" type="danger" effect="plain">请假冲突</el-tag>
                  <el-tag v-if="myRow.cells[d.date].confirmed === 1" size="small" type="success" effect="plain">已确认</el-tag>
                  <el-button
                    v-else size="small" link type="primary"
                    @click="confirmDay(d.date)"
                  >确认</el-button>
                </div>
              </template>
              <template v-else>
                <div class="md-rest">休</div>
              </template>
            </div>
          </div>
        </el-tab-pane>

        <!-- ================= 请假 ================= -->
        <el-tab-pane label="请假申请" name="leaves">
          <div class="toolbar">
            <el-button type="primary" :icon="Plus" @click="leaveFormVisible = true">申请请假</el-button>
            <el-button :icon="Refresh" @click="loadLeaves">刷新</el-button>
          </div>
          <el-card shadow="never">
            <el-table :data="myLeaves" v-loading="leaveLoading" stripe>
              <el-table-column prop="leaveTypeLabel" label="类型" width="80" />
              <el-table-column label="请假时间" min-width="190">
                <template #default="{ row }">
                  {{ row.startDate }}<span v-if="row.endDate && row.endDate !== row.startDate"> ~ {{ row.endDate }}</span>
                  <span v-if="row.startTime" class="sub"> {{ row.startTime }}-{{ row.endTime }}</span>
                  <span class="sub">（{{ row.days ?? 1 }} 天）</span>
                </template>
              </el-table-column>
              <el-table-column prop="reason" label="原因" min-width="120" show-overflow-tooltip />
              <el-table-column label="状态" width="90" align="center">
                <template #default="{ row }">
                  <el-tag :type="leaveTag(row.status)" size="small">{{ row.statusLabel }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="审批" min-width="150">
                <template #default="{ row }">
                  <span v-if="row.approverName || row.approvedAt">{{ row.approverName || '-' }} {{ fmtTime(row.approvedAt) }} {{ row.approveRemark ? '· ' + row.approveRemark : '' }}</span>
                  <span v-else class="muted">待审批</span>
                  <div v-if="row.conflictCount > 0" class="conflict-note">与排班冲突 {{ row.conflictCount }} 格：{{ row.conflictTexts?.[0] }}</div>
                </template>
              </el-table-column>
              <el-table-column label="操作" width="90" fixed="right">
                <template #default="{ row }">
                  <el-button v-if="row.status === 'PENDING'" link type="warning" @click="cancelLeave(row)">取消</el-button>
                </template>
              </el-table-column>
            </el-table>
          </el-card>
        </el-tab-pane>

        <!-- ================= 调班 ================= -->
        <el-tab-pane label="调班申请" name="swaps">
          <div class="toolbar">
            <el-button type="primary" :icon="Plus" @click="openSwapForm">发起调班 / 替班</el-button>
            <el-button :icon="Refresh" @click="loadSwaps">刷新</el-button>
          </div>
          <el-card shadow="never">
            <el-table :data="mySwaps" v-loading="swapLoading" stripe>
              <el-table-column prop="swapTypeLabel" label="类型" width="80" />
              <el-table-column label="我的原班次" min-width="180">
                <template #default="{ row }">
                  {{ row.originDate }} · {{ row.originShiftName }}（{{ row.originPositionName }}）
                </template>
              </el-table-column>
              <el-table-column label="目标" min-width="160">
                <template #default="{ row }">
                  {{ row.targetPersonName || '-' }}<span v-if="row.targetShiftName"> · {{ row.targetShiftName }}</span>
                  <span v-if="row.targetDate" class="sub"> · {{ row.targetDate }}</span>
                </template>
              </el-table-column>
              <el-table-column label="校验" width="80" align="center">
                <template #default="{ row }">
                  <el-tag v-if="row.valid === true" type="success" size="small">通过</el-tag>
                  <el-tag v-else-if="row.valid === false" type="danger" size="small">未通过</el-tag>
                  <span v-else class="muted">-</span>
                </template>
              </el-table-column>
              <el-table-column label="状态" width="90" align="center">
                <template #default="{ row }">
                  <el-tag :type="swapTag(row.status)" size="small">{{ row.statusLabel }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="操作" width="120" fixed="right">
                <template #default="{ row }">
                  <el-button link type="primary" @click="showChecks(row)">校验项</el-button>
                  <el-button v-if="row.status === 'PENDING'" link type="warning" @click="cancelSwap(row)">取消</el-button>
                </template>
              </el-table-column>
            </el-table>
          </el-card>
        </el-tab-pane>

        <!-- ================= 通知 ================= -->
        <el-tab-pane name="notices">
          <template #label>
            <span>通知与确认</span>
            <span v-if="unreadCount > 0" class="badge">{{ unreadCount > 99 ? '99+' : unreadCount }}</span>
          </template>
          <div class="toolbar">
            <el-button :icon="Refresh" @click="loadNotices">刷新</el-button>
            <el-button v-if="unreadCount > 0" type="primary" plain @click="readAll">全部标为已读</el-button>
          </div>
          <div v-if="!myNotices.length" class="empty-wrap"><el-empty description="暂无通知" :image-size="70" /></div>
          <div v-else class="notice-list">
            <div v-for="n in myNotices" :key="n.id" class="notice-item" :class="{ unread: n.readFlag !== 1 }">
              <div class="notice-head">
                <el-tag size="small" effect="plain">{{ n.kindLabel || n.kind }}</el-tag>
                <span class="notice-title">{{ n.title }}</span>
                <span class="notice-time">{{ fmtTime(n.createdAt) }}</span>
              </div>
              <div class="notice-content">{{ n.content }}</div>
              <div class="notice-foot">
                <el-tag v-if="n.readFlag === 1" type="info" size="small">已读</el-tag>
                <template v-else>
                  <el-tag type="danger" size="small">未读</el-tag>
                  <el-button link type="primary" size="small" @click="readOne(n)">标为已读</el-button>
                </template>
              </div>
            </div>
          </div>
        </el-tab-pane>

        <!-- ================= 我的信息 ================= -->
        <el-tab-pane label="我的信息" name="info">
          <el-card shadow="never">
            <el-descriptions :column="2" border>
              <el-descriptions-item label="姓名">{{ profile.person?.name }}</el-descriptions-item>
              <el-descriptions-item label="工号">{{ profile.person?.staffNo || '-' }}</el-descriptions-item>
              <el-descriptions-item label="班组">{{ profile.person?.teamName || '-' }}</el-descriptions-item>
              <el-descriptions-item label="主岗位">{{ profile.person?.primaryPositionName || '-' }}</el-descriptions-item>
              <el-descriptions-item label="可任岗位">{{ (profile.person?.positionNames || []).join('、') || '-' }}</el-descriptions-item>
              <el-descriptions-item label="在职状态">{{ profile.person?.employmentStatusLabel }}</el-descriptions-item>
              <el-descriptions-item label="允许夜班">{{ profile.person?.allowNight === 1 ? '是' : '否' }}</el-descriptions-item>
              <el-descriptions-item label="偏好班次">{{ profile.person?.preferredShiftName || '-' }}</el-descriptions-item>
              <el-descriptions-item label="节假日可排">{{ profile.person?.holidayWork === 1 ? '是' : '否' }}</el-descriptions-item>
              <el-descriptions-item label="手机号">{{ profile.person?.phone || '-' }}</el-descriptions-item>
            </el-descriptions>
            <div class="section-title">资质证书</div>
            <el-table :data="profile.person?.quals || []" size="small" border empty-text="暂无资质证书">
              <el-table-column prop="qualificationName" label="资质类型" min-width="140" />
              <el-table-column prop="certNo" label="证书编号" min-width="130" />
              <el-table-column prop="validFrom" label="有效期起" width="110" />
              <el-table-column prop="validTo" label="有效期至" width="110" />
              <el-table-column label="状态" width="110">
                <template #default="{ row }">
                  <el-tag :type="row.expired ? 'danger' : (row.daysToExpire !== null && Number(row.daysToExpire) <= 30 ? 'warning' : 'success')" size="small">
                    {{ row.expired ? '已失效' : (row.daysToExpire !== null && Number(row.daysToExpire) <= 30 ? '即将到期' : '有效') }}
                  </el-tag>
                </template>
              </el-table-column>
            </el-table>
            <div class="section-title">生效工作休息规则</div>
            <el-descriptions :column="2" border>
              <el-descriptions-item label="每日最多班次">{{ profile.effectiveRule?.maxShiftsPerDay ?? '-' }}</el-descriptions-item>
              <el-descriptions-item label="每周最大工时">{{ profile.effectiveRule?.maxWeeklyHours ?? '-' }} 小时</el-descriptions-item>
              <el-descriptions-item label="每周最大工作天数">{{ profile.effectiveRule?.maxWeeklyDays ?? '-' }} 天</el-descriptions-item>
              <el-descriptions-item label="最大连续工作天数">{{ profile.effectiveRule?.maxContinuousDays ?? '-' }} 天</el-descriptions-item>
              <el-descriptions-item label="班次间最小休息">{{ profile.effectiveRule?.minRestHours ?? '-' }} 小时</el-descriptions-item>
              <el-descriptions-item label="夜班后强制休息">{{ profile.effectiveRule?.nightRest === 1 ? '是' : '否' }}</el-descriptions-item>
              <el-descriptions-item label="连续夜班上限">{{ profile.effectiveRule?.maxNightStreak ?? '-' }}</el-descriptions-item>
              <el-descriptions-item label="固定休息日">{{ profile.effectiveRule?.fixedRestWeekdaysLabel || '无' }}</el-descriptions-item>
            </el-descriptions>
          </el-card>
        </el-tab-pane>
      </el-tabs>

      <!-- ============ 请假申请 ============ -->
      <el-dialog v-model="leaveFormVisible" title="申请请假" width="520px" destroy-on-close>
        <el-form label-width="92px">
          <el-form-item label="请假类型">
            <el-select v-model="leaveForm.leaveType" style="width: 100%">
              <el-option v-for="o in labels.leaveTypes" :key="o.value" :label="o.label" :value="o.value" />
            </el-select>
          </el-form-item>
          <el-form-item label="开始日期" required>
            <el-date-picker v-model="leaveForm.startDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
          </el-form-item>
          <el-form-item label="结束日期" required>
            <el-date-picker v-model="leaveForm.endDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
          </el-form-item>
          <el-form-item label="时段（可选）">
            <div class="time-row">
              <el-time-picker v-model="leaveForm.startTime" value-format="HH:mm" format="HH:mm" placeholder="开始" clearable />
              <span class="muted">至</span>
              <el-time-picker v-model="leaveForm.endTime" value-format="HH:mm" format="HH:mm" placeholder="结束" clearable />
            </div>
          </el-form-item>
          <el-form-item label="请假原因">
            <el-input v-model="leaveForm.reason" type="textarea" :rows="2" maxlength="200" />
          </el-form-item>
        </el-form>
        <template #footer>
          <el-button @click="leaveFormVisible = false">取消</el-button>
          <el-button type="primary" :loading="saving" @click="submitLeave">提交申请</el-button>
        </template>
      </el-dialog>

      <!-- ============ 调班申请 ============ -->
      <el-dialog v-model="swapFormVisible" title="发起调班 / 替班" width="680px" destroy-on-close top="4vh">
        <el-form label-width="100px">
          <el-form-item label="调班类型">
            <el-radio-group v-model="swapForm.swapType" @change="swapPreview = null">
              <el-radio-button value="SWAP">互换</el-radio-button>
              <el-radio-button value="COVER">替班</el-radio-button>
              <el-radio-button value="ADJUST">单向调整</el-radio-button>
            </el-radio-group>
          </el-form-item>
          <el-row :gutter="12">
            <el-col :span="12">
              <el-form-item label="我的班次日期" required>
                <el-date-picker v-model="swapForm.originDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item label="我的班次" required>
                <el-select v-model="swapForm.originShiftId" style="width: 100%">
                  <el-option v-for="s in shiftOptions" :key="s.id" :label="`${s.name}（${s.timeLabel}）`" :value="s.id" />
                </el-select>
              </el-form-item>
            </el-col>
            <el-col :span="12" v-if="swapForm.swapType !== 'ADJUST'">
              <el-form-item label="目标同事" required>
                <el-select v-model="swapForm.targetPersonId" filterable style="width: 100%" placeholder="选择同事">
                  <el-option v-for="p in colleagues" :key="p.id" :label="`${p.name}（${p.teamName || '-'}）`" :value="p.id" />
                </el-select>
              </el-form-item>
            </el-col>
            <template v-if="swapForm.swapType === 'SWAP'">
              <el-col :span="12">
                <el-form-item label="对方班次日期" required>
                  <el-date-picker v-model="swapForm.targetDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
                </el-form-item>
              </el-col>
              <el-col :span="12">
                <el-form-item label="对方班次" required>
                  <el-select v-model="swapForm.targetShiftId" style="width: 100%">
                    <el-option v-for="s in shiftOptions" :key="s.id" :label="`${s.name}（${s.timeLabel}）`" :value="s.id" />
                  </el-select>
                </el-form-item>
              </el-col>
            </template>
            <el-col :span="12" v-if="swapForm.swapType === 'ADJUST'">
              <el-form-item label="调整为班次" required>
                <el-select v-model="swapForm.targetShiftId" style="width: 100%">
                  <el-option v-for="s in shiftOptions" :key="s.id" :label="`${s.name}（${s.timeLabel}）`" :value="s.id" />
                </el-select>
              </el-form-item>
            </el-col>
            <el-col :span="24">
              <el-form-item label="原因">
                <el-input v-model="swapForm.reason" maxlength="200" />
              </el-form-item>
            </el-col>
          </el-row>
        </el-form>
        <el-alert v-if="!colleagues.length" type="info" :closable="false" style="margin-bottom: 8px">
          <template #title>当前账号无法读取同事列表，暂不能选择目标同事；请联系排班管理员代提调班。</template>
        </el-alert>
        <template v-if="swapPreview">
          <el-divider content-position="left">校验结果：{{ swapPreview.valid ? '全部通过' : '存在未通过项' }}</el-divider>
          <div class="checks-grid">
            <div v-for="c in swapPreview.checks" :key="c.code" class="check-item" :class="{ fail: !c.pass }">
              <span class="check-mark">{{ c.pass ? '✓' : '✗' }}</span>
              <div>
                <div class="check-label">{{ c.label }}</div>
                <div v-if="c.message" class="check-msg">{{ c.message }}</div>
              </div>
            </div>
          </div>
        </template>
        <template #footer>
          <el-button @click="swapFormVisible = false">取消</el-button>
          <el-button :loading="previewing" @click="runSwapPreview">预览校验</el-button>
          <el-button type="primary" :loading="saving" :disabled="!swapPreview?.valid" @click="submitSwap">提交申请</el-button>
        </template>
      </el-dialog>

      <!-- ============ 校验明细 ============ -->
      <el-dialog v-model="checksVisible" title="调班校验明细" width="600px" destroy-on-close>
        <div v-if="checksTarget" class="checks-grid">
          <div v-for="c in checksTarget.checks" :key="c.code" class="check-item" :class="{ fail: !c.pass }">
            <span class="check-mark">{{ c.pass ? '✓' : '✗' }}</span>
            <div>
              <div class="check-label">{{ c.label }}</div>
              <div v-if="c.message" class="check-msg">{{ c.message }}</div>
            </div>
          </div>
        </div>
        <template #footer><el-button @click="checksVisible = false">关闭</el-button></template>
      </el-dialog>
    </template>

    <div v-else-if="loading" class="empty-wrap"><el-empty description="加载中…" :image-size="60" /></div>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { CircleCheck, Plus, Refresh } from '@element-plus/icons-vue'
import {
  selfProfile, selfSchedules, selfConfirm, selfLeaves, selfApplyLeave, selfCancelLeave,
  selfSwaps, selfPreviewSwap, selfCreateSwap, selfCancelSwap, selfNotices, selfReadNotice, selfReadAllNotices,
  getLabels, getMeta
} from '@/api/schedule'
import { useUserStore } from '@/store/user'

const route = useRoute()
const userStore = useUserStore()
const canSelfWrite = computed(() => userStore.hasPerm('schedule.self', 'write'))

const loading = ref(true)
const saving = ref(false)
const previewing = ref(false)
const confirming = ref(false)
const profile = ref(null)
const tab = ref('schedules')
const labels = reactive({ leaveTypes: [] })
const meta = reactive({ persons: [], shifts: [], positions: [] })

const now = new Date()
const month = ref(`${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`)
const myBoard = ref(null)
const myRow = computed(() => myBoard.value?.rows?.[0] || null)

const myLeaves = ref([])
const leaveLoading = ref(false)
const leaveFormVisible = ref(false)
const leaveForm = reactive({ leaveType: 'PERSONAL', startDate: '', endDate: '', startTime: '', endTime: '', reason: '' })

const mySwaps = ref([])
const swapLoading = ref(false)
const swapFormVisible = ref(false)
const swapPreview = ref(null)
const swapForm = reactive({ swapType: 'SWAP', originDate: '', originShiftId: null, targetPersonId: null, targetDate: '', targetShiftId: null, reason: '' })
const checksVisible = ref(false)
const checksTarget = ref(null)

const myNotices = ref([])
const unreadCount = ref(0)

const colleagues = computed(() => (meta.persons || []).filter((p) => p.employmentStatus === 'ACTIVE' && p.id !== profile.value?.person?.id))
const shiftOptions = computed(() => {
  const list = (myBoard.value?.shifts?.length ? myBoard.value.shifts : meta.shifts) || []
  return list.filter((s) => s.active !== 0)
})

function round1(v) {
  const n = Number(v)
  return Number.isFinite(n) ? Math.round(n * 10) / 10 : 0
}
function fmtTime(t) {
  return t ? String(t).replace('T', ' ').slice(0, 16) : '-'
}
function leaveTag(s) {
  return { PENDING: 'warning', APPROVED: 'success', REJECTED: 'danger', CANCELLED: 'info' }[s] || 'info'
}
function swapTag(s) {
  return { PENDING: 'warning', APPROVED: 'success', REJECTED: 'danger', CANCELLED: 'info' }[s] || 'info'
}
function shiftStyle(c) {
  const color = c.color || '#409eff'
  return { background: color + '1a', borderColor: color, color }
}

async function loadProfile() {
  profile.value = await selfProfile()
  unreadCount.value = profile.value?.unreadNotices || 0
  if (profile.value?.linked) {
    tab.value = route.query.tab || 'schedules'
  }
}

async function loadSchedules() {
  if (!profile.value?.linked) return
  const [y, m] = month.value.split('-').map(Number)
  myBoard.value = await selfSchedules({ year: y, month: m })
}

async function confirmDay(date) {
  if (!myBoard.value?.plan?.id) return
  const n = await selfConfirm({ planId: myBoard.value.plan.id, date })
  ElMessage.success(n > 0 ? '已确认' : '该日无需确认')
  await loadSchedules()
}

async function confirmAll() {
  if (!myBoard.value?.plan?.id) return
  confirming.value = true
  try {
    const n = await selfConfirm({ planId: myBoard.value.plan.id })
    ElMessage.success(n > 0 ? `已确认 ${n} 条排班` : '没有待确认的排班')
    await loadSchedules()
  } finally {
    confirming.value = false
  }
}

async function loadLeaves() {
  if (!profile.value?.linked) return
  leaveLoading.value = true
  try {
    myLeaves.value = await selfLeaves()
  } finally {
    leaveLoading.value = false
  }
}

async function submitLeave() {
  if (!leaveForm.startDate || !leaveForm.endDate) return ElMessage.warning('请选择请假起止日期')
  if ((leaveForm.startTime && !leaveForm.endTime) || (!leaveForm.startTime && leaveForm.endTime)) return ElMessage.warning('开始与结束时段需同时填写')
  saving.value = true
  try {
    await selfApplyLeave({
      leaveType: leaveForm.leaveType, startDate: leaveForm.startDate, endDate: leaveForm.endDate,
      startTime: leaveForm.startTime || undefined, endTime: leaveForm.endTime || undefined, reason: leaveForm.reason || undefined
    })
    ElMessage.success('请假申请已提交，等待审批')
    leaveFormVisible.value = false
    await loadLeaves()
    await loadProfile()
  } finally {
    saving.value = false
  }
}

async function cancelLeave(row) {
  await ElMessageBox.confirm('确定取消这条请假申请？', '取消确认', { type: 'warning' })
  await selfCancelLeave(row.id)
  ElMessage.success('已取消')
  await loadLeaves()
}

async function loadSwaps() {
  if (!profile.value?.linked) return
  swapLoading.value = true
  try {
    mySwaps.value = await selfSwaps()
  } finally {
    swapLoading.value = false
  }
}

function openSwapForm() {
  const today = new Date().toISOString().slice(0, 10)
  Object.assign(swapForm, { swapType: 'SWAP', originDate: today, originShiftId: null, targetPersonId: null, targetDate: today, targetShiftId: null, reason: '' })
  swapPreview.value = null
  swapFormVisible.value = true
}

function swapPayload() {
  const f = swapForm
  const p = { swapType: f.swapType, originDate: f.originDate, originShiftId: f.originShiftId, reason: f.reason || undefined }
  if (f.swapType !== 'ADJUST') p.targetPersonId = f.targetPersonId
  if (f.swapType === 'SWAP') {
    p.targetDate = f.targetDate
    p.targetShiftId = f.targetShiftId
  }
  if (f.swapType === 'ADJUST') p.targetShiftId = f.targetShiftId
  return p
}

async function runSwapPreview() {
  if (!swapForm.originDate || !swapForm.originShiftId) return ElMessage.warning('请选择我的班次日期与班次')
  if (swapForm.swapType !== 'ADJUST' && !swapForm.targetPersonId) return ElMessage.warning('请选择目标同事')
  if (swapForm.swapType === 'SWAP' && (!swapForm.targetDate || !swapForm.targetShiftId)) return ElMessage.warning('请填写对方班次日期与班次')
  if (swapForm.swapType === 'ADJUST' && !swapForm.targetShiftId) return ElMessage.warning('请选择调整为班次')
  previewing.value = true
  try {
    swapPreview.value = await selfPreviewSwap(swapPayload())
  } finally {
    previewing.value = false
  }
}

async function submitSwap() {
  saving.value = true
  try {
    await selfCreateSwap(swapPayload())
    ElMessage.success('调班申请已提交，等待审批')
    swapFormVisible.value = false
    await loadSwaps()
  } finally {
    saving.value = false
  }
}

async function cancelSwap(row) {
  await ElMessageBox.confirm('确定取消这条调班申请？', '取消确认', { type: 'warning' })
  await selfCancelSwap(row.id)
  ElMessage.success('已取消')
  await loadSwaps()
}

function showChecks(row) {
  checksTarget.value = row
  checksVisible.value = true
}

async function loadNotices() {
  if (!profile.value?.linked) return
  myNotices.value = await selfNotices()
  unreadCount.value = myNotices.value.filter((n) => n.readFlag !== 1).length
}

async function readOne(n) {
  await selfReadNotice(n.id)
  await loadNotices()
}
async function readAll() {
  await selfReadAllNotices()
  await loadNotices()
}

watch(tab, (t) => {
  if (!profile.value?.linked) return
  if (t === 'schedules') loadSchedules()
  else if (t === 'leaves') loadLeaves()
  else if (t === 'swaps') loadSwaps()
  else if (t === 'notices') loadNotices()
})

onMounted(async () => {
  try {
    const [lbl, m] = await Promise.all([getLabels().catch(() => ({})), getMeta().catch(() => ({}))])
    labels.leaveTypes = lbl?.leaveTypes || []
    meta.persons = m?.persons || []
    meta.shifts = m?.shifts || []
    meta.positions = m?.positions || []
    await loadProfile()
    if (profile.value?.linked) {
      await loadSchedules()
      if (tab.value !== 'schedules') loadTabInitial(tab.value)
    }
  } finally {
    loading.value = false
  }
})

function loadTabInitial(t) {
  if (t === 'leaves') loadLeaves()
  else if (t === 'swaps') loadSwaps()
  else if (t === 'notices') loadNotices()
}
</script>

<style scoped>
.self-page { max-width: 1180px; margin: 0 auto; }
.self-head { display: flex; flex-wrap: wrap; justify-content: space-between; align-items: center; gap: 8px; margin-bottom: 10px; }
.person-card :deep(.el-card__body) { padding: 14px 16px; }
.person-top { display: flex; flex-wrap: wrap; align-items: center; gap: 14px; }
.avatar { width: 46px; height: 46px; border-radius: 50%; background: linear-gradient(135deg, #409eff, #2b6cb0); color: #fff; display: flex; align-items: center; justify-content: center; font-size: 20px; font-weight: 600; flex: 0 0 auto; }
.who { flex: 1 1 200px; min-width: 160px; }
.who-name { font-size: 17px; font-weight: 600; display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.who-sub { color: #7a8599; font-size: 12px; margin-top: 3px; }
.rule-brief { flex: 1 1 280px; background: #f7f9fc; border-radius: 6px; padding: 8px 12px; font-size: 12px; }
.rb-title { font-weight: 600; color: #4b5565; margin-bottom: 2px; }
.rb-text { color: #4b5565; line-height: 1.6; }
.self-tabs { margin-top: 6px; }
.stat-inline { color: #4b5565; font-size: 13px; }
.stat-inline b { color: #1f2633; }
.my-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(150px, 1fr)); gap: 8px; }
.my-day { border: 1px solid #e7ecf4; border-radius: 8px; padding: 8px 10px; background: #fff; min-height: 108px; display: flex; flex-direction: column; }
.my-day.weekend { background: #f6faff; }
.my-day.holiday { background: #fff7f7; border-color: #f8dcdc; }
.my-day.rest { background: #fafbfd; }
.md-head { display: flex; justify-content: space-between; align-items: baseline; margin-bottom: 5px; }
.md-date { font-weight: 600; font-size: 14px; }
.md-week { color: #8a94a6; font-size: 11px; }
.md-shift { font-size: 13px; font-weight: 600; padding: 2px 6px; border-radius: 4px; border: 1px solid #409eff; display: inline-block; align-self: flex-start; }
.md-time { color: #7a8599; font-size: 11px; margin-top: 4px; }
.md-tags { display: flex; flex-wrap: wrap; align-items: center; gap: 4px; margin-top: auto; padding-top: 6px; }
.md-rest { flex: 1; display: flex; align-items: center; justify-content: center; color: #c3cbd8; font-size: 16px; }
.sub { color: #7a8599; font-size: 12px; }
.muted { color: #8a94a6; font-size: 12px; }
.conflict-note { color: #f56c6c; font-size: 12px; margin-top: 2px; }
.empty-wrap { padding: 30px 0; }
.notice-list { display: flex; flex-direction: column; gap: 8px; }
.notice-item { background: #fff; border: 1px solid #e7ecf4; border-radius: 8px; padding: 10px 12px; }
.notice-item.unread { border-left: 3px solid #409eff; }
.notice-head { display: flex; align-items: center; flex-wrap: wrap; gap: 8px; }
.notice-title { font-weight: 600; font-size: 14px; flex: 1 1 200px; }
.notice-time { color: #8a94a6; font-size: 12px; }
.notice-content { color: #4b5565; font-size: 13px; line-height: 1.7; margin: 6px 0; white-space: pre-wrap; }
.notice-foot { display: flex; align-items: center; gap: 8px; }
.badge { display: inline-block; min-width: 16px; height: 16px; line-height: 16px; padding: 0 4px; margin-left: 4px; background: #f56c6c; color: #fff; border-radius: 8px; font-size: 11px; text-align: center; }
.section-title { font-weight: 600; margin: 14px 0 6px; font-size: 14px; }
.time-row { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.checks-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 8px; }
.check-item { display: flex; gap: 8px; padding: 7px 10px; border: 1px solid #e4f0dc; background: #f6fbf3; border-radius: 6px; font-size: 12px; }
.check-item.fail { border-color: #fbd5d5; background: #fef4f4; }
.check-mark { font-weight: 700; color: #3d8b26; }
.check-item.fail .check-mark { color: #c45656; }
.check-label { font-weight: 600; color: #1f2633; }
.check-msg { color: #4b5565; margin-top: 2px; line-height: 1.5; word-break: break-all; }

@media (max-width: 768px) {
  .self-page { padding: 10px 10px 24px; }
  .self-page :deep(.page-title) { font-size: 16px; }
  .self-page :deep(.page-desc) { font-size: 12px; }
  .rule-brief { flex-basis: 100%; }
  .my-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 6px; }
  .my-day { min-height: 96px; padding: 6px 8px; }
  .self-tabs :deep(.el-tabs__item) { padding: 0 8px; font-size: 13px; }
  .checks-grid { grid-template-columns: 1fr; }
  .self-page :deep(.el-dialog) { width: 94vw !important; margin-top: 5vh !important; }
  .self-page :deep(.el-table) { font-size: 12px; }
  .toolbar .el-button { padding: 8px 10px; }
}
</style>
