<template>
  <div class="page">
    <div class="page-head">
      <div class="head-left">
        <h2>仓库基础资料</h2>
        <span class="sub">库房 / 货位 / 物料分类 / 供应商</span>
      </div>
    </div>

    <el-tabs v-model="tab" @tab-change="onTab">
      <!-- 库房 -->
      <el-tab-pane label="库房" name="warehouse">
        <div class="tab-head">
          <el-button v-if="canWrite" type="primary" size="small" :icon="Plus" @click="whFormVisible = true">新增库房</el-button>
        </div>
        <el-table :data="warehouses" v-loading="whLoading" size="small" border>
          <el-table-column prop="code" label="编码" width="120" />
          <el-table-column prop="name" label="名称" width="140" />
          <el-table-column prop="manager" label="管理员" width="100" />
          <el-table-column prop="phone" label="电话" width="130" />
          <el-table-column prop="address" label="地址" min-width="160" />
          <el-table-column label="状态" width="70" align="center">
            <template #default="{ row }">
              <el-tag size="small" :type="row.active === 1 ? 'success' : 'info'">{{ row.active === 1 ? '启用' : '停用' }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="140" fixed="right">
            <template #default="{ row }">
              <el-button v-if="canWrite" link type="primary" @click="openWhForm(row)">编辑</el-button>
              <el-button link type="primary" @click="showLocations(row)">货位</el-button>
              <el-button v-if="canDelete" link type="danger" @click="deleteWh(row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <!-- 供应商 -->
      <el-tab-pane label="供应商" name="supplier">
        <div class="tab-head">
          <el-button v-if="canWrite" type="primary" size="small" :icon="Plus" @click="spFormVisible = true">新增供应商</el-button>
        </div>
        <el-table :data="suppliers" v-loading="spLoading" size="small" border>
          <el-table-column prop="code" label="编码" width="120" />
          <el-table-column prop="name" label="名称" min-width="160" />
          <el-table-column prop="contact" label="联系人" width="90" />
          <el-table-column prop="phone" label="电话" width="130" />
          <el-table-column label="状态" width="70" align="center">
            <template #default="{ row }">
              <el-tag size="small" :type="row.active === 1 ? 'success' : 'info'">{{ row.active === 1 ? '启用' : '停用' }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="140" fixed="right">
            <template #default="{ row }">
              <el-button v-if="canWrite" link type="primary" @click="openSpForm(row)">编辑</el-button>
              <el-button v-if="canDelete" link type="danger" @click="deleteSp(row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <!-- 分类 -->
      <el-tab-pane label="物料分类" name="category">
        <div class="tab-head">
          <el-button v-if="canWrite" type="primary" size="small" :icon="Plus" @click="catFormVisible = true">新增分类</el-button>
        </div>
        <el-table :data="categories" v-loading="catLoading" size="small" border row-key="id">
          <el-table-column prop="code" label="编码" width="140" />
          <el-table-column prop="name" label="名称" min-width="160" />
          <el-table-column label="操作" width="140" fixed="right">
            <template #default="{ row }">
              <el-button v-if="canWrite" link type="primary" @click="openCatForm(row)">编辑</el-button>
              <el-button v-if="canDelete" link type="danger" @click="deleteCat(row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>
    </el-tabs>

    <!-- 库房表单 -->
    <el-dialog v-model="whFormVisible" :title="whEdit ? '编辑库房' : '新增库房'" width="480px">
      <el-form label-width="80px">
        <el-form-item label="编码"><el-input v-model="whForm.code" placeholder="留空自动生成" /></el-form-item>
        <el-form-item label="名称" required><el-input v-model="whForm.name" /></el-form-item>
        <el-form-item label="管理员"><el-input v-model="whForm.manager" /></el-form-item>
        <el-form-item label="电话"><el-input v-model="whForm.phone" /></el-form-item>
        <el-form-item label="地址"><el-input v-model="whForm.address" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="whFormVisible = false">取消</el-button>
        <el-button type="primary" @click="saveWh">保存</el-button>
      </template>
    </el-dialog>

    <!-- 供应商表单 -->
    <el-dialog v-model="spFormVisible" :title="spEdit ? '编辑供应商' : '新增供应商'" width="480px">
      <el-form label-width="80px">
        <el-form-item label="编码"><el-input v-model="spForm.code" placeholder="留空自动生成" /></el-form-item>
        <el-form-item label="名称" required><el-input v-model="spForm.name" /></el-form-item>
        <el-form-item label="联系人"><el-input v-model="spForm.contact" /></el-form-item>
        <el-form-item label="电话"><el-input v-model="spForm.phone" /></el-form-item>
        <el-form-item label="地址"><el-input v-model="spForm.address" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="spFormVisible = false">取消</el-button>
        <el-button type="primary" @click="saveSp">保存</el-button>
      </template>
    </el-dialog>

    <!-- 分类表单 -->
    <el-dialog v-model="catFormVisible" :title="catEdit ? '编辑分类' : '新增分类'" width="480px">
      <el-form label-width="80px">
        <el-form-item label="编码" required><el-input v-model="catForm.code" /></el-form-item>
        <el-form-item label="名称" required><el-input v-model="catForm.name" /></el-form-item>
        <el-form-item label="父分类">
          <el-select v-model="catForm.parentId" clearable style="width: 100%" placeholder="无=顶级分类">
            <el-option v-for="c in categories" :key="c.id" :label="c.name" :value="c.id" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="catFormVisible = false">取消</el-button>
        <el-button type="primary" @click="saveCat">保存</el-button>
      </template>
    </el-dialog>

    <!-- 货位抽屉 -->
    <el-drawer v-model="locVisible" :title="`货位 - ${locWarehouseName}`" size="480px">
      <div class="tab-head">
        <el-button v-if="canWrite" type="primary" size="small" :icon="Plus" @click="locFormVisible = true">新增货位</el-button>
      </div>
      <el-table :data="locations" size="small" border>
        <el-table-column prop="code" label="编码" width="120" />
        <el-table-column prop="name" label="名称" min-width="140" />
        <el-table-column label="操作" width="140">
          <template #default="{ row }">
            <el-button v-if="canWrite" link type="primary" @click="openLocForm(row)">编辑</el-button>
            <el-button v-if="canDelete" link type="danger" @click="deleteLoc(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-drawer>

    <!-- 货位表单 -->
    <el-dialog v-model="locFormVisible" :title="locEdit ? '编辑货位' : '新增货位'" width="420px">
      <el-form label-width="80px">
        <el-form-item label="编码" required><el-input v-model="locForm.code" /></el-form-item>
        <el-form-item label="名称"><el-input v-model="locForm.name" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="locFormVisible = false">取消</el-button>
        <el-button type="primary" @click="saveLoc">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import {
  categoryCreate, categoryDelete, categoryTree, categoryUpdate,
  locationCreate, locationDelete, locationList, locationUpdate,
  supplierCreate, supplierDelete, supplierPage, supplierUpdate,
  warehouseCreate, warehouseDelete, warehousePage, warehouseUpdate
} from '@/api/inventory'
import { useUserStore } from '@/store/user'

const userStore = useUserStore()
const canWrite = computed(() => userStore.hasPerm('inventory', 'write'))
const canDelete = computed(() => userStore.hasPerm('inventory', 'delete'))

const tab = ref('warehouse')

const warehouses = ref([])
const whLoading = ref(false)
const whFormVisible = ref(false)
const whEdit = ref(null)
const whForm = reactive({})

const suppliers = ref([])
const spLoading = ref(false)
const spFormVisible = ref(false)
const spEdit = ref(null)
const spForm = reactive({})

const categories = ref([])
const catLoading = ref(false)
const catFormVisible = ref(false)
const catEdit = ref(null)
const catForm = reactive({})

const locations = ref([])
const locVisible = ref(false)
const locWarehouseName = ref('')
const locWarehouseId = ref(null)
const locFormVisible = ref(false)
const locEdit = ref(null)
const locForm = reactive({})

function onTab() {
  if (tab.value === 'warehouse') loadWarehouses()
  else if (tab.value === 'supplier') loadSuppliers()
  else if (tab.value === 'category') loadCategories()
}

async function loadWarehouses() {
  whLoading.value = true
  try {
    warehouses.value = (await warehousePage({ page: 1, size: 200 })).data.list
  } finally {
    whLoading.value = false
  }
}

async function loadSuppliers() {
  spLoading.value = true
  try {
    suppliers.value = (await supplierPage({ page: 1, size: 200 })).data.list
  } finally {
    spLoading.value = false
  }
}

async function loadCategories() {
  catLoading.value = true
  try {
    categories.value = (await categoryTree()).data
  } finally {
    catLoading.value = false
  }
}

// 库房
function openWhForm(row) {
  whEdit.value = row
  Object.keys(whForm).forEach((k) => delete whForm[k])
  if (row) Object.assign(whForm, { code: row.code, name: row.name, manager: row.manager, phone: row.phone, address: row.address })
  whFormVisible.value = true
}
async function saveWh() {
  if (!whForm.name) return ElMessage.warning('请填写名称')
  if (whEdit.value) await warehouseUpdate(whEdit.value.id, whForm)
  else await warehouseCreate(whForm)
  ElMessage.success('已保存')
  whFormVisible.value = false
  loadWarehouses()
}
async function deleteWh(row) {
  await ElMessageBox.confirm(`确定删除库房「${row.name}」吗？`, '提示', { type: 'warning' })
  await warehouseDelete(row.id)
  ElMessage.success('已删除')
  loadWarehouses()
}

// 供应商
function openSpForm(row) {
  spEdit.value = row
  Object.keys(spForm).forEach((k) => delete spForm[k])
  if (row) Object.assign(spForm, { code: row.code, name: row.name, contact: row.contact, phone: row.phone, address: row.address })
  spFormVisible.value = true
}
async function saveSp() {
  if (!spForm.name) return ElMessage.warning('请填写名称')
  if (spEdit.value) await supplierUpdate(spEdit.value.id, spForm)
  else await supplierCreate(spForm)
  ElMessage.success('已保存')
  spFormVisible.value = false
  loadSuppliers()
}
async function deleteSp(row) {
  await ElMessageBox.confirm(`确定删除供应商「${row.name}」吗？`, '提示', { type: 'warning' })
  await supplierDelete(row.id)
  ElMessage.success('已删除')
  loadSuppliers()
}

// 分类
function openCatForm(row) {
  catEdit.value = row
  Object.keys(catForm).forEach((k) => delete catForm[k])
  if (row) Object.assign(catForm, { code: row.code, name: row.name, parentId: row.parentId || null })
  else Object.assign(catForm, { parentId: null })
  catFormVisible.value = true
}
async function saveCat() {
  if (!catForm.code || !catForm.name) return ElMessage.warning('请填写编码和名称')
  if (catEdit.value) await categoryUpdate(catEdit.value.id, catForm)
  else await categoryCreate(catForm)
  ElMessage.success('已保存')
  catFormVisible.value = false
  loadCategories()
}
async function deleteCat(row) {
  await ElMessageBox.confirm(`确定删除分类「${row.name}」吗？`, '提示', { type: 'warning' })
  await categoryDelete(row.id)
  ElMessage.success('已删除')
  loadCategories()
}

// 货位
async function showLocations(row) {
  locWarehouseId.value = row.id
  locWarehouseName.value = row.name
  locVisible.value = true
  locations.value = (await locationList(row.id)).data
}
function openLocForm(row) {
  locEdit.value = row
  Object.keys(locForm).forEach((k) => delete locForm[k])
  if (row) Object.assign(locForm, { code: row.code, name: row.name })
  locFormVisible.value = true
}
async function saveLoc() {
  if (!locForm.code) return ElMessage.warning('请填写编码')
  const data = { ...locForm, warehouseId: locWarehouseId.value }
  if (locEdit.value) await locationUpdate(locEdit.value.id, data)
  else await locationCreate(data)
  ElMessage.success('已保存')
  locFormVisible.value = false
  locations.value = (await locationList(locWarehouseId.value)).data
}
async function deleteLoc(row) {
  await ElMessageBox.confirm(`确定删除货位「${row.code}」吗？`, '提示', { type: 'warning' })
  await locationDelete(row.id)
  ElMessage.success('已删除')
  locations.value = (await locationList(locWarehouseId.value)).data
}

onMounted(loadWarehouses)
</script>

<style scoped>
.page { padding: 16px; }
.page-head { margin-bottom: 16px; }
.page-head h2 { margin: 0 0 4px; font-size: 20px; }
.sub { color: #909399; font-size: 13px; }
.tab-head { display: flex; justify-content: flex-end; margin-bottom: 8px; }
</style>
