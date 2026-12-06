<template>
  <div class="page">
    <div class="page-head">
      <div class="head-left">
        <h2>库存台账</h2>
        <span class="sub">库存是流水回算的派生值，不可手工改</span>
      </div>
    </div>

    <div class="filter-bar">
      <el-input v-model="query.keyword" placeholder="物料编码 / 名称" clearable style="width: 180px"
                @keyup.enter="search" @clear="search" />
      <el-select v-model="query.warehouseId" placeholder="全部库房" clearable style="width: 140px" @change="search">
        <el-option v-for="w in warehouses" :key="w.id" :label="w.name" :value="w.id" />
      </el-select>
      <el-select v-model="query.lowStock" placeholder="库存状态" clearable style="width: 120px" @change="search">
        <el-option label="只看低库存" :value="true" />
      </el-select>
      <el-button :icon="Search" @click="search">查询</el-button>
    </div>

    <el-table :data="rows" v-loading="loading" size="small" border class="tbl" empty-text="暂无库存">
      <el-table-column prop="warehouseName" label="库房" width="120" />
      <el-table-column prop="locationName" label="货位" width="100">
        <template #default="{ row }">{{ row.locationName || '—' }}</template>
      </el-table-column>
      <el-table-column label="物料" min-width="160">
        <template #default="{ row }">
          <div class="nm">{{ row.materialName }}</div>
          <div class="ct">{{ row.materialCode }} · {{ row.spec || '' }}</div>
        </template>
      </el-table-column>
      <el-table-column prop="kindLabel" label="类别" width="70" align="center" />
      <el-table-column prop="unit" label="单位" width="56" align="center" />
      <el-table-column label="库存" width="100" align="center">
        <template #default="{ row }">
          <span :class="{ 'low': row.lowStock }">{{ row.qty ?? 0 }}</span>
          <el-tag v-if="row.lowStock" size="small" type="warning" class="ml">低</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="安全库存" width="80" align="center">
        <template #default="{ row }">{{ row.minStock ?? '—' }}</template>
      </el-table-column>
      <el-table-column label="操作" width="90" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="showFlows(row)">流水</el-button>
        </template>
      </el-table-column>
    </el-table>

    <div class="pager">
      <el-pagination :current-page="query.page" :page-size="query.size" :total="Number(total) || 0"
                     :page-sizes="[20, 50, 100]" layout="total, sizes, prev, pager, next, jumper"
                     @update:current-page="onPageChange" @update:page-size="onSizeChange" />
    </div>

    <el-drawer v-model="flowVisible" :title="`库存流水 - ${flowMatName}`" size="640px">
      <el-table :data="flows" v-loading="flowLoading" size="small" border>
        <el-table-column label="方向" width="64" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="row.direction === 'IN' ? 'success' : 'warning'">{{ row.directionLabel }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="bizTypeLabel" label="类型" width="90" />
        <el-table-column prop="qty" label="数量" width="70" align="right" />
        <el-table-column prop="beforeQty" label="变动前" width="70" align="right" />
        <el-table-column prop="afterQty" label="变动后" width="70" align="right" />
        <el-table-column prop="occurDate" label="日期" width="100" />
        <el-table-column prop="orderNo" label="单号" min-width="140" />
      </el-table>
    </el-drawer>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { Search } from '@element-plus/icons-vue'
import { stockFlows, stockPage, warehouseAll } from '@/api/inventory'

const loading = ref(false)
const rows = ref([])
const total = ref(0)
const warehouses = ref([])
const query = reactive({ page: 1, size: 20, keyword: '', warehouseId: null, lowStock: null })

const flowVisible = ref(false)
const flowLoading = ref(false)
const flows = ref([])
const flowMatName = ref('')

async function load() {
  loading.value = true
  try {
    const res = await stockPage(query)
    rows.value = res.list || []
    total.value = Number(res.total || 0)
  } finally {
    loading.value = false
  }
}

function search() { query.page = 1; load() }
function onPageChange(p) { query.page = p; load() }
function onSizeChange(s) { query.size = s; query.page = 1; load() }

async function showFlows(row) {
  flowMatName.value = row.materialName
  flowVisible.value = true
  flowLoading.value = true
  try {
    const res = await stockFlows({ materialId: row.materialId, warehouseId: row.warehouseId, page: 1, size: 100 })
    flows.value = res.list || []
  } finally {
    flowLoading.value = false
  }
}

onMounted(async () => {
  warehouses.value = (await warehouseAll()) || []
  load()
})
</script>

<style scoped>
.page { padding: 16px; }
.page-head { margin-bottom: 16px; }
.page-head h2 { margin: 0 0 4px; font-size: 20px; }
.sub { color: #909399; font-size: 13px; }
.filter-bar { display: flex; gap: 8px; margin-bottom: 12px; }
.tbl { width: 100%; }
.nm { font-weight: 500; }
.ct { color: #909399; font-size: 12px; }
.low { color: #e6a23c; font-weight: 600; }
.ml { margin-left: 4px; }
.pager { margin-top: 12px; display: flex; justify-content: flex-end; }
</style>
