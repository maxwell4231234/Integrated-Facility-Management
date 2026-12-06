<template>
  <div class="page">
    <div class="hero">
      <div>
        <h2>{{ greeting }}，{{ userStore.realName }}</h2>
        <p>{{ today }} · {{ year }} 年度维保执行情况一览</p>
      </div>
      <div class="hero-actions">
        <el-button v-if="canWrite" type="primary" @click="$router.push('/maintenance/matrix')">
          管理年度排程
        </el-button>
        <el-button @click="$router.push('/maintenance/dispatch')">本月维保计划</el-button>
      </div>
    </div>

    <el-row :gutter="14" class="stat-row">
      <el-col :span="4" v-for="s in stats" :key="s.key">
        <div class="stat-card clickable" @click="goto(s.path)">
          <div class="label">{{ s.label }}</div>
          <div class="value" :style="{ color: s.color }">{{ s.value }}</div>
        </div>
      </el-col>
    </el-row>

    <div class="section-title">业务模块</div>
    <el-row :gutter="14">
      <el-col :span="8" v-for="m in modules" :key="m.code">
        <div class="module-card" :class="{ disabled: !m.enabled }" @click="openModule(m)">
          <div class="module-icon" :style="{ background: m.color }">
            <el-icon :size="22"><component :is="m.icon" /></el-icon>
          </div>
          <div class="module-body">
            <div class="module-name">
              {{ m.label }}
              <el-tag v-if="!m.enabled" size="small" type="info">规划中</el-tag>
            </div>
            <div class="module-desc">{{ m.desc }}</div>
          </div>
          <el-icon class="arrow"><ArrowRight /></el-icon>
        </div>
      </el-col>
    </el-row>

    <div class="section-title">近 7 天到期 / 已逾期</div>
    <el-card shadow="never">
      <el-table :data="todos" size="small" empty-text="近期没有到期作业">
        <el-table-column prop="planDate" label="计划日期" width="120" />
        <el-table-column prop="itemName" label="维保项目" min-width="220" />
        <el-table-column prop="systemLabel" label="所属系统" width="130" />
        <el-table-column prop="seqLabel" label="批次" width="80" />
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag size="small" :type="row.overdue ? 'danger' : 'warning'">
              {{ row.overdue ? '已逾期' : row.statusLabel }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="90">
          <template #default="{ row }">
            <el-button link type="primary" @click="$router.push(`/maintenance/works/${row.id}`)">去处理</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>
    <div class="section-title">工程预警（逾期 / 长期未上报）</div>
    <el-card shadow="never">
      <el-table :data="prjWarn" size="small" empty-text="工程进度正常，没有逾期或长期未上报的项目">
        <el-table-column prop="projectNo" label="工程编号" width="120" />
        <el-table-column prop="name" label="工程名称" min-width="200" />
        <el-table-column label="计划完工" width="110">
          <template #default="{ row }">{{ row.planEndDate || '未定' }}</template>
        </el-table-column>
        <el-table-column label="进度" width="80" align="center">
          <template #default="{ row }">{{ row.progress }}%</template>
        </el-table-column>
        <el-table-column label="预警" min-width="230">
          <template #default="{ row }">
            <el-tag v-if="row.overdue" size="small" type="danger" effect="plain">
              逾期 {{ row.overdueDays }} 天
            </el-tag>
            <el-tag v-if="row.stale" size="small" type="warning" effect="plain" style="margin-left: 6px">
              {{ row.daysSinceReport }} 天未上报
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="90">
          <template #default>
            <el-button link type="primary" @click="$router.push('/project/list')">去处理</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>
    <div class="section-title">工程任务预警（逾期 / 近 7 天到期）</div>
    <el-card shadow="never">
      <el-table :data="taskWarn" size="small" empty-text="没有逾期或即将到期的工程任务">
        <el-table-column prop="taskNo" label="任务编号" width="120" />
        <el-table-column prop="name" label="任务名称" min-width="180" />
        <el-table-column prop="ownerName" label="责任人" width="90" />
        <el-table-column label="计划结束" width="110">
          <template #default="{ row }">{{ row.planEnd || '未定' }}</template>
        </el-table-column>
        <el-table-column label="状态" width="90" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.overdue ? 'danger' : 'warning'">
              {{ row.overdue ? '已逾期' : '即将到期' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="90">
          <template #default>
            <el-button link type="primary" @click="$router.push('/task/list')">去处理</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useUserStore } from '@/store/user'
import { dashboard } from '@/api/maintenance'
import { dashboard as prjDashboard } from '@/api/project'
import { taskExpiring } from '@/api/task'

const router = useRouter()
const userStore = useUserStore()

const year = new Date().getFullYear()
const data = ref({})
const todos = ref([])
const prjWarn = ref([])
const taskWarn = ref([])

const greeting = computed(() => {
  const h = new Date().getHours()
  if (h < 6) return '凌晨好'
  if (h < 12) return '上午好'
  if (h < 14) return '中午好'
  if (h < 18) return '下午好'
  return '晚上好'
})

const today = computed(() => {
  const d = new Date()
  const week = ['日', '一', '二', '三', '四', '五', '六'][d.getDay()]
  return `${d.getFullYear()}年${d.getMonth() + 1}月${d.getDate()}日 星期${week}`
})

const canWrite = computed(() => userStore.hasPerm('maintenance', 'write'))
const canDelete = computed(() => userStore.hasPerm('maintenance', 'delete'))

const stats = computed(() => [
  { key: 'total', label: '全年作业', value: num(data.value.total), color: '#303133', path: '/maintenance/matrix' },
  { key: 'done', label: '已完成', value: num(data.value.done), color: '#67c23a', path: '/maintenance/dispatch' },
  { key: 'delayed', label: '延期', value: num(data.value.delayed), color: '#e6a23c', path: '/maintenance/dispatch' },
  { key: 'overdue', label: '已逾期', value: num(data.value.overdue), color: '#f56c6c', path: '/maintenance/dispatch' },
  { key: 'items', label: '在用项目', value: num(data.value.itemActive), color: '#409eff', path: '/maintenance/items' },
  { key: 'contract', label: '合同将到期', value: num(data.value.itemExpiring), color: '#909399', path: '/maintenance/items' }
])

const modules = [
  {
    code: 'maintenance',
    label: '维保管理',
    desc: '项目库 → 排程推算 → 年度计划 → 月度计划 → 现场登记',
    icon: 'Tools',
    color: 'linear-gradient(135deg,#409eff,#2b6cb0)',
    enabled: true,
    path: '/maintenance/dashboard'
  },
  {
    code: 'training',
    label: '培训管理',
    desc: '年度培训计划台账 + 12 个月排期矩阵（点格改色）',
    icon: 'Reading',
    color: 'linear-gradient(135deg,#67c23a,#3d8b26)',
    enabled: true,
    path: '/training/plans'
  },
  {
    code: 'schedule',
    label: '排班管理',
    desc: '岗位班次约束排班 → 手工换班 → 版本对比回滚 → 排班表导出',
    icon: 'Calendar',
    color: 'linear-gradient(135deg,#e6a23c,#b8761f)',
    enabled: true,
    path: '/schedule/month'
  },
  {
    code: 'contract',
    label: '合同管理',
    desc: '合同台账 → 到期提醒 → 维保项目关联 → 扫描件与归档',
    icon: 'Document',
    color: 'linear-gradient(135deg,#8e9aaf,#5f6b7a)',
    enabled: true,
    path: '/contract/list'
  },
  {
    code: 'equipment',
    label: '设备台账',
    desc: '位置/分类树 → 一物一码建档 → 技术参数 → 维保履历 → 状态与调拨',
    icon: 'Cpu',
    color: 'linear-gradient(135deg,#20a0ff,#1253a4)',
    enabled: true,
    path: '/equipment/assets'
  },
  {
    code: 'project',
    label: '工程施工',
    desc: '工程台账 → 进度上报与版本归档 → 施工资料完整性 → 逾期提醒',
    icon: 'OfficeBuilding',
    color: 'linear-gradient(135deg,#7c8fa6,#4a5a6b)',
    enabled: true,
    path: '/project/list'
  },
  {
    code: 'doc',
    label: '作业文件',
    desc: '文件台账 → 多版本追溯 → 发布归档 → 作废留档 → 在线预览',
    icon: 'Files',
    color: 'linear-gradient(135deg,#5b8c85,#3c645f)',
    enabled: true,
    path: '/doc/list'
  },
  {
    code: 'inventory',
    label: '仓库管理',
    desc: '库房货位 → 物料档案 → 出入库 → 库存台账 → 盘点与预警',
    icon: 'Box',
    color: 'linear-gradient(135deg,#f39c12,#c8771f)',
    enabled: true,
    path: '/inventory/dashboard'
  },
  {
    code: 'task',
    label: '工程任务',
    desc: '运维重要任务台账 → 进度上报 → 交付物 → 逾期提醒',
    icon: 'List',
    color: 'linear-gradient(135deg,#8b5cf6,#5b21b6)',
    enabled: true,
    path: '/task/list'
  }
]

const num = (v) => Number(v || 0)

function goto(path) {
  router.push(path)
}

function openModule(m) {
  if (!m.enabled) return
  router.push(m.path)
}

onMounted(async () => {
  try {
    data.value = (await dashboard(year)) || {}
    todos.value = (data.value.dueSoon || []).slice(0, 6)
  } catch (e) {
    /* ignore */
  }
  try {
    const pd = await prjDashboard()
    const merged = new Map()
    for (const v of [...(pd.overdueList || []), ...(pd.staleList || [])]) {
      merged.set(v.id, v)
    }
    prjWarn.value = [...merged.values()].slice(0, 6)
  } catch (e) {
    /* 没有工程权限时静默跳过 */
  }
  try {
    taskWarn.value = (await taskExpiring(7)) || []
  } catch (e) {
    /* 没有任务权限时静默跳过 */
  }
})
</script>

<style scoped>
.hero {
  display: flex;
  align-items: center;
  justify-content: space-between;
  background: linear-gradient(120deg, #1d4ed8, #12325c);
  color: #fff;
  border-radius: 10px;
  padding: 20px 24px;
}

.hero h2 {
  margin: 0 0 6px;
  font-size: 20px;
}

.hero p {
  margin: 0;
  color: #b9cbe6;
  font-size: 13px;
}

.hero-actions {
  display: flex;
  gap: 8px;
}

.stat-row {
  margin-top: 14px;
}

.stat-card {
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 8px;
  padding: 14px 16px;
  margin-bottom: 14px;
}

.stat-card.clickable {
  cursor: pointer;
  transition: all 0.18s;
}

.stat-card.clickable:hover {
  border-color: #409eff;
  box-shadow: 0 4px 14px rgba(64, 158, 255, 0.12);
}

.stat-card .label {
  color: #909399;
  font-size: 12px;
}

.stat-card .value {
  font-size: 24px;
  font-weight: 600;
  margin-top: 4px;
}

.section-title {
  font-size: 15px;
  font-weight: 600;
  margin: 22px 0 12px;
}

.module-card {
  display: flex;
  align-items: center;
  gap: 14px;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 8px;
  padding: 16px;
  margin-bottom: 14px;
  cursor: pointer;
  transition: all 0.18s;
}

.module-card:hover {
  border-color: #409eff;
  box-shadow: 0 4px 14px rgba(64, 158, 255, 0.12);
}

.module-card.disabled {
  cursor: not-allowed;
  opacity: 0.72;
}

.module-card.disabled:hover {
  border-color: #ebeef5;
  box-shadow: none;
}

.module-icon {
  width: 42px;
  height: 42px;
  border-radius: 10px;
  color: #fff;
  display: flex;
  align-items: center;
  justify-content: center;
}

.module-body {
  flex: 1;
}

.module-name {
  font-size: 15px;
  font-weight: 600;
  display: flex;
  align-items: center;
  gap: 8px;
}

.module-desc {
  color: #8a95a5;
  font-size: 12px;
  margin-top: 4px;
}

.arrow {
  color: #c0c4cc;
}
</style>
