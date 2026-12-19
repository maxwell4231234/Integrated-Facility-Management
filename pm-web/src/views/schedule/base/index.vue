<template>
  <div class="page">
    <div class="head">
      <div class="sub">
        岗位决定「谁在这个池子里」和「按什么节奏休息」；<b>每天要几个人由「班次 × 星期」的需求表决定</b>
      </div>
      <el-button :icon="Back" @click="$router.push('/schedule/month')">返回月度排班</el-button>
    </div>

    <el-card shadow="never">
      <el-tabs v-model="tab">
        <!-- ------------------------------------------------ 岗位 -->
        <el-tab-pane label="岗位" name="post">
          <div class="tab-bar">
            <span class="tab-tip">需求人数在岗位弹窗里按「班次 × 周一~周日」逐个填；请假与缺口由月度排班页处理</span>
            <el-button v-if="canPostWrite" type="primary" :icon="Plus" @click="openPost()">新增岗位</el-button>
          </div>
          <el-table :data="posts" v-loading="loadingPost" size="small" empty-text="还没有岗位，先新增一个">
            <el-table-column prop="name" label="岗位" width="110" />
            <el-table-column prop="staffCount" label="在职" width="58" />
            <el-table-column prop="requiredCount" label="编制" width="58" />
            <el-table-column label="休息规则" width="96">
              <template #default="{ row }">
                <el-tag size="small" type="warning">{{ row.ruleLabel }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="周一~周日需求" min-width="230">
              <template #default="{ row }">
                <span class="demand-line">
                  <i v-for="(c, i) in row.demandByWeekday" :key="i" :class="{ zero: !c }">{{ c }}</i>
                </span>
              </template>
            </el-table-column>
            <el-table-column label="本月需求/可出勤" width="130">
              <template #default="{ row }">
                <span class="num">{{ row.monthNeedPersonDays }}</span>
                <span class="muted"> / {{ row.monthCapacityPersonDays }} 人天</span>
              </template>
            </el-table-column>
            <el-table-column label="人手" width="96">
              <template #default="{ row }">
                <el-tag v-if="row.balancePersonDays < 0" size="small" type="danger">
                  缺 {{ -row.balancePersonDays }} 人天
                </el-tag>
                <el-tag v-else size="small" type="success">够</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="参与排班" width="88">
              <template #default="{ row }">
                <el-tag size="small" :type="row.schedulable === 1 ? 'success' : 'info'">
                  {{ row.schedulableLabel }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="状态" width="66">
              <template #default="{ row }">
                <el-tag size="small" :type="row.active === 1 ? 'success' : 'info'">
                  {{ row.active === 1 ? '启用' : '停用' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="104" fixed="right">
              <template #default="{ row }">
                <el-button v-if="canPostWrite" link type="primary" @click="openPost(row)">编辑</el-button>
                <el-button v-if="canPostDelete" link type="danger" @click="removePost(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <!-- ------------------------------------------------ 人员 -->
        <el-tab-pane label="人员" name="staff">
          <div class="tab-bar">
            <div class="filters">
              <el-select v-model="staffQuery.postId" placeholder="全部岗位" clearable style="width: 140px" @change="loadStaff">
                <el-option v-for="p in posts" :key="p.id" :label="p.name" :value="p.id" />
              </el-select>
              <el-input v-model="staffQuery.keyword" placeholder="姓名 / 电话" clearable style="width: 160px" @keyup.enter="loadStaff" @clear="loadStaff" />
              <el-select v-model="staffQuery.active" placeholder="全部状态" clearable style="width: 110px" @change="loadStaff">
                <el-option label="在职" :value="1" />
                <el-option label="停用" :value="0" />
              </el-select>
              <el-button :icon="Search" @click="loadStaff">查询</el-button>
            </div>
            <el-button v-if="canStaffWrite" type="primary" :icon="Plus" @click="openStaff()">新增人员</el-button>
          </div>
          <el-table :data="staffs" v-loading="loadingStaff" size="small" empty-text="还没有人员">
            <el-table-column prop="name" label="姓名" width="96" />
            <el-table-column prop="postName" label="岗位" width="110" />
            <el-table-column prop="phone" label="电话" width="118" />
            <el-table-column prop="skills" label="技能 / 证书" min-width="150" show-overflow-tooltip />
            <el-table-column prop="availableTime" label="可排时间" min-width="110" show-overflow-tooltip />
            <el-table-column label="请假" width="86">
              <template #default="{ row }">
                <el-tooltip v-if="row.leaveDates" :content="row.leaveDates" placement="top">
                  <el-tag size="small" type="warning">{{ row.leaveCount }} 天</el-tag>
                </el-tooltip>
                <span v-else class="muted">-</span>
              </template>
            </el-table-column>
            <el-table-column prop="sortNo" label="排序" width="62" />
            <el-table-column label="状态" width="72">
              <template #default="{ row }">
                <el-tag size="small" :type="row.active === 1 ? 'success' : 'info'">
                  {{ row.active === 1 ? '在职' : '停用' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="104" fixed="right">
              <template #default="{ row }">
                <el-button v-if="canStaffWrite" link type="primary" @click="openStaff(row)">编辑</el-button>
                <el-button v-if="canStaffDelete" link type="danger" @click="removeStaff(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <!-- ------------------------------------------------ 班次 -->
        <el-tab-pane label="班次" name="shift">
          <div class="tab-bar">
            <span class="tab-tip">班次只定义时间段与颜色；「需要几人」在岗位的需求表里按天单独配</span>
            <el-button v-if="canShiftWrite" type="primary" :icon="Plus" @click="openShift()">新增班次</el-button>
          </div>
          <el-table :data="shifts" v-loading="loadingShift" size="small" empty-text="还没有班次">
            <el-table-column label="班次" min-width="120">
              <template #default="{ row }">
                <i class="dot" :style="{ background: row.color }" />{{ row.name }}
              </template>
            </el-table-column>
            <el-table-column prop="shortName" label="简称" width="66" />
            <el-table-column prop="timeLabel" label="时间段" width="150" />
            <el-table-column label="跨天" width="66">
              <template #default="{ row }">{{ row.crossDay === 1 ? '是' : '否' }}</template>
            </el-table-column>
            <el-table-column label="默认人数" width="86">
              <template #default="{ row }">{{ row.requiredCount }}</template>
            </el-table-column>
            <el-table-column prop="sortNo" label="排序" width="66" />
            <el-table-column label="状态" width="72">
              <template #default="{ row }">
                <el-tag size="small" :type="row.active === 1 ? 'success' : 'info'">
                  {{ row.active === 1 ? '启用' : '停用' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="remark" label="备注" min-width="140" show-overflow-tooltip />
            <el-table-column label="操作" width="104" fixed="right">
              <template #default="{ row }">
                <el-button v-if="canShiftWrite" link type="primary" @click="openShift(row)">编辑</el-button>
                <el-button v-if="canShiftDelete" link type="danger" @click="removeShift(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <!-- ------------------------------------------------ 岗位表单 -->
    <el-dialog v-model="postVisible" :title="postForm.id ? '编辑岗位' : '新增岗位'" width="760px" top="6vh">
      <el-form :model="postForm" label-width="96px">
        <el-row :gutter="12">
          <el-col :span="10">
            <el-form-item label="岗位名称" required>
              <el-input v-model="postForm.name" maxlength="64" placeholder="如 维修岗 / 运行岗" />
            </el-form-item>
          </el-col>
          <el-col :span="7">
            <el-form-item label="编制人数">
              <el-input-number v-model="postForm.requiredCount" :min="1" :max="99" controls-position="right" />
            </el-form-item>
          </el-col>
          <el-col :span="7">
            <el-form-item label="参与排班">
              <el-switch v-model="postForm.schedulable" :active-value="1" :inactive-value="0" />
            </el-form-item>
          </el-col>
        </el-row>

        <el-form-item label="休息规则">
          <el-radio-group v-model="postForm.ruleType" @change="onRuleChange">
            <el-radio v-for="r in RULE_OPTIONS" :key="r.value" :value="r.value">{{ r.label }}</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="规则参数">
          <template v-if="postForm.ruleType === 'MONTH_REST'">
            <span class="param-text">每人每月休</span>
            <el-input-number v-model="postForm.monthRest" :min="0" :max="31" controls-position="right" class="narrow" />
            <span class="param-text">天（如月休四天填 4）</span>
          </template>
          <template v-else-if="postForm.ruleType === 'CYCLE'">
            <span class="param-text">上</span>
            <el-input-number v-model="postForm.cycleWork" :min="1" :max="31" controls-position="right" class="narrow" />
            <span class="param-text">天休</span>
            <el-input-number v-model="postForm.cycleRest" :min="1" :max="31" controls-position="right" class="narrow" />
            <span class="param-text">天（如上一休一填 1 / 1，上二休一填 2 / 1）</span>
          </template>
          <template v-else>
            <el-checkbox-group v-model="restWeekdayList">
              <el-checkbox v-for="w in WEEK_OPTIONS" :key="w.value" :value="w.value">{{ w.label }}</el-checkbox>
            </el-checkbox-group>
          </template>
        </el-form-item>

        <el-divider content-position="left">
          <span class="divider-title">需求人数（每个班次每天的用人数）</span>
        </el-divider>

        <table class="demand-table">
          <thead>
            <tr>
              <th class="col-shift">班次</th>
              <th v-for="w in WEEK_OPTIONS" :key="w.value">{{ w.short }}</th>
              <th class="col-total">合计</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="row in demandRows" :key="row.shiftId" :class="{ 'row-off': row.active === 0 }">
              <td class="col-shift">
                <i class="dot" :style="{ background: row.color }" />{{ row.shiftName }}
                <el-tag v-if="row.active === 0" size="small" type="info">停用</el-tag>
              </td>
              <td v-for="(c, i) in row.counts" :key="i">
                <el-input-number v-model="row.counts[i]" :min="0" :max="99" :controls="false" size="small" class="cell-num" />
              </td>
              <td class="col-total">{{ row.counts.reduce((a, b) => a + (b || 0), 0) }}</td>
            </tr>
            <tr v-if="!demandRows.length">
              <td :colspan="9" class="empty-row">还没有班次，请先到「班次」页签新增</td>
            </tr>
          </tbody>
        </table>

        <div class="capacity-line">
          本月（{{ currentYear }} 年 {{ currentMonth }} 月）需求
          <b>{{ formPreview.need }}</b> 人天 ·
          按编制 {{ postForm.requiredCount }} 人 × 可出勤 {{ formPreview.workDays }} 天 =
          <b>{{ formPreview.capacity }}</b> 人天
          <el-tag v-if="formPreview.balance < 0" size="small" type="danger" effect="plain">
            缺 {{ -formPreview.balance }} 人天，排班会有缺口
          </el-tag>
          <el-tag v-else-if="formPreview.balance > 0" size="small" type="info" effect="plain">
            富余 {{ formPreview.balance }} 人天
          </el-tag>
          <el-tag v-else size="small" type="success" effect="plain">刚好够</el-tag>
        </div>

        <el-form-item label="排序" class="mt8">
          <el-input-number v-model="postForm.sortNo" :min="0" :max="999" controls-position="right" class="narrow" />
          <span class="hint">同时决定排班表里岗位的先后顺序</span>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="postForm.remark" type="textarea" :rows="2" maxlength="500" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="postVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="savePost">保存</el-button>
      </template>
    </el-dialog>

    <!-- ------------------------------------------------ 人员表单 -->
    <el-dialog v-model="staffVisible" :title="staffForm.id ? '编辑人员' : '新增人员'" width="520px">
      <el-form :model="staffForm" label-width="94px">
        <el-form-item label="姓名" required>
          <el-input v-model="staffForm.name" maxlength="64" />
        </el-form-item>
        <el-form-item label="所属岗位" required>
          <el-select v-model="staffForm.postId" placeholder="请选择岗位" style="width: 100%">
            <el-option v-for="p in posts" :key="p.id" :label="p.name" :value="p.id" />
          </el-select>
          <div class="hint-block">调岗将同步当前月及以后月份的排班岗位；历史月份排班保持不变</div>
        </el-form-item>
        <el-form-item label="电话">
          <el-input v-model="staffForm.phone" maxlength="32" />
        </el-form-item>
        <el-form-item label="技能证书">
          <el-input v-model="staffForm.skills" maxlength="200" placeholder="如 制冷证 / 电工进网许可" />
        </el-form-item>
        <el-form-item label="可排时间">
          <el-input v-model="staffForm.availableTime" maxlength="200" placeholder="如 仅白班 / 周一至周五" />
        </el-form-item>
        <el-form-item label="请假日期">
          <el-date-picker
            v-model="leaveList"
            type="dates"
            value-format="YYYY-MM-DD"
            placeholder="点选需要请假的日子（可多选）"
            style="width: 100%"
          />
          <div class="hint-block">
            已选 {{ leaveList.length }} 天。请假当天不排班，可在月度排班里点「待替岗」安排别人顶班
          </div>
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="staffForm.sortNo" :min="0" :max="999" />
        </el-form-item>
        <el-form-item label="状态">
          <el-switch v-model="staffForm.active" :active-value="1" :inactive-value="0" active-text="在职" inactive-text="停用" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="staffVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveStaff">保存</el-button>
      </template>
    </el-dialog>

    <!-- ------------------------------------------------ 班次表单 -->
    <el-dialog v-model="shiftVisible" :title="shiftForm.id ? '编辑班次' : '新增班次'" width="500px">
      <el-form :model="shiftForm" label-width="94px">
        <el-form-item label="班次名称" required>
          <el-input v-model="shiftForm.name" maxlength="32" placeholder="如 白班 / 夜班" />
        </el-form-item>
        <el-form-item label="格内简称">
          <el-input v-model="shiftForm.shortName" maxlength="8" placeholder="不填取名称首字" />
        </el-form-item>
        <el-form-item label="时间段">
          <el-time-select v-model="shiftForm.startTime" start="00:00" end="23:30" step="00:30" placeholder="开始" style="width: 120px" />
          <span class="dash">-</span>
          <el-time-select v-model="shiftForm.endTime" start="00:00" end="23:30" step="00:30" placeholder="结束" style="width: 120px" />
        </el-form-item>
        <el-form-item label="跨天">
          <el-switch v-model="shiftForm.crossDay" :active-value="1" :inactive-value="0" />
          <span class="hint">20:00-08:00 这类跨零点班</span>
        </el-form-item>
        <el-form-item label="默认人数">
          <el-input-number v-model="shiftForm.requiredCount" :min="1" :max="99" />
          <span class="hint">新建岗位时用它预填需求表</span>
        </el-form-item>
        <el-form-item label="颜色">
          <div class="color-row">
            <span
              v-for="c in colors"
              :key="c"
              class="color-dot"
              :class="{ active: shiftForm.color === c }"
              :style="{ background: c }"
              @click="shiftForm.color = c"
            />
          </div>
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="shiftForm.sortNo" :min="0" :max="999" />
        </el-form-item>
        <el-form-item label="状态">
          <el-switch v-model="shiftForm.active" :active-value="1" :inactive-value="0" active-text="启用" inactive-text="停用" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="shiftVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveShift">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Back, Plus, Search } from '@element-plus/icons-vue'
import { useUserStore } from '@/store/user'
import {
  labels as fetchLabels, meta, postCreate, postDelete, postList, postUpdate,
  shiftCreate, shiftDelete, shiftList, shiftUpdate,
  staffCreate, staffDelete, staffList, staffUpdate
} from '@/api/schedule'

const userStore = useUserStore()
// 与后端各子模块注解对齐：岗位/人员/班次分别校验 write/delete 权限
const canPostWrite = computed(() => userStore.hasPerm('schedule.posts', 'write'))
const canPostDelete = computed(() => userStore.hasPerm('schedule.posts', 'delete'))
const canStaffWrite = computed(() => userStore.hasPerm('schedule.staffs', 'write'))
const canStaffDelete = computed(() => userStore.hasPerm('schedule.staffs', 'delete'))
const canShiftWrite = computed(() => userStore.hasPerm('schedule.shifts', 'write'))
const canShiftDelete = computed(() => userStore.hasPerm('schedule.shifts', 'delete'))

/** 只读/无权限用户看到提示（按钮已隐藏，这里兜底直接调用的情况） */
const NO_PERM_TIP = '当前账号没有该操作的维护权限'
/** 统一确认框：取消返回 false，不把 cancel rejection 抛到控制台 */
async function confirmAction(message, title, opts = {}) {
  try {
    await ElMessageBox.confirm(message, title, opts)
    return true
  } catch (e) {
    return false
  }
}

const tab = ref('post')
const saving = ref(false)
const posts = ref([])
const staffs = ref([])
const shifts = ref([])
const colors = ref(['#409eff', '#67c23a', '#e6a23c', '#f56c6c', '#909399', '#8e6ee6'])

const loadingPost = ref(false)
const loadingStaff = ref(false)
const loadingShift = ref(false)

const staffQuery = reactive({ postId: null, keyword: '', active: null })

// 字典由后端 /schedule/meta/labels 提供，下面只是接口不可用时的兜底
const WEEK_OPTIONS = ref([
  { value: 1, label: '周一', short: '一' },
  { value: 2, label: '周二', short: '二' },
  { value: 3, label: '周三', short: '三' },
  { value: 4, label: '周四', short: '四' },
  { value: 5, label: '周五', short: '五' },
  { value: 6, label: '周六', short: '六' },
  { value: 7, label: '周日', short: '日' }
])
const RULE_OPTIONS = ref([
  { value: 'MONTH_REST', label: '月休 N 天' },
  { value: 'CYCLE', label: '上 X 休 Y 轮转' },
  { value: 'WEEKEND', label: '固定星期休' }
])
const now = new Date()
const currentYear = now.getFullYear()
const currentMonth = now.getMonth() + 1

// ---------------- 岗位 ----------------
const postVisible = ref(false)
const demandRows = ref([])
const restWeekdayList = ref([6, 7])
const postForm = reactive({
  id: null, name: '', requiredCount: 5, schedulable: 1, sortNo: 0, active: 1, remark: '',
  ruleType: 'MONTH_REST', cycleWork: 2, cycleRest: 1, monthRest: 4, restWeekdays: '6,7'
})

const previewWorkDays = computed(() => {
  const dayCount = new Date(currentYear, currentMonth, 0).getDate()
  const rest = previewRestDays.value
  return Math.max(0, dayCount - rest)
})
const previewRestDays = computed(() => {
  const dayCount = new Date(currentYear, currentMonth, 0).getDate()
  if (postForm.ruleType === 'CYCLE') {
    const w = Math.max(1, postForm.cycleWork || 1)
    const r = Math.max(0, postForm.cycleRest || 0)
    return Math.round((dayCount * r) / (w + r))
  }
  if (postForm.ruleType === 'WEEKEND') {
    let n = 0
    for (let d = 1; d <= dayCount; d++) {
      const wd = new Date(currentYear, currentMonth - 1, d).getDay()
      const iso = wd === 0 ? 7 : wd
      if (restWeekdayList.value.includes(iso)) n++
    }
    return n
  }
  return Math.min(dayCount, Math.max(0, postForm.monthRest || 0))
})
const formPreview = computed(() => {
  // 本月需求 = Σ 每天 Σ 班次人数
  let need = 0
  const dayCount = new Date(currentYear, currentMonth, 0).getDate()
  for (let d = 1; d <= dayCount; d++) {
    const wd = new Date(currentYear, currentMonth - 1, d).getDay()
    const iso = wd === 0 ? 7 : wd
    for (const row of demandRows.value) {
      if (row.active === 0) continue
      need += Number(row.counts[iso - 1] || 0)
    }
  }
  const workDays = previewWorkDays.value
  const capacity = Math.max(0, (postForm.requiredCount || 0) * workDays)
  return { need, capacity, workDays, balance: capacity - need }
})

async function loadPosts() {
  loadingPost.value = true
  try {
    posts.value = await postList()
  } catch (e) {
    /* 拦截器已提示 */
  } finally {
    loadingPost.value = false
  }
}

function onRuleChange() {
  // 切规则时保留参数，只重算预览
}

function openPost(row) {
  Object.assign(postForm, {
    id: row?.id || null,
    name: row?.name || '',
    requiredCount: row?.requiredCount ?? 5,
    schedulable: row?.schedulable ?? 1,
    sortNo: row?.sortNo ?? 0,
    active: row?.active ?? 1,
    remark: row?.remark || '',
    ruleType: row?.ruleType || 'MONTH_REST',
    cycleWork: row?.cycleWork ?? 2,
    cycleRest: row?.cycleRest ?? 1,
    monthRest: row?.monthRest ?? 4,
    restWeekdays: row?.restWeekdays || '6,7'
  })
  restWeekdayList.value = (row?.restWeekdays || '6,7').split(',').map(Number).filter((x) => x >= 1 && x <= 7)

  // 需求表：全部班次都回显一行（含停用班次已保存的需求），避免保存时把停用班次需求清掉
  const existRows = new Map((row?.demands || []).map((d) => [String(d.shiftId), d.counts]))
  demandRows.value = shifts.value.map((s) => {
    const saved = existRows.get(String(s.id))
    return {
      shiftId: s.id,
      shiftName: s.name,
      color: s.color,
      active: s.active ?? 1,
      counts: saved ? [...saved] : Array(7).fill(s.active === 0 ? 0 : (s.requiredCount || 1))
    }
  })
  postVisible.value = true
}

async function savePost() {
  if (!canPostWrite.value) {
    ElMessage.warning(NO_PERM_TIP)
    return
  }
  if (!postForm.name.trim()) {
    ElMessage.warning('请填写岗位名称')
    return
  }
  const demands = []
  for (const row of demandRows.value) {
    row.counts.forEach((c, i) => {
      demands.push({ shiftId: row.shiftId, weekday: i + 1, requiredCount: Number(c || 0) })
    })
  }
  const payload = {
    ...postForm,
    restWeekdays: restWeekdayList.value.join(','),
    demands
  }
  saving.value = true
  try {
    if (postForm.id) await postUpdate(postForm.id, payload)
    else await postCreate(payload)
    postVisible.value = false
    ElMessage.success('已保存')
    await loadPosts()
  } catch (e) {
    /* 拦截器已提示 */
  } finally {
    saving.value = false
  }
}

async function removePost(row) {
  if (!canPostDelete.value) {
    ElMessage.warning(NO_PERM_TIP)
    return
  }
  const okGo = await confirmAction(`确定删除岗位「${row.name}」吗？岗位下还有人员时不允许删除。`, '删除岗位', { type: 'warning' })
  if (!okGo) return
  try {
    await postDelete(row.id)
    ElMessage.success('已删除')
    await loadPosts()
  } catch (e) { /* 拦截器已提示 */ }
}

// ---------------- 人员 ----------------
const staffVisible = ref(false)
const leaveList = ref([])
const staffForm = reactive({
  id: null, name: '', postId: null, phone: '', skills: '',
  availableTime: '', sortNo: 0, active: 1, remark: ''
})

async function loadStaff() {
  loadingStaff.value = true
  try {
    staffs.value = await staffList({
      postId: staffQuery.postId || undefined,
      keyword: staffQuery.keyword || undefined,
      active: staffQuery.active === null || staffQuery.active === '' ? undefined : staffQuery.active
    })
  } catch (e) {
    /* 拦截器已提示 */
  } finally {
    loadingStaff.value = false
  }
}

function openStaff(row) {
  Object.assign(staffForm, {
    id: row?.id || null,
    name: row?.name || '',
    postId: row?.postId || null,
    phone: row?.phone || '',
    skills: row?.skills || '',
    availableTime: row?.availableTime || '',
    sortNo: row?.sortNo ?? 0,
    active: row?.active ?? 1,
    remark: row?.remark || ''
  })
  leaveList.value = (row?.leaveDates || '').split(',').map((s) => s.trim()).filter(Boolean)
  staffVisible.value = true
}

async function saveStaff() {
  if (!canStaffWrite.value) {
    ElMessage.warning(NO_PERM_TIP)
    return
  }
  if (!staffForm.name.trim()) {
    ElMessage.warning('请填写姓名')
    return
  }
  if (!staffForm.postId) {
    ElMessage.warning('请选择所属岗位')
    return
  }
  saving.value = true
  try {
    const payload = { ...staffForm, leaveDates: leaveList.value.join(',') }
    if (staffForm.id) await staffUpdate(staffForm.id, payload)
    else await staffCreate(payload)
    staffVisible.value = false
    ElMessage.success('已保存')
    await loadStaff()
    await loadPosts()
  } catch (e) {
    /* 拦截器已提示 */
  } finally {
    saving.value = false
  }
}

async function removeStaff(row) {
  if (!canStaffDelete.value) {
    ElMessage.warning(NO_PERM_TIP)
    return
  }
  const okGo = await confirmAction(`确定删除人员「${row.name}」吗？若当前月及以后仍有排班，需先替换/清空排班后才能删除。`, '删除人员', { type: 'warning' })
  if (!okGo) return
  try {
    await staffDelete(row.id)
    ElMessage.success('已删除')
    await loadStaff()
    await loadPosts()
  } catch (e) { /* 拦截器已提示 */ }
}

// ---------------- 班次 ----------------
const shiftVisible = ref(false)
const shiftForm = reactive({
  id: null, name: '', shortName: '', startTime: '08:00', endTime: '17:00',
  crossDay: 0, color: '#409eff', requiredCount: 1, sortNo: 0, active: 1, remark: ''
})

async function loadShifts() {
  loadingShift.value = true
  try {
    shifts.value = await shiftList()
  } catch (e) {
    /* 拦截器已提示 */
  } finally {
    loadingShift.value = false
  }
}

function openShift(row) {
  Object.assign(shiftForm, {
    id: row?.id || null,
    name: row?.name || '',
    shortName: row?.shortName || '',
    startTime: row?.startTime || '08:00',
    endTime: row?.endTime || '17:00',
    crossDay: row?.crossDay ?? 0,
    color: row?.color || '#409eff',
    requiredCount: row?.requiredCount ?? 1,
    sortNo: row?.sortNo ?? 0,
    active: row?.active ?? 1,
    remark: row?.remark || ''
  })
  shiftVisible.value = true
}

async function saveShift() {
  if (!canShiftWrite.value) {
    ElMessage.warning(NO_PERM_TIP)
    return
  }
  if (!shiftForm.name.trim()) {
    ElMessage.warning('请填写班次名称')
    return
  }
  saving.value = true
  try {
    if (shiftForm.id) await shiftUpdate(shiftForm.id, shiftForm)
    else await shiftCreate(shiftForm)
    shiftVisible.value = false
    ElMessage.success('已保存')
    await loadShifts()
  } catch (e) {
    /* 拦截器已提示 */
  } finally {
    saving.value = false
  }
}

async function removeShift(row) {
  if (!canShiftDelete.value) {
    ElMessage.warning(NO_PERM_TIP)
    return
  }
  const okGo = await confirmAction(`确定删除班次「${row.name}」吗？已被排班使用的班次不允许删除。`, '删除班次', { type: 'warning' })
  if (!okGo) return
  try {
    await shiftDelete(row.id)
    ElMessage.success('已删除')
    await loadShifts()
  } catch (e) { /* 拦截器已提示 */ }
}

// ---------------- 初始化 ----------------
async function loadMetaColors() {
  try {
    const data = await meta()
    if (data.colors?.length) colors.value = data.colors
  } catch (e) {
    /* ignore */
  }
}

/** 休息规则/星期中文全部走后端字典，前端不再硬编码 */
async function loadLabels() {
  try {
    const data = await fetchLabels()
    if (data.ruleTypes?.length) RULE_OPTIONS.value = data.ruleTypes
    if (data.weekdays?.length) {
      WEEK_OPTIONS.value = data.weekdays.map((w) => ({
        value: Number(w.value), label: w.label, short: w.label.replace(/^周/, '')
      }))
    }
  } catch (e) {
    /* 字典取不到就用本地兜底 */
  }
}

onMounted(async () => {
  await Promise.all([loadMetaColors(), loadLabels(), loadShifts()])
  await Promise.all([loadPosts(), loadStaff()])
})
</script>

<style scoped>
.page {
  padding: 16px 18px 28px;
}

.head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 12px;
}

.sub {
  color: #909399;
  font-size: 12px;
  line-height: 18px;
}

.sub b {
  color: #606266;
}

.tab-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
  gap: 10px;
}

.tab-tip {
  color: #909399;
  font-size: 12px;
}

.filters {
  display: flex;
  gap: 8px;
  align-items: center;
}

.muted {
  color: #c0c4cc;
}

.num {
  color: #303133;
  font-weight: 600;
}

.dot {
  display: inline-block;
  width: 8px;
  height: 8px;
  border-radius: 50%;
  margin-right: 5px;
  vertical-align: middle;
}

.demand-line {
  display: inline-flex;
  gap: 4px;
}

.demand-line i {
  width: 22px;
  height: 20px;
  line-height: 20px;
  text-align: center;
  border-radius: 4px;
  background: #ecf5ff;
  color: #409eff;
  font-style: normal;
  font-size: 12px;
}

.demand-line i.zero {
  background: #f5f7fa;
  color: #c0c4cc;
}

.hint {
  color: #a8abb2;
  font-size: 12px;
  margin-left: 8px;
}

.hint-block {
  color: #a8abb2;
  font-size: 12px;
  line-height: 18px;
}

.dash {
  margin: 0 6px;
  color: #909399;
}

.narrow {
  width: 96px !important;
  margin: 0 8px;
}

.param-text {
  color: #606266;
  font-size: 13px;
}

.divider-title {
  font-size: 13px;
  color: #303133;
  font-weight: 600;
}

.demand-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 12px;
  margin-bottom: 10px;
}

.demand-table th,
.demand-table td {
  border: 1px solid #ebeef5;
  padding: 4px 6px;
  text-align: center;
}

.demand-table thead th {
  background: #f7f9fc;
  color: #606266;
  font-weight: 500;
  height: 30px;
}

.demand-table tr.row-off td {
  opacity: 0.55;
}

.demand-table .col-shift {
  width: 132px;
  text-align: left;
}

.demand-table .col-total {
  width: 60px;
  color: #409eff;
  font-weight: 600;
}

.demand-table .cell-num {
  width: 52px;
}

.demand-table :deep(.cell-num .el-input__inner) {
  text-align: center;
}

.empty-row {
  color: #a8abb2;
  height: 44px;
}

.capacity-line {
  background: #f7f9fc;
  border-radius: 6px;
  padding: 8px 12px;
  font-size: 12px;
  color: #606266;
}

.capacity-line b {
  color: #303133;
}

.mt8 {
  margin-top: 14px;
}

.color-row {
  display: flex;
  gap: 8px;
}

.color-dot {
  width: 22px;
  height: 22px;
  border-radius: 5px;
  cursor: pointer;
  border: 2px solid transparent;
}

.color-dot.active {
  border-color: #303133;
}
</style>
