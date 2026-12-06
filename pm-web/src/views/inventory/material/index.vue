<template>
  <div class="page">
    <div class="page-head">
      <div class="head-left">
        <h2>物料档案</h2>
        <span class="sub">一物一码，备件 / 物料 / 工具 / 耗材</span>
      </div>
      <div class="head-right">
        <el-button v-if="canImport" @click="openImport">导入</el-button>
        <el-button v-if="canImport" @click="downloadTemplate">模板</el-button>
        <el-button v-if="canExport" @click="onExport">导出</el-button>
        <el-button v-if="canWrite" type="primary" :icon="Plus" @click="openForm(null)">新增物料</el-button>
      </div>
    </div>

    <div class="filter-bar">
      <el-input v-model="query.keyword" placeholder="编码 / 名称 / 规格" clearable style="width: 200px"
                @keyup.enter="search" @clear="search" />
      <el-select v-model="query.kind" placeholder="全部类别" clearable style="width: 120px" @change="search">
        <el-option v-for="k in kinds" :key="k.value" :label="k.label" :value="k.value" />
      </el-select>
      <el-select v-model="query.lowStock" placeholder="库存状态" clearable style="width: 120px" @change="search">
        <el-option label="只看低库存" :value="true" />
      </el-select>
      <el-button :icon="Search" @click="search">查询</el-button>
    </div>

    <el-table :data="rows" v-loading="loading" size="small" border class="tbl" empty-text="还没有物料，点右上角新增">
      <el-table-column prop="code" label="编码" width="110" />
      <el-table-column label="物料名称" min-width="150">
        <template #default="{ row }">
          <div class="nm">{{ row.name }}</div>
          <div class="ct">{{ row.spec || '—' }}</div>
        </template>
      </el-table-column>
      <el-table-column prop="kindLabel" label="类别" width="76" align="center">
        <template #default="{ row }">
          <el-tag size="small" effect="plain">{{ row.kindLabel }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="unit" label="单位" width="56" align="center" />
      <el-table-column label="参考单价" width="90" align="right">
        <template #default="{ row }">{{ row.refPrice != null ? '¥' + row.refPrice : '—' }}</template>
      </el-table-column>
      <el-table-column label="库存" width="120" align="center">
        <template #default="{ row }">
          <span :class="{ 'low': row.lowStock }">{{ row.totalQty ?? 0 }}</span>
          <el-tag v-if="row.lowStock" size="small" type="warning" class="ml">低</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="minStock" label="安全库存" width="80" align="center" />
      <el-table-column label="状态" width="64" align="center">
        <template #default="{ row }">
          <el-tag size="small" :type="row.active === 1 ? 'success' : 'info'" effect="plain">
            {{ row.active === 1 ? '启用' : '停用' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="120" fixed="right">
        <template #default="{ row }">
          <el-button v-if="canWrite" link type="primary" @click="openForm(row)">编辑</el-button>
          <el-button v-if="canDelete" link type="danger" @click="onDelete(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <div class="pager">
      <el-pagination :current-page="query.page" :page-size="query.size" :total="Number(total) || 0"
                     :page-sizes="[20, 50, 100]" layout="total, sizes, prev, pager, next, jumper"
                     @update:current-page="onPageChange" @update:page-size="onSizeChange" />
    </div>

    <el-dialog v-model="formVisible" :title="editRow ? '编辑物料' : '新增物料'" width="560px">
      <el-form :model="form" label-width="90px">
        <el-form-item label="编码">
          <el-input v-model="form.code" placeholder="留空自动生成 MTL-0001" />
        </el-form-item>
        <el-form-item label="名称" required>
          <el-input v-model="form.name" />
        </el-form-item>
        <el-form-item label="类别">
          <el-select v-model="form.kind" style="width: 100%">
            <el-option v-for="k in kinds" :key="k.value" :label="k.label" :value="k.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="规格型号">
          <el-input v-model="form.spec" />
        </el-form-item>
        <el-form-item label="单位">
          <el-input v-model="form.unit" placeholder="件" />
        </el-form-item>
        <el-form-item label="参考单价">
          <el-input-number v-model="form.refPrice" :min="0" :precision="2" style="width: 100%" />
        </el-form-item>
        <el-form-item label="安全库存">
          <el-input-number v-model="form.minStock" :min="0" :precision="2" style="width: 100%" />
        </el-form-item>
        <el-form-item label="保质期(天)">
          <el-input-number v-model="form.shelfLifeDays" :min="0" style="width: 100%" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onSave">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="importVisible" title="Excel 导入物料" width="560px" destroy-on-close>
      <el-upload drag :show-file-list="false" :http-request="onImportUpload" :disabled="importing">
        <el-icon class="el-icon--upload"><UploadFilled /></el-icon>
        <div class="el-upload__text">拖拽 Excel 到此处，或<em>点击上传</em></div>
        <template #tip>
          <div class="el-upload__tip">支持 .xlsx / .xls，先下载模板按列填写</div>
        </template>
      </el-upload>
      <div class="import-opts">
        <el-checkbox v-model="importOverwrite">已存在编号时覆盖更新</el-checkbox>
      </div>
      <div v-if="importResult" class="import-result">
        <div class="result-line">共 {{ importResult.total }} 行 · 新建 {{ importResult.created }} · 更新 {{ importResult.updated }} · 跳过 {{ importResult.skipped }}</div>
        <div v-if="importResult.errors?.length" class="result-errors">
          <div v-for="(e, i) in importResult.errors" :key="i" class="err-line">第 {{ e.row }} 行{{ e.field ? '（' + e.field + '）' : '' }}：{{ e.message }}</div>
        </div>
      </div>
      <template #footer>
        <el-button @click="importVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Search, UploadFilled } from '@element-plus/icons-vue'
import {
  meta, materialCreate, materialDelete, materialExport, materialImport,
  materialPage, materialTemplate, materialUpdate
} from '@/api/inventory'
import { useUserStore } from '@/store/user'

const userStore = useUserStore()
const canWrite = computed(() => userStore.hasPerm('inventory', 'write'))
const canDelete = computed(() => userStore.hasPerm('inventory', 'delete'))
const canExport = computed(() => userStore.hasPerm('inventory', 'export'))
const canImport = computed(() => userStore.hasPerm('inventory', 'import'))

const loading = ref(false)
const rows = ref([])
const total = ref(0)
const kinds = ref([])
const query = reactive({ page: 1, size: 20, keyword: '', kind: '', lowStock: null })

const formVisible = ref(false)
const saving = ref(false)
const editRow = ref(null)
const form = reactive({})

async function load() {
  loading.value = true
  try {
    const res = await materialPage(query)
    rows.value = res.list || []
    total.value = Number(res.total || 0)
  } finally {
    loading.value = false
  }
}

function search() {
  query.page = 1
  load()
}

function onPageChange(p) { query.page = p; load() }
function onSizeChange(s) { query.size = s; query.page = 1; load() }

function openForm(row) {
  editRow.value = row
  Object.keys(form).forEach((k) => delete form[k])
  if (row) {
    Object.assign(form, {
      code: row.code, name: row.name, kind: row.kind, spec: row.spec, unit: row.unit,
      refPrice: row.refPrice, minStock: row.minStock, shelfLifeDays: row.shelfLifeDays,
      remark: row.remark
    })
  } else {
    Object.assign(form, { kind: 'MATERIAL', unit: '件', minStock: 0 })
  }
  formVisible.value = true
}

async function onSave() {
  if (!form.name) return ElMessage.warning('请填写物料名称')
  saving.value = true
  try {
    if (editRow.value) {
      await materialUpdate(editRow.value.id, form)
    } else {
      await materialCreate(form)
    }
    ElMessage.success('保存成功')
    formVisible.value = false
    load()
  } finally {
    saving.value = false
  }
}

async function onDelete(row) {
  await ElMessageBox.confirm(`确定删除物料「${row.name}」吗？`, '提示', { type: 'warning' })
  await materialDelete(row.id)
  ElMessage.success('已删除')
  load()
}

// ---------------------------------------------------------------- 导入导出
const importVisible = ref(false)
const importing = ref(false)
const importOverwrite = ref(false)
const importResult = ref(null)

function onExport() {
  materialExport(query)
}

function downloadTemplate() {
  materialTemplate()
}

function openImport() {
  importResult.value = null
  importOverwrite.value = false
  importVisible.value = true
}

async function onImportUpload({ file }) {
  importing.value = true
  importResult.value = null
  try {
    importResult.value = await materialImport(file, importOverwrite.value)
    ElMessage.success('导入完成')
    load()
  } finally {
    importing.value = false
  }
}

onMounted(async () => {
  const m = await meta()
  kinds.value = m.kinds || []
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
.low { color: #e6a23c; font-weight: 600; }
.ml { margin-left: 4px; }
.pager { margin-top: 12px; display: flex; justify-content: flex-end; }
.import-opts { margin-top: 12px; }
.import-result { margin-top: 12px; padding: 10px; background: #f5f7fa; border-radius: 4px; }
.result-line { font-size: 13px; font-weight: 500; }
.result-errors { margin-top: 8px; max-height: 180px; overflow: auto; }
.err-line { font-size: 12px; color: #f56c6c; line-height: 1.7; }
</style>
