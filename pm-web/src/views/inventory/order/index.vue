<template>
  <div class="page">
    <div class="page-head">
      <div class="head-left">
        <h2>出入库单</h2>
        <span class="sub">单据只增不改，过账后只能红冲</span>
      </div>
      <div class="head-right">
        <el-button v-if="canWrite" type="primary" :icon="Plus" @click="openForm">新建单据</el-button>
      </div>
    </div>

    <div class="filter-bar">
      <el-input v-model="query.keyword" placeholder="单号" clearable style="width: 180px"
                @keyup.enter="search" @clear="search" />
      <el-select v-model="query.type" placeholder="全部类型" clearable style="width: 110px" @change="search">
        <el-option label="入库" value="IN" />
        <el-option label="出库" value="OUT" />
      </el-select>
      <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 110px" @change="search">
        <el-option label="草稿" value="DRAFT" />
        <el-option label="已过账" value="DONE" />
        <el-option label="已作废" value="VOID" />
      </el-select>
      <el-button :icon="Search" @click="search">查询</el-button>
    </div>

    <el-table :data="rows" v-loading="loading" size="small" border class="tbl" empty-text="还没有单据">
      <el-table-column prop="orderNo" label="单号" width="150" />
      <el-table-column label="类型" width="70" align="center">
        <template #default="{ row }">
          <el-tag size="small" :type="row.type === 'IN' ? 'success' : 'warning'" effect="plain">{{ row.typeLabel }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="bizTypeLabel" label="业务类型" width="100" />
      <el-table-column prop="warehouseName" label="库房" width="110" />
      <el-table-column prop="occurDate" label="日期" width="100" align="center" />
      <el-table-column label="金额" width="100" align="right">
        <template #default="{ row }">{{ row.totalAmount != null ? '¥' + Number(row.totalAmount).toLocaleString() : '—' }}</template>
      </el-table-column>
      <el-table-column label="状态" width="80" align="center">
        <template #default="{ row }">
          <el-tag size="small" :type="statusType(row.status)" effect="plain">{{ row.statusLabel }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="200" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="view(row)">详情</el-button>
          <el-button v-if="canWrite && row.status === 'DRAFT'" link type="primary" @click="onConfirm(row)">过账</el-button>
          <el-button v-if="canDelete && row.status === 'DONE'" link type="warning" @click="onReverse(row)">红冲</el-button>
          <el-button v-if="canDelete && row.status === 'DRAFT'" link type="danger" @click="onVoid(row)">作废</el-button>
        </template>
      </el-table-column>
    </el-table>

    <div class="pager">
      <el-pagination :current-page="query.page" :page-size="query.size" :total="Number(total) || 0"
                     :page-sizes="[20, 50, 100]" layout="total, sizes, prev, pager, next, jumper"
                     @update:current-page="onPageChange" @update:page-size="onSizeChange" />
    </div>

    <!-- 新建单据 -->
    <el-dialog v-model="formVisible" title="新建出入库单" width="720px">
      <el-form label-width="90px">
        <el-form-item label="类型" required>
          <el-radio-group v-model="form.type">
            <el-radio label="IN">入库</el-radio>
            <el-radio label="OUT">出库</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="业务类型" required>
          <el-select v-model="form.bizType" style="width: 240px">
            <el-option v-for="t in (form.type === 'IN' ? inTypes : outTypes)" :key="t.value" :label="t.label" :value="t.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="库房" required>
          <el-select v-model="form.warehouseId" style="width: 240px">
            <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="发生日期">
          <el-date-picker v-model="form.occurDate" type="date" value-format="YYYY-MM-DD" style="width: 240px" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>

      <div class="items-head">
        <span>明细行</span>
        <el-button size="small" type="primary" plain :icon="Plus" @click="addItem">添加行</el-button>
      </div>
      <el-table :data="form.items" size="small" border>
        <el-table-column label="物料" min-width="200">
          <template #default="{ row }">
            <el-select v-model="row.materialId" filterable placeholder="选择物料" style="width: 100%">
              <el-option v-for="m in materials" :key="m.id" :label="`${m.code} ${m.name}`" :value="m.id" />
            </el-select>
          </template>
        </el-table-column>
        <el-table-column label="数量" width="130">
          <template #default="{ row }">
            <el-input-number v-model="row.qty" :min="0.01" :precision="2" style="width: 100%" />
          </template>
        </el-table-column>
        <el-table-column label="单价" width="120">
          <template #default="{ row }">
            <el-input-number v-model="row.refPrice" :min="0" :precision="2" style="width: 100%" />
          </template>
        </el-table-column>
        <el-table-column label="" width="50">
          <template #default="{ $index }">
            <el-button link type="danger" @click="form.items.splice($index, 1)">删</el-button>
          </template>
        </el-table-column>
      </el-table>

      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onSave">保存草稿</el-button>
      </template>
    </el-dialog>

    <!-- 详情 -->
    <el-drawer v-model="detailVisible" title="单据详情" size="520px">
      <template v-if="detail">
        <el-descriptions :column="1" border size="small">
          <el-descriptions-item label="单号">{{ detail.orderNo }}</el-descriptions-item>
          <el-descriptions-item label="类型">{{ detail.typeLabel }} / {{ detail.bizTypeLabel }}</el-descriptions-item>
          <el-descriptions-item label="库房">{{ detail.warehouseName }}</el-descriptions-item>
          <el-descriptions-item label="日期">{{ detail.occurDate }}</el-descriptions-item>
          <el-descriptions-item label="状态">{{ detail.statusLabel }}</el-descriptions-item>
          <el-descriptions-item label="备注">{{ detail.remark || '—' }}</el-descriptions-item>
        </el-descriptions>
        <el-table :data="detail.items || []" size="small" border style="margin-top: 12px">
          <el-table-column prop="materialName" label="物料" min-width="160" />
          <el-table-column prop="qty" label="数量" width="80" align="right" />
          <el-table-column label="金额" width="90" align="right">
            <template #default="{ row }">{{ row.amount != null ? '¥' + row.amount : '—' }}</template>
          </el-table-column>
        </el-table>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Search } from '@element-plus/icons-vue'
import {
  materialPage, meta, orderConfirm, orderCreate, orderGet, orderPage,
  orderReverse, orderVoid, warehouseAll
} from '@/api/inventory'
import { useUserStore } from '@/store/user'

const userStore = useUserStore()
const canWrite = computed(() => userStore.hasPerm('inventory', 'write'))
const canDelete = computed(() => userStore.hasPerm('inventory', 'delete'))

const loading = ref(false)
const rows = ref([])
const total = ref(0)
const query = reactive({ page: 1, size: 20, keyword: '', type: '', status: '' })

const inTypes = ref([])
const outTypes = ref([])
const warehouses = ref([])
const materials = ref([])

const formVisible = ref(false)
const saving = ref(false)
const form = reactive({ type: 'IN', bizType: 'PURCHASE', warehouseId: null, occurDate: '', remark: '', items: [] })

const detailVisible = ref(false)
const detail = ref(null)

async function load() {
  loading.value = true
  try {
    const res = await orderPage(query)
    rows.value = res.data.list
    total.value = res.data.total
  } finally {
    loading.value = false
  }
}

function search() { query.page = 1; load() }
function onPageChange(p) { query.page = p; load() }
function onSizeChange(s) { query.size = s; query.page = 1; load() }

function statusType(s) {
  return s === 'DONE' ? 'success' : s === 'DRAFT' ? 'info' : 'danger'
}

function openForm() {
  form.type = 'IN'
  form.bizType = 'PURCHASE'
  form.warehouseId = warehouses.value[0]?.id || null
  form.occurDate = new Date().toISOString().slice(0, 10)
  form.remark = ''
  form.items = [{}]
  formVisible.value = true
}

function addItem() { form.items.push({}) }

async function onSave() {
  if (!form.warehouseId) return ElMessage.warning('请选择库房')
  if (!form.items.length) return ElMessage.warning('请添加明细行')
  for (const it of form.items) {
    if (!it.materialId || !it.qty) return ElMessage.warning('明细行物料和数量不能为空')
  }
  saving.value = true
  try {
    await orderCreate({ ...form, items: form.items.map((i) => ({ materialId: i.materialId, qty: i.qty, refPrice: i.refPrice })) })
    ElMessage.success('已保存草稿，可过账')
    formVisible.value = false
    load()
  } finally {
    saving.value = false
  }
}

async function view(row) {
  detail.value = (await orderGet(row.id)).data
  detailVisible.value = true
}

async function onConfirm(row) {
  await ElMessageBox.confirm('过账后将不可修改，只能红冲，确认？', '提示', { type: 'warning' })
  await orderConfirm(row.id)
  ElMessage.success('已过账')
  load()
}

async function onReverse(row) {
  await ElMessageBox.confirm('红冲将生成一张方向相反的单据，确认？', '提示', { type: 'warning' })
  await orderReverse(row.id)
  ElMessage.success('已红冲')
  load()
}

async function onVoid(row) {
  await ElMessageBox.confirm('确定作废该草稿单吗？', '提示', { type: 'warning' })
  await orderVoid(row.id)
  ElMessage.success('已作废')
  load()
}

onMounted(async () => {
  const m = (await meta()).data
  inTypes.value = m.inTypes || []
  outTypes.value = m.outTypes || []
  warehouses.value = (await warehouseAll()).data || []
  const mp = (await materialPage({ page: 1, size: 500 })).data
  materials.value = mp.list || []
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
.pager { margin-top: 12px; display: flex; justify-content: flex-end; }
.items-head { display: flex; justify-content: space-between; align-items: center; margin: 12px 0 8px; font-weight: 600; }
</style>
