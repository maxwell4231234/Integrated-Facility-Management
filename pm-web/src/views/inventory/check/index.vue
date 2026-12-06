<template>
  <div class="page">
    <div class="page-head">
      <div class="head-left">
        <h2>盘点管理</h2>
        <span class="sub">全盘 / 抽盘，提交时盘盈盘亏自动生成调整单</span>
      </div>
      <div class="head-right">
        <el-button v-if="canWrite" type="primary" :icon="Plus" @click="openForm">新建盘点</el-button>
      </div>
    </div>

    <div class="filter-bar">
      <el-input v-model="query.keyword" placeholder="盘点单号" clearable style="width: 180px"
                @keyup.enter="search" @clear="search" />
      <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 110px" @change="search">
        <el-option label="草稿" value="DRAFT" />
        <el-option label="已完成" value="DONE" />
      </el-select>
      <el-button :icon="Search" @click="search">查询</el-button>
    </div>

    <el-table :data="rows" v-loading="loading" size="small" border class="tbl" empty-text="还没有盘点单">
      <el-table-column prop="checkNo" label="单号" width="150" />
      <el-table-column prop="warehouseName" label="库房" width="120" />
      <el-table-column label="范围" width="70" align="center">
        <template #default="{ row }">{{ row.scopeLabel }}</template>
      </el-table-column>
      <el-table-column prop="checkDate" label="盘点日期" width="110" align="center" />
      <el-table-column label="差异项" width="80" align="center">
        <template #default="{ row }">
          <span :class="{ 'diff': row.diffCount > 0 }">{{ row.diffCount }}</span>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="80" align="center">
        <template #default="{ row }">
          <el-tag size="small" :type="row.status === 'DONE' ? 'success' : 'info'" effect="plain">{{ row.statusLabel }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="160" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="edit(row)">{{ row.status === 'DRAFT' ? '录入/提交' : '查看' }}</el-button>
        </template>
      </el-table-column>
    </el-table>

    <div class="pager">
      <el-pagination :current-page="query.page" :page-size="query.size" :total="Number(total) || 0"
                     :page-sizes="[20, 50, 100]" layout="total, sizes, prev, pager, next, jumper"
                     @update:current-page="onPageChange" @update:page-size="onSizeChange" />
    </div>

    <!-- 新建盘点 -->
    <el-dialog v-model="formVisible" title="新建盘点单" width="480px">
      <el-form label-width="90px">
        <el-form-item label="库房" required>
          <el-select v-model="form.warehouseId" style="width: 100%">
            <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="范围">
          <el-radio-group v-model="form.scope">
            <el-radio label="ALL">全盘</el-radio>
            <el-radio label="PARTIAL">抽盘</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="盘点日期">
          <el-date-picker v-model="form.checkDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onCreate">创建</el-button>
      </template>
    </el-dialog>

    <!-- 盘点明细 -->
    <el-drawer v-model="detailVisible" :title="`盘点明细 - ${detail?.checkNo || ''}`" size="640px">
      <el-table :data="detail?.items || []" v-loading="detailLoading" size="small" border>
        <el-table-column label="物料" min-width="150">
          <template #default="{ row }">
            <div class="nm">{{ row.materialName }}</div>
            <div class="ct">{{ row.materialCode }}</div>
          </template>
        </el-table-column>
        <el-table-column prop="bookQty" label="账面" width="70" align="right" />
        <el-table-column label="实盘" width="120">
          <template #default="{ row }">
            <el-input-number v-if="editable" v-model="row.actualQty" :min="0" :precision="2" size="small" style="width: 100%" />
            <span v-else>{{ row.actualQty ?? '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="差异" width="70" align="right">
          <template #default="{ row }">
            <span :class="row.diffQty > 0 ? 'gain' : row.diffQty < 0 ? 'loss' : ''">{{ row.diffQty ?? 0 }}</span>
          </template>
        </el-table-column>
      </el-table>
      <template v-if="editable" #footer>
        <el-button type="primary" :loading="saving" @click="onSaveItems">保存实盘</el-button>
        <el-button v-if="canDelete" type="danger" :loading="saving" @click="onSubmit">提交盘点</el-button>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Search } from '@element-plus/icons-vue'
import { checkCreate, checkGet, checkPage, checkSubmit, checkUpdateItems, warehouseAll } from '@/api/inventory'
import { useUserStore } from '@/store/user'

const userStore = useUserStore()
const canWrite = computed(() => userStore.hasPerm('inventory', 'write'))
const canDelete = computed(() => userStore.hasPerm('inventory', 'delete'))

const loading = ref(false)
const rows = ref([])
const total = ref(0)
const warehouses = ref([])
const query = reactive({ page: 1, size: 20, keyword: '', status: '' })

const formVisible = ref(false)
const saving = ref(false)
const form = reactive({ warehouseId: null, scope: 'ALL', checkDate: '', remark: '' })

const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref(null)
const editable = ref(false)

async function load() {
  loading.value = true
  try {
    const res = await checkPage(query)
    rows.value = res.data.list
    total.value = res.data.total
  } finally {
    loading.value = false
  }
}

function search() { query.page = 1; load() }
function onPageChange(p) { query.page = p; load() }
function onSizeChange(s) { query.size = s; query.page = 1; load() }

function openForm() {
  form.warehouseId = warehouses.value[0]?.id || null
  form.scope = 'ALL'
  form.checkDate = new Date().toISOString().slice(0, 10)
  form.remark = ''
  formVisible.value = true
}

async function onCreate() {
  if (!form.warehouseId) return ElMessage.warning('请选择库房')
  saving.value = true
  try {
    await checkCreate({ ...form })
    ElMessage.success('盘点单已创建，账面已快照')
    formVisible.value = false
    load()
  } finally {
    saving.value = false
  }
}

async function edit(row) {
  detailLoading.value = true
  detailVisible.value = true
  editable.value = row.status === 'DRAFT'
  try {
    detail.value = (await checkGet(row.id)).data
  } finally {
    detailLoading.value = false
  }
}

async function onSaveItems() {
  saving.value = true
  try {
    await checkUpdateItems(detail.value.id, {
      items: (detail.value.items || []).map((i) => ({
        materialId: i.materialId, locationId: i.locationId, actualQty: i.actualQty, reason: i.reason
      }))
    })
    ElMessage.success('实盘已保存')
    detail.value = (await checkGet(detail.value.id)).data
    load()
  } finally {
    saving.value = false
  }
}

async function onSubmit() {
  await ElMessageBox.confirm('提交后盘盈盘亏将自动生成调整单并过账，确认？', '提示', { type: 'warning' })
  saving.value = true
  try {
    await checkSubmit(detail.value.id)
    ElMessage.success('盘点已提交')
    detailVisible.value = false
    load()
  } finally {
    saving.value = false
  }
}

onMounted(async () => {
  warehouses.value = (await warehouseAll()).data || []
  load()
})
</script>

<style scoped>
.page { padding: 16px; }
.page-head { display: flex; justify-content: space-between; align-items: center; margin-bottom: 16px; }
.head-left h2 { margin: 0 0 4px; font-size: 20px; }
.sub { color: #909399; font-size: 13px; }
.filter-bar { display: flex; gap: 8px; margin-bottom: 12px; }
.tbl { width: 100%; }
.nm { font-weight: 500; }
.ct { color: #909399; font-size: 12px; }
.diff { color: #e6a23c; font-weight: 600; }
.gain { color: #67c23a; font-weight: 600; }
.loss { color: #f56c6c; font-weight: 600; }
.pager { margin-top: 12px; display: flex; justify-content: flex-end; }
</style>
