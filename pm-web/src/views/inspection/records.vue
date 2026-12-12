<template>
  <div class="page">
    <div class="page-head">
      <div class="head-left">
        <h2>点检记录</h2>
        <span class="sub">
          逐项值、判定、现场照片；修订保留完整痕迹
          <template v-if="rows.length">（本页 {{ rows.length }} 条，其中异常 {{ abnormalOnPage }} 条）</template>
        </span>
      </div>
      <div class="head-right">
        <el-tag v-if="manage.verified" type="success" effect="plain">
          管理态有效至 {{ timeOf(manage.expireAt) }}
        </el-tag>
        <el-button v-else-if="canWrite" :icon="Lock" @click="enterManage">进入管理态</el-button>
        <el-button :icon="Download" @click="exportCsv">导出</el-button>
      </div>
    </div>

    <div class="filter-bar">
      <el-date-picker v-model="dateRange" type="daterange" value-format="YYYY-MM-DD"
                      start-placeholder="提交日从" end-placeholder="到"
                      unlink-panels style="width: 250px" @change="search" />
      <el-select v-model="query.result" placeholder="全部结果" clearable style="width: 130px" @change="search">
        <el-option label="正常" value="NORMAL" />
        <el-option label="异常" value="ABNORMAL" />
      </el-select>
      <el-select v-model="query.targetId" filterable remote clearable
                 :remote-method="searchAssets" :loading="assetLoading"
                 placeholder="设备名 / 编号" style="width: 190px" @change="search">
        <el-option v-for="a in assetOptions" :key="a.id" :label="`${a.name}（${a.eqpNo || a.id}）`" :value="a.id" />
      </el-select>
      <el-select v-model="query.executorId" filterable clearable placeholder="执行人"
                 style="width: 140px" @change="search">
        <el-option v-for="u in userOptions" :key="u.id" :label="u.realName || u.username" :value="u.id" />
      </el-select>
      <el-input v-model="query.keyword" placeholder="记录号 / 执行人" clearable style="width: 170px"
                @keyup.enter="search" @clear="search" />
      <el-checkbox v-model="includeHistory" @change="search">含历史版本</el-checkbox>
      <el-button :icon="Search" @click="search">查询</el-button>
    </div>

    <el-table v-loading="loading" :data="rows" border stripe :row-class-name="recordRowClass">
      <el-table-column label="记录号" width="180">
        <template #default="{ row }">
          <span>{{ row.recordNo }}</span>
          <el-tag v-if="row.superseded === 1" size="small" type="info" class="ml4">旧版</el-tag>
          <el-tag v-else-if="(row.revision ?? 1) > 1" size="small" type="warning" class="ml4">
            第 {{ row.revision }} 版
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="提交时间" width="150">
        <template #default="{ row }">
          <div>{{ dateTimeOf(row.submittedAt) }}</div>
          <div class="sub2">耗时 {{ durationText(row.durationSec) }}</div>
        </template>
      </el-table-column>
      <el-table-column label="设备 / 任务" min-width="190" show-overflow-tooltip>
        <template #default="{ row }">
          <div>{{ row.targetName || '—' }}</div>
          <div class="sub2">{{ row.taskNo || '—' }}</div>
        </template>
      </el-table-column>
      <el-table-column label="执行人" width="120" show-overflow-tooltip>
        <template #default="{ row }">{{ row.executorName || '—' }}</template>
      </el-table-column>
      <el-table-column label="结果" width="130" align="center">
        <template #default="{ row }">
          <el-tag :type="row.result === 'ABNORMAL' ? 'danger' : 'success'" size="small"
                  :effect="row.result === 'ABNORMAL' ? 'dark' : 'light'">
            {{ row.resultLabel }}
          </el-tag>
          <div v-if="row.abnormalCount > 0" class="ng-text sub-count">NG {{ row.abnormalCount }} 项</div>
        </template>
      </el-table-column>
      <el-table-column label="照片" width="80" align="center">
        <template #default="{ row }">{{ row.photoCount ?? 0 }}</template>
      </el-table-column>
      <el-table-column label="标记" width="110">
        <template #default="{ row }">
          <el-tag v-if="row.offlineFlag === 1" size="small" type="info" class="ml4">离线提交</el-tag>
          <el-tag v-if="row.timeSkewFlag === 1" size="small" type="warning" class="ml4">时钟偏差</el-tag>
          <span v-if="row.offlineFlag !== 1 && row.timeSkewFlag !== 1" class="sub2">—</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="130" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="openDetail(row)">详情</el-button>
          <!-- 修订是管理动作：后端 @RequireManagePassword，前端在未进管理态时不放出按钮 -->
          <el-button v-if="canWrite && row.superseded !== 1 && manage.verified" link type="warning"
                     @click="openRevise(row)">修订</el-button>
          <el-tooltip v-else-if="canWrite && row.superseded !== 1" content="修订属管理动作，先点右上角「进入管理态」"
                      placement="top">
            <span class="locked">修订</span>
          </el-tooltip>
        </template>
      </el-table-column>
    </el-table>

    <el-pagination class="pager" background layout="total, sizes, prev, pager, next"
                   :total="total" :current-page="query.page" :page-size="query.size"
                   :page-sizes="[20, 50, 100]"
                   @current-change="(p) => { query.page = p; load() }"
                   @size-change="(s) => { query.size = s; query.page = 1; load() }" />

    <!-- 明细抽屉：逐项值 / 判定 / 异常说明 / 照片；NG 行整行高亮 -->
    <el-drawer v-model="detailDrawer" title="点检记录详情" size="760px" destroy-on-close>
      <template v-if="detail">
        <el-descriptions :column="2" border size="small">
          <el-descriptions-item label="记录号">
            {{ detail.recordNo }}
            <el-tag v-if="(detail.revision ?? 1) > 1" size="small" type="warning" class="ml4">
              第 {{ detail.revision }} 版
            </el-tag>
            <el-tag v-if="detail.superseded === 1" size="small" type="info" class="ml4">已被修订</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="结果">
            <el-tag :type="detail.result === 'ABNORMAL' ? 'danger' : 'success'" size="small"
                    :effect="detail.result === 'ABNORMAL' ? 'dark' : 'light'">
              {{ detail.resultLabel }}
            </el-tag>
            <span v-if="detail.abnormalCount > 0" class="ng-text ml4">异常 {{ detail.abnormalCount }} 项</span>
          </el-descriptions-item>
          <el-descriptions-item label="设备">{{ detail.targetName || '—' }}</el-descriptions-item>
          <el-descriptions-item label="任务号">{{ detail.taskNo || '—' }}</el-descriptions-item>
          <el-descriptions-item label="执行人">{{ detail.executorName || '—' }}</el-descriptions-item>
          <el-descriptions-item label="提交时间">{{ dateTimeOf(detail.submittedAt) }}</el-descriptions-item>
          <el-descriptions-item label="开始时间">{{ dateTimeOf(detail.startedAt) }}</el-descriptions-item>
          <el-descriptions-item label="耗时">{{ durationText(detail.durationSec) }}</el-descriptions-item>
          <el-descriptions-item label="照片数">{{ detail.photoCount ?? 0 }}</el-descriptions-item>
          <el-descriptions-item label="标记">
            <el-tag v-if="detail.offlineFlag === 1" size="small" type="info" class="ml4">离线提交</el-tag>
            <el-tag v-if="detail.timeSkewFlag === 1" size="small" type="warning" class="ml4">时钟偏差</el-tag>
            <span v-if="detail.offlineFlag !== 1 && detail.timeSkewFlag !== 1" class="sub2">—</span>
          </el-descriptions-item>
          <el-descriptions-item v-if="detail.remark" label="整单备注" :span="2">{{ detail.remark }}</el-descriptions-item>
          <el-descriptions-item v-if="coordText(detail)" label="提交定位" :span="2">{{ coordText(detail) }}</el-descriptions-item>
        </el-descriptions>

        <div class="section-title">逐项明细（不合格项已高亮）</div>
        <el-table :data="detail.items || []" border size="small" :row-class-name="itemRowClass">
          <el-table-column type="index" label="#" width="46" align="center" />
          <el-table-column label="点检项" min-width="150">
            <template #default="{ row }">
              <span :class="{ 'ng-text': row.judge === 'NG' }">{{ row.itemName }}</span>
              <div class="sub2">{{ row.itemTypeLabel }}</div>
            </template>
          </el-table-column>
          <el-table-column label="现场值" min-width="110">
            <template #default="{ row }">
              <span :class="{ 'ng-text': row.judge === 'NG' }">{{ valueTextOf(row) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="判定" width="76" align="center">
            <template #default="{ row }">
              <el-tag :type="judgeTag(row.judge)" size="small"
                      :effect="row.judge === 'NG' ? 'dark' : 'light'">{{ row.judgeLabel }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="异常说明" min-width="150" show-overflow-tooltip>
            <template #default="{ row }">
              <span v-if="row.remark" :class="{ 'ng-text': row.judge === 'NG' }">{{ row.remark }}</span>
              <span v-else class="sub2">—</span>
            </template>
          </el-table-column>
          <el-table-column label="照片" width="120">
            <template #default="{ row }">
              <div v-if="(row.photos || []).length" class="thumbs">
                <el-image v-for="p in row.photos" :key="p.id" :src="srcOf(p.id)" fit="cover"
                          class="thumb" :preview-src-list="row.photos.map((x) => srcOf(x.id))"
                          preview-teleported :initial-index="0" />
              </div>
              <span v-else class="sub2">—</span>
            </template>
          </el-table-column>
        </el-table>

        <template v-if="(detail.photos || []).length">
          <div class="section-title">整单照片（现场环境）</div>
          <div class="thumbs">
            <el-image v-for="p in detail.photos" :key="p.id" :src="srcOf(p.id)" fit="cover"
                      class="thumb thumb-lg" :preview-src-list="detail.photos.map((x) => srcOf(x.id))"
                      preview-teleported />
          </div>
        </template>

        <div v-if="canWrite && detail.superseded !== 1" class="drawer-foot">
          <el-button v-if="manage.verified" type="warning" @click="openRevise(detail)">修订这条记录</el-button>
          <el-button v-else @click="enterManage">进入管理态后修订</el-button>
        </div>
      </template>
    </el-drawer>

    <!-- 修订弹窗：原因必填 + 逐项改值；判定仍由服务端重算 -->
    <el-dialog v-model="reviseDialog" title="修订点检记录" width="820px" destroy-on-close
               :close-on-click-modal="false">
      <div v-if="reviseTarget" class="revise-top">
        <span>记录号 <b>{{ reviseTarget.recordNo }}</b></span>
        <span class="sub2">· {{ reviseTarget.targetName || '—' }} · {{ dateTimeOf(reviseTarget.submittedAt) }}</span>
        <span class="sub2">· 修订后为第 {{ (reviseTarget.revision ?? 1) + 1 }} 版（原记录保留）</span>
      </div>

      <el-form ref="reviseRef" :model="reviseForm" :rules="reviseRules" label-width="90px" class="revise-form">
        <el-form-item label="修订原因" prop="reason">
          <el-input v-model="reviseForm.reason" type="textarea" :rows="2" maxlength="200" show-word-limit
                    placeholder="如：回风温度 24 抄成 26，按现场记录仪更正" />
        </el-form-item>
        <el-form-item label="整单备注">
          <el-input v-model="reviseForm.remark" type="textarea" :rows="2" maxlength="500" show-word-limit
                    :placeholder="reviseTarget?.remark ? '留空则沿用原备注' : '可不填'" />
        </el-form-item>
      </el-form>

      <div class="section-title">逐项改值</div>
      <el-table :data="reviseRows" border size="small" :row-class-name="reviseRowClass">
        <el-table-column label="点检项" min-width="150">
          <template #default="{ row }">
            <span>{{ row.itemName }}</span>
            <div class="sub2">
              {{ row.itemTypeLabel }}
              <template v-if="row.required === 1"> · 必填</template>
              <template v-if="row.photoRequired === 1"> · 必拍照</template>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="值" min-width="230">
          <template #default="{ row }">
            <el-radio-group v-if="row.itemType === 'CHECK'" v-model="row.valueText" size="small">
              <el-radio-button value="OK">正常</el-radio-button>
              <el-radio-button value="ABNORMAL">异常</el-radio-button>
            </el-radio-group>

            <div v-else-if="row.itemType === 'NUMBER'" class="num-cell">
              <el-input-number v-model="row.valueNum" :precision="row.numPrecision ?? 1"
                               :controls="false" size="small" style="width: 120px" />
              <span v-if="row.unit" class="unit">{{ row.unit }}</span>
              <span v-if="row.rangeText" class="sub2 range">正常 {{ row.rangeText }}</span>
            </div>

            <el-select v-else-if="row.itemType === 'SINGLE'" v-model="row.valueText" clearable
                       size="small" style="width: 100%" placeholder="请选择">
              <el-option v-for="o in row.options" :key="o.v" :label="o.v" :value="o.v">
                <span>{{ o.v }}</span>
                <el-tag v-if="o.ok === false" size="small" type="danger" class="ml4">不合格项</el-tag>
              </el-option>
            </el-select>

            <el-select v-else-if="row.itemType === 'MULTI'" v-model="row.valueJson" multiple clearable
                       size="small" style="width: 100%" placeholder="可多选">
              <el-option v-for="o in row.options" :key="o.v" :label="o.v" :value="o.v">
                <span>{{ o.v }}</span>
                <el-tag v-if="o.ok === false" size="small" type="danger" class="ml4">不合格项</el-tag>
              </el-option>
            </el-select>

            <el-input v-else-if="row.itemType === 'PHOTO'" :model-value="`现场照片 ${row.photos.length} 张（沿用原记录）`"
                      disabled size="small" />

            <el-input v-else v-model="row.valueText" size="small" maxlength="500" placeholder="文本" />
          </template>
        </el-table-column>
        <el-table-column label="异常说明" min-width="200">
          <template #default="{ row }">
            <el-input v-if="willBeNg(row)" v-model="row.remark" size="small" maxlength="500"
                      placeholder="判为不合格，必须说明问题" />
            <span v-else class="sub2">{{ row.remark || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="照片" width="96">
          <template #default="{ row }">
            <div v-if="row.photos.length" class="thumbs">
              <el-image v-for="p in row.photos" :key="p.id" :src="srcOf(p.id)" fit="cover"
                        class="thumb" :preview-src-list="row.photos.map((x) => srcOf(x.id))"
                        preview-teleported />
            </div>
            <span v-else class="sub2">—</span>
          </template>
        </el-table-column>
      </el-table>
      <div class="revise-tip">
        判定不随前端改动：提交后服务端按模板阈值 / 选项重新判一遍，原记录置为「已被修订」，两版都查得到。
      </div>

      <template #footer>
        <el-button @click="reviseDialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitRevise">提交修订</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Download, Lock, Search } from '@element-plus/icons-vue'
import {
  insPhotoObjectUrl, insRecordGet, insRecordPage, insRecordRevise, insVerItems
} from '@/api/inspection'
import { assetOptions as assetOptionsApi } from '@/api/equipment'
import { userOptions as userOptionsApi } from '@/api/system'
import { useManageAuthStore } from '@/store/manageAuth'
import { useUserStore } from '@/store/user'

const userStore = useUserStore()
const manage = useManageAuthStore()
const canWrite = computed(() => userStore.hasPerm('inspection', 'write'))

const loading = ref(false)
const saving = ref(false)
const assetLoading = ref(false)
const rows = ref([])
const total = ref(0)
const dateRange = ref(null)
const includeHistory = ref(false)
const userOptions = ref([])
const assetOptions = ref([])

const query = reactive({ result: null, targetId: null, executorId: null, keyword: '', page: 1, size: 20 })

const detailDrawer = ref(false)
const detail = ref(null)

const reviseDialog = ref(false)
const reviseRef = ref()
const reviseTarget = ref(null)
const reviseRows = ref([])
const reviseForm = reactive({ reason: '', remark: '' })
const reviseRules = {
  reason: [{ required: true, message: '请填写修订原因', trigger: 'blur' }]
}

const abnormalOnPage = computed(() => rows.value.filter((r) => r.result === 'ABNORMAL').length)

// ---------------------------------------------------------------- 展示口径

function timeOf(v) {
  if (!v) return '—'
  const s = String(v).replace('T', ' ')
  return s.length >= 16 ? s.slice(11, 16) : s
}

function dateTimeOf(v) {
  if (!v) return '—'
  return String(v).replace('T', ' ').slice(0, 16)
}

function durationText(sec) {
  const n = Number(sec)
  if (!Number.isFinite(n) || n < 0) return '—'
  if (n < 60) return `${n} 秒`
  const m = Math.floor(n / 60)
  if (m < 60) return `${m} 分 ${n % 60} 秒`
  return `${Math.floor(m / 60)} 时 ${m % 60} 分`
}

function coordText(r) {
  if (r?.latitude == null || r?.longitude == null) return ''
  return `${Number(r.latitude).toFixed(6)}, ${Number(r.longitude).toFixed(6)}`
}

const JUDGE_TAG = { OK: 'success', NG: 'danger', NA: 'info' }
const judgeTag = (j) => JUDGE_TAG[j] || 'info'

/** 明细的「现场值」：按类型取值，多选拼成顿号串 */
function valueTextOf(row) {
  if (!row) return '—'
  switch (row.itemType) {
    case 'CHECK':
      if (row.valueText === 'OK') return '正常'
      if (row.valueText === 'ABNORMAL') return '异常'
      return row.valueText || '—'
    case 'NUMBER':
      return row.valueNum == null ? '—' : String(row.valueNum)
    case 'SINGLE':
    case 'MULTI': {
      const sel = parseSelected(row.valueJson)
      return sel.length ? sel.join('、') : '—'
    }
    case 'PHOTO':
      return row.judge === 'OK' ? '已拍照' : '—'
    default:
      return row.valueText || '—'
  }
}

function parseSelected(valueJson) {
  if (!valueJson) return []
  let raw = valueJson
  if (typeof raw === 'string') {
    try {
      raw = JSON.parse(raw)
    } catch (e) {
      return [valueJson]
    }
  }
  if (!Array.isArray(raw)) return []
  return raw.map((x) => (x && typeof x === 'object' ? x.v : x)).filter((x) => x != null)
}

/** 列表行：不合格整行淡红，被修订的旧版整行灰掉 */
function recordRowClass({ row }) {
  if (row.superseded === 1) return 'history-row'
  return row.result === 'ABNORMAL' ? 'ng-row' : ''
}

function itemRowClass({ row }) {
  return row.judge === 'NG' ? 'ng-row' : ''
}

function reviseRowClass({ row }) {
  return willBeNg(row) ? 'ng-row' : ''
}

// ---------------------------------------------------------------- 照片（blob）

const photoSrc = reactive({})

function srcOf(photoId) {
  return photoSrc[photoId] || ''
}

async function ensurePhotos(list) {
  const ids = []
  for (const p of list || []) {
    if (p && p.id && !photoSrc[p.id]) ids.push(p.id)
  }
  await Promise.all(ids.map(async (id) => {
    try {
      photoSrc[id] = await insPhotoObjectUrl(id)
    } catch (e) {
      photoSrc[id] = ''
    }
  }))
}

function releasePhotos() {
  Object.keys(photoSrc).forEach((id) => {
    if (photoSrc[id]) URL.revokeObjectURL(photoSrc[id])
    delete photoSrc[id]
  })
}

onBeforeUnmount(releasePhotos)

// ---------------------------------------------------------------- 列表

async function load() {
  loading.value = true
  try {
    const params = { ...query }
    if (dateRange.value && dateRange.value.length === 2) {
      params.dateFrom = dateRange.value[0]
      params.dateTo = dateRange.value[1]
    }
    if (includeHistory.value) params.includeHistory = 1
    const data = await insRecordPage(params)
    rows.value = data.list || []
    total.value = Number(data.total || 0)
  } finally {
    loading.value = false
  }
}

function search() {
  query.page = 1
  load()
}

async function searchAssets(kw) {
  if (!kw) return
  assetLoading.value = true
  try {
    assetOptions.value = (await assetOptionsApi(kw)) || []
  } finally {
    assetLoading.value = false
  }
}

async function openDetail(row) {
  detailDrawer.value = true
  detail.value = null
  const data = await insRecordGet(row.id)
  detail.value = data
  // 明细照片 + 整单照片一次拉完；缩略图拿不到不影响其余内容
  const all = []
  for (const it of data.items || []) all.push(...(it.photos || []))
  all.push(...(data.photos || []))
  ensurePhotos(all)
}

async function enterManage() {
  const passed = await manage.requestVerify()
  if (passed) {
    await manage.refresh()
    ElMessage.success('已进入管理态，30 分钟内修订不再重复验证')
  }
}

// ---------------------------------------------------------------- 修订

async function openRevise(row) {
  if (!manage.verified) {
    await enterManage()
    if (!manage.verified) return
  }
  reviseTarget.value = row
  reviseForm.reason = ''
  reviseForm.remark = ''
  reviseRows.value = []
  reviseDialog.value = true

  const full = row.items && row.items.length ? row : await insRecordGet(row.id)
  reviseTarget.value = full
  let tplItems = []
  try {
    tplItems = (await insVerItems(full.tplVerId)) || []
  } catch (e) {
    ElMessage.warning('模板明细读取失败，只能按记录原值展示')
  }
  const byTpl = new Map()
  for (const it of full.items || []) byTpl.set(it.tplItemId, it)

  reviseRows.value = tplItems.map((t) => {
    const old = byTpl.get(t.id) || {}
    const selected = parseSelected(old.valueJson)
    return {
      tplItemId: t.id,
      itemName: t.itemName || old.itemName,
      itemType: t.itemType || old.itemType,
      itemTypeLabel: t.itemTypeLabel || old.itemTypeLabel,
      judgeType: t.judgeType,
      unit: t.unit,
      numPrecision: t.numPrecision,
      minVal: t.minVal,
      maxVal: t.maxVal,
      rangeText: t.minVal != null && t.maxVal != null ? `${t.minVal} ~ ${t.maxVal}` : '',
      options: t.options || [],
      required: t.required,
      photoRequired: t.photoRequired,
      // CHECK 存 OK/ABNORMAL、SINGLE 存单个选项值、TEXT 存文本，都走 valueText；
      // MULTI 才需要数组，走 valueJson —— 与提交接口的字段口径保持一致
      valueText: t.itemType === 'SINGLE'
        ? (selected[0] || '')
        : (old.valueText ?? (t.itemType === 'CHECK' ? 'OK' : '')),
      valueNum: old.valueNum ?? null,
      valueJson: t.itemType === 'MULTI' ? selected : [],
      remark: old.remark || '',
      photos: old.photos || []
    }
  })

  const photoList = []
  reviseRows.value.forEach((r) => photoList.push(...r.photos))
  ensurePhotos(photoList)
}

/** 前端预判「这一项会被判 NG」——只用来决定要不要出异常说明输入框，权威判定仍在服务端 */
function willBeNg(row) {
  if (!row || row.judgeType === 'NONE') return false
  if (row.itemType === 'CHECK') return row.valueText === 'ABNORMAL'
  if (row.itemType === 'NUMBER') {
    if (row.valueNum == null || row.valueNum === '') return false
    if (row.judgeType !== 'RANGE' || row.minVal == null || row.maxVal == null) return false
    const n = Number(row.valueNum)
    if (!Number.isFinite(n)) return false
    return n < Number(row.minVal) || n > Number(row.maxVal)
  }
  if (row.itemType === 'SINGLE' || row.itemType === 'MULTI') {
    if (row.judgeType !== 'OPTION') return false
    const sel = row.valueJson || []
    if (!sel.length) return false
    return sel.some((v) => {
      const o = (row.options || []).find((x) => x.v === v)
      return o && o.ok === false
    })
  }
  return false
}

function buildReviseItems() {
  return reviseRows.value.map((r) => {
    const one = { tplItemId: r.tplItemId }
    if (r.itemType === 'NUMBER') {
      one.valueNum = r.valueNum === '' || r.valueNum == null ? null : r.valueNum
    } else if (r.itemType === 'SINGLE') {
      one.valueJson = r.valueText ? JSON.stringify([r.valueText]) : null
    } else if (r.itemType === 'MULTI') {
      one.valueJson = (r.valueJson || []).length ? JSON.stringify(r.valueJson) : null
    } else if (r.itemType !== 'PHOTO') {
      one.valueText = r.valueText || null
    }
    // 照片不传 photoIds：服务端把原记录同一项的照片回填进来并继承，避免必拍照项被判 13014
    if (r.remark) one.remark = r.remark
    return one
  })
}

async function submitRevise() {
  await reviseRef.value.validate()
  const missing = reviseRows.value.filter((r) => willBeNg(r) && !String(r.remark || '').trim())
  if (missing.length) {
    ElMessage.warning(`「${missing[0].itemName}」判为不合格，请填写异常说明`)
    return
  }
  saving.value = true
  try {
    const vo = await insRecordRevise(reviseTarget.value.id, {
      reason: reviseForm.reason.trim(),
      remark: reviseForm.remark.trim() || undefined,
      items: buildReviseItems()
    })
    ElMessage.success(`已修订：${vo.recordNo}（第 ${vo.revision} 版）`)
    reviseDialog.value = false
    load()
    if (detailDrawer.value && detail.value) {
      detail.value = await insRecordGet(vo.id)
    }
  } finally {
    saving.value = false
  }
}

// ---------------------------------------------------------------- 导出

function exportCsv() {
  const head = ['记录号', '版本', '提交时间', '设备', '任务号', '执行人', '结果', '不合格项数', '照片数', '状态']
  const lines = rows.value.map((r) => [
    r.recordNo, r.revision ?? 1, r.submittedAt, r.targetName, r.taskNo, r.executorName,
    r.resultLabel, r.abnormalCount ?? 0, r.photoCount ?? 0, r.superseded === 1 ? '已被修订' : '最新'
  ].map((c) => `"${String(c ?? '').replace(/"/g, '""')}"`).join(','))
  const blob = new Blob(['\ufeff' + [head.join(','), ...lines].join('\r\n')], { type: 'text/csv;charset=utf-8' })
  const a = document.createElement('a')
  a.href = URL.createObjectURL(blob)
  a.download = `点检记录-${dateRange.value?.[0] || '全部'}.csv`
  a.click()
  URL.revokeObjectURL(a.href)
}

onMounted(async () => {
  // 管理态先与服务端对齐：刷新页面后按钮该出现就出现，不该出现就不出现
  manage.refresh()
  userOptions.value = (await userOptionsApi()) || []
  load()
})
</script>

<style scoped>
.page-head { display: flex; justify-content: space-between; align-items: flex-start; margin-bottom: 12px; }
.head-right { display: flex; gap: 8px; align-items: center; }
.head-left h2 { margin: 0 0 4px; font-size: 18px; }
.sub { color: #909399; font-size: 12px; }
.sub2 { color: #909399; font-size: 12px; }
.sub-count { font-size: 12px; margin-top: 2px; }
.filter-bar { display: flex; gap: 8px; align-items: center; margin-bottom: 12px; flex-wrap: wrap; }
.pager { margin-top: 12px; justify-content: flex-end; }
.ml4 { margin-left: 4px; }
.ml8 { margin-left: 8px; }
.section-title { margin: 18px 0 10px; font-weight: 600; font-size: 14px; }
.ng-text { color: #f56c6c; font-weight: 600; }
.locked { color: #c0c4cc; font-size: 13px; }
.thumbs { display: flex; gap: 4px; flex-wrap: wrap; }
.thumb { width: 34px; height: 34px; border-radius: 4px; cursor: zoom-in; }
.thumb-lg { width: 76px; height: 76px; }
.drawer-foot { margin-top: 18px; padding-top: 12px; border-top: 1px solid #ebeef5; text-align: right; }
.revise-top { margin-bottom: 12px; font-size: 13px; }
.revise-form { margin-bottom: 4px; }
.revise-tip { margin-top: 10px; color: #909399; font-size: 12px; line-height: 1.6; }
.num-cell { display: flex; align-items: center; gap: 6px; }
.num-cell .unit { color: #606266; font-size: 12px; }
.num-cell .range { white-space: nowrap; }

/* NG 高亮：整行淡红 + 左侧红条，靠 :deep 才能穿进 el-table 内部的 tr */
:deep(.ng-row) > td { background-color: #fef0f0 !important; }
:deep(.ng-row) > td:first-child { box-shadow: inset 3px 0 0 #f56c6c; }
:deep(.history-row) > td { color: #a8abb2; background-color: #fafafa !important; }
</style>
