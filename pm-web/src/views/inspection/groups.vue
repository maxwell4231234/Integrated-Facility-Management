<template>
  <div class="page">
    <div class="page-head">
      <div class="head-left">
        <h2>点检分组</h2>
        <span class="sub">班组与成员维护；组长只在人员离职/停用时做转派兜底，不参与日常派单</span>
      </div>
      <div class="head-right">
        <el-button type="primary" :icon="Plus" @click="openCreate">新建分组</el-button>
      </div>
    </div>

    <div class="filter-bar">
      <el-input v-model="query.keyword" placeholder="编码 / 名称" clearable style="width: 200px"
                @keyup.enter="search" @clear="search" />
      <el-select v-model="query.active" placeholder="全部状态" clearable style="width: 120px" @change="search">
        <el-option label="仅启用" :value="1" />
        <el-option label="仅停用" :value="0" />
      </el-select>
      <el-button :icon="Search" @click="search">查询</el-button>
    </div>

    <el-table v-loading="loading" :data="rows" border stripe>
      <el-table-column prop="code" label="编码" width="110" />
      <el-table-column prop="name" label="分组名称" min-width="160" />
      <el-table-column prop="leaderName" label="组长" width="110">
        <template #default="{ row }">{{ row.leaderName || '—' }}</template>
      </el-table-column>
      <el-table-column prop="memberCount" label="成员数" width="90" align="center" />
      <el-table-column label="状态" width="90" align="center">
        <template #default="{ row }">
          <el-tag :type="row.active === 1 ? 'success' : 'info'" size="small">
            {{ row.active === 1 ? '启用' : '停用' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="remark" label="备注" min-width="160" show-overflow-tooltip />
      <el-table-column label="操作" width="150" fixed="right">
        <template #default="{ row }">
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

    <el-dialog v-model="dialog" :title="form.id ? '编辑分组' : '新建分组'" width="640px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-form-item label="分组编码">
          <el-input v-model="form.code" placeholder="留空自动生成 GRP-001" :disabled="!!form.id" />
        </el-form-item>
        <el-form-item label="分组名称" prop="name">
          <el-input v-model="form.name" maxlength="100" />
        </el-form-item>
        <el-form-item label="组长">
          <el-select v-model="form.leaderId" placeholder="可不填" clearable filterable style="width: 100%">
            <el-option v-for="u in users" :key="u.id" :label="`${u.realName || u.username}（${u.username}）`" :value="u.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="成员">
          <el-transfer v-model="form.memberIds" :data="userTransferData" filterable
                       :titles="['可选人员', '已选成员']"
                       filter-placeholder="搜索姓名或账号" />
        </el-form-item>
        <el-form-item label="启用">
          <el-switch v-model="form.active" :active-value="1" :inactive-value="0" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="500" show-word-limit />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Search } from '@element-plus/icons-vue'
import { userOptions } from '@/api/system'
import {
  insGroupCreate, insGroupDelete, insGroupGet, insGroupPage, insGroupUpdate
} from '@/api/inspection'

const loading = ref(false)
const saving = ref(false)
const dialog = ref(false)
const rows = ref([])
const total = ref(0)
const users = ref([])
const formRef = ref()

const query = reactive({ keyword: '', active: null, page: 1, size: 20 })

const blank = () => ({ id: null, code: '', name: '', leaderId: null, active: 1, remark: '', memberIds: [] })
const form = ref(blank())
const rules = { name: [{ required: true, message: '请输入分组名称', trigger: 'blur' }] }

const userTransferData = computed(() => users.value.map((u) => ({
  key: u.id,
  label: `${u.realName || u.username}（${u.username}）`
})))

async function load() {
  loading.value = true
  try {
    const data = await insGroupPage(query)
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

async function openCreate() {
  form.value = blank()
  dialog.value = true
}

async function openEdit(row) {
  const d = await insGroupGet(row.id)
  form.value = {
    id: d.id,
    code: d.code,
    name: d.name,
    leaderId: d.leaderId,
    active: d.active,
    remark: d.remark,
    memberIds: d.memberIds || []
  }
  dialog.value = true
}

async function submit() {
  await formRef.value.validate()
  saving.value = true
  try {
    if (form.value.id) {
      await insGroupUpdate(form.value.id, form.value)
    } else {
      await insGroupCreate(form.value)
    }
    ElMessage.success('已保存')
    dialog.value = false
    load()
  } finally {
    saving.value = false
  }
}

async function remove(row) {
  await ElMessageBox.confirm(`确定删除分组「${row.name}」？成员关系一并清除。`, '提示', { type: 'warning' })
  await insGroupDelete(row.id)
  ElMessage.success('已删除')
  load()
}

onMounted(async () => {
  users.value = await userOptions()
  load()
})
</script>
