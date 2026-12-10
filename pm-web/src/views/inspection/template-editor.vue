<template>
  <div class="page">
    <div class="page-head">
      <div class="head-left">
        <h2>模板编排<template v-if="verNo"> · v{{ verNo }}</template></h2>
        <span class="sub">
          {{ editable ? '从左侧项目库挑条目，右侧排序并设必填/拍照/阈值；保存写进当前草稿版本'
                       : '该版本已发布或已归档，只能查看；要改内容请先「另存新版本」' }}
        </span>
      </div>
      <div class="head-right">
        <el-button @click="goBack">返回模板</el-button>
        <el-button v-if="editable" type="primary" :loading="saving" @click="save">保存编排</el-button>
      </div>
    </div>

    <div class="editor">
      <!-- 左：项目库 -->
      <el-card class="pane" shadow="never">
        <template #header>
          <div class="pane-head">
            <span>项目库</span>
            <el-input v-model="kw" placeholder="搜索名称" clearable size="small" style="width: 130px" />
          </div>
        </template>
        <div class="list">
          <div v-for="it in filteredLib" :key="it.id" class="lib-row">
            <div class="lib-main">
              <div class="lib-name">{{ it.name }}</div>
              <div class="lib-meta">{{ it.code }} · {{ it.itemTypeLabel }}
                <span v-if="it.judgeType === 'RANGE' && it.minVal !== null"> · {{ rangeText(it) }}</span>
              </div>
            </div>
            <el-button link type="primary" :disabled="!editable" @click="add(it)">添加</el-button>
          </div>
          <el-empty v-if="filteredLib.length === 0" description="没有匹配的项目" :image-size="60" />
        </div>
      </el-card>

      <!-- 右：已选条目 -->
      <el-card class="pane" shadow="never">
        <template #header>
          <div class="pane-head">
            <span>版本内容（{{ chosen.length }} 项）</span>
            <span class="sub">排序即现场执行顺序</span>
          </div>
        </template>
        <el-empty v-if="chosen.length === 0" description="还没有条目，从左侧添加" :image-size="70" />
        <div v-for="(it, i) in chosen" :key="it.key" class="chosen-row">
          <div class="chosen-head">
            <span class="idx">{{ i + 1 }}</span>
            <el-input v-model="it.itemName" size="small" style="width: 240px" :disabled="!editable" />
            <el-input v-model="it.groupName" size="small" placeholder="分组标题（如 电气部分）"
                      style="width: 200px" :disabled="!editable" />
            <el-button-group>
              <el-button size="small" :disabled="!editable || i === 0" @click="move(i, -1)">上移</el-button>
              <el-button size="small" :disabled="!editable || i === chosen.length - 1" @click="move(i, 1)">下移</el-button>
              <el-button size="small" type="danger" :disabled="!editable" @click="chosen.splice(i, 1)">移除</el-button>
            </el-button-group>
          </div>
          <div class="chosen-body">
            <span class="tag">{{ it.itemTypeLabel }}</span>
            <el-checkbox v-model="it.requiredBool" :disabled="!editable">必填</el-checkbox>
            <el-checkbox v-model="it.photoBool" :disabled="!editable">强制拍照</el-checkbox>
            <template v-if="it.itemType === 'NUMBER' && it.judgeType === 'RANGE'">
              <span class="mini">下限</span>
              <el-input-number v-model="it.minVal" size="small" :precision="it.numPrecision || 0"
                               controls-position="right" style="width: 110px" :disabled="!editable" />
              <span class="mini">上限</span>
              <el-input-number v-model="it.maxVal" size="small" :precision="it.numPrecision || 0"
                               controls-position="right" style="width: 110px" :disabled="!editable" />
              <span class="mini">{{ it.unit || '' }}</span>
            </template>
            <span v-if="it.judgeType === 'OPTION'" class="mini">
              合格项：{{ (it.options || []).filter((o) => o.ok).map((o) => o.v).join(' / ') || '未配置' }}
            </span>
          </div>
        </div>
      </el-card>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { insItemOptions, insTplVersions, insVerItems, insVerSaveItems } from '@/api/inspection'

const route = useRoute()
const router = useRouter()

const tplId = route.query.tplId
const verId = route.query.verId
const lib = ref([])
const chosen = ref([])
const kw = ref('')
const verNo = ref(null)
const editable = ref(false)
const saving = ref(false)

const filteredLib = computed(() => {
  const k = kw.value.trim()
  return k ? lib.value.filter((x) => x.name.includes(k) || (x.code || '').includes(k)) : lib.value
})

const rangeText = (it) => {
  const p = (v) => Number(v).toString()
  if (it.minVal !== null && it.maxVal !== null) return `${p(it.minVal)} ~ ${p(it.maxVal)}${it.unit || ''}`
  return it.minVal !== null ? `≥ ${p(it.minVal)}${it.unit || ''}` : `≤ ${p(it.maxVal)}${it.unit || ''}`
}

async function load() {
  lib.value = await insItemOptions()
  const vers = await insTplVersions(tplId)
  const ver = vers.find((v) => String(v.id) === String(verId))
  if (!ver) {
    ElMessage.error('版本不存在')
    return
  }
  verNo.value = ver.verNo
  editable.value = !!ver.editable
  const items = await insVerItems(verId)
  chosen.value = items.map((it, i) => ({
    key: `${it.id || 'new'}-${i}`,
    srcItemId: it.srcItemId,
    itemName: it.itemName,
    itemType: it.itemType,
    itemTypeLabel: it.itemTypeLabel,
    judgeType: it.judgeType,
    unit: it.unit,
    numPrecision: it.numPrecision,
    minVal: it.minVal === null ? null : Number(it.minVal),
    maxVal: it.maxVal === null ? null : Number(it.maxVal),
    options: it.options || [],
    groupName: it.groupName,
    requiredBool: it.required === 1,
    photoBool: it.photoRequired === 1
  }))
}

function add(it) {
  chosen.value.push({
    key: `${it.id}-${Date.now()}-${Math.random()}`,
    srcItemId: it.id,
    itemName: it.name,
    itemType: it.itemType,
    itemTypeLabel: it.itemTypeLabel,
    judgeType: it.judgeType,
    unit: it.unit,
    numPrecision: it.numPrecision,
    minVal: it.minVal === null ? null : Number(it.minVal),
    maxVal: it.maxVal === null ? null : Number(it.maxVal),
    options: it.options || [],
    groupName: '',
    requiredBool: it.required === 1,
    photoBool: it.photoRequired === 1
  })
}

function move(i, delta) {
  const j = i + delta
  const arr = chosen.value
  ;[arr[i], arr[j]] = [arr[j], arr[i]]
}

async function save() {
  if (chosen.value.length === 0) {
    ElMessage.warning('至少要有一个点检项目才能保存')
    return
  }
  saving.value = true
  try {
    await insVerSaveItems(verId, chosen.value.map((it) => ({
      srcItemId: it.srcItemId,
      itemName: it.itemName,
      itemType: it.itemType,
      judgeType: it.judgeType,
      unit: it.unit,
      numPrecision: it.numPrecision,
      minVal: it.minVal,
      maxVal: it.maxVal,
      options: it.options,
      required: it.requiredBool ? 1 : 0,
      photoRequired: it.photoBool ? 1 : 0,
      groupName: it.groupName
    })))
    ElMessage.success('已保存到当前版本')
    load()
  } finally {
    saving.value = false
  }
}

function goBack() {
  router.push('/inspection/templates')
}

onMounted(load)
</script>

<style scoped>
.editor { display: flex; gap: 16px; align-items: flex-start; }
.pane { flex: 1; min-width: 0; }
.pane-head { display: flex; align-items: center; justify-content: space-between; }
.list { max-height: 62vh; overflow: auto; }
.lib-row { display: flex; align-items: center; justify-content: space-between; gap: 8px; padding: 8px 4px; border-bottom: 1px solid var(--el-border-color-lighter); }
.lib-name { font-size: 14px; color: var(--el-text-color-primary); }
.lib-meta { font-size: 12px; color: var(--el-text-color-secondary); }
.chosen-row { padding: 8px 0; border-bottom: 1px dashed var(--el-border-color); }
.chosen-head { display: flex; align-items: center; gap: 8px; }
.chosen-body { display: flex; align-items: center; gap: 12px; margin-top: 6px; padding-left: 28px; flex-wrap: wrap; }
.idx { width: 20px; text-align: right; color: var(--el-text-color-secondary); }
.tag { font-size: 12px; color: var(--el-color-primary); }
.mini { font-size: 12px; color: var(--el-text-color-secondary); }
.sub { font-size: 12px; color: var(--el-text-color-secondary); }
</style>
