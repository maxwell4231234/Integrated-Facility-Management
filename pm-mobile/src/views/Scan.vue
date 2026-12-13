<template>
  <div class="screen">
    <van-nav-bar title="扫码点检" fixed placeholder>
      <template #left>
        <van-icon name="arrow-left" size="20" @click="back" />
      </template>
    </van-nav-bar>

    <!-- 相机区：三种状态各自说人话，绝不停在「正在打开相机…」 -->
    <div class="cam-wrap">
      <video ref="videoEl" class="cam" :class="{ hidden: state !== 'scanning' }" playsinline muted />

      <div v-if="state === 'scanning'" class="cam-frame">
        <span class="corner tl" /><span class="corner tr" /><span class="corner bl" /><span class="corner br" />
        <p class="cam-tip">把设备二维码放进取景框</p>
      </div>

      <div v-else class="cam-mask">
        <van-loading v-if="state === 'starting'" size="22" vertical>正在打开相机…</van-loading>
        <template v-else>
          <van-icon :name="state === 'denied' ? 'closed-eye' : state === 'idle' ? 'pause-circle-o' : 'warning-o'"
                    size="30" />
          <p class="mask-title">{{ maskTitle }}</p>
          <p class="sub">{{ maskHint }}</p>
          <van-button v-if="state !== 'starting'" size="small" plain type="primary" class="mt8"
                      @click="openCamera">
            {{ state === 'denied' ? '重新申请相机' : '继续扫码' }}
          </van-button>
        </template>
      </div>
    </div>

    <!-- 手输编号：任何时候都在，这是最后的兜底 -->
    <van-cell-group inset class="mt12">
      <van-field v-model="manual" label="设备编号" placeholder="扫不出时手输，如 EQ-0001"
                 clearable input-align="right" @keyup.enter="query(manual)" />
    </van-cell-group>
    <div class="pad">
      <van-button block round type="primary" class="tap-44" :loading="loading" @click="query(manual)">
        查询这台设备
      </van-button>
    </div>

    <!-- 命中结果 -->
    <van-popup v-model:show="showResult" position="bottom" round closeable :style="{ maxHeight: '80%' }">
      <div v-if="result" class="result">
        <div class="row-between">
          <div class="dev-name">{{ result.name || '—' }}</div>
          <van-tag :type="branchType" plain>{{ result.branchLabel || result.branch }}</van-tag>
        </div>
        <div class="sub mt4">{{ result.eqpNo }} · {{ result.categoryName || '未分类' }} · {{ result.locationName || '未填位置' }}</div>
        <p v-if="result.hint" class="hint">{{ result.hint }}</p>

        <van-cell-group inset class="mt12">
          <van-cell title="设备状态" :value="result.statusLabel || result.status" />
          <van-cell v-if="result.task" title="任务号" :value="result.task.taskNo" />
          <van-cell v-if="result.task" title="时间窗"
                    :value="`${hhmm(result.task.windowStartAt)}–${hhmm(result.task.windowEndAt)}`" />
          <van-cell v-if="result.task?.assigneeName" title="执行人" :value="result.task.assigneeName" />
          <van-cell v-if="result.occupiedByName" title="当前占用" :value="result.occupiedByName" />
        </van-cell-group>

        <div class="pad">
          <!-- 有任务：直接进执行页；认领交给后端（submit 会顺手认领） -->
          <van-button v-if="result.branch === 'TASK' && result.task" block round type="primary"
                      class="tap-44" :loading="loading" @click="goExecute">
            开始点检（{{ result.template?.itemCount || 0 }} 项）
          </van-button>

          <!-- 已完成：看当时那条记录 -->
          <van-button v-else-if="result.branch === 'DONE'" block round type="primary" class="tap-44"
                      :disabled="!result.recordId" @click="goRecord">
            查看今日记录
          </van-button>

          <!-- 今日无计划：现场临时发起一单 -->
          <template v-else-if="result.branch === 'NO_TASK'">
            <van-button v-if="result.template" block round type="primary" class="tap-44"
                        :loading="loading" @click="manualTask">
              临时发起一次点检（{{ result.template.tplName }}）
            </van-button>
            <p v-else class="sub center">这台设备还没有启用中的点检模板，请让管理员先配模板。</p>
          </template>

          <van-button block round plain class="tap-44 mt8" @click="reset">继续扫下一台</van-button>
        </div>
      </div>
    </van-popup>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showToast } from 'vant'
import { createTask, scan } from '@/api'
import { SCAN_ERROR, startScanner } from '@/utils/scan'

defineOptions({ name: 'Scan' })

const router = useRouter()
const videoEl = ref(null)
const state = ref('starting') // starting | scanning | denied | error | idle
const errMsg = ref('')
const manual = ref('')
const loading = ref(false)
const result = ref(null)
const showResult = ref(false)

let handle = null

const maskTitle = computed(() => {
  if (state.value === 'denied') return '相机权限被拒绝'
  if (state.value === 'idle') return '相机已暂停'
  return '相机打不开'
})
const maskHint = computed(() => {
  if (state.value === 'denied') return '可以直接手输设备编号，不影响点检'
  if (state.value === 'idle') return '关闭结果面板后点「继续扫码」，或直接手输编号'
  return errMsg.value || '可以直接手输设备编号继续'
})
const branchType = computed(() => {
  const b = result.value?.branch
  if (b === 'TASK') return 'primary'
  if (b === 'DONE') return 'success'
  return 'warning'
})

async function openCamera() {
  stopCamera()
  state.value = 'starting'
  errMsg.value = ''
  try {
    handle = await startScanner(videoEl.value, (code) => query(code))
    state.value = 'scanning'
  } catch (e) {
    state.value = e?.code === SCAN_ERROR.DENIED ? 'denied' : 'error'
    errMsg.value = e?.message || ''
  }
}

function stopCamera() {
  handle?.stop?.()
  handle = null
}

async function query(code) {
  const text = String(code || '').trim()
  if (!text) {
    showToast({ message: '请输入或扫描设备编号', position: 'bottom' })
    return
  }
  loading.value = true
  stopCamera()
  state.value = 'idle'
  try {
    result.value = await scan(text)
    showResult.value = true
  } catch (e) {
    // 13010 之类的提示已由 http 层弹过；相机要重开，否则用户只能刷新页面
    openCamera()
  } finally {
    loading.value = false
  }
}

function goExecute() {
  const task = result.value?.task
  if (!task) return
  showResult.value = false
  router.push(`/execute/${task.id}`)
}

function goRecord() {
  if (!result.value?.recordId) return
  showResult.value = false
  router.push(`/records/${result.value.recordId}`)
}

async function manualTask() {
  const r = result.value
  if (!r?.assetId || !r?.template?.tplId) return
  loading.value = true
  try {
    const task = await createTask({ targetId: r.assetId, tplId: r.template.tplId })
    showResult.value = false
    if (task?.id) router.push(`/execute/${task.id}`)
    else showToast({ message: '已发起，回任务列表看看', position: 'bottom' })
  } catch (e) {
    /* 提示已由 http 层弹出 */
  } finally {
    loading.value = false
  }
}

function reset() {
  showResult.value = false
  result.value = null
  manual.value = ''
  openCamera()
}

function back() {
  router.back()
}

function hhmm(v) {
  if (!v) return '—'
  const s = String(v).replace('T', ' ')
  return s.length >= 16 ? s.slice(11, 16) : s
}

onMounted(openCamera)
onBeforeUnmount(stopCamera)
</script>

<style scoped>
.cam-wrap {
  position: relative;
  height: 42vh;
  min-height: 240px;
  background: #0b0d10;
  overflow: hidden;
}

.cam {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.cam.hidden {
  opacity: 0;
}

.cam-frame {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
}

.corner {
  position: absolute;
  width: 26px;
  height: 26px;
  border: 3px solid #409eff;
}

.tl { top: 16%; left: 14%; border-right: none; border-bottom: none; border-radius: 4px 0 0 0; }
.tr { top: 16%; right: 14%; border-left: none; border-bottom: none; border-radius: 0 4px 0 0; }
.bl { bottom: 16%; left: 14%; border-right: none; border-top: none; border-radius: 0 0 0 4px; }
.br { bottom: 16%; right: 14%; border-left: none; border-top: none; border-radius: 0 0 4px 0; }

.cam-tip {
  position: absolute;
  bottom: 10%;
  color: #fff;
  font-size: 13px;
  text-shadow: 0 1px 3px rgba(0, 0, 0, 0.6);
}

.cam-mask {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 6px;
  padding: 0 28px;
  text-align: center;
  color: #e6e8eb;
  background: #16181c;
}

.mask-title {
  margin: 4px 0 0;
  font-size: 15px;
  font-weight: 600;
}

.mt4 { margin-top: 4px; }
.mt8 { margin-top: 8px; }
.mt12 { margin-top: 12px; }
.pad { padding: 12px 16px; }
.center { text-align: center; }

.result {
  padding: 16px;
}

.dev-name {
  font-size: 17px;
  font-weight: 600;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.hint {
  margin: 10px 0 0;
  padding: 8px 10px;
  border-radius: 6px;
  background: #fff7e6;
  color: #b26a00;
  font-size: 13px;
  line-height: 1.5;
}
</style>
