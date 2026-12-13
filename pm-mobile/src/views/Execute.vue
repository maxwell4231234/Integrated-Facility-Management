<template>
  <div class="screen">
    <van-nav-bar :title="task?.targetName || '执行点检'" fixed placeholder left-arrow @click-left="back">
      <template #right>
        <span class="sub">{{ answeredCount }}/{{ items.length }}</span>
      </template>
    </van-nav-bar>

    <van-loading v-if="loading" class="page-loading" vertical>加载点检项…</van-loading>

    <template v-else-if="task">
      <van-notice-bar v-if="draftRestored" left-icon="info-o" wrapable class="mb8"
                      text="已恢复上次未提交的填写内容（照片需重拍才能补传）" />

      <div class="screen-body">
        <van-cell-group inset class="head">
          <van-cell title="任务号" :value="task.taskNo || '—'" />
          <van-cell title="时间窗"
                    :value="`${hhmm(task.windowStartAt)}–${hhmm(task.windowEndAt)}`" />
          <van-cell title="进度">
            <template #value>
              <span :class="remainClass">{{ remainText }}</span>
            </template>
          </van-cell>
        </van-cell-group>

        <!-- 按 group_name 分段：现场是「走到一个部位，把这一组做完」 -->
        <template v-for="g in groups" :key="g.name">
          <div class="group-title">
            {{ g.name }}
            <span class="sub">{{ g.done }}/{{ g.items.length }}</span>
          </div>

          <div v-for="it in g.items" :id="`item-${it.id}`" :key="it.id" class="card"
               :class="{ ng: isNg(it) }">
            <div class="row-between item-head">
              <div class="item-name">
                <span class="idx">{{ it.sortNo }}</span>
                <span class="name-text">{{ it.itemName }}</span>
                <van-tag v-if="it.photoRequired === 1" type="warning" plain>须拍照</van-tag>
                <van-tag v-if="it.required === 1" plain>必填</van-tag>
              </div>
              <van-icon v-if="isAnswered(it)" name="passed" class="ok-icon" />
            </div>

            <p v-if="rangeText(it)" class="sub range">{{ rangeText(it) }}</p>

            <!-- 勾选：正常 / 异常 -->
            <van-radio-group v-if="it.itemType === 'CHECK'" v-model="form[it.id].valueText"
                             direction="horizontal" class="ctrl">
              <van-radio name="OK" icon-size="22px">正常</van-radio>
              <van-radio name="ABNORMAL" icon-size="22px">异常</van-radio>
            </van-radio-group>

            <!-- 数值：超限当场变红，别等提交才报 -->
            <div v-else-if="it.itemType === 'NUMBER'" class="ctrl">
              <van-field v-model="form[it.id].numText" type="number" :placeholder="numPlaceholder(it)"
                         input-align="right" class="num-field">
                <template #button>
                  <span v-if="it.unit" class="unit">{{ it.unit }}</span>
                </template>
              </van-field>
              <p v-if="outOfRange(it)" class="tag-danger tip-line">
                超出范围 {{ it.minVal }}–{{ it.maxVal }}{{ it.unit || '' }}，判为不合格，请填异常说明
              </p>
            </div>

            <!-- 单选 / 多选 -->
            <div v-else-if="it.itemType === 'SINGLE'" class="ctrl">
              <van-radio-group v-model="form[it.id].single">
                <van-radio v-for="o in it.options || []" :key="o.v" :name="o.v" class="opt">
                  {{ o.v }}<van-tag v-if="o.ok === false" type="danger" plain class="opt-tag">不合格项</van-tag>
                </van-radio>
              </van-radio-group>
            </div>
            <div v-else-if="it.itemType === 'MULTI'" class="ctrl">
              <van-checkbox-group v-model="form[it.id].multi">
                <van-checkbox v-for="o in it.options || []" :key="o.v" :name="o.v" class="opt" shape="square">
                  {{ o.v }}<van-tag v-if="o.ok === false" type="danger" plain class="opt-tag">不合格项</van-tag>
                </van-checkbox>
              </van-checkbox-group>
            </div>

            <!-- 文本 -->
            <div v-else-if="it.itemType === 'TEXT'" class="ctrl">
              <van-field v-model="form[it.id].valueText" type="textarea" rows="2" autosize
                         maxlength="500" show-word-limit placeholder="填写看到的情况" />
            </div>

            <!-- 照片（PHOTO 类型或任意项补拍） -->
            <div class="ctrl">
              <div v-if="it.itemType === 'PHOTO' && !form[it.id].photos.length" class="sub">
                这一项要求拍照，点右侧「＋」拍一张
              </div>
              <div class="photos">
                <div v-for="(p, pi) in form[it.id].photos" :key="p.key" class="photo">
                  <img v-if="p.url" :src="p.url" alt="" @click="preview(it, pi)" />
                  <van-loading v-else size="18" class="photo-loading" />
                  <span class="del" @click="removePhoto(it, pi)">×</span>
                </div>
                <label v-if="form[it.id].photos.length < 4" class="photo add">
                  <span>＋</span>
                  <input type="file" accept="image/*" capture="environment" class="file"
                         @change="onPick(it, $event)" />
                </label>
              </div>
            </div>

            <!-- 判定为不合格时必须给说明，后端会拒（13014），本地先拦住 -->
            <van-field v-if="needRemark(it)" v-model="form[it.id].remark" type="textarea" rows="2"
                       autosize maxlength="500" show-word-limit required
                       :placeholder="`${it.itemName}不合格，说明现象/处理`" class="remark" />
          </div>
        </template>

        <van-cell-group inset class="mt12">
          <van-field v-model="remark" type="textarea" rows="2" autosize maxlength="500" show-word-limit
                     label="整单备注" placeholder="选填：本次点检的整体情况" />
        </van-cell-group>
      </div>

      <div class="screen-foot">
        <van-button block round type="primary" class="tap-44" :loading="submitting" @click="submit">
          提交点检（{{ answeredCount }}/{{ items.length }}）
        </van-button>
      </div>
    </template>

    <div v-else class="empty-box">
      <van-icon name="warning-o" size="30" />
      <p>任务加载失败</p>
      <van-button size="small" plain type="primary" @click="load">重试</van-button>
    </div>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { showImagePreview, showToast } from 'vant'
import { photoObjectUrl, submitRecord, taskDetail, tplVersionItems, uploadPhoto } from '@/api'
import { localDateTime } from '@/utils/datetime'
import { compressImage } from '@/utils/compress'

defineOptions({ name: 'Execute' })

const route = useRoute()
const router = useRouter()
const taskId = Number(route.params.taskId)

const loading = ref(true)
const submitting = ref(false)
const task = ref(null)
const items = ref([])
const remark = ref('')
const form = reactive({})
// 开始时间按本地时间记：UTC 会让「是否超时」的判断差 8 小时
const startedAt = localDateTime()
const draftRestored = ref(false)
/** 提交成功后置 true：卸载/防抖都不能再写草稿，否则下次进同一单会弹「已恢复未提交内容」 */
const submitted = ref(false)

const DRAFT_KEY = `pm_m_draft_${taskId}`

// 幂等键：整个填写过程不变，重试/断网重提交都会拿回同一条记录
const clientRecordId = uuid()

const groups = computed(() => {
  const map = new Map()
  for (const it of items.value) {
    const name = it.groupName || '未分组'
    if (!map.has(name)) map.set(name, { name, items: [], done: 0 })
    const g = map.get(name)
    g.items.push(it)
    if (isAnswered(it)) g.done += 1
  }
  return [...map.values()]
})

const answeredCount = computed(() => items.value.filter(isAnswered).length)

const remainText = computed(() => {
  const end = toDate(task.value?.windowEndAt)
  if (!end) return '—'
  const diff = Math.round((end.getTime() - Date.now()) / 60000)
  if (diff >= 0) return diff < 60 ? `还剩 ${diff} 分钟` : `还剩 ${Math.floor(diff / 60)} 小时 ${diff % 60} 分`
  const over = -diff
  return over < 60 ? `已超时 ${over} 分钟` : `已超时 ${Math.floor(over / 60)} 小时 ${over % 60} 分`
})
const remainClass = computed(() => {
  const end = toDate(task.value?.windowEndAt)
  return end && end.getTime() < Date.now() ? 'tag-danger' : 'ok'
})

function blank() {
  return { valueText: null, numText: '', single: null, multi: [], remark: '', photos: [] }
}

function ensureForm() {
  for (const it of items.value) {
    if (!form[it.id]) form[it.id] = blank()
  }
}

function isAnswered(it) {
  const f = form[it.id]
  if (!f) return false
  switch (it.itemType) {
    case 'CHECK': return !!f.valueText
    case 'NUMBER': return f.numText !== '' && f.numText != null
    case 'SINGLE': return !!f.single
    case 'MULTI': return (f.multi || []).length > 0
    case 'PHOTO': return f.photos.some((p) => p.id)
    case 'TEXT':
    default: return !!(f.valueText || '').trim()
  }
}

function numOf(it) {
  const raw = form[it.id]?.numText
  if (raw === '' || raw == null) return null
  const n = Number(raw)
  return Number.isFinite(n) ? n : null
}

function outOfRange(it) {
  if (it.itemType !== 'NUMBER' || it.judgeType !== 'RANGE') return false
  if (it.minVal == null || it.maxVal == null) return false
  const n = numOf(it)
  if (n == null) return false
  return n < Number(it.minVal) || n > Number(it.maxVal)
}

function badOption(it) {
  const opts = it.options || []
  const pick = it.itemType === 'SINGLE' ? [form[it.id]?.single] : form[it.id]?.multi || []
  return pick.filter(Boolean).some((v) => opts.find((o) => o.v === v)?.ok === false)
}

/** 会被后端判 NG 的项：必须当场填说明，否则提交必被拒 */
function needRemark(it) {
  if (it.judgeType === 'NONE') return false
  if (it.itemType === 'CHECK') return form[it.id]?.valueText === 'ABNORMAL'
  if (it.itemType === 'NUMBER') return outOfRange(it)
  if (it.itemType === 'SINGLE' || it.itemType === 'MULTI') return badOption(it)
  return false
}

const isNg = (it) => needRemark(it)

function rangeText(it) {
  if (it.itemType !== 'NUMBER' || it.minVal == null || it.maxVal == null) return ''
  return `正常范围 ${it.minVal}–${it.maxVal}${it.unit || ''}`
}

function numPlaceholder(it) {
  return it.minVal != null && it.maxVal != null ? `${it.minVal}–${it.maxVal}` : '填数值'
}

// ------------------------------------------------------------------ 照片
async function onPick(it, ev) {
  const file = ev.target.files?.[0]
  ev.target.value = ''
  if (!file) return
  const key = `${it.id}-${Date.now()}`
  form[it.id].photos.push({ key, id: null, url: null })
  // 必须从数组里把 proxy 取回来再赋值：直接改 push 进去的那个原始对象，
  // 数据变了但视图不刷新（进度不加、加载圈不消失、用户会以为没传上再拍一张）。
  const slotOf = () => form[it.id].photos.find((p) => p.key === key)
  try {
    const compressed = await compressImage(file)
    const vo = await uploadPhoto(compressed, { takenAt: localDateTime() })
    const slot = slotOf()
    if (!slot) return // 上传期间用户把这张删了，不用再回填
    slot.id = vo?.id || null
    slot.url = await photoObjectUrl(slot.id)
  } catch (e) {
    form[it.id].photos = form[it.id].photos.filter((p) => p.key !== key)
    showToast({ message: '照片上传失败，请重拍', position: 'bottom' })
  }
}

function removePhoto(it, index) {
  const [removed] = form[it.id].photos.splice(index, 1)
  if (removed?.url) URL.revokeObjectURL(removed.url)
}

async function preview(it, index) {
  const urls = form[it.id].photos.map((p) => p.url).filter(Boolean)
  showImagePreview({ images: urls, startPosition: index })
}

// ------------------------------------------------------------------ 加载 / 草稿
async function load() {
  loading.value = true
  try {
    task.value = await taskDetail(taskId)
    const list = (await tplVersionItems(task.value.tplVerId)) || []
    items.value = [...list].sort((a, b) => (a.sortNo ?? 0) - (b.sortNo ?? 0))
    ensureForm()
    restoreDraft()
  } catch (e) {
    task.value = null
  } finally {
    loading.value = false
  }
}

function restoreDraft() {
  let saved = null
  try {
    saved = JSON.parse(localStorage.getItem(DRAFT_KEY) || 'null')
  } catch {
    saved = null
  }
  if (!saved) return
  if (saved.remark) remark.value = saved.remark
  let any = false
  for (const it of items.value) {
    const s = saved.form?.[it.id]
    if (!s) continue
    const f = form[it.id]
    f.valueText = s.valueText ?? f.valueText
    f.numText = s.numText ?? f.numText
    f.single = s.single ?? f.single
    f.multi = Array.isArray(s.multi) ? s.multi : f.multi
    f.remark = s.remark ?? f.remark
    // 照片只存 id：blob url 跨会话无效，回来重新拉一遍预览
    const ids = Array.isArray(s.photoIds) ? s.photoIds : []
    f.photos = ids.map((id) => ({ key: `d${id}`, id, url: null }))
    f.photos.forEach((p, i) => {
      photoObjectUrl(p.id)
        .then((u) => {
          const target = form[it.id].photos[i]
          if (target && target.id === p.id) target.url = u
        })
        .catch(() => {})
    })
    if (isAnswered(it) || ids.length) any = true
  }
  draftRestored.value = any
}

let draftTimer = null
watch(
  () => [JSON.stringify(form), remark.value],
  () => {
    if (loading.value || submitted.value) return
    clearTimeout(draftTimer)
    draftTimer = setTimeout(saveDraft, 400)
  }
)

function saveDraft() {
  const payload = { remark: remark.value, form: {} }
  for (const it of items.value) {
    const f = form[it.id]
    payload.form[it.id] = {
      valueText: f.valueText,
      numText: f.numText,
      single: f.single,
      multi: f.multi,
      remark: f.remark,
      photoIds: f.photos.filter((p) => p.id).map((p) => p.id)
    }
  }
  try {
    localStorage.setItem(DRAFT_KEY, JSON.stringify(payload))
  } catch {
    /* 存储满了也不该影响填写 */
  }
}

function clearDraft() {
  try {
    localStorage.removeItem(DRAFT_KEY)
  } catch {
    /* ignore */
  }
}

// ------------------------------------------------------------------ 提交
function buildItems() {
  return items.value.map((it) => {
    const f = form[it.id]
    const answer = {
      tplItemId: it.id,
      valueText: null,
      valueNum: null,
      valueJson: null,
      remark: (f.remark || '').trim() || null,
      photoIds: f.photos.filter((p) => p.id).map((p) => p.id)
    }
    switch (it.itemType) {
      case 'CHECK':
        answer.valueText = f.valueText
        break
      case 'NUMBER':
        answer.valueNum = numOf(it)
        break
      case 'SINGLE':
        answer.valueJson = f.single ? JSON.stringify([f.single]) : null
        break
      case 'MULTI':
        answer.valueJson = (f.multi || []).length ? JSON.stringify(f.multi) : null
        break
      case 'TEXT':
        answer.valueText = (f.valueText || '').trim() || null
        break
      default:
        break
    }
    return answer
  })
}

/** 本地先拦一遍，别让师傅在弱网里等 3 秒才被后端拒 */
function validate() {
  for (const it of items.value) {
    const f = form[it.id]
    const uploading = f.photos.some((p) => !p.id)
    if (uploading) return `「${it.itemName}」照片还在上传，稍等一下`
    if ((it.required === 1 || it.photoRequired === 1) && !isAnswered(it)) {
      return `「${it.itemName}」还没填`
    }
    if (it.photoRequired === 1 && !f.photos.length) {
      return `「${it.itemName}」要求拍照`
    }
    if (needRemark(it) && !(f.remark || '').trim()) {
      return `「${it.itemName}」判为不合格，必须填异常说明`
    }
  }
  return null
}

async function submit() {
  const err = validate()
  if (err) {
    showToast({ message: err, position: 'bottom' })
    const firstBad = items.value.find(
      (it) =>
        (it.required === 1 && !isAnswered(it)) ||
        (it.photoRequired === 1 && !form[it.id].photos.length) ||
        (needRemark(it) && !(form[it.id].remark || '').trim())
    )
    if (firstBad) document.getElementById(`item-${firstBad.id}`)?.scrollIntoView({ block: 'center' })
    return
  }

  submitting.value = true
  try {
    const record = await submitRecord({
      taskId,
      clientRecordId,
      startedAt,
      clientTime: localDateTime(),
      deviceInfo: String(navigator.userAgent || '').slice(0, 200),
      remark: remark.value.trim() || null,
      items: buildItems()
    })
    submitted.value = true
    clearDraft()
    showToast({ message: '已提交', position: 'bottom' })
    if (record?.id) router.replace(`/records/${record.id}`)
    else router.replace('/tasks')
  } catch (e) {
    // 失败就把当前填写留在草稿里（http 层已提示「网络不可用，填写内容已保留」）
    saveDraft()
  } finally {
    submitting.value = false
  }
}

function back() {
  router.back()
}

function hhmm(v) {
  if (!v) return '—'
  const s = String(v).replace('T', ' ')
  return s.length >= 16 ? s.slice(11, 16) : s
}

function toDate(v) {
  if (!v) return null
  const d = new Date(String(v).replace(' ', 'T'))
  return Number.isNaN(d.getTime()) ? null : d
}

function uuid() {
  if (globalThis.crypto?.randomUUID) return globalThis.crypto.randomUUID().replace(/-/g, '')
  return `m${Date.now().toString(36)}${Math.random().toString(36).slice(2, 10)}`
}

onMounted(load)
onBeforeUnmount(() => {
  clearTimeout(draftTimer)
  // 页面走了也要存一次，防止刚好在防抖窗口内退出；
  // 但提交成功后跳转也会走到这里，那时不能再存回草稿
  if (!submitted.value && items.value.length) saveDraft()
})
</script>

<style scoped>
.page-loading {
  padding: 48px 0;
  text-align: center;
}

.mb8 { margin-bottom: 8px; }
.mt12 { margin-top: 12px; }

.head {
  margin-bottom: 4px;
}

.group-title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin: 16px 16px 6px;
  font-size: 13px;
  font-weight: 600;
  color: var(--app-sub);
}

.card {
  margin: 0 12px 10px;
  padding: 12px;
  background: #fff;
  border-radius: 8px;
  border-left: 3px solid transparent;
}

/* 判为不合格的项整张小卡描红，扫一眼就知道哪几项有问题 */
.card.ng {
  border-left-color: var(--van-danger-color);
  background: #fff8f8;
}

.item-head {
  align-items: flex-start;
}

.item-name {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  font-size: 15px;
  font-weight: 600;
  min-width: 0;
}

.idx {
  min-width: 20px;
  height: 20px;
  border-radius: 10px;
  background: #eef3fb;
  color: var(--van-primary-color);
  font-size: 12px;
  font-weight: 600;
  text-align: center;
  line-height: 20px;
}

.name-text {
  min-width: 0;
}

.ok-icon {
  color: var(--van-success-color);
  font-size: 18px;
}

.range {
  margin: 4px 0 0;
}

.ctrl {
  margin-top: 10px;
}

.num-field {
  padding: 0;
  border-bottom: 1px solid var(--app-line);
}

.unit {
  color: var(--app-sub);
  font-size: 13px;
}

.tip-line {
  margin: 6px 0 0;
  font-size: 12px;
  line-height: 1.5;
}

.opt {
  padding: 10px 0;
  min-height: 44px;
}

.opt-tag {
  margin-left: 6px;
}

.photos {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 8px;
}

.photo {
  position: relative;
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

.photo.add {
  border: 1px dashed #c8c9cc;
  color: #969799;
  font-size: 24px;
  line-height: 1;
}

.photo .del {
  position: absolute;
  top: 0;
  right: 0;
  width: 20px;
  height: 20px;
  line-height: 18px;
  text-align: center;
  color: #fff;
  background: rgba(0, 0, 0, 0.55);
  border-radius: 0 0 0 8px;
  font-size: 14px;
}

.file {
  display: none;
}

.remark {
  margin-top: 10px;
  padding: 0;
  border-top: 1px solid var(--app-line);
  padding-top: 8px;
}

.ok { color: var(--van-success-color); }
</style>
