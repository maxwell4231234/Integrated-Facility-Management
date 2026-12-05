<template>
  <div class="page">
    <div class="page-head">
      <div class="head-left">
        <h2>维保报告</h2>
        <span class="sub">按设备系统套模板填写 A4 记录表，可直接打印或另存为 PDF</span>
      </div>
      <div class="head-right">
        <el-button v-if="canTemplate" @click="$router.push('/maintenance/reports/templates')">模板配置</el-button>
        <el-button v-if="canWrite" type="primary" :icon="Plus" @click="openNew">新建报告</el-button>
      </div>
    </div>

    <div class="filter-bar">
      <el-input
        v-model="query.keyword"
        placeholder="设备编号 / 名称 / 位置 / 维保人"
        clearable
        style="width: 240px"
        @keyup.enter="search"
        @clear="search"
      />
      <el-select v-model="query.sysCode" placeholder="全部系统" clearable style="width: 148px" @change="search">
        <el-option v-for="s in options.systems" :key="s.code" :label="s.name" :value="s.code" />
      </el-select>
      <el-select v-model="query.year" placeholder="全部年度" clearable style="width: 116px" @change="search">
        <el-option v-for="y in options.years" :key="y" :label="`${y} 年`" :value="y" />
      </el-select>
      <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 116px" @change="search">
        <el-option label="草稿" value="DRAFT" />
        <el-option label="已定稿" value="DONE" />
      </el-select>
      <el-button type="primary" plain @click="search">查询</el-button>
      <el-button @click="resetQuery">重置</el-button>
    </div>

    <el-table v-loading="loading" :data="rows" border stripe height="calc(100vh - 300px)">
      <el-table-column label="设备" min-width="200">
        <template #default="{ row }">
          <div class="dev">
            <span class="dev-name">{{ row.devName || '未填写设备' }}</span>
            <span class="dev-no">{{ row.devNo || '—' }}</span>
          </div>
        </template>
      </el-table-column>
      <el-table-column prop="sysName" label="设备系统" width="130" />
      <el-table-column prop="tplName" label="保养类别" width="130" />
      <el-table-column label="期次" width="110">
        <template #default="{ row }">{{ row.reportYear }} 年 {{ row.reportMonth }} 月</template>
      </el-table-column>
      <el-table-column prop="devLoc" label="设备位置" min-width="140" show-overflow-tooltip />
      <el-table-column prop="worker" label="维保人" width="100" />
      <el-table-column label="状态" width="96">
        <template #default="{ row }">
          <el-tag :type="row.status === 'DONE' ? 'success' : 'info'" size="small" effect="plain">
            {{ row.statusLabel }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="更新时间" width="160">
        <template #default="{ row }">{{ (row.updatedAt || '').replace('T', ' ').slice(0, 16) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="230" fixed="right">
        <template #default="{ row }">
          <el-button v-if="canWrite" link type="primary" @click="$router.push(`/maintenance/reports/${row.id}`)">编辑</el-button>
          <el-button v-if="canWrite" link type="primary" @click="onDuplicate(row)">复制</el-button>
          <el-button v-if="canWrite && row.status !== 'DONE'" link type="success" @click="onFinalize(row)">定稿</el-button>
          <el-button v-else-if="canDelete" link @click="onReopen(row)">撤回</el-button>
          <el-button v-if="canDelete" link type="danger" @click="onDelete(row)">删除</el-button>
        </template>
      </el-table-column>
      <template #empty>
        <div class="empty">还没有维保报告，点右上角「新建报告」开始</div>
      </template>
    </el-table>

    <div class="pager">
      <el-pagination
        v-model:current-page="query.page"
        v-model:page-size="query.size"
        :total="total"
        :page-sizes="[20, 50, 100]"
        layout="total, sizes, prev, pager, next, jumper"
        background
        @current-change="load"
        @size-change="search"
      />
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import { useUserStore } from '@/store/user'
import {
  reportDelete,
  reportDuplicate,
  reportOptions,
  reportPage,
  reportStatus
} from '@/api/report'

const router = useRouter()
const userStore = useUserStore()

/** 模板配置独立授权：没有 maintenance:template 的人看不到入口，也进不去页面 */
const canTemplate = computed(() => userStore.hasPerm('maintenance', 'template'))
const canWrite = computed(() => userStore.hasPerm('maintenance', 'write'))
const canDelete = computed(() => userStore.hasPerm('maintenance', 'delete'))

const loading = ref(false)
const rows = ref([])
const total = ref(0)
const options = reactive({ systems: [], years: [] })

const query = reactive({
  keyword: '',
  sysCode: '',
  year: null,
  status: '',
  page: 1,
  size: 20
})

async function load() {
  loading.value = true
  try {
    const data = await reportPage({ ...query })
    rows.value = data.list || []
    total.value = Number(data.total || 0)
  } finally {
    loading.value = false
  }
}

async function loadOptions() {
  const d = await reportOptions()
  options.systems = d.systems || []
  options.years = d.years || []
}

function search() {
  query.page = 1
  load()
}

function resetQuery() {
  Object.assign(query, { keyword: '', sysCode: '', year: null, status: '', page: 1 })
  load()
}

function openNew() {
  router.push('/maintenance/reports/new')
}

async function onDuplicate(row) {
  const id = await reportDuplicate(row.id)
  ElMessage.success('已复制一份草稿')
  router.push(`/maintenance/reports/${id}`)
}

async function onFinalize(row) {
  await ElMessageBox.confirm(`确定把「${row.devName || row.sysName}」的报告定稿？定稿后仍可撤回修改。`, '定稿', {
    type: 'warning'
  })
  await reportStatus(row.id, 'DONE')
  ElMessage.success('已定稿')
  load()
}

async function onReopen(row) {
  await reportStatus(row.id, 'DRAFT')
  ElMessage.success('已撤回为草稿')
  load()
}

async function onDelete(row) {
  await ElMessageBox.confirm(`确定删除「${row.devName || row.sysName}」这份报告？`, '删除', { type: 'warning' })
  await reportDelete(row.id)
  ElMessage.success('已删除')
  if (rows.value.length === 1 && query.page > 1) query.page--
  load()
}

onMounted(async () => {
  await loadOptions()
  await load()
})
</script>

<style scoped>
.page {
  padding: 14px 16px 20px;
}

.page-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.head-left h2 {
  margin: 0 0 4px;
  font-size: 18px;
}

.head-left .sub {
  color: #909399;
  font-size: 12.5px;
}

.head-right {
  display: flex;
  gap: 8px;
}

.filter-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 12px;
}

.dev {
  display: flex;
  flex-direction: column;
  line-height: 1.5;
}

.dev-name {
  font-weight: 600;
}

.dev-no {
  color: #909399;
  font-size: 12px;
}

.empty {
  padding: 40px 0;
  color: #909399;
  font-size: 13px;
}

.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 12px;
}
</style>
