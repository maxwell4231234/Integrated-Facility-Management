<template>
  <div class="page">
    <h3 class="page-title">任务日志</h3>
    <p class="page-desc">月度生成、逾期标记等定时任务的执行记录；跳过原因会写入 message 便于排查。</p>

    <div class="toolbar">
      <el-input v-model="query.jobName" placeholder="任务名关键字" clearable style="width: 260px" @keyup.enter="reload" />
      <el-button type="primary" :icon="Search" @click="reload">查询</el-button>
    </div>

    <el-table v-loading="loading" :data="rows" border stripe>
      <el-table-column prop="jobName" label="任务" min-width="200" />
      <el-table-column prop="triggerType" label="触发" width="100" />
      <el-table-column label="状态" width="100">
        <template #default="{ row }">
          <el-tag size="small" :type="row.status === 'SUCCESS' ? 'success' : row.status === 'FAILED' ? 'danger' : 'warning'">
            {{ row.status }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="startedAt" label="开始" width="170" />
      <el-table-column prop="finishedAt" label="结束" width="170" />
      <el-table-column prop="message" label="说明" min-width="320" show-overflow-tooltip />
    </el-table>

    <div class="pager">
      <el-pagination
        v-model:current-page="query.page"
        v-model:page-size="query.size"
        :total="total"
        layout="total, prev, pager, next"
        @current-change="reload"
      />
    </div>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { Search } from '@element-plus/icons-vue'
import { jobLogPage } from '@/api/system'

const loading = ref(false)
const rows = ref([])
const total = ref(0)
const query = reactive({ page: 1, size: 20, jobName: '' })

async function reload() {
  loading.value = true
  try {
    const data = await jobLogPage(query)
    rows.value = data.list || []
    total.value = Number(data.total || 0)
  } finally {
    loading.value = false
  }
}

onMounted(reload)
</script>

<style scoped>
.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 14px;
}
</style>
