<template>
  <div class="page" v-loading="loading">
    <div class="page-head">
      <div class="head-left">
        <h2>维保概览</h2>
        <span class="sub">一条作业 = 一次排程，年度计划、月度计划、登记同源</span>
      </div>
      <div class="head-right">
        <el-select v-model="year" style="width: 110px" @change="load">
          <el-option v-for="y in years" :key="y" :label="`${y} 年`" :value="y" />
        </el-select>
        <el-button :icon="Refresh" @click="load">刷新</el-button>
      </div>
    </div>

    <div class="stat-row">
      <div class="stat-card">
        <div class="stat-label">全年计划作业</div>
        <div class="stat-value">{{ data.total || 0 }}<span class="unit">次</span></div>
        <div class="stat-foot">覆盖 {{ data.itemActive || 0 }} 个在用项目</div>
      </div>
      <div class="stat-card ok">
        <div class="stat-label">已完成</div>
        <div class="stat-value">{{ data.done || 0 }}<span class="unit">次</span></div>
        <div class="stat-foot">完成率 {{ data.rateLabel || '-' }}</div>
      </div>
      <div class="stat-card warn">
        <div class="stat-label">延期</div>
        <div class="stat-value">{{ data.delayed || 0 }}<span class="unit">次</span></div>
        <div class="stat-foot">需责任人跟进</div>
      </div>
      <div class="stat-card danger">
        <div class="stat-label">已逾期未完成</div>
        <div class="stat-value">{{ data.overdue || 0 }}<span class="unit">次</span></div>
        <div class="stat-foot">计划日已过</div>
      </div>
      <div class="stat-card plain">
        <div class="stat-label">委外项目</div>
        <div class="stat-value">{{ data.itemOutsource || 0 }}<span class="unit">个</span></div>
        <div class="stat-foot">合同 90 天内到期 {{ data.itemExpiring || 0 }} 个</div>
      </div>
    </div>

    <div class="grid-2">
      <el-card shadow="never" class="panel">
        <template #header>
          <div class="panel-head">
            <span>逐月完成情况</span>
            <span class="panel-sub">灰色为计划，蓝色为已完成</span>
          </div>
        </template>
        <div class="month-bars">
          <div v-for="m in data.months || []" :key="m.month" class="month-item">
            <div class="bar-wrap">
              <div class="bar-total" :style="{ height: barHeight(m.total) }"></div>
              <div class="bar-done" :style="{ height: barHeight(m.done) }"></div>
            </div>
            <div class="month-num">{{ m.month }}月</div>
            <div class="month-val">{{ m.done }}/{{ m.total }}</div>
          </div>
        </div>
      </el-card>

      <el-card shadow="never" class="panel">
        <template #header>
          <div class="panel-head">
            <span>按系统分布</span>
            <span class="panel-sub">{{ (data.systemStats || []).length }} 类系统</span>
          </div>
        </template>
        <div v-if="(data.systemStats || []).length === 0" class="empty">尚无排程数据</div>
        <div v-for="s in data.systemStats || []" :key="s.code" class="sys-row">
          <div class="sys-name">{{ s.label }}</div>
          <div class="sys-track">
            <div class="sys-fill" :style="{ width: pct(s.done, s.total) }"></div>
          </div>
          <div class="sys-val">{{ s.done }}/{{ s.total }}</div>
          <div class="sys-rate">{{ s.rateLabel }}</div>
        </div>
      </el-card>
    </div>

    <div class="grid-2">
      <el-card shadow="never" class="panel">
        <template #header>
          <div class="panel-head">
            <span>近 7 天到期 / 已逾期</span>
            <el-button link type="primary" @click="$router.push('/maintenance/dispatch')">去月度计划</el-button>
          </div>
        </template>
        <el-table :data="data.dueSoon || []" size="small" height="300" empty-text="暂无待办，状态良好">
          <el-table-column prop="planDate" label="计划日" width="110" />
          <el-table-column prop="itemName" label="维保项目" min-width="180" show-overflow-tooltip />
          <el-table-column prop="systemLabel" label="系统" width="110" />
          <el-table-column label="状态" width="90">
            <template #default="{ row }">
              <el-tag :type="row.overdue ? 'danger' : 'info'" size="small">
                {{ row.overdue ? '逾期' : row.statusLabel }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="" width="70">
            <template #default="{ row }">
              <el-button link type="primary" @click="$router.push(`/maintenance/works/${row.id}`)">详情</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-card>

      <el-card shadow="never" class="panel">
        <template #header>
          <div class="panel-head">
            <span>合同到期提醒（90 天内）</span>
            <span class="panel-sub">到期前记得续签，否则排程会断</span>
          </div>
        </template>
        <el-table :data="data.expiringContracts || []" size="small" height="300" empty-text="暂无临近到期的合同">
          <el-table-column prop="name" label="维保项目" min-width="180" show-overflow-tooltip />
          <el-table-column prop="vendor" label="维保单位" width="140" show-overflow-tooltip />
          <el-table-column prop="contractEnd" label="到期日" width="110" />
          <el-table-column label="剩余" width="90">
            <template #default="{ row }">
              <el-tag :type="row.daysLeft < 0 ? 'danger' : (row.daysLeft <= 30 ? 'warning' : 'info')" size="small">
                {{ row.daysLeft < 0 ? `已过期 ${-row.daysLeft} 天` : `${row.daysLeft} 天` }}
              </el-tag>
            </template>
          </el-table-column>
        </el-table>
      </el-card>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { Refresh } from '@element-plus/icons-vue'
import { dashboard } from '@/api/maintenance'

const loading = ref(false)
const year = ref(new Date().getFullYear())
const data = ref({})
const years = computed(() => {
  const y = new Date().getFullYear()
  return [y - 1, y, y + 1, y + 2]
})

const maxTotal = computed(() => Math.max(1, ...(data.value.months || []).map((m) => m.total || 1)))

function barHeight(v) {
  return `${Math.max(2, ((v || 0) / maxTotal.value) * 120)}px`
}

function pct(done, total) {
  if (!total) return '0%'
  return `${Math.round((done / total) * 100)}%`
}

async function load() {
  loading.value = true
  try {
    data.value = await dashboard(year.value)
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.page {
  padding: 16px 20px 32px;
}
.page-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  margin-bottom: 14px;
}
.page-head h2 {
  margin: 0;
  font-size: 18px;
}
.sub {
  color: #909399;
  font-size: 12px;
  margin-left: 10px;
}
.head-right {
  display: flex;
  gap: 8px;
}
.stat-row {
  display: grid;
  grid-template-columns: repeat(5, 1fr);
  gap: 12px;
  margin-bottom: 12px;
}
.stat-card {
  background: #fff;
  border-radius: 8px;
  padding: 14px 16px;
  border-left: 3px solid #409eff;
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.04);
}
.stat-card.ok {
  border-left-color: #67c23a;
}
.stat-card.warn {
  border-left-color: #e6a23c;
}
.stat-card.danger {
  border-left-color: #f56c6c;
}
.stat-card.plain {
  border-left-color: #909399;
}
.stat-label {
  color: #909399;
  font-size: 13px;
}
.stat-value {
  font-size: 26px;
  font-weight: 600;
  color: #303133;
  margin: 4px 0 2px;
}
.unit {
  font-size: 12px;
  color: #909399;
  margin-left: 3px;
  font-weight: 400;
}
.stat-foot {
  color: #a8abb2;
  font-size: 12px;
}
.grid-2 {
  display: grid;
  grid-template-columns: 1.15fr 1fr;
  gap: 12px;
  margin-bottom: 12px;
}
.panel {
  border: 1px solid #ebeef5;
  border-radius: 8px;
}
.panel-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-weight: 600;
}
.panel-sub {
  font-weight: 400;
  font-size: 12px;
  color: #a8abb2;
}
.month-bars {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  height: 170px;
  padding-top: 10px;
}
.month-item {
  flex: 1;
  text-align: center;
}
.bar-wrap {
  position: relative;
  height: 120px;
  display: flex;
  align-items: flex-end;
  justify-content: center;
}
.bar-total {
  position: absolute;
  bottom: 0;
  width: 16px;
  background: #eef1f6;
  border-radius: 3px;
}
.bar-done {
  position: relative;
  width: 16px;
  background: linear-gradient(180deg, #79bbff, #409eff);
  border-radius: 3px;
}
.month-num {
  font-size: 12px;
  color: #606266;
  margin-top: 6px;
}
.month-val {
  font-size: 11px;
  color: #a8abb2;
}
.sys-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 7px 0;
  font-size: 13px;
}
.sys-name {
  width: 92px;
  color: #606266;
  text-align: right;
  flex-shrink: 0;
}
.sys-track {
  flex: 1;
  height: 8px;
  background: #f0f2f5;
  border-radius: 4px;
  overflow: hidden;
}
.sys-fill {
  height: 100%;
  background: linear-gradient(90deg, #67c23a, #95d475);
  border-radius: 4px;
}
.sys-val {
  width: 64px;
  color: #909399;
  font-size: 12px;
}
.sys-rate {
  width: 46px;
  color: #303133;
  font-size: 12px;
  text-align: right;
}
.empty {
  color: #a8abb2;
  text-align: center;
  padding: 40px 0;
  font-size: 13px;
}
</style>
