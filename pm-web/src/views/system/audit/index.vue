<template>
  <div class="page">
    <h3 class="page-title">审计日志</h3>
    <p class="page-desc">所有写操作留痕，只增不删。记录操作人、模块、动作、目标、前后快照与 IP。</p>

    <div class="toolbar">
      <el-select v-model="query.module" placeholder="全部模块" clearable style="width: 150px" @change="reload">
        <el-option v-for="m in modules" :key="m.value" :label="m.label" :value="m.value" />
      </el-select>
      <el-input v-model="query.action" placeholder="动作关键字，如 publish" clearable style="width: 200px" @keyup.enter="reload" />
      <el-input v-model="query.keyword" placeholder="操作人 / 对象类型" clearable style="width: 200px" @keyup.enter="reload" />
      <el-date-picker
        v-model="dateRange"
        type="daterange"
        value-format="YYYY-MM-DD"
        start-placeholder="开始日期"
        end-placeholder="结束日期"
        style="width: 260px"
      />
      <el-button type="primary" :icon="Search" @click="reload">查询</el-button>
      <el-button :icon="Refresh" @click="onReset">重置</el-button>
    </div>

    <el-table v-loading="loading" :data="rows" border stripe>
      <el-table-column prop="createdAt" label="时间" width="170" />
      <el-table-column prop="userName" label="操作人" width="110" />
      <el-table-column prop="module" label="模块" width="110" />
      <el-table-column prop="action" label="动作" width="160">
        <template #default="{ row }">
          <el-tag size="small" :type="row.action.includes('FAILED') ? 'danger' : 'success'">{{ row.action }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="targetType" label="对象" width="130" />
      <el-table-column prop="targetId" label="对象ID" width="90" />
      <el-table-column prop="ip" label="IP" width="130" />
      <el-table-column label="快照" width="100">
        <template #default="{ row }">
          <el-button link type="primary" @click="showDetail(row)">查看</el-button>
        </template>
      </el-table-column>
    </el-table>

    <div class="pager">
      <el-pagination
        v-model:current-page="query.page"
        v-model:page-size="query.size"
        :total="total"
        :page-sizes="[20, 50, 100]"
        layout="total, sizes, prev, pager, next"
        @size-change="reload"
        @current-change="reload"
      />
    </div>

    <el-dialog v-model="detailVisible" title="审计快照" width="760px">
      <el-tabs>
        <el-tab-pane label="变更前">
          <pre class="pre-json">{{ pretty(current.beforeJson) }}</pre>
        </el-tab-pane>
        <el-tab-pane label="变更后">
          <pre class="pre-json">{{ pretty(current.afterJson) }}</pre>
        </el-tab-pane>
      </el-tabs>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { Search, Refresh } from '@element-plus/icons-vue'
import { auditPage } from '@/api/system'

const loading = ref(false)
const rows = ref([])
const total = ref(0)
const detailVisible = ref(false)
const current = ref({})
const dateRange = ref([])

const query = reactive({ page: 1, size: 20, module: '', action: '', keyword: '' })

const modules = [
  { label: '维保管理', value: 'maintenance' },
  { label: '培训管理', value: 'training' },
  { label: '合同管理', value: 'contract' },
  { label: '工程施工', value: 'project' },
  { label: '排班管理', value: 'schedule' },
  { label: '文件管理', value: 'doc' },
  { label: '能源管理', value: 'energy' },
  { label: '系统管理', value: 'system' }
]

async function reload() {
  loading.value = true
  try {
    const params = { ...query }
    if (dateRange.value && dateRange.value.length === 2) {
      params.from = dateRange.value[0]
      params.to = dateRange.value[1]
    }
    const data = await auditPage(params)
    rows.value = data.list || []
    total.value = Number(data.total || 0)
  } finally {
    loading.value = false
  }
}

function onReset() {
  query.page = 1
  query.module = ''
  query.action = ''
  query.keyword = ''
  dateRange.value = []
  reload()
}

function showDetail(row) {
  current.value = row
  detailVisible.value = true
}

function pretty(json) {
  if (!json) return '（无）'
  try {
    return JSON.stringify(JSON.parse(json), null, 2)
  } catch (e) {
    return json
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
