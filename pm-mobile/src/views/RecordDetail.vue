<template>
  <div class="screen">
    <van-nav-bar title="点检记录" fixed placeholder left-arrow @click-left="back" />

    <van-loading v-if="loading" class="page-loading" vertical>加载中…</van-loading>

    <div v-else-if="record" class="screen-body">
      <van-cell-group inset>
        <van-cell title="设备" :value="record.targetName || '—'" />
        <van-cell title="记录号">
          <template #value>
            <span class="selectable">{{ record.recordNo }}</span>
          </template>
        </van-cell>
        <van-cell title="执行人" :value="record.executorName || '—'" />
        <van-cell title="提交时间" :value="whenText(record.submittedAt)" />
        <van-cell title="结果">
          <template #value>
            <van-tag :type="record.result === 'ABNORMAL' ? 'danger' : 'success'">
              {{ record.resultLabel }}
            </van-tag>
          </template>
        </van-cell>
        <van-cell title="异常项" :value="`${record.abnormalCount || 0} 项`" />
        <van-cell v-if="record.revision > 1" title="版本" :value="`第 ${record.revision} 版`" />
        <van-cell v-if="record.superseded === 1" title="状态" value="已被新版替代" />
        <van-cell v-if="record.remark" title="整单备注" :label="record.remark" />
      </van-cell-group>

      <!-- 明细：NG 整行红底 + 红字，和 PC 端记录页口径一致 -->
      <div class="section-title">点检明细（{{ items.length }} 项）</div>
      <van-cell-group inset>
        <div v-for="it in items" :key="it.id" class="item" :class="{ ng: it.judge === 'NG' }">
          <div class="row-between">
            <div class="item-name">{{ it.itemName }}</div>
            <van-tag :type="judgeType(it.judge)" plain>{{ it.judgeLabel || judgeText(it.judge) }}</van-tag>
          </div>
          <div class="item-val" :class="{ 'tag-danger': it.judge === 'NG' }">
            {{ valueText(it) || '—' }}
          </div>
          <div v-if="it.remark" class="item-remark">说明：{{ it.remark }}</div>
          <div v-if="it.photos && it.photos.length" class="photos">
            <div v-for="(p, i) in it.photos" :key="p.id" class="photo">
              <img v-if="urls[p.id]" :src="urls[p.id]" alt="" @click="preview(it, i)" />
              <van-loading v-else size="16" class="photo-loading" />
            </div>
          </div>
        </div>
      </van-cell-group>

      <!-- 整单照片：明细没绑定项的照片也在这里兜住 -->
      <template v-if="loosePhotos.length">
        <div class="section-title">其他照片（{{ loosePhotos.length }} 张）</div>
        <div class="photos loose">
          <div v-for="p in loosePhotos" :key="p.id" class="photo">
            <img v-if="urls[p.id]" :src="urls[p.id]" alt="" @click="previewUrl(p.id)" />
            <van-loading v-else size="16" class="photo-loading" />
          </div>
        </div>
      </template>
    </div>

    <div v-else class="empty-box">
      <van-icon name="warning-o" size="30" />
      <p>记录加载失败</p>
      <van-button size="small" plain type="primary" @click="load">重试</van-button>
    </div>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showImagePreview } from 'vant'
import { photoObjectUrl, recordDetail } from '@/api'

defineOptions({ name: 'RecordDetail' })

const route = useRoute()
const router = useRouter()
const id = Number(route.params.id)

const loading = ref(true)
const record = ref(null)
// photoId -> objectURL（<img> 直连带不上 Authorization，必须走 blob）
const urls = reactive({})

const items = computed(() => record.value?.items || [])

/** 明细里没引用到的照片（比如只挂在整单上的），单独列出来，别让取证照片"消失" */
const loosePhotos = computed(() => {
  const used = new Set()
  for (const it of items.value) {
    for (const p of it.photos || []) used.add(p.id)
  }
  return (record.value?.photos || []).filter((p) => !used.has(p.id))
})

function judgeType(j) {
  if (j === 'NG') return 'danger'
  if (j === 'NA') return 'default'
  return 'success'
}

const judgeText = (j) => ({ OK: '合格', NG: '不合格', NA: '不适用' }[j] || j || '—')

function valueText(it) {
  if (it.valueNum != null) return `${it.valueNum}${unitSuffix(it)}`
  if (it.valueJson) {
    const list = parseJsonList(it.valueJson)
    if (list.length) return list.join('、')
  }
  if (it.valueText === 'OK') return '正常'
  if (it.valueText === 'ABNORMAL') return '异常'
  return it.valueText || ''
}

function unitSuffix(it) {
  // 明细里没带单位字段，靠名称/模板补不现实，这里只在数值后留空
  return ''
}

function parseJsonList(raw) {
  const s = String(raw || '').trim()
  if (!s.startsWith('[')) return [s]
  try {
    return JSON.parse(s).map((x) => (x && typeof x === 'object' ? x.v : x)).filter(Boolean)
  } catch {
    return []
  }
}

async function load() {
  loading.value = true
  try {
    record.value = await recordDetail(id)
    const ids = new Set()
    for (const it of record.value?.items || []) {
      for (const p of it.photos || []) ids.add(p.id)
    }
    for (const p of record.value?.photos || []) ids.add(p.id)
    for (const pid of ids) {
      photoObjectUrl(pid)
        .then((u) => {
          urls[pid] = u
        })
        .catch(() => {})
    }
  } catch (e) {
    record.value = null
  } finally {
    loading.value = false
  }
}

function preview(it, index) {
  const images = (it.photos || []).map((p) => urls[p.id]).filter(Boolean)
  showImagePreview({ images, startPosition: index })
}

function previewUrl(pid) {
  const images = loosePhotos.value.map((p) => urls[p.id]).filter(Boolean)
  showImagePreview({ images, startPosition: Math.max(0, images.indexOf(urls[pid])) })
}

function whenText(v) {
  if (!v) return '—'
  return String(v).replace('T', ' ').slice(0, 16)
}

function back() {
  router.back()
}

onMounted(load)
onBeforeUnmount(() => {
  Object.values(urls).forEach((u) => URL.revokeObjectURL(u))
})
</script>

<style scoped>
.page-loading {
  padding: 48px 0;
  text-align: center;
}

.section-title {
  margin: 16px 16px 6px;
  font-size: 13px;
  font-weight: 600;
  color: var(--app-sub);
}

.item {
  padding: 10px 14px;
  border-bottom: 1px solid var(--app-line);
}

.item:last-child {
  border-bottom: none;
}

.item.ng {
  background: #fef0f0;
}

.item-name {
  font-size: 15px;
  font-weight: 600;
  min-width: 0;
}

.item-val {
  margin-top: 4px;
  font-size: 14px;
}

.item-remark {
  margin-top: 4px;
  font-size: 12px;
  color: #b26a00;
  line-height: 1.5;
}

.photos {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 8px;
}

.photos.loose {
  padding: 0 12px 12px;
}

.photo {
  width: 72px;
  height: 72px;
  border-radius: 6px;
  overflow: hidden;
  background: #f2f3f5;
  display: flex;
  align-items: center;
  justify-content: center;
}

.photo img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}
</style>
