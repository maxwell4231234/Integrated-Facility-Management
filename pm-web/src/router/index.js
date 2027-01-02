import { createRouter, createWebHistory } from 'vue-router'
import { useUserStore } from '@/store/user'

const routes = [
  {
    path: '/login',
    name: 'login',
    component: () => import('@/views/login/index.vue'),
    meta: { public: true, title: '登录' }
  },
  {
    path: '/',
    component: () => import('@/layout/index.vue'),
    children: [
      { path: '', name: 'portal', component: () => import('@/views/portal/index.vue'), meta: { title: '总门户' } },
      {
        path: 'maintenance/dashboard',
        name: 'maintenance-dashboard',
        component: () => import('@/views/maintenance/dashboard/index.vue'),
        meta: { title: '维保概览', module: 'maintenance', action: 'view' }
      },
      {
        path: 'maintenance/matrix',
        name: 'maintenance-matrix',
        component: () => import('@/views/maintenance/matrix/index.vue'),
        meta: { title: '年度维保计划', module: 'maintenance', action: 'view' }
      },
      {
        path: 'maintenance/dispatch',
        name: 'maintenance-dispatch',
        component: () => import('@/views/maintenance/dispatch/index.vue'),
        meta: { title: '月度维保计划', module: 'maintenance', action: 'view' }
      },
      {
        path: 'maintenance/items',
        name: 'maintenance-items',
        component: () => import('@/views/maintenance/items/index.vue'),
        meta: { title: '维保项目库', module: 'maintenance', action: 'view' }
      },
      {
        path: 'maintenance/works/:id',
        name: 'maintenance-work-detail',
        component: () => import('@/views/maintenance/work/index.vue'),
        meta: { title: '作业详情', module: 'maintenance', action: 'view' }
      },
      {
        path: 'maintenance/reports',
        name: 'maintenance-reports',
        component: () => import('@/views/maintenance/report/index.vue'),
        meta: { title: '维保报告', module: 'maintenance', action: 'view' }
      },
      {
        path: 'maintenance/reports/templates',
        name: 'maintenance-report-templates',
        component: () => import('@/views/maintenance/report/TemplateManager.vue'),
        meta: { title: '报告模板配置', module: 'maintenance', action: 'template' }
      },
      {
        path: 'maintenance/reports/new',
        name: 'maintenance-report-new',
        component: () => import('@/views/maintenance/report/ReportEditor.vue'),
        meta: { title: '新建维保报告', module: 'maintenance', action: 'view' }
      },
      {
        path: 'maintenance/reports/:id',
        name: 'maintenance-report-edit',
        component: () => import('@/views/maintenance/report/ReportEditor.vue'),
        meta: { title: '维保报告', module: 'maintenance', action: 'view' }
      },
      {
        path: 'equipment/assets',
        name: 'equipment-assets',
        component: () => import('@/views/equipment/assets/index.vue'),
        meta: { title: '设备台账', module: 'equipment', action: 'view' }
      },
      {
        path: 'training/plans',
        name: 'training-plans',
        component: () => import('@/views/training/plan/index.vue'),
        meta: { title: '年度培训计划', module: 'training', action: 'view' }
      },
      {
        path: 'contract/list',
        name: 'contract-list',
        component: () => import('@/views/contract/index.vue'),
        meta: { title: '合同台账', module: 'contract', action: 'view' }
      },
      {
        path: 'supplier/list',
        name: 'supplier-list',
        component: () => import('@/views/supplier/index.vue'),
        meta: { title: '供应商管理', module: 'supplier', action: 'view' }
      },
      {
        path: 'inspection/tasks',
        name: 'inspection-tasks',
        component: () => import('@/views/inspection/tasks.vue'),
        meta: { title: '点检任务', module: 'inspection', action: 'view' }
      },
      {
        path: 'inspection/plans',
        name: 'inspection-plans',
        component: () => import('@/views/inspection/plans.vue'),
        meta: { title: '点检计划', module: 'inspection', action: 'view' }
      },
      {
        path: 'inspection/records',
        name: 'inspection-records',
        component: () => import('@/views/inspection/records.vue'),
        meta: { title: '点检记录', module: 'inspection', action: 'view' }
      },
      {
        path: 'inspection/issues',
        name: 'inspection-issues',
        component: () => import('@/views/inspection/issues.vue'),
        meta: { title: '异常处理', module: 'inspection', action: 'view' }
      },
      {
        path: 'inspection/items',
        name: 'inspection-items',
        component: () => import('@/views/inspection/items.vue'),
        meta: { title: '点检项目库', module: 'inspection', action: 'view' }
      },
      {
        path: 'inspection/templates',
        name: 'inspection-templates',
        component: () => import('@/views/inspection/templates.vue'),
        meta: { title: '点检模板', module: 'inspection', action: 'view' }
      },
      {
        path: 'inspection/template-editor',
        name: 'inspection-template-editor',
        component: () => import('@/views/inspection/template-editor.vue'),
        meta: { title: '模板编排', module: 'inspection', action: 'view' }
      },
      {
        path: 'inspection/groups',
        name: 'inspection-groups',
        component: () => import('@/views/inspection/groups.vue'),
        meta: { title: '点检分组', module: 'inspection', action: 'view' }
      },
      {
        path: 'inspection/reports',
        name: 'inspection-reports',
        component: () => import('@/views/inspection/reports.vue'),
        meta: { title: '点检报表', module: 'inspection.reports', action: 'view' }
      },
      {
        path: 'project/list',
        name: 'project-list',
        component: () => import('@/views/project/index.vue'),
        meta: { title: '工程台账', module: 'project', action: 'view' }
      },
      {
        path: 'task/list',
        name: 'task-list',
        component: () => import('@/views/task/index.vue'),
        meta: { title: '任务管理', module: 'task', action: 'view' }
      },
      {
        path: 'doc/list',
        name: 'doc-list',
        component: () => import('@/views/doc/index.vue'),
        meta: { title: '文件管理', module: 'doc', action: 'view' }
      },
      {
        path: 'schedule/plans',
        name: 'schedule-plans',
        component: () => import('@/views/schedule/plans/index.vue'),
        meta: { title: '排班计划与版本', module: 'schedule.plans', action: 'view' }
      },
      {
        path: 'schedule/board',
        name: 'schedule-board',
        component: () => import('@/views/schedule/board/index.vue'),
        meta: { title: '排班表', module: 'schedule.schedules', action: 'view' }
      },
      {
        path: 'schedule/teams',
        name: 'schedule-teams',
        component: () => import('@/views/schedule/teams/index.vue'),
        meta: { title: '班组管理', module: 'schedule.teams', action: 'view' }
      },
      {
        path: 'schedule/positions',
        name: 'schedule-positions',
        component: () => import('@/views/schedule/positions/index.vue'),
        meta: { title: '岗位管理', module: 'schedule.positions', action: 'view' }
      },
      {
        path: 'schedule/shifts',
        name: 'schedule-shifts',
        component: () => import('@/views/schedule/shifts/index.vue'),
        meta: { title: '班次模板', module: 'schedule.shifts', action: 'view' }
      },
      {
        path: 'schedule/quals',
        name: 'schedule-quals',
        component: () => import('@/views/schedule/quals/index.vue'),
        meta: { title: '资质管理', module: 'schedule.qualifications', action: 'view' }
      },
      {
        path: 'schedule/persons',
        name: 'schedule-persons',
        component: () => import('@/views/schedule/persons/index.vue'),
        meta: { title: '排班人员', module: 'schedule.persons', action: 'view' }
      },
      {
        path: 'schedule/rules',
        name: 'schedule-rules',
        component: () => import('@/views/schedule/rules/index.vue'),
        meta: { title: '工作休息规则', module: 'schedule.rules', action: 'view' }
      },
      {
        path: 'schedule/demands',
        name: 'schedule-demands',
        component: () => import('@/views/schedule/demands/index.vue'),
        meta: { title: '覆盖需求', module: 'schedule.demands', action: 'view' }
      },
      {
        path: 'schedule/approvals',
        name: 'schedule-approvals',
        component: () => import('@/views/schedule/approvals/index.vue'),
        meta: { title: '审批中心', module: 'schedule.leaves', action: 'view' }
      },
      {
        path: 'schedule/self',
        name: 'schedule-self',
        component: () => import('@/views/schedule/self/index.vue'),
        meta: { title: '员工自助', module: 'schedule.self', action: 'view' }
      },
      {
        path: 'inventory/dashboard',
        name: 'inventory-dashboard',
        component: () => import('@/views/inventory/dashboard/index.vue'),
        meta: { title: '仓库概览', module: 'inventory', action: 'view' }
      },
      {
        path: 'inventory/material',
        name: 'inventory-material',
        component: () => import('@/views/inventory/material/index.vue'),
        meta: { title: '物料档案', module: 'inventory', action: 'view' }
      },
      {
        path: 'inventory/order',
        name: 'inventory-order',
        component: () => import('@/views/inventory/order/index.vue'),
        meta: { title: '出入库单', module: 'inventory', action: 'view' }
      },
      {
        path: 'inventory/stock',
        name: 'inventory-stock',
        component: () => import('@/views/inventory/stock/index.vue'),
        meta: { title: '库存台账', module: 'inventory', action: 'view' }
      },
      {
        path: 'inventory/check',
        name: 'inventory-check',
        component: () => import('@/views/inventory/check/index.vue'),
        meta: { title: '盘点管理', module: 'inventory', action: 'view' }
      },
      {
        path: 'inventory/base',
        name: 'inventory-base',
        component: () => import('@/views/inventory/base/index.vue'),
        meta: { title: '仓库基础资料', module: 'inventory', action: 'view' }
      },
      {
        path: 'energy/dashboard',
        name: 'energy-dashboard',
        component: () => import('@/views/energy/dashboard.vue'),
        meta: { title: '能源看板', module: 'energy.analysis', action: 'view' }
      },
      {
        path: 'energy/records',
        name: 'energy-records',
        component: () => import('@/views/energy/records.vue'),
        meta: { title: '月度能耗', module: 'energy.records', action: 'view' }
      },
      {
        path: 'energy/budgets',
        name: 'energy-budgets',
        component: () => import('@/views/energy/budgets.vue'),
        meta: { title: '预算管理', module: 'energy.budgets', action: 'view' }
      },
      {
        path: 'system/users',
        name: 'users',
        component: () => import('@/views/system/user/index.vue'),
        meta: { title: '用户与权限', module: 'system', action: 'user' }
      },
      {
        path: 'system/depts',
        name: 'depts',
        component: () => import('@/views/system/dept/index.vue'),
        meta: { title: '部门管理', module: 'system', action: 'user' }
      },
      {
        path: 'system/roles',
        name: 'roles',
        component: () => import('@/views/system/role/index.vue'),
        meta: { title: '角色与权限', module: 'system', action: 'user' }
      },
      {
        path: 'system/audit',
        name: 'audit',
        component: () => import('@/views/system/audit/index.vue'),
        meta: { title: '审计日志', module: 'system', action: 'audit' }
      },
      {
        path: 'system/archives',
        name: 'archives',
        component: () => import('@/views/system/archive/index.vue'),
        meta: { title: '版本归档', module: 'system', action: 'archive' }
      },
      {
        path: 'system/job-logs',
        name: 'job-logs',
        component: () => import('@/views/system/job-log/index.vue'),
        meta: { title: '任务日志', module: 'system', action: 'job' }
      },
      { path: 'placeholder/:module', name: 'placeholder', component: () => import('@/views/placeholder/index.vue') }
    ]
  },
  { path: '/:pathMatch(.*)*', redirect: '/' }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

router.beforeEach(async (to) => {
  const userStore = useUserStore()
  if (to.meta.public) {
    return true
  }
  if (!userStore.token) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  if (!userStore.profile) {
    try {
      await userStore.loadMe()
    } catch (e) {
      return { path: '/login' }
    }
  }
  if (to.meta.module && to.meta.action && !userStore.hasPerm(to.meta.module, to.meta.action)) {
    return { path: '/' }
  }
  document.title = to.meta.title ? `${to.meta.title} - 综合设施管理` : '综合设施管理'
  return true
})

export default router
