<template>
  <div class="page">
    <div class="page-head">
      <div class="head-left">
        <h2>点检模板</h2>
        <span class="sub">一个模板多个版本；发布后只读，改版走「另存新版本」，生效时间默认次日 00:00</span>
      </div>
      <div class="head-right">
        <el-button type="primary" :icon="Plus" @click="openCreate">新建模板</el-button>
      </div>
    </div>

    <div class="filter-bar">
      <el-input v-model="query.keyword" placeholder="编码 / 名称" clearable style="width: 200px"
                @keyup.enter="search" @clear="search" />
      <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 130px" @change="search">
        <el-option v-for="(label, code) in dicts.tplStatuses" :key="code" :label="label" :value="code" />
      </el-select>
      <el-button :icon="Search" @click="search">查询</el-button>
    </div>

    <el-table v-loading="loading" :data="rows" border stripe>
      <el-table-column prop="code" label="编码" width="110" />
      <el-table-column prop="name" label="模板名称" min-width="180" show-overflow-tooltip />
      <el-table-column label="状态" width="100" align="center">
        <template #default="{ row }">
          <el-tag :type="row.status === 'PUBLISHED' ? 'success' : row.status === 'ARCHIVED' ? 'info' : 'warning'" size="small">
            {{ row.statusLabel }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="版本" width="150" align="center">
        <template #default="{ row }">
          <span class="ver">共 {{ row.verCount }} 个</span>
          <span v-if="row.publishedVerNo" class="ver-pub">已发布 v{{ row.publishedVerNo }}</span>
          <span v-else class="ver-none">未发布</span>
        </template>
      </el-table-column>
      <el-table-column prop="remark" label="备注" min-width="150" show-overflow-tooltip />
      <el-table-column label="操作" width="250" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openVersions(row)">版本</el-button>
          <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
          <el-button link type="danger" @click="remove(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination class="pager" background layout="total, sizes, prev, pager, next"
                   :total="total" :current-page="query.page" :page-size="query.size"
                   :page-sizes="[20, 50, 100]"
                   @current-change="(p) => { query.page = p; load() }"
                   @size-change="(s) => { query.size = s; query.page = 1; load() }" />

    <!-- 模板壳编辑 -->
    <el-dialog v-model="dialog" :title="form.id ? '编辑模板' : '新建模板'" width="560px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-form-item label="模板编码">
          <el-input v-model="form.code" placeholder="留空自动生成 TPL-001" :disabled="!!form.id" />
        </el-form-item>
        <el-form-item label="模板名称" prop="name">
          <el-input v-model="form.name" maxlength="100" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="3" maxlength="500" show-word-limit />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
      </template>
    </el-dialog>

    <!-- 版本抽屉 -->
    <el-drawer v-model="drawer" :title="`版本 · ${current ? current.name : ''}`" size="720px" destroy-on-close>
      <div class="drawer-bar">
        <span class="sub">只有草稿能改；已发布版本一律只读，改内容请先「另存新版本」</span>
        <el-button type="primary" :icon="Plus" @click="createVersion">另存新版本</el-button>
      </div>
      <el-table :data="versions" border stripe>
        <el-table-column label="版本" width="90" align="center">
          <template #default="{ row }">v{{ row.verNo }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === 'PUBLISHED' ? 'success' : row.status === 'ARCHIVED' ? 'info' : 'warning'" size="small">
              {{ row.statusLabel }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="itemCount" label="项目数" width="90" align="center" />
        <el-table-column label="生效时间" width="170">
          <template #default="{ row }">{{ fmt(row.effectiveFrom) || '—' }}</template>
        </el-table-column>
        <el-table-column prop="changeNote" label="版本说明" min-width="140" show-overflow-tooltip />
        <el-table-column label="操作" width="220" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openEditor(row)">{{ row.editable ? '编排' : '查看' }}</el-button>
            <el-button v-if="row.editable" link type="success" @click="openPublish(row)">发布</el-button>
            <el-button v-if="row.status === 'PUBLISHED'" link type="warning" @click="archive(row)">归档</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-drawer>

    <!-- 发布 -->
    <el-dialog v-model="publishDialog" title="发布版本" width="520px" destroy-on-close>
      <el-form ref="pubFormRef" :model="publishForm" :rules="pubRules" label-width="96px">
        <el-form-item label="版本">
          <span>v{{ publishForm.verNo }}</span>
        </el-form-item>
        <el-form-item label="生效时间" prop="effectiveFrom">
          <el-date-picker v-model="publishForm.effectiveFrom" type="datetime" style="width: 100%"
                          :default-time="new Date(2000, 0, 1, 0, 0, 0)"
                          placeholder="留空 = 次日 00:00" />
          <div class="hint">不填默认次日 00:00；今天已生成的任务仍用旧版本</div>
        </el-form-item>
        <el-form-item label="版本说明" prop="changeNote">
          <el-input v-model="publishForm.changeNote" type="textarea" :rows="3" maxlength="500" show-word-limit
                    placeholder="这一版改了什么，会写进版本记录" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="publishDialog = false">取消</el-button>
        <el-button type="primary" :loading="publishing" @click="doPublish">确认发布</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Search } from '@element-plus/icons-vue'
import {
  insDicts, insTplCreate, insTplCreateVersion, insTplDelete, insTplPage, insTplUpdate,
  insTplVersions, insVerArchive, insVerPublish
} from '@/api/inspection'

const router = useRouter()
const loading = ref(false)
const saving = ref(false)
const publishing = ref(false)
const dialog = ref(false)
const drawer = ref(false)
const publishDialog = ref(false)
const rows = ref([])
const versions = ref([])
const total = ref(0)
const current = ref(null)
const dicts = ref({ tplStatuses: {} })
const formRef = ref()
const pubFormRef = ref()

const query = reactive({ keyword: '', status: null, page: 1, size: 20 })
const blank = () => ({ id: null, code: '', name: '', remark: '' })
const form = ref(blank())
const rules = { name: [{ required: true, message: '请输入模板名称', trigger: 'blur' }] }

const publishForm = ref({ verId: null, verNo: null, effectiveFrom: null, changeNote: '' })
const pubRules = {
  changeNote: [{ required: true, message: '版本说明必填', trigger: 'blur' }]
}

const fmt = (s) => (s ? String(s).replace('T', ' ').slice(0, 16) : '')

async function load() {
  loading.value = true
  try {
    const data = await insTplPage(query)
    rows.value = data.list
    total.value = Number(data.total)
  } finally {
    loading.value = false
  }
}

function search() {
  query.page = 1
  load()
}

function openCreate() {
  form.value = blank()
  dialog.value = true
}

function openEdit(row) {
  form.value = { id: row.id, code: row.code, name: row.name, remark: row.remark }
  dialog.value = true
}

async function submit() {
  await formRef.value.validate()
  saving.value = true
  try {
    if (form.value.id) {
      await insTplUpdate(form.value.id, form.value)
    } else {
      const id = await insTplCreate(form.value)
      ElMessage.success('已创建，并自带一个 v1 草稿')
      dialog.value = false
      load()
      const created = rows.value.find((x) => Number(x.id) === Number(id))
      if (created) openVersions(created)
      return
    }
    ElMessage.success('已保存')
    dialog.value = false
    load()
  } finally {
    saving.value = false
  }
}

async function openVersions(row) {
  current.value = row
  versions.value = await insTplVersions(row.id)
  drawer.value = true
}

async function createVersion() {
  await insTplCreateVersion(current.value.id)
  ElMessage.success('已另存新版本（草稿）')
  versions.value = await insTplVersions(current.value.id)
  load()
}

function openEditor(ver) {
  router.push({ path: '/inspection/template-editor', query: { tplId: current.value.id, verId: ver.id } })
}

function openPublish(ver) {
  publishForm.value = { verId: ver.id, verNo: ver.verNo, effectiveFrom: null, changeNote: '' }
  publishDialog.value = true
}

async function doPublish() {
  await pubFormRef.value.validate()
  publishing.value = true
  try {
    await insVerPublish(publishForm.value.verId, {
      effectiveFrom: publishForm.value.effectiveFrom,
      changeNote: publishForm.value.changeNote
    })
    ElMessage.success('已发布')
    publishDialog.value = false
    versions.value = await insTplVersions(current.value.id)
    load()
  } finally {
    publishing.value = false
  }
}

async function archive(ver) {
  await ElMessageBox.confirm(`归档 v${ver.verNo} 后不能再被计划取到；已生成的任务不受影响。`, '提示', { type: 'warning' })
  await insVerArchive(ver.id)
  ElMessage.success('已归档')
  versions.value = await insTplVersions(current.value.id)
  load()
}

async function remove(row) {
  await ElMessageBox.confirm(`确定删除模板「${row.name}」？发布过的模板不允许删除。`, '提示', { type: 'warning' })
  await insTplDelete(row.id)
  ElMessage.success('已删除')
  load()
}

onMounted(async () => {
  dicts.value = await insDicts()
  load()
})
</script>

<style scoped>
.ver { color: var(--el-text-color-secondary); font-size: 12px; }
.ver-pub { margin-left: 8px; color: var(--el-color-success); font-size: 12px; }
.ver-none { margin-left: 8px; color: var(--el-color-warning); font-size: 12px; }
.drawer-bar { display: flex; align-items: center; justify-content: space-between; margin-bottom: 12px; }
.hint { color: var(--el-text-color-secondary); font-size: 12px; }
</style>
