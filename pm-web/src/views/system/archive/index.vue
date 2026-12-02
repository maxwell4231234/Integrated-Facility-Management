<template>
  <div class="page">
    <h3 class="page-title">版本归档</h3>
    <p class="page-desc">
      归档文件名规则：<span class="mono">模块名称_文件名称_YYYYMMDD_2位流水号.扩展名</span>，流水号同日递增、跨日重置。
    </p>

    <div class="toolbar">
      <el-select v-model="query.module" placeholder="全部模块" clearable style="width: 150px" @change="reload">
        <el-option v-for="m in modules" :key="m.value" :label="m.label" :value="m.value" />
      </el-select>
      <el-input v-model="query.objectType" placeholder="对象类型，如 annual_plan" clearable style="width: 220px" @keyup.enter="reload" />
      <el-button type="primary" :icon="Search" @click="reload">查询</el-button>
    </div>

    <el-table v-loading="loading" :data="rows" border stripe>
      <el-table-column prop="fileName" label="归档文件" min-width="320" show-overflow-tooltip />
      <el-table-column prop="module" label="模块" width="110" />
      <el-table-column prop="objectType" label="对象类型" width="130" />
      <el-table-column prop="versionNo" label="版本" width="70" />
      <el-table-column label="大小" width="100">
        <template #default="{ row }">{{ formatSize(row.size) }}</template>
      </el-table-column>
      <el-table-column prop="triggerType" label="触发" width="100" />
      <el-table-column prop="createdAt" label="归档时间" width="170" />
      <el-table-column label="操作" width="90">
        <template #default="{ row }">
          <el-button link type="primary" @click="onDownload(row)">下载</el-button>
        </template>
      </el-table-column>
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
import { ElMessage } from 'element-plus'
import { Search } from '@element-plus/icons-vue'
import { archivePage } from '@/api/system'
import { download } from '@/utils/request'

const loading = ref(false)
const rows = ref([])
const total = ref(0)

const query = reactive({ page: 1, size: 20, module: '', objectType: '' })

const modules = [
  { label: '维保管理', value: 'maintenance' },
  { label: '培训管理', value: 'training' },
  { label: '合同管理', value: 'contract' },
  { label: '工程施工', value: 'project' },
  { label: '排班管理', value: 'schedule' },
  { label: '作业文件', value: 'doc' }
]

async function reload() {
  loading.value = true
  try {
    const data = await archivePage(query)
    rows.value = data.list || []
    total.value = Number(data.total || 0)
  } finally {
    loading.value = false
  }
}

async function onDownload(row) {
  try {
    await download(`/system/archives/${row.id}/download`, {}, row.fileName)
  } catch (e) {
    ElMessage.error('下载失败')
  }
}

function formatSize(size) {
  const n = Number(size || 0)
  if (n < 1024) return n + ' B'
  if (n < 1024 * 1024) return (n / 1024).toFixed(1) + ' KB'
  return (n / 1024 / 1024).toFixed(1) + ' MB'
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
