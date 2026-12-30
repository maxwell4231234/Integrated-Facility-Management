<template>
  <el-dialog :model-value="modelValue" title="移动文件" width="460px" destroy-on-close append-to-body
             @update:model-value="(v) => emit('update:modelValue', v)" @open="onOpen">
    <div class="mv-tip">将选中的 <b>{{ ids.length }}</b> 份文件移动到：</div>
    <el-tree-select v-model="target" :data="options" check-strictly node-key="id" :render-after-expand="false"
                    placeholder="选择目标文件夹" style="width: 100%" />
    <div class="mv-hint">只改变文件的归档位置，不改文件内容、版本和磁盘文件；已发布的文件也可以移动。</div>
    <template #footer>
      <el-button @click="emit('update:modelValue', false)">取消</el-button>
      <el-button type="primary" :loading="saving" :disabled="target === ''" @click="onConfirm">确认移动</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, ref } from 'vue'
import { ElMessage } from 'element-plus'
import * as api from '@/api/doc'

const props = defineProps({
  modelValue: Boolean,
  ids: { type: Array, default: () => [] },
  folders: { type: Array, default: () => [] }
})
const emit = defineEmits(['update:modelValue', 'moved'])

const target = ref('')
const saving = ref(false)

function mapFolder(f) {
  return {
    id: String(f.id),
    label: f.name,
    children: (f.children || []).map(mapFolder)
  }
}

const options = computed(() => {
  const roots = (props.folders || []).map(mapFolder)
  return [{ id: '0', label: '未分类文件（根目录）', children: roots }]
})

function onOpen() {
  target.value = ''
}

async function onConfirm() {
  if (target.value === '') return
  saving.value = true
  try {
    const fileIds = props.ids.map((id) => String(id))
    const ret = await api.moveFiles(fileIds, Number(target.value))
    ElMessage.success(`已移动 ${ret?.moved ?? fileIds.length} 份文件`)
    emit('update:modelValue', false)
    emit('moved')
  } catch (e) {
    /* 请求拦截器已提示 */
  } finally {
    saving.value = false
  }
}
</script>

<style scoped>
.mv-tip { font-size: 13px; color: #606266; margin-bottom: 8px; }
.mv-hint { margin-top: 8px; font-size: 12px; color: #909399; line-height: 1.5; }
</style>
