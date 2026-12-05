<template>
  <div class="page">
    <h3 class="page-title">部门管理</h3>
    <p class="page-desc">
      部门决定「本部门及下级」这个数据范围的边界：角色选了该范围后，账号能看到
      <b>自己部门与全部下级部门</b>的人录的单据。部门不参与功能权限，只参与数据归属。
    </p>

    <div class="toolbar">
      <el-button type="primary" :icon="Plus" @click="openForm(null, null)">新增部门</el-button>
      <el-button :icon="Refresh" @click="reload">刷新</el-button>
      <div class="spacer"></div>
      <span class="hint">共 {{ count }} 个部门</span>
    </div>

    <el-table
      v-loading="loading"
      :data="tree"
      row-key="id"
      border
      default-expand-all
      :tree-props="{ children: 'children' }"
    >
      <el-table-column prop="name" label="部门名称" min-width="220" />
      <el-table-column prop="code" label="编码" width="120" />
      <el-table-column prop="leader" label="负责人" width="120" />
      <el-table-column label="人数" width="90" align="center">
        <template #default="{ row }">
          <el-tag v-if="Number(row.userCount) > 0" size="small" effect="plain">{{ row.userCount }}</el-tag>
          <span v-else class="muted">—</span>
        </template>
      </el-table-column>
      <el-table-column prop="sortNo" label="排序" width="80" align="center" />
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small">
            {{ row.status === 1 ? '启用' : '停用' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="220" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openForm(null, row)">新增下级</el-button>
          <el-button link type="primary" @click="openForm(row)">编辑</el-button>
          <el-button link type="danger" @click="onDelete(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="formVisible" :title="form.id ? '编辑部门' : '新增部门'" width="520px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="88px">
        <el-form-item label="上级部门">
          <el-tree-select
            v-model="form.parentId"
            :data="treeSelectData"
            :props="{ label: 'name', children: 'children', value: 'id' }"
            check-strictly
            clearable
            placeholder="留空为一级部门"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="部门名称" prop="name">
          <el-input v-model="form.name" maxlength="32" placeholder="如 维保组" />
        </el-form-item>
        <el-form-item label="编码">
          <el-input v-model="form.code" maxlength="32" placeholder="如 D001-1，可留空" />
        </el-form-item>
        <el-form-item label="负责人">
          <el-input v-model="form.leader" maxlength="32" placeholder="只记姓名" />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="form.sortNo" :min="0" :max="9999" controls-position="right" />
          <span class="muted" style="margin-left: 8px">数字越小越靠前</span>
        </el-form-item>
        <el-form-item label="状态">
          <el-switch v-model="form.status" :active-value="1" :inactive-value="0" active-text="启用" inactive-text="停用" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onSubmit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Refresh } from '@element-plus/icons-vue'
import { deptTree, createDept, updateDept, deleteDept } from '@/api/system'

const loading = ref(false)
const saving = ref(false)
const tree = ref([])
const formVisible = ref(false)
const formRef = ref(null)

const form = reactive({ id: null, parentId: null, name: '', code: '', leader: '', sortNo: 0, status: 1 })

const rules = {
  name: [{ required: true, message: '请输入部门名称', trigger: 'blur' }]
}

const count = computed(() => {
  const walk = (nodes) => nodes.reduce((n, x) => n + 1 + walk(x.children || []), 0)
  return walk(tree.value)
})

/** 编辑时要排掉自己与自己的下级，否则会把树改成环 */
const treeSelectData = computed(() => {
  const strip = (nodes) =>
    nodes
      .filter((n) => n.id !== form.id)
      .map((n) => ({ ...n, children: strip(n.children || []) }))
  return [{ id: 0, name: '（一级部门）', children: strip(tree.value) }]
})

async function reload() {
  loading.value = true
  try {
    tree.value = (await deptTree()) || []
  } finally {
    loading.value = false
  }
}

function openForm(row, parent) {
  formVisible.value = true
  if (row) {
    Object.assign(form, {
      id: row.id,
      parentId: row.parentId ? Number(row.parentId) : 0,
      name: row.name,
      code: row.code || '',
      leader: row.leader || '',
      sortNo: Number(row.sortNo || 0),
      status: row.status
    })
  } else {
    Object.assign(form, {
      id: null,
      parentId: parent ? Number(parent.id) : 0,
      name: '',
      code: '',
      leader: '',
      sortNo: 0,
      status: 1
    })
  }
}

async function onSubmit() {
  await formRef.value.validate().catch(() => {
    throw new Error('validate')
  })
  saving.value = true
  try {
    const payload = { ...form, parentId: form.parentId ? Number(form.parentId) : 0 }
    if (form.id) await updateDept(form.id, payload)
    else await createDept(payload)
    ElMessage.success('已保存')
    formVisible.value = false
    reload()
  } catch (e) {
    /* 错误提示由请求拦截器统一弹 */
  } finally {
    saving.value = false
  }
}

async function onDelete(row) {
  await ElMessageBox.confirm(
    `确定删除部门「${row.name}」吗？有下级部门或还有账号挂在下面时不能删。`,
    '删除部门',
    { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }
  )
  await deleteDept(row.id)
  ElMessage.success('已删除')
  reload()
}

onMounted(reload)
</script>

<style scoped>
.hint {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.muted {
  color: var(--el-text-color-placeholder);
}
</style>
