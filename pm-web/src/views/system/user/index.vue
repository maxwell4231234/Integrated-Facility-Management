<template>
  <div class="page">
    <h3 class="page-title">用户与权限</h3>
    <p class="page-desc">
      账号停用后不可登录。<b>角色</b>决定能做什么（查看 / 新增修改 / 删除作废 / 导出），
      角色上的<b>数据范围</b>决定能看谁的数据；<b>部门</b>就是数据范围的边界。
    </p>

    <div class="toolbar">
      <el-input v-model="query.keyword" placeholder="账号 / 姓名" clearable style="width: 220px" @keyup.enter="reload" />
      <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 120px" @change="reload">
        <el-option label="启用" :value="1" />
        <el-option label="停用" :value="0" />
      </el-select>
      <el-button type="primary" :icon="Search" @click="reload">查询</el-button>
      <div class="spacer"></div>
      <el-button type="success" :icon="Plus" @click="openForm(null)">新增用户</el-button>
    </div>

    <el-table v-loading="loading" :data="rows" border stripe>
      <el-table-column prop="username" label="登录账号" width="140" />
      <el-table-column prop="realName" label="姓名" width="120" />
      <el-table-column prop="post" label="岗位" width="140" />
      <el-table-column prop="deptName" label="部门" width="140">
        <template #default="{ row }">
          <span v-if="row.deptName">{{ row.deptName }}</span>
          <span v-else class="muted">未分配</span>
        </template>
      </el-table-column>
      <el-table-column prop="roleNames" label="角色" min-width="140" />
      <el-table-column prop="phone" label="联系电话" width="140" />
      <el-table-column label="状态" width="90">
        <template #default="{ row }">
          <el-tag :type="row.status === 1 ? 'success' : 'info'" size="small">
            {{ row.status === 1 ? '启用' : '停用' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="220" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openForm(row)">编辑</el-button>
          <el-button link type="warning" @click="onResetPwd(row)">重置密码</el-button>
          <el-button link :type="row.status === 1 ? 'danger' : 'success'" @click="onToggle(row)">
            {{ row.status === 1 ? '停用' : '启用' }}
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <div class="pager">
      <el-pagination
        v-model:current-page="query.page"
        v-model:page-size="query.size"
        :total="total"
        layout="total, prev, pager, next"
        @current-change="reload"
      />
    </div>

    <el-dialog v-model="formVisible" :title="form.id ? '编辑用户' : '新增用户'" width="560px">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="88px">
        <el-form-item label="登录账号" prop="username">
          <el-input v-model="form.username" :disabled="!!form.id" placeholder="英文/数字" />
        </el-form-item>
        <el-form-item label="姓名" prop="realName">
          <el-input v-model="form.realName" />
        </el-form-item>
        <el-form-item label="部门">
          <el-tree-select
            v-model="form.deptId"
            :data="deptTreeData"
            :props="{ label: 'name', children: 'children', value: 'id' }"
            check-strictly
            clearable
            placeholder="不选表示未分配（数据范围为本部门时看不到数据）"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="岗位">
          <el-input v-model="form.post" placeholder="如 机电工程师" />
        </el-form-item>
        <el-form-item label="联系电话">
          <el-input v-model="form.phone" />
        </el-form-item>
        <el-form-item label="角色">
          <el-select v-model="form.roleIds" multiple style="width: 100%">
            <el-option v-for="r in roles" :key="r.id" :label="r.name" :value="r.id" />
          </el-select>
        </el-form-item>
        <el-form-item :label="form.id ? '重置密码' : '初始密码'" :prop="form.id ? '' : 'password'">
          <el-input v-model="form.password" type="password" show-password :placeholder="form.id ? '留空表示不修改' : '至少 6 位'" />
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
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Search, Plus } from '@element-plus/icons-vue'
import { userPage, roleList, createUser, updateUser, resetUserPwd, toggleUserStatus, deptTree } from '@/api/system'

const loading = ref(false)
const saving = ref(false)
const rows = ref([])
const total = ref(0)
const roles = ref([])
const deptTreeData = ref([])
const formVisible = ref(false)
const formRef = ref()

const query = reactive({ page: 1, size: 20, keyword: '', status: '' })

const form = reactive({
  id: null, username: '', realName: '', post: '', phone: '', deptId: null, roleIds: [], password: '', status: 1
})

const rules = {
  username: [{ required: true, message: '请输入登录账号', trigger: 'blur' }],
  realName: [{ required: true, message: '请输入姓名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入初始密码', trigger: 'blur' }]
}

async function reload() {
  loading.value = true
  try {
    const data = await userPage(query)
    rows.value = data.list || []
    total.value = Number(data.total || 0)
  } finally {
    loading.value = false
  }
}

function openForm(row) {
  formVisible.value = true
  if (row) {
    Object.assign(form, {
      ...row,
      deptId: row.deptId ? Number(row.deptId) : null,
      password: '',
      roleIds: (row.roleIds || []).map(String)
    })
  } else {
    Object.assign(form, {
      id: null, username: '', realName: '', post: '', phone: '', deptId: null, roleIds: [], password: '', status: 1
    })
  }
}

async function onSubmit() {
  await formRef.value.validate().catch(() => {
    throw new Error('validate')
  })
  saving.value = true
  try {
    if (form.id) {
      await updateUser(form.id, form)
    } else {
      await createUser(form)
    }
    ElMessage.success('已保存')
    formVisible.value = false
    reload()
  } catch (e) {
    /* ignore */
  } finally {
    saving.value = false
  }
}

async function onResetPwd(row) {
  const { value } = await ElMessageBox.prompt(`为「${row.realName}」设置新密码`, '重置密码', {
    inputType: 'password',
    inputPattern: /^.{6,}$/,
    inputErrorMessage: '至少 6 位'
  })
  await resetUserPwd(row.id, value)
  ElMessage.success('密码已重置')
}

async function onToggle(row) {
  await toggleUserStatus(row.id, row.status === 1 ? 0 : 1)
  ElMessage.success('已更新')
  reload()
}

onMounted(async () => {
  roles.value = (await roleList()) || []
  deptTreeData.value = (await deptTree()) || []
  reload()
})
</script>

<style scoped>
.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 14px;
}
.muted {
  color: var(--el-text-color-placeholder);
}
</style>
