<template>
  <el-dialog :model-value="modelValue" title="类别管理" width="720px" destroy-on-close append-to-body
             @update:model-value="(v) => emit('update:modelValue', v)" @open="load">
    <div class="cm-head">
      <span class="cm-tip">类别可自定义；停用后新建/编辑文件不可选，历史文件仍显示类别名。已被文件使用的类别不能删除。</span>
      <el-button v-if="canWrite" type="primary" size="small" :icon="Plus" @click="openForm()">新增类别</el-button>
    </div>
    <el-table :data="list" v-loading="loading" size="small" border class="tbl">
      <el-table-column prop="sortNo" label="排序" width="62" align="center" />
      <el-table-column prop="name" label="类别名称" min-width="130">
        <template #default="{ row }">
          <span class="nm">{{ row.name }}</span>
        </template>
      </el-table-column>
      <el-table-column prop="code" label="编码" width="104" />
      <el-table-column label="引用文件" width="82" align="center">
        <template #default="{ row }">{{ num(row.usedCount) }}</template>
      </el-table-column>
      <el-table-column label="状态" width="72" align="center">
        <template #default="{ row }">
          <el-tag size="small" :type="row.active === 1 ? 'success' : 'info'" effect="plain">
            {{ row.active === 1 ? '启用' : '停用' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="备注" min-width="110">
        <template #default="{ row }">
          <span class="sub">{{ row.remark || '—' }}</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="138" align="center">
        <template #default="{ row }">
          <el-button v-if="canWrite" link type="primary" @click="openForm(row)">编辑</el-button>
          <el-button v-if="canWrite" link type="primary" @click="onToggle(row)">
            {{ row.active === 1 ? '停用' : '启用' }}
          </el-button>
          <el-button v-if="canDelete" link type="danger" @click="onRemove(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>
    <div v-if="!loading && !list.length" class="cm-empty">还没有类别，点右上角「新增类别」建一个。</div>

    <!-- 新增 / 编辑 -->
    <el-dialog v-model="formVisible" :title="form.id ? '编辑类别' : '新增类别'" width="440px" destroy-on-close append-to-body>
      <el-form label-width="100px" class="cm-form">
        <el-form-item label="类别名称" required>
          <el-input v-model="form.name" maxlength="32" show-word-limit placeholder="如：安全管理制度" @keyup.enter="onSave" />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="form.sortNo" :min="0" :max="9999" controls-position="right" style="width: 140px" />
        </el-form-item>
        <el-form-item label="状态">
          <el-switch v-model="form.active" :active-value="1" :inactive-value="0" active-text="启用" inactive-text="停用" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="500" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onSave">保存</el-button>
      </template>
    </el-dialog>
  </el-dialog>
</template>

<script setup>
import { computed, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import * as api from '@/api/doc'
import { useUserStore } from '@/store/user'

const props = defineProps({ modelValue: Boolean })
const emit = defineEmits(['update:modelValue', 'changed'])

const userStore = useUserStore()
const canWrite = computed(() => userStore.hasPerm('doc', 'write'))
const canDelete = computed(() => userStore.hasPerm('doc', 'delete'))

const num = (v) => Number(v || 0)
const list = ref([])
const loading = ref(false)
const saving = ref(false)
const formVisible = ref(false)
const form = reactive({ id: null, name: '', sortNo: 100, active: 1, remark: '' })

async function load() {
  loading.value = true
  try {
    list.value = (await api.categoryList(true)) || []
  } catch (e) {
    /* 请求拦截器已提示 */
  } finally {
    loading.value = false
  }
}

function openForm(row) {
  Object.assign(form, row
    ? { id: row.id, name: row.name, sortNo: row.sortNo ?? 100, active: row.active === 0 ? 0 : 1, remark: row.remark || '' }
    : { id: null, name: '', sortNo: 100, active: 1, remark: '' })
  formVisible.value = true
}

async function onSave() {
  if (!form.name || !form.name.trim()) {
    ElMessage.warning('请填写类别名称')
    return
  }
  saving.value = true
  try {
    const payload = { name: form.name.trim(), sortNo: form.sortNo, active: form.active, remark: form.remark || null }
    if (form.id) {
      await api.categoryUpdate(form.id, payload)
    } else {
      await api.categoryCreate(payload)
    }
    ElMessage.success('已保存')
    formVisible.value = false
    await load()
    emit('changed')
  } catch (e) {
    /* 请求拦截器已提示（重名 1009 等） */
  } finally {
    saving.value = false
  }
}

async function onToggle(row) {
  try {
    await api.categoryUpdate(row.id, {
      name: row.name,
      sortNo: row.sortNo ?? 100,
      active: row.active === 1 ? 0 : 1,
      remark: row.remark || null
    })
    ElMessage.success(row.active === 1 ? '已停用' : '已启用')
    await load()
    emit('changed')
  } catch (e) { /* 请求拦截器已提示 */ }
}

async function onRemove(row) {
  const ok = await ElMessageBox.confirm(
    `确认删除类别「${row.name}」？已被文件使用的类别不能删除（会提示改为停用），删除后不可恢复。`,
    '删除类别',
    { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
  ).catch(() => false)
  if (!ok) return
  try {
    await api.categoryRemove(row.id)
    ElMessage.success('已删除')
    await load()
    emit('changed')
  } catch (e) { /* 请求拦截器已提示（被引用 1009） */ }
}
</script>

<style scoped>
.cm-head { display: flex; align-items: center; justify-content: space-between; gap: 12px; margin-bottom: 10px; }
.cm-tip { font-size: 12px; color: #909399; line-height: 1.5; }
.tbl { font-size: 13px; }
.tbl :deep(.el-table__cell .cell .el-button) { font-size: 12px; padding: 0; }
.nm { font-weight: 500; }
.sub { font-size: 12px; color: #909399; }
.cm-empty { padding: 14px 0; text-align: center; font-size: 12px; color: #c0c4cc; }
.cm-form { margin-top: 4px; }
</style>
