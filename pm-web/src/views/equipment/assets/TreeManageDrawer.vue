<template>
  <el-drawer :model-value="modelValue" :title="title" size="620px" destroy-on-close
             @update:model-value="(v) => emit('update:modelValue', v)">
    <div class="tm-tools">
      <el-input v-model="keyword" placeholder="按名称过滤" clearable size="small" style="width: 180px" @input="onFilter" />
      <span class="tm-tip">{{ isLocation ? '园区 → 楼栋 → 楼层 → 机房 → 区域' : '系统 → 设备类，决定系统与参数模板' }}</span>
    </div>

    <el-tree ref="treeRef" :data="treeData" :props="{ label: 'name', children: 'children' }"
             node-key="id" :default-expand-all="true" highlight-current :expand-on-click-node="false"
             :filter-node-method="filterNode" class="tm-tree" empty-text="还没有节点，点左下角「新增根节点」">
      <template #default="{ data }">
        <span class="tree-node">
          <span class="node-name">{{ data.name }}</span>
          <span v-if="isLocation ? data.levelLabel : data.systemLabel" class="node-tag">
            {{ isLocation ? data.levelLabel : data.systemLabel }}
          </span>
          <span class="node-count">{{ data.assetCount || 0 }} 台</span>
          <span class="node-ops" @click.stop>
            <el-button link size="small" type="primary" @click="openForm('child', data)">添加子级</el-button>
            <el-button link size="small" @click="openForm('edit', data)">编辑</el-button>
            <el-button v-if="canDelete" link size="small" type="danger" @click="onDelete(data)">删除</el-button>
          </span>
        </span>
      </template>
    </el-tree>

    <template #footer>
      <el-button @click="emit('update:modelValue', false)">关闭</el-button>
      <el-button type="primary" @click="openForm('root', null)">新增根节点</el-button>
    </template>

    <!-- 节点表单 -->
    <el-dialog v-model="formVisible" :title="formTitle" width="528px" destroy-on-close append-to-body>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="98px">
        <el-form-item label="编码" prop="code">
          <el-input v-model="form.code" :placeholder="isLocation ? '如 A-B1 / CHILL' : '如 HVAC-CHILLER'" clearable />
        </el-form-item>
        <el-form-item label="名称" prop="name">
          <el-input v-model="form.name" :placeholder="isLocation ? '如 冷冻机房' : '如 离心式冷水机组'" clearable />
        </el-form-item>
        <el-form-item label="上级节点">
          <el-tree-select v-model="form.parentId" :data="parentOptions" check-strictly node-key="id"
                          :props="{ label: 'name', children: 'children' }" placeholder="留空为根节点"
                          clearable style="width: 100%" />
        </el-form-item>

        <!-- 位置专属 -->
        <el-form-item v-if="isLocation" label="层级">
          <el-select v-model="form.level" style="width: 100%">
            <el-option v-for="l in dict.levels" :key="l.value" :label="l.label" :value="l.value" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="isLocation" label="负责人">
          <el-input v-model="form.manager" placeholder="可选" clearable />
        </el-form-item>

        <!-- 分类专属 -->
        <el-form-item v-if="!isLocation" label="所属系统">
          <el-select v-model="form.system" clearable style="width: 100%">
            <el-option v-for="s in dict.systems" :key="s.value" :label="s.label" :value="s.value" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="!isLocation" label="编号前缀">
          <el-input v-model="form.abbr" placeholder="留空按系统缩写，如 CHILL" clearable />
        </el-form-item>
        <div v-if="!isLocation" class="grid2">
          <el-form-item label="建议周期">
            <el-select v-model="form.defaultCycle" clearable style="width: 100%">
              <el-option v-for="c in dict.cycles" :key="c.value" :label="c.label" :value="c.value" />
            </el-select>
          </el-form-item>
          <el-form-item label="执行方式">
            <el-select v-model="form.defaultMode" clearable style="width: 100%">
              <el-option v-for="m in dict.modes" :key="m.value" :label="m.label" :value="m.value" />
            </el-select>
          </el-form-item>
        </div>
        <el-form-item v-if="!isLocation" label="参数模板">
          <el-input v-model="form.paramTemplate" type="textarea" :rows="3"
                    placeholder='JSON 数组，如 [{"code":"cooling","name":"制冷量","unit":"kW"}]' />
        </el-form-item>

        <el-form-item label="排序">
          <el-input-number v-model="form.sort" :min="0" controls-position="right" style="width: 150px" />
        </el-form-item>
        <el-form-item label="启用">
          <el-switch v-model="form.active" :active-value="1" :inactive-value="0" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="500" show-word-limit />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onSave">保存</el-button>
      </template>
    </el-dialog>
  </el-drawer>
</template>

<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import * as api from '@/api/equipment'
import { useUserStore } from '@/store/user'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  /** location | category */
  type: { type: String, default: 'location' },
  dict: { type: Object, default: () => ({}) }
})

const userStore = useUserStore()
/** 删除分类/位置属高危动作，日常操作档只能加和改 */
const canDelete = computed(() => userStore.hasPerm('equipment', 'delete'))
const emit = defineEmits(['update:modelValue', 'changed'])

const isLocation = computed(() => props.type === 'location')
const title = computed(() => (isLocation.value ? '位置管理' : '分类管理'))

const keyword = ref('')
const treeRef = ref()
const treeData = ref([])
const saving = ref(false)

const formVisible = ref(false)
const formRef = ref()
const formTitle = ref('')
const form = reactive(blank())

function blank() {
  return {
    id: null, code: '', name: '', parentId: null, level: 'ROOM', manager: '',
    system: null, abbr: '', defaultCycle: null, defaultMode: null, paramTemplate: '',
    sort: 100, active: 1, remark: ''
  }
}

const rules = {
  code: [{ required: true, message: '请填写编码', trigger: 'blur' }],
  name: [{ required: true, message: '请填写名称', trigger: 'blur' }]
}

/** 上级节点不能选自己和自己的下级，避免成环 */
const parentOptions = computed(() => treeData.value)

function filterNode(value, data) {
  if (!value) return true
  return String(data.name || '').includes(value)
}

function onFilter(v) {
  treeRef.value?.filter(v)
}

async function loadTree() {
  try {
    treeData.value = (isLocation.value ? await api.locationTree() : await api.categoryTree()) || []
  } catch (e) {
    treeData.value = []
  }
}

watch(
  () => props.modelValue,
  (v) => {
    if (v) {
      keyword.value = ''
      loadTree()
    }
  }
)

watch(() => props.type, () => {
  if (props.modelValue) loadTree()
})

function openForm(mode, node) {
  Object.assign(form, blank())
  if (mode === 'edit' && node) {
    Object.assign(form, {
      id: node.id, code: node.code || '', name: node.name, parentId: node.parentId || null,
      level: node.level || 'ROOM', manager: node.manager || '',
      system: node.system || null, abbr: node.abbr || '',
      defaultCycle: node.defaultCycle || null, defaultMode: node.defaultMode || null,
      paramTemplate: node.paramTemplate || '',
      sort: node.sort ?? 100, active: node.active ?? 1, remark: node.remark || ''
    })
    formTitle.value = `编辑${isLocation.value ? '位置' : '分类'}`
  } else {
    if (mode === 'child' && node) form.parentId = node.id
    formTitle.value = `新增${isLocation.value ? '位置' : '分类'}`
  }
  formVisible.value = true
}

async function onSave() {
  await formRef.value.validate()
  saving.value = true
  try {
    const payload = isLocation.value
      ? {
          code: form.code, name: form.name, parentId: form.parentId, level: form.level,
          manager: form.manager, sort: form.sort, active: form.active, remark: form.remark
        }
      : {
          code: form.code, name: form.name, parentId: form.parentId, system: form.system,
          abbr: form.abbr, defaultCycle: form.defaultCycle, defaultMode: form.defaultMode,
          paramTemplate: form.paramTemplate, sort: form.sort, active: form.active, remark: form.remark
        }
    if (form.id) {
      await (isLocation.value ? api.locationUpdate(form.id, payload) : api.categoryUpdate(form.id, payload))
      ElMessage.success('已保存')
    } else {
      await (isLocation.value ? api.locationCreate(payload) : api.categoryCreate(payload))
      ElMessage.success('已新增')
    }
    formVisible.value = false
    await loadTree()
    emit('changed')
  } finally {
    saving.value = false
  }
}

async function onDelete(node) {
  // 注意：后端返回的 assetCount 是字符串（"0" 在 JS 里是 truthy），必须转数字判断
  const count = Number(node.assetCount || 0)
  if (count > 0) {
    ElMessage.warning(`「${node.name}」下（含下级）还有 ${count} 台设备，请先调拨或删除设备。`)
    return
  }
  await ElMessageBox.confirm(`确定删除${isLocation.value ? '位置' : '分类'}「${node.name}」？`,
    `删除${isLocation.value ? '位置' : '分类'}`, { type: 'warning', confirmButtonText: '删除' })
  await (isLocation.value ? api.locationDelete(node.id) : api.categoryDelete(node.id))
  ElMessage.success('已删除')
  await loadTree()
  emit('changed')
}
</script>

<style scoped>
.tm-tools {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 10px;
}
.tm-tip {
  color: #909399;
  font-size: 12px;
}
.tm-tree {
  max-height: calc(100vh - 200px);
  overflow: auto;
}
.tree-node {
  display: flex;
  align-items: center;
  flex: 1;
  min-width: 0;
  padding-right: 8px;
}
.node-name {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.node-tag {
  flex: none;
  font-size: 11px;
  color: #409eff;
  background: #ecf5ff;
  border-radius: 3px;
  padding: 0 5px;
  margin-left: 8px;
  line-height: 18px;
}
.node-count {
  flex: none;
  font-size: 11px;
  color: #909399;
  margin-left: 8px;
}
.node-ops {
  display: none;
  flex: none;
  margin-left: 8px;
}
.tree-node:hover .node-ops {
  display: inline-flex;
}
.grid2 {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0 12px;
}
</style>
