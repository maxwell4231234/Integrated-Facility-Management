<template>
  <div class="screen">
    <van-nav-bar title="我的点检记录" fixed placeholder>
      <template #right>
        <van-icon name="replay" size="18" @click="reload" />
      </template>
    </van-nav-bar>

    <div class="filter">
      <van-tabs v-model:active="days" shrink @change="reload">
        <van-tab :name="7" title="近 7 天" />
        <van-tab :name="30" title="近 30 天" />
        <van-tab :name="90" title="近 90 天" />
      </van-tabs>
    </div>

    <van-pull-refresh v-model="refreshing" class="screen-body" @refresh="reload">
      <div v-if="!list.length && finished" class="empty-box">
        <van-icon name="records-o" size="34" />
        <p>这段时间还没有点检记录</p>
      </div>

      <van-cell-group v-else inset>
        <div v-for="r in list" :key="r.id" class="rec-card" @click="open(r)">
          <div class="row-between">
            <div class="rec-name">
              <span class="ellipsis">{{ r.targetName || '—' }}</span>
              <van-tag v-if="r.revision > 1" plain type="warning">第 {{ r.revision }} 版</van-tag>
              <van-tag v-if="r.superseded === 1" plain>已被修订</van-tag>
            </div>
            <van-tag :type="r.result === 'ABNORMAL' ? 'danger' : 'success'" plain>{{ r.resultLabel }}</van-tag>
          </div>

          <div class="rec-meta sub">
            <span class="selectable">{{ r.recordNo }}</span>
            <span>{{ whenText(r.submittedAt) }}</span>
          </div>

          <div class="rec-foot sub">
            <span v-if="r.abnormalCount > 0" class="tag-danger">异常 {{ r.abnormalCount }} 项</span>
            <span v-else>全部合格</span>
            <span v-if="r.photoCount > 0">{{ r.photoCount }} 张照片</span>
            <span v-if="r.durationSec">用时 {{ durationText(r.durationSec) }}</span>
          </div>
        </div>
      </van-cell-group>

      <van-list v-model:loading="loading" :finished="finished" finished-text="没有更多了" @load="loadMore" />
    </van-pull-refresh>

    <TabBar />
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import TabBar from '@/components/TabBar.vue'
import { myRecords } from '@/api'

defineOptions({ name: 'Records' })

const router = useRouter()
const days = ref(30)
const list = ref([])
const page = ref(1)
const size = 20
const loading = ref(false)
const finished = ref(false)
const refreshing = ref(false)

function dateFrom(d) {
  const t = new Date()
  t.setDate(t.getDate() - d)
  return `${t.getFullYear()}-${pad(t.getMonth() + 1)}-${pad(t.getDate())}`
}

const pad = (n) => String(n).padStart(2, '0')

async function fetchPage() {
  const res = await myRecords({ page: page.value, size, dateFrom: dateFrom(days.value) })
  const rows = res?.list || []
  list.value = page.value === 1 ? rows : list.value.concat(rows)
  // PageResult 的字段名以 list/total 为准；拿不到 total 就用「不足一页」判结束
  const total = Number(res?.total ?? NaN)
  finished.value = Number.isFinite(total) ? list.value.length >= total : rows.length < size
}

async function loadMore() {
  loading.value = true
  try {
    await fetchPage()
    page.value += 1
  } catch (e) {
    finished.value = true
  } finally {
    loading.value = false
    refreshing.value = false
  }
}

async function reload() {
  page.value = 1
  finished.value = false
  list.value = []
  await loadMore()
}

function open(r) {
  router.push(`/records/${r.id}`)
}

function whenText(v) {
  if (!v) return '—'
  const s = String(v).replace('T', ' ')
  return s.slice(5, 16)
}

function durationText(sec) {
  const s = Number(sec) || 0
  if (s < 60) return `${s} 秒`
  return `${Math.round(s / 60)} 分钟`
}

onMounted(() => {
  loadMore()
})
</script>

<style scoped>
.filter {
  background: #fff;
}

.rec-card {
  padding: 12px 14px;
  border-bottom: 1px solid var(--app-line);
}

.rec-card:last-child {
  border-bottom: none;
}

.rec-card:active {
  background: #f7f8fa;
}

.rec-name {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 15px;
  font-weight: 600;
  min-width: 0;
}

.ellipsis {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.rec-meta {
  display: flex;
  gap: 10px;
  margin: 6px 0 4px;
}

.rec-foot {
  display: flex;
  gap: 12px;
}
</style>
