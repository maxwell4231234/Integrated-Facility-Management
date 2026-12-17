<template>
  <div class="page">
    <div class="page-head">
      <div class="head-left">
        <h2>维保项目库</h2>
        <span class="sub">项目是排程的源头，周期 + 起始月 + 基准日 决定全年落点</span>
      </div>
      <div class="head-right">
        <el-select v-model="query.year" style="width: 108px" @change="load">
          <el-option v-for="y in years" :key="y" :label="`${y} 年`" :value="y" />
        </el-select>
        <el-button v-if="canImport" @click="importVisible = true">Excel 导入</el-button>
        <el-button v-if="canImport" @click="onTemplate">下载模板</el-button>
        <el-button v-if="canExport" @click="onExport">导出</el-button>
        <el-button v-if="canWrite" type="primary" :icon="Plus" @click="openForm(null)">新增项目</el-button>
      </div>
    </div>

    <div class="filter-bar">
      <el-input v-model="query.keyword" placeholder="名称 / 内容 / 责任方 / 单位" clearable style="width: 220px"
                @keyup.enter="search" @clear="search" />
      <el-select v-model="query.system" placeholder="全部系统" clearable style="width: 132px" @change="search">
        <el-option v-for="s in metaStore.systems" :key="s.value" :label="s.label" :value="s.value" />
      </el-select>
      <el-select v-model="query.mode" placeholder="全部方式" clearable style="width: 120px" @change="search">
        <el-option v-for="m in metaStore.modes" :key="m.value" :label="m.label" :value="m.value" />
      </el-select>
      <el-select v-model="query.cycle" placeholder="全部周期" clearable style="width: 116px" @change="search">
        <el-option v-for="c in metaStore.cycles" :key="c.value" :label="c.label" :value="c.value" />
      </el-select>
      <el-select v-model="query.active" placeholder="全部状态" clearable style="width: 110px" @change="search">
        <el-option label="启用" :value="1" />
        <el-option label="停用" :value="0" />
      </el-select>
      <el-button :icon="Search" @click="search">查询</el-button>
    </div>

    <el-table :data="rows" v-loading="loading" size="small" border class="tbl"
              :row-class-name="({ row }) => (row.active === 0 ? 'row-off' : '')"
              empty-text="还没有项目，点右上角新增或用 Excel 导入">
      <el-table-column label="维保项目" min-width="188">
        <template #default="{ row }">
          <div class="nm">{{ row.name }}</div>
          <div class="ct" :title="row.content">{{ row.content || '—' }}</div>
        </template>
      </el-table-column>
      <el-table-column prop="systemLabel" label="所属系统" width="92" />
      <el-table-column label="执行方式" width="88">
        <template #default="{ row }">
          <el-tag size="small" :type="row.mode === 'OUT' ? 'warning' : 'primary'" effect="plain">
            {{ row.modeLabel }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="周期" width="62" align="center">
        <template #default="{ row }">{{ row.cycleLabel }}</template>
      </el-table-column>
      <el-table-column label="排程规则" width="96" align="center">
        <template #default="{ row }">
          <span class="rule">{{ row.startMonth }} 月起 · {{ row.anchorDay }} 日</span>
        </template>
      </el-table-column>
      <el-table-column prop="owner" label="责任方" width="80" show-overflow-tooltip />
      <el-table-column label="合同" width="140">
        <template #default="{ row }">
          <template v-if="row.contractEnd">
            <div class="contract">{{ row.contractEnd }}</div>
            <el-tag size="small" :type="contractTag(row.contractStatus)">
              {{ contractText(row) }}
            </el-tag>
          </template>
          <span v-else class="muted">未签</span>
        </template>
      </el-table-column>
      <el-table-column label="本年计划/完成" width="100" align="center">
        <template #default="{ row }">
          <span class="sum">{{ row.doneCount }}/{{ row.planCount }}</span>
          <span class="rate">{{ row.rateLabel }}</span>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="64" align="center">
        <template #default="{ row }">
          <el-tag size="small" :type="row.active === 1 ? 'success' : 'info'" effect="plain">
            {{ row.active === 1 ? '启用' : '停用' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="176" fixed="right">
        <template #default="{ row }">
          <el-button v-if="canWrite" link type="primary" @click="openForm(row)">编辑</el-button>
          <el-button link type="primary" @click="$router.push(`/maintenance/matrix`)">看排程</el-button>
          <el-button v-if="canWrite" link :type="row.active === 1 ? 'warning' : 'success'"
                     @click="onToggle(row)">{{ row.active === 1 ? '停用' : '启用' }}</el-button>
          <el-button v-if="canDelete" link type="danger" @click="onDelete(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <div class="pager">
      <!-- total 后端 long 会序列化成字符串，这里转回数字，否则分页组件判定参数缺失不渲染 -->
      <el-pagination :current-page="query.page" :page-size="query.size" :total="Number(total) || 0"
                     :page-sizes="[20, 50, 100]" layout="total, sizes, prev, pager, next, jumper"
                     @update:current-page="onPageChange" @update:page-size="onSizeChange" />
    </div>

    <ItemFormDialog v-model="formVisible" :row="editRow" :year="query.year" @saved="load" />
    <ImportWizard v-model="importVisible" :year="query.year" @done="load" />
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Search } from '@element-plus/icons-vue'
import { itemDelete, itemExport, itemPage, itemTemplate, itemToggle } from '@/api/maintenance'
import { useMaintMetaStore } from '@/store/meta'
import { useUserStore } from '@/store/user'
import ItemFormDialog from './ItemFormDialog.vue'
import ImportWizard from '@/components/ImportWizard.vue'

const metaStore = useMaintMetaStore()
const userStore = useUserStore()

const loading = ref(false)
const rows = ref([])
const total = ref(0)
const formVisible = ref(false)
const importVisible = ref(false)
const editRow = ref(null)
const query = reactive({
  page: 1,
  size: 20,
  year: new Date().getFullYear(),
  keyword: '',
  system: '',
  mode: '',
  cycle: '',
  active: null
})

const years = computed(() => {
  const y = new Date().getFullYear()
  return [y - 1, y, y + 1, y + 2]
})
const canWrite = computed(() => userStore.hasPerm('maintenance', 'write'))
const canDelete = computed(() => userStore.hasPerm('maintenance', 'delete'))
const canImport = computed(() => userStore.hasPerm('maintenance', 'import'))
const canExport = computed(() => userStore.hasPerm('maintenance', 'export'))

function contractTag(s) {
  if (s === 'expired') return 'danger'
  if (s === 'expiring') return 'warning'
  return 'info'
}

function contractText(row) {
  if (row.contractStatus === 'expired') return `已过期 ${-row.contractDaysLeft} 天`
  if (row.contractStatus === 'expiring') return `${row.contractDaysLeft} 天后到期`
  return `剩余 ${row.contractDaysLeft} 天`
}

async function load() {
  loading.value = true
  try {
    const res = await itemPage({ ...query })
    rows.value = res.list || []
    total.value = res.total || 0
  } finally {
    loading.value = false
  }
}

function search() {
  query.page = 1
  load()
}

function onPageChange(page) {
  query.page = page
  load()
}

function onSizeChange(size) {
  query.size = size
  query.page = 1
  load()
}

function openForm(row) {
  editRow.value = row
  formVisible.value = true
}

async function onToggle(row) {
  const next = row.active === 1 ? '停用' : '启用'
  await ElMessageBox.confirm(
    row.active === 1
      ? '停用后将不再参与排程，并清除该年尚未开始登记的空白作业（已登记/已完成作业保留）。确定停用吗？'
      : `确定启用「${row.name}」吗？启用后可点「重算排程」铺开全年作业。`,
    `${next}项目`, { type: 'warning' })
  const res = await itemToggle(row.id)
  if (res.active === 0 && (res.clearedWorks || res.keptWorks)) {
    ElMessage.success(`已停用：清除 ${res.clearedWorks || 0} 条空白作业` +
      (res.keptWorks ? `，保留 ${res.keptWorks} 条已登记/已完成作业` : ''))
  } else {
    ElMessage.success(`已${next}`)
  }
  await load()
}

async function onDelete(row) {
  await ElMessageBox.confirm(
    `删除后不可恢复。若该项目已有完成记录，系统会拒绝删除，请改为停用。确定删除「${row.name}」吗？`,
    '删除项目', { type: 'warning', confirmButtonText: '删除' })
  await itemDelete(row.id)
  ElMessage.success('已删除')
  await load()
}

async function onExport() {
  await itemExport({ year: query.year, system: query.system, mode: query.mode, cycle: query.cycle })
}

async function onTemplate() {
  await itemTemplate()
}

onMounted(async () => {
  await metaStore.load()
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
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 10px;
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
  align-items: center;
}
.filter-bar {
  display: flex;
  gap: 8px;
  align-items: center;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 8px;
  padding: 10px 14px;
  margin-bottom: 10px;
  flex-wrap: wrap;
}
.tbl :deep(.row-off) {
  color: #c0c4cc;
  background: #fafafa;
}
.nm {
  font-size: 13px;
  color: #303133;
}
.ct {
  font-size: 11px;
  color: #909399;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.rule {
  font-size: 12px;
  color: #606266;
}
.contract {
  font-size: 12px;
  color: #303133;
  margin-bottom: 2px;
}
.sum {
  font-size: 12px;
}
.rate {
  display: block;
  font-size: 11px;
  color: #909399;
}
.muted {
  color: #c0c4cc;
  font-size: 12px;
}
.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 10px;
}
/* 一行 4 个行内操作按钮，1366 宽度下要能排满不换行 */
.tbl :deep(.el-button.is-link) {
  font-size: 12px;
}
.tbl :deep(.el-button + .el-button) {
  margin-left: 6px;
}
</style>
