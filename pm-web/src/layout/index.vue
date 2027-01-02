<template>
  <el-container class="layout">
    <el-aside width="236px" class="aside">
      <div class="brand">
        <div class="brand-logo">IFM</div>
        <div class="brand-text">
          <div class="brand-title">综合设施管理</div>
          <div class="brand-sub">Integrated Facility Management</div>
        </div>
      </div>

      <el-menu :default-active="activeMenu" :default-openeds="openeds" router class="menu" background-color="transparent">
        <el-menu-item index="/">
          <el-icon><HomeFilled /></el-icon>
          <span>总门户</span>
        </el-menu-item>

        <el-sub-menu v-if="anyCan(['maintenance.works', 'view'], ['maintenance.reports', 'view'], ['maintenance.items', 'view'])" index="maintenance">
          <template #title>
            <el-icon><Tools /></el-icon>
            <span>维保管理</span>
          </template>
          <el-menu-item v-if="can('maintenance.works', 'view')" index="/maintenance/dashboard">维保概览</el-menu-item>
          <el-menu-item v-if="can('maintenance.works', 'view')" index="/maintenance/matrix">年度维保计划</el-menu-item>
          <el-menu-item v-if="can('maintenance.works', 'view')" index="/maintenance/dispatch">月度维保计划</el-menu-item>
          <el-menu-item v-if="can('maintenance.items', 'view')" index="/maintenance/items">维保项目库</el-menu-item>
          <el-menu-item v-if="can('maintenance.reports', 'view')" index="/maintenance/reports">维保报告</el-menu-item>
        </el-sub-menu>

        <el-sub-menu v-if="can('training.plans', 'view')" index="training">
          <template #title>
            <el-icon><Reading /></el-icon>
            <span>培训管理</span>
          </template>
          <el-menu-item index="/training/plans">年度培训计划</el-menu-item>
        </el-sub-menu>

        <el-sub-menu
          v-if="anyCan(
            ['schedule.plans', 'view'], ['schedule.schedules', 'view'], ['schedule.teams', 'view'],
            ['schedule.positions', 'view'], ['schedule.shifts', 'view'], ['schedule.qualifications', 'view'],
            ['schedule.persons', 'view'], ['schedule.rules', 'view'], ['schedule.demands', 'view'],
            ['schedule.leaves', 'view'], ['schedule.swaps', 'view'], ['schedule.changes', 'view'],
            ['schedule.notices', 'view'], ['schedule.self', 'view']
          )"
          index="schedule"
        >
          <template #title>
            <el-icon><Calendar /></el-icon>
            <span>排班管理</span>
          </template>
          <el-menu-item v-if="can('schedule.plans', 'view')" index="/schedule/plans">排班计划与版本</el-menu-item>
          <el-menu-item v-if="can('schedule.schedules', 'view')" index="/schedule/board">排班表</el-menu-item>
          <el-menu-item v-if="can('schedule.leaves', 'view') || can('schedule.swaps', 'view') || can('schedule.changes', 'view') || can('schedule.notices', 'view')" index="/schedule/approvals">审批中心</el-menu-item>
          <el-menu-item v-if="can('schedule.rules', 'view')" index="/schedule/rules">工作休息规则</el-menu-item>
          <el-menu-item v-if="can('schedule.demands', 'view')" index="/schedule/demands">覆盖需求</el-menu-item>
          <el-menu-item v-if="can('schedule.persons', 'view')" index="/schedule/persons">排班人员</el-menu-item>
          <el-menu-item v-if="can('schedule.teams', 'view')" index="/schedule/teams">班组管理</el-menu-item>
          <el-menu-item v-if="can('schedule.positions', 'view')" index="/schedule/positions">岗位管理</el-menu-item>
          <el-menu-item v-if="can('schedule.shifts', 'view')" index="/schedule/shifts">班次模板</el-menu-item>
          <el-menu-item v-if="can('schedule.qualifications', 'view')" index="/schedule/quals">资质管理</el-menu-item>
          <el-menu-item v-if="can('schedule.self', 'view')" index="/schedule/self">员工自助</el-menu-item>
        </el-sub-menu>

        <el-sub-menu v-if="can('equipment.assets', 'view')" index="equipment">
          <template #title>
            <el-icon><Cpu /></el-icon>
            <span>设备台账</span>
          </template>
          <el-menu-item index="/equipment/assets">设备台账</el-menu-item>
        </el-sub-menu>

        <el-sub-menu v-if="can('contract.contracts', 'view') || can('supplier.suppliers', 'view')" index="contract">
          <template #title>
            <el-icon><Document /></el-icon>
            <span>合同管理</span>
          </template>
          <el-menu-item v-if="can('contract.contracts', 'view')" index="/contract/list">合同台账</el-menu-item>
          <el-menu-item v-if="can('supplier.suppliers', 'view')" index="/supplier/list">供应商管理</el-menu-item>
        </el-sub-menu>

        <el-sub-menu
          v-if="anyCan(['inspection.tasks', 'view'], ['inspection.plans', 'view'], ['inspection.records', 'view'], ['inspection.issues', 'view'], ['inspection.items', 'view'], ['inspection.templates', 'view'], ['inspection.reports', 'view'])"
          index="inspection"
        >
          <template #title>
            <el-icon><Aim /></el-icon>
            <span>点检管理</span>
          </template>
          <el-menu-item v-if="can('inspection.tasks', 'view')" index="/inspection/tasks">
            <span>点检任务</span>
            <span v-if="insBadge.todo" class="nav-badge" :class="{ alert: insBadge.timeout > 0 }"
                  :title="insBadge.timeout > 0 ? '其中超时 ' + insBadge.timeout + ' 条' : '我的待办'">
              {{ insBadge.todo > 99 ? '99+' : insBadge.todo }}
            </span>
          </el-menu-item>
          <el-menu-item v-if="can('inspection.plans', 'view')" index="/inspection/plans">点检计划</el-menu-item>
          <el-menu-item v-if="can('inspection.records', 'view')" index="/inspection/records">点检记录</el-menu-item>
          <el-menu-item v-if="can('inspection.issues', 'view')" index="/inspection/issues">
            <span>异常处理</span>
            <span v-if="insBadge.issue" class="nav-badge" title="未关闭异常单">
              {{ insBadge.issue > 99 ? '99+' : insBadge.issue }}
            </span>
          </el-menu-item>
          <el-menu-item v-if="can('inspection.items', 'view')" index="/inspection/items">点检项目库</el-menu-item>
          <el-menu-item v-if="can('inspection.templates', 'view')" index="/inspection/templates">点检模板</el-menu-item>
          <el-menu-item v-if="can('inspection.groups', 'view')" index="/inspection/groups">点检分组</el-menu-item>
          <el-menu-item v-if="can('inspection.reports', 'view')" index="/inspection/reports">点检报表</el-menu-item>
        </el-sub-menu>

        <el-sub-menu v-if="can('project.projects', 'view')" index="project">
          <template #title>
            <el-icon><OfficeBuilding /></el-icon>
            <span>工程施工</span>
          </template>
          <el-menu-item index="/project/list">工程台账</el-menu-item>
        </el-sub-menu>

        <el-sub-menu v-if="can('task.tasks', 'view')" index="task">
          <template #title>
            <el-icon><List /></el-icon>
            <span>任务管理</span>
          </template>
          <el-menu-item index="/task/list">任务台账</el-menu-item>
        </el-sub-menu>

        <el-sub-menu v-if="can('doc.files', 'view')" index="doc">
          <template #title>
            <el-icon><Files /></el-icon>
            <span>文件管理</span>
          </template>
          <el-menu-item index="/doc/list">文件库</el-menu-item>
        </el-sub-menu>

        <el-sub-menu
          v-if="anyCan(['inventory.stocks', 'view'], ['inventory.materials', 'view'], ['inventory.orders', 'view'], ['inventory.checks', 'view'], ['inventory.warehouses', 'view'])"
          index="inventory"
        >
          <template #title>
            <el-icon><Box /></el-icon>
            <span>仓库管理</span>
          </template>
          <el-menu-item v-if="can('inventory.stocks', 'view')" index="/inventory/dashboard">仓库概览</el-menu-item>
          <el-menu-item v-if="can('inventory.materials', 'view')" index="/inventory/material">物料档案</el-menu-item>
          <el-menu-item v-if="can('inventory.orders', 'view')" index="/inventory/order">出入库单</el-menu-item>
          <el-menu-item v-if="can('inventory.stocks', 'view')" index="/inventory/stock">库存台账</el-menu-item>
          <el-menu-item v-if="can('inventory.checks', 'view')" index="/inventory/check">盘点管理</el-menu-item>
          <el-menu-item v-if="can('inventory.warehouses', 'view')" index="/inventory/base">基础资料</el-menu-item>
        </el-sub-menu>

        <el-sub-menu
          v-if="anyCan(['energy.analysis', 'view'], ['energy.records', 'view'], ['energy.budgets', 'view'])"
          index="energy"
        >
          <template #title>
            <el-icon><TrendCharts /></el-icon>
            <span>能源管理</span>
          </template>
          <el-menu-item v-if="can('energy.analysis', 'view')" index="/energy/dashboard">能源看板</el-menu-item>
          <el-menu-item v-if="can('energy.records', 'view')" index="/energy/records">月度能耗</el-menu-item>
          <el-menu-item v-if="can('energy.budgets', 'view')" index="/energy/budgets">预算管理</el-menu-item>
        </el-sub-menu>

        <el-menu-item v-for="m in plannedModules" :key="m.code" :index="`/placeholder/${m.code}`">
          <el-icon><component :is="m.icon" /></el-icon>
          <span>{{ m.label }}</span>
          <el-tag size="small" class="planned-tag" type="info">规划中</el-tag>
        </el-menu-item>

        <el-sub-menu v-if="canSystem" index="system">
          <template #title>
            <el-icon><Setting /></el-icon>
            <span>系统管理</span>
          </template>
          <el-menu-item v-if="can('system.users', 'user')" index="/system/users">用户与权限</el-menu-item>
          <el-menu-item v-if="can('system.depts', 'user')" index="/system/depts">部门管理</el-menu-item>
          <el-menu-item v-if="can('system.roles', 'user')" index="/system/roles">角色与权限</el-menu-item>
          <el-menu-item v-if="can('system.auditLogs', 'audit')" index="/system/audit">审计日志</el-menu-item>
          <el-menu-item v-if="can('system.archives', 'archive')" index="/system/archives">版本归档</el-menu-item>
          <el-menu-item v-if="can('system.jobLogs', 'job')" index="/system/job-logs">任务日志</el-menu-item>
        </el-sub-menu>
      </el-menu>
    </el-aside>

    <el-container>
      <el-header class="header">
        <div class="crumb">{{ currentTitle }}</div>
        <div class="header-right">
          <span v-if="appVersion" class="header-meta" title="系统版本">版本 v{{ appVersion }}</span>
          <span class="header-meta clock">{{ clockText }}</span>
          <span class="user">{{ userStore.realName }}</span>
          <el-button link type="primary" @click="onLogout">退出登录</el-button>
        </div>
      </el-header>
      <el-main class="main">
        <router-view v-slot="{ Component }">
          <component :is="Component" />
        </router-view>
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup>
import { computed, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessageBox } from 'element-plus'
import { useUserStore } from '@/store/user'
import { insTodoCount } from '@/api/inspection'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

/** 点检菜单角标：我的待办 / 未关闭异常单（无点检权限不请求） */
const insBadge = reactive({ todo: 0, timeout: 0, issue: 0 })
async function loadInsBadge() {
  if (!userStore.hasPerm('inspection', 'view')) return
  try {
    const r = await insTodoCount()
    insBadge.todo = Number(r?.todo || 0)
    insBadge.timeout = Number(r?.timeout || 0)
    insBadge.issue = Number(r?.issue || 0)
  } catch (e) {
    /* 角标失败不打扰页面 */
  }
}
// 头部展示：后端版本号 + 当前日期时间（每秒刷新）
const appVersion = ref('')
const now = ref(new Date())
let clockTimer = null
const clockText = computed(() => {
  const d = now.value
  const p2 = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p2(d.getMonth() + 1)}-${p2(d.getDate())} ${p2(d.getHours())}:${p2(d.getMinutes())}:${p2(d.getSeconds())}`
})
async function loadVersion() {
  try {
    const resp = await fetch('/api/health', { cache: 'no-store' })
    if (resp.ok) {
      const d = await resp.json()
      appVersion.value = d?.version || ''
    }
  } catch (e) {
    /* 版本提示失败不打扰页面 */
  }
}
onMounted(() => {
  loadInsBadge()
  loadVersion()
  clockTimer = setInterval(() => { now.value = new Date() }, 1000)
})
onUnmounted(() => {
  if (clockTimer) clearInterval(clockTimer)
})
// 进入/离开点检相关页时顺手刷新，不用轮询
watch(() => route.path, (p, from) => {
  if (p.startsWith('/inspection') || (from || '').startsWith('/inspection')) loadInsBadge()
})

const plannedModules = []

const activeMenu = computed(() => route.path)
const currentTitle = computed(() => route.meta.title || '')

// 首次进入时展开命中的分组（作业详情等非菜单页也保持维保分组展开）
const openeds = route.path.startsWith('/system')
  ? ['system']
  : route.path.startsWith('/maintenance') ? ['maintenance']
    : route.path.startsWith('/training') ? ['training']
      : route.path.startsWith('/schedule') ? ['schedule']
        : route.path.startsWith('/contract') ? ['contract']
        : route.path.startsWith('/equipment') ? ['equipment']
          : route.path.startsWith('/inventory') ? ['inventory']
          : route.path.startsWith('/project') ? ['project']
          : route.path.startsWith('/task') ? ['task']
            : route.path.startsWith('/inspection') ? ['inspection']
              : route.path.startsWith('/energy') ? ['energy'] : []

const can = (module, action) => userStore.hasPerm(module, action)

/** 任一命中即可见：用来决定整个二级分组要不要显示 */
const anyCan = (...pairs) => pairs.some(([m, a]) => userStore.hasPerm(m, a))

/** 系统管理下六个页面一个都看不到时，整个二级菜单不显示 */
const canSystem = computed(() =>
  anyCan(
    ['system.users', 'user'],
    ['system.depts', 'user'],
    ['system.roles', 'user'],
    ['system.auditLogs', 'audit'],
    ['system.archives', 'archive'],
    ['system.jobLogs', 'job']
  )
)

async function onLogout() {
  await ElMessageBox.confirm('确定退出登录吗？', '提示', { type: 'warning' })
  await userStore.logout()
  router.push('/login')
}
</script>

<style scoped>
.layout {
  height: 100%;
}

.aside {
  background: #1f2733;
  color: #c8d1de;
  display: flex;
  flex-direction: column;
  overflow-y: auto;
}

.brand {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 18px 16px;
  border-bottom: 1px solid rgba(255, 255, 255, 0.08);
}

.brand-logo {
  width: 34px;
  height: 34px;
  flex: none;
  border-radius: 8px;
  background: linear-gradient(135deg, #409eff, #2b6cb0);
  color: #fff;
  font-weight: 700;
  font-size: 12px;
  letter-spacing: 0.3px;
  display: flex;
  align-items: center;
  justify-content: center;
}

.brand-title {
  color: #fff;
  font-size: 15px;
  font-weight: 600;
  letter-spacing: 0.5px;
}

.brand-sub {
  color: #7d8b9e;
  font-size: 10px;
  line-height: 1.4;
  white-space: nowrap;
  letter-spacing: 0.2px;
}

.menu {
  border-right: none;
  padding: 8px 6px 24px;
}

.menu :deep(.el-menu-item),
.menu :deep(.el-sub-menu__title) {
  color: #c8d1de;
  height: 42px;
  border-radius: 6px;
  margin: 2px 4px;
}

.menu :deep(.el-menu-item:hover),
.menu :deep(.el-sub-menu__title:hover) {
  background: rgba(255, 255, 255, 0.06);
  color: #fff;
}

.menu :deep(.el-menu-item.is-active) {
  background: rgba(64, 158, 255, 0.18);
  color: #6cb6ff;
}

.menu :deep(.el-sub-menu .el-menu-item) {
  min-width: auto;
  padding-left: 44px !important;
}

.planned-tag {
  margin-left: auto;
  transform: scale(0.82);
}

/* 菜单待办角标：默认灰蓝，有超时转红 */
.nav-badge {
  margin-left: auto;
  min-width: 18px;
  height: 18px;
  padding: 0 5px;
  border-radius: 9px;
  background: rgba(255, 255, 255, 0.12);
  color: #c8d1de;
  font-size: 11px;
  line-height: 18px;
  text-align: center;
}
.nav-badge.alert {
  background: #f56c6c;
  color: #fff;
}

.header {
  height: 56px;
  background: #fff;
  border-bottom: 1px solid #ebeef5;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 20px;
}

.crumb {
  font-size: 15px;
  font-weight: 600;
}

.header-right {
  display: flex;
  align-items: center;
  gap: 14px;
}

.header-right .header-meta {
  color: #909399;
  font-size: 12px;
  white-space: nowrap;
}

.header-right .clock {
  font-variant-numeric: tabular-nums;
}

.user {
  color: #4a5568;
}

.main {
  padding: 0;
  background: #f4f6f9;
  overflow-y: auto;
}
</style>
