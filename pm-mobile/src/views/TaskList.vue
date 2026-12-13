<template>
  <div class="screen">
    <van-nav-bar title="点检任务" fixed placeholder>
      <template #right>
        <van-icon name="replay" size="18" @click="load" />
      </template>
    </van-nav-bar>

    <van-tabs v-model:active="tab" shrink sticky offset-top="46">
      <van-tab v-for="t in tabs" :key="t.name" :name="t.name"
               :title="`${t.label} ${(data[t.name] || []).length}`" />
    </van-tabs>

    <van-pull-refresh v-model="refreshing" class="screen-body" @refresh="load">
      <!-- 有超时任务时先把人叫住：仍可执行，但会记入逾期 -->
      <van-notice-bar v-if="timeoutCount > 0" left-icon="warning-o" wrapable class="mb8"
                      :text="`有 ${timeoutCount} 条任务已超时，仍可执行但会记入逾期`" />

      <!-- 加载失败不能显示成「没有待办」：现场会以为真没活，实际是接口没通 -->
      <div v-if="loadError" class="empty-box">
        <van-icon name="warning-o" size="34" color="#ee0a24" />
        <p>{{ loadError }}</p>
        <van-button size="small" plain type="primary" @click="load">重试</van-button>
      </div>

      <div v-else-if="!(data[tab] || []).length" class="empty-box">
        <van-icon name="passed" size="34" />
        <p>{{ emptyText }}</p>
        <van-button v-if="tab === 'todo'" size="small" plain type="primary" @click="goScan">去扫码</van-button>
      </div>

      <van-cell-group v-else inset>
        <div v-for="t in data[tab]" :key="t.id" class="task-card" @click="openTask(t)">
          <div class="row-between">
            <div class="task-name">
              <span class="ellipsis">{{ t.targetName || '—' }}</span>
              <van-tag v-if="t.source === 'MANUAL'" type="warning" plain>手工</van-tag>
            </div>
            <van-tag :type="statusType(t)" plain>{{ t.statusLabel }}</van-tag>
          </div>

          <div class="task-meta sub">
            <span>{{ t.taskNo }}</span>
            <span>{{ timeOf(t.windowStartAt) }}–{{ timeOf(t.windowEndAt) }}</span>
          </div>

          <div class="task-foot">
            <span :class="remainClass(t)">{{ remainText(t) }}</span>
            <span v-if="t.unassigned && t.status === 'PENDING'" class="claim" @click.stop="claim(t)">
              待认领 · 点此认领
            </span>
            <span v-else-if="t.assigneeName" class="sub">{{ t.assigneeName }}</span>
          </div>
        </div>
      </van-cell-group>
    </van-pull-refresh>

    <TabBar />
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showToast } from 'vant'
import TabBar from '@/components/TabBar.vue'
import { myRecords, myTasks, taskClaim } from '@/api'

defineOptions({ name: 'TaskList' })

const router = useRouter()
const tab = ref('todo')
const refreshing = ref(false)
const loading = ref(false)
const data = reactive({ todo: [], done: [], timeout: [] })
/** 加载失败要说出来；空列表和「接口挂了」在界面上必须长得不一样 */
const loadError = ref('')

const tabs = [
  { name: 'todo', label: '待办' },
  { name: 'done', label: '已完成' },
  { name: 'timeout', label: '超时' }
]

const timeoutCount = computed(() => (data.timeout || []).length)
const emptyText = computed(() => {
  if (tab.value === 'todo') return '当前没有待办任务'
  if (tab.value === 'done') return '最近 7 天还没有完成的点检'
  return '没有超时任务'
})

function timeOf(v) {
  if (!v) return '—'
  const s = String(v).replace('T', ' ')
  return s.length >= 16 ? s.slice(11, 16) : s
}

const STATUS_TAG = {
  PENDING: 'primary', IN_PROGRESS: 'warning', DONE: 'success', TIMEOUT: 'danger', VOID: 'default'
}
const statusType = (t) => STATUS_TAG[t.status] || 'default'

/** 「还剩 25 分钟 / 已超时 1 小时 5 分」——现场只看这一句就够决定先做哪单 */
function remainText(t) {
  if (t.status === 'DONE') return t.finishedAt ? `完成于 ${timeOf(t.finishedAt)}` : '已完成'
  const end = toDate(t.windowEndAt)
  if (!end) return ''
  const diffMin = Math.round((end.getTime() - Date.now()) / 60000)
  if (diffMin >= 0) {
    if (diffMin < 60) return `还剩 ${diffMin} 分钟`
    return `还剩 ${Math.floor(diffMin / 60)} 小时 ${diffMin % 60} 分`
  }
  const over = -diffMin
  if (over < 60) return `已超时 ${over} 分钟`
  return `已超时 ${Math.floor(over / 60)} 小时 ${over % 60} 分`
}

function remainClass(t) {
  if (t.status === 'DONE') return 'sub'
  const end = toDate(t.windowEndAt)
  if (!end) return 'sub'
  return end.getTime() < Date.now() ? 'tag-danger' : 'ok'
}

/** 后端给 "yyyy-MM-dd HH:mm:ss"，Safari 不认空格分隔，替换成 T 再解析 */
function toDate(v) {
  if (!v) return null
  const d = new Date(String(v).replace(' ', 'T'))
  return Number.isNaN(d.getTime()) ? null : d
}

async function load() {
  if (loading.value) return
  loading.value = true
  loadError.value = ''
  try {
    const res = (await myTasks()) || {}
    data.todo = res.todo || []
    data.done = res.done || []
    data.timeout = res.timeout || []
  } catch (e) {
    // 提示已由 http 层弹过；这里只负责让页面别把失败画成「没有任务」
    loadError.value = e?.friendly || '任务没能加载，请检查网络后重试'
    data.todo = []
    data.done = []
    data.timeout = []
  } finally {
    loading.value = false
    refreshing.value = false
  }
}

async function claim(t) {
  try {
    await taskClaim(t.id)
    showToast({ message: '已认领', position: 'bottom' })
    load()
  } catch (e) {
    /* 提示已由 http 层弹出 */
  }
}

async function openTask(t) {
  if (t.status === 'PENDING' || t.status === 'IN_PROGRESS') {
    router.push(`/execute/${t.id}`)
    return
  }
  // 已完成 / 超时：看当时提交的记录（一单可能多班次，取最新那条）
  try {
    const page = await myRecords({ taskId: t.id, page: 1, size: 1 })
    const rec = (page.list || [])[0]
    if (rec) {
      router.push(`/records/${rec.id}`)
    } else {
      showToast({ message: '这单没有提交记录', position: 'bottom' })
    }
  } catch (e) {
    /* 提示已由 http 层弹出 */
  }
}

function goScan() {
  router.push('/scan')
}

onMounted(load)
</script>

<style scoped>
.mb8 {
  margin-bottom: 8px;
}

.task-card {
  padding: 12px 14px;
  border-bottom: 1px solid var(--app-line);
}

.task-card:last-child {
  border-bottom: none;
}

.task-card:active {
  background: #f7f8fa;
}

.task-name {
  display: flex;
  align-items: center;
  gap: 6px;
  font-weight: 600;
  font-size: 15px;
  min-width: 0;
}

.ellipsis {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.task-meta {
  display: flex;
  gap: 10px;
  margin: 6px 0 4px;
}

.task-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 13px;
}

.ok {
  color: var(--van-success-color);
}

.claim {
  color: var(--van-primary-color);
  font-weight: 600;
  padding: 4px 0 4px 12px;
}
</style>
