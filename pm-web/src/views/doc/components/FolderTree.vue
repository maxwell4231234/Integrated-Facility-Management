<template>
  <div class="folder-tree">
    <div class="ft-head">
      <span class="ft-title">文件夹</span>
      <el-button v-if="canWrite" link type="primary" size="small" :icon="Plus" @click="openCreate()">新建</el-button>
    </div>

    <el-tree ref="treeRef" :data="treeData" node-key="id" :props="{ label: 'label', children: 'children' }"
             default-expand-all highlight-current :expand-on-click-node="false"
             :current-node-key="currentKey" class="ft-body" @node-click="onNodeClick">
      <template #default="{ data }">
        <div class="ft-node" :class="{ virtual: data.virtual }">
          <el-icon class="ft-ico"><Folder v-if="!data.virtual" /><Files v-else /></el-icon>
          <span class="ft-name" :title="data.label">{{ data.label }}</span>
          <span class="ft-cnt">{{ data.count }}</span>
          <span v-if="!data.virtual && (canWrite || canDelete)" class="ft-more" @click.stop>
            <el-dropdown trigger="click" @command="(cmd) => onCommand(cmd, data)">
              <el-icon class="ft-more-ico"><MoreFilled /></el-icon>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item v-if="canWrite" command="child">新建子文件夹</el-dropdown-item>
                  <el-dropdown-item v-if="canWrite" command="rename">重命名</el-dropdown-item>
                  <el-dropdown-item v-if="canWrite" command="move">移动到…</el-dropdown-item>
                  <el-dropdown-item v-if="canDelete" command="remove" divided>删除</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </span>
        </div>
      </template>
    </el-tree>

    <!-- 新建 / 重命名 -->
    <el-dialog v-model="formVisible" :title="formTitle" width="440px" destroy-on-close append-to-body>
      <el-form label-width="100px" class="ft-form">
        <el-form-item label="文件夹名称" required>
          <el-input v-model="form.name" maxlength="50" show-word-limit placeholder="如：安全管理制度"
                    @keyup.enter="onSave" />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="form.sortNo" :min="0" :max="9999" controls-position="right" style="width: 140px" />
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

    <!-- 移动到… -->
    <el-dialog v-model="moveVisible" title="移动文件夹" width="440px" destroy-on-close append-to-body>
      <div class="mv-tip">将「{{ moveNode?.label }}」移动到：</div>
      <el-tree-select v-model="moveTarget" :data="moveOptions" check-strictly node-key="id"
                      placeholder="选择目标上级文件夹" style="width: 100%" :render-after-expand="false" />
      <div class="mv-hint">不能移动到自身或自己的子文件夹下；移动后其子文件夹层级随之调整（最多 5 级）。</div>
      <template #footer>
        <el-button @click="moveVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" :disabled="!moveTarget" @click="onMoveSave">确认移动</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Files, Folder, MoreFilled, Plus } from '@element-plus/icons-vue'
import * as api from '@/api/doc'

const props = defineProps({
  folders: { type: Array, default: () => [] },
  allCount: { type: Number, default: 0 },
  rootCount: { type: Number, default: 0 },
  currentKey: { type: String, default: '__all__' },
  canWrite: Boolean,
  canDelete: Boolean
})
const emit = defineEmits(['select', 'refresh'])

const treeRef = ref(null)
const saving = ref(false)

function mapFolder(f) {
  return {
    id: String(f.id),
    label: f.name,
    count: Number(f.totalCount ?? 0),
    sortNo: f.sortNo ?? 0,
    remark: f.remark || '',
    virtual: false,
    children: (f.children || []).map(mapFolder)
  }
}

const treeData = computed(() => {
  const out = [
    { id: '__all__', label: '全部文件', count: Number(props.allCount || 0), virtual: true, children: [] },
    { id: '__root__', label: '未分类文件', count: Number(props.rootCount || 0), virtual: true, children: [] }
  ]
  for (const f of props.folders || []) {
    out.push(mapFolder(f))
  }
  return out
})

function syncCurrentKey() {
  nextTick(() => treeRef.value?.setCurrentKey(props.currentKey))
}
watch(() => props.currentKey, syncCurrentKey)
watch(() => props.folders, syncCurrentKey, { deep: false })
onMounted(syncCurrentKey)

function onNodeClick(data) {
  emit('select', data.id)
}

// ---------------------------------------------------------------- 新建 / 重命名

const formVisible = ref(false)
const formMode = ref('create')
const form = reactive({ id: '', parentId: '0', name: '', sortNo: 0, remark: '' })
const formTitle = computed(() => (formMode.value === 'rename' ? '重命名文件夹' : formMode.value === 'child' ? '新建子文件夹' : '新建文件夹'))

function openCreate(parentId) {
  const cur = props.currentKey
  const pid = parentId !== undefined ? String(parentId) : (cur.startsWith('__') ? '0' : cur)
  formMode.value = pid !== '0' ? 'child' : 'create'
  Object.assign(form, { id: '', parentId: pid, name: '', sortNo: 0, remark: '' })
  formVisible.value = true
}

function openRename(data) {
  formMode.value = 'rename'
  Object.assign(form, { id: data.id, parentId: '0', name: data.label, sortNo: data.sortNo ?? 0, remark: data.remark || '' })
  formVisible.value = true
}

async function onSave() {
  if (!form.name || !form.name.trim()) {
    ElMessage.warning('请填写文件夹名称')
    return
  }
  saving.value = true
  try {
    if (formMode.value === 'rename') {
      await api.folderUpdate(form.id, { name: form.name.trim(), sortNo: form.sortNo, remark: form.remark || null })
      ElMessage.success('已重命名')
    } else {
      await api.folderCreate({
        name: form.name.trim(),
        parentId: Number(form.parentId || 0),
        sortNo: form.sortNo,
        remark: form.remark || null
      })
      ElMessage.success('已新建文件夹')
    }
    formVisible.value = false
    emit('refresh')
  } catch (e) {
    /* 请求拦截器已提示 */
  } finally {
    saving.value = false
  }
}

// ---------------------------------------------------------------- 移动

const moveVisible = ref(false)
const moveNode = ref(null)
const moveTarget = ref('')

function collectDescIds(node, set) {
  set.add(node.id)
  for (const c of node.children || []) {
    collectDescIds(c, set)
  }
}

const moveOptions = computed(() => {
  const excluded = new Set()
  if (moveNode.value) collectDescIds(moveNode.value, excluded)
  const roots = []
  const walk = (list) => {
    for (const f of list || []) {
      if (excluded.has(String(f.id))) continue
      roots.push({
        id: String(f.id),
        label: f.name,
        children: (f.children || []).map((c) => mapFolder(c))
      })
    }
  }
  walk(props.folders)
  return [{ id: '0', label: '未分类文件（根目录）', children: roots }]
})

function onCommand(cmd, data) {
  if (cmd === 'child') {
    openCreate(data.id)
  } else if (cmd === 'rename') {
    openRename(data)
  } else if (cmd === 'move') {
    moveNode.value = data
    moveTarget.value = ''
    moveVisible.value = true
  } else if (cmd === 'remove') {
    onRemove(data)
  }
}

async function onRemove(data) {
  const ok = await ElMessageBox.confirm(
    `确认删除空文件夹「${data.label}」？文件夹下还有文件或子文件夹时不能删除，请先移走。`,
    '删除文件夹',
    { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
  ).catch(() => false)
  if (!ok) return
  try {
    await api.folderRemove(data.id)
    ElMessage.success('已删除文件夹')
    emit('refresh')
  } catch (e) {
    /* 请求拦截器已提示（非空 1009） */
  }
}

async function onMoveSave() {
  if (!moveTarget.value) return
  saving.value = true
  try {
    await api.folderMove(moveNode.value.id, Number(moveTarget.value))
    ElMessage.success('已移动文件夹')
    moveVisible.value = false
    emit('refresh')
  } catch (e) {
    /* 请求拦截器已提示 */
  } finally {
    saving.value = false
  }
}

defineExpose({ openCreate })
</script>

<style scoped>
.folder-tree {
  width: 236px; flex: none; border: 1px solid #e4e7ed; border-radius: 6px;
  background: #fff; padding: 8px 6px; display: flex; flex-direction: column;
  max-height: calc(100vh - 150px);
}
.ft-head { display: flex; align-items: center; justify-content: space-between; padding: 2px 6px 6px; border-bottom: 1px solid #f0f2f5; }
.ft-title { font-size: 13px; font-weight: 600; color: #303133; }
.ft-body { flex: 1; overflow: auto; margin-top: 6px; }
.ft-body :deep(.el-tree-node__content) { height: 32px; border-radius: 4px; }
.ft-node { flex: 1; display: flex; align-items: center; gap: 5px; min-width: 0; padding-right: 2px; }
.ft-node.virtual .ft-name { color: #606266; }
.ft-ico { color: #e6a23c; font-size: 14px; flex: none; }
.ft-node.virtual .ft-ico { color: #909399; }
.ft-name { flex: 1; min-width: 0; font-size: 13px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.ft-cnt { flex: none; font-size: 11px; color: #909399; background: #f4f4f5; border-radius: 8px; padding: 0 6px; line-height: 16px; }
.ft-more { flex: none; opacity: 0; transition: opacity .15s; }
.ft-node:hover .ft-more { opacity: 1; }
.ft-more-ico { font-size: 13px; color: #909399; transform: rotate(90deg); }
.ft-more-ico:hover { color: #409eff; }

.ft-form { margin-top: 4px; }
.mv-tip { font-size: 13px; color: #606266; margin-bottom: 8px; }
.mv-hint { margin-top: 8px; font-size: 12px; color: #909399; line-height: 1.5; }
</style>
