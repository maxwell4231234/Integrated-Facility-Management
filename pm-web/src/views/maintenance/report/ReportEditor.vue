<template>
  <div class="rpt-editor">
    <!-- ==================== 工具栏 ==================== -->
    <div class="rpt-bar">
      <el-button text class="back" @click="goBack">‹ 返回列表</el-button>

      <el-select
        v-model="model.sysCode"
        placeholder="设备系统"
        style="width: 148px"
        :disabled="loading"
        @change="onSysChange"
      >
        <el-option v-for="t in templates" :key="t.sysCode" :label="t.sysName" :value="t.sysCode" />
      </el-select>

      <el-select
        v-model="model.tplCode"
        placeholder="保养类别"
        style="width: 140px"
        :disabled="!model.sysCode"
        @change="onCatChange"
      >
        <el-option v-for="c in catList" :key="c.catCode" :label="c.catName" :value="c.catCode" />
      </el-select>

      <el-select v-model="model.reportMonth" style="width: 92px" @change="onMonthChange">
        <el-option v-for="m in 12" :key="m" :label="`${m} 月`" :value="m" />
      </el-select>

      <el-select v-model="model.reportYear" style="width: 100px" @change="onMonthChange">
        <el-option v-for="y in yearOptions" :key="y" :label="`${y} 年`" :value="y" />
      </el-select>

      <el-checkbox v-model="model.oppo" label="OPPO 审核" />

      <div class="sp"></div>

      <el-tag v-if="model.workId" size="small" type="success" effect="plain">关联作业 #{{ model.workId }}</el-tag>
      <el-tag :type="model.status === 'DONE' ? 'success' : 'info'" size="small" effect="plain">
        {{ model.status === 'DONE' ? '已定稿' : '草稿' }}
      </el-tag>

      <el-button :icon="Picture" @click="batchPick('grid6')">＋ 六宫格</el-button>
      <el-button :icon="Picture" @click="batchPick('single')">＋ 单张</el-button>
      <el-button :icon="FolderOpened" @click="importProject">打开项目</el-button>
      <el-button :icon="FolderChecked" @click="exportProject">存项目</el-button>
      <el-button :icon="View" @click="openPreview">预览</el-button>
      <el-button :icon="Printer" type="primary" @click="printReport">打印 / 导出 PDF</el-button>
      <el-button :icon="Select" type="success" :loading="saving" @click="save(false)">保存</el-button>
      <el-button v-if="model.status !== 'DONE'" @click="save(true)">保存并定稿</el-button>
    </div>

    <!-- ==================== 填报区 ==================== -->
    <div ref="canvasRef" class="rpt-canvas" @input="scheduleStretch">
      <div v-if="!model.sysCode || !model.tplCode" class="empty-tip">
        请先在上方选择「设备系统」和「保养类别」<br />
        <span>选择后自动生成：封面 → 维保记录表 → 照片页</span>
      </div>
      <ReportPageSet
        v-else
        ref="editRef"
        :model="model"
        :photos="photos"
        :logo="logo"
        :max-extra-items="20"
        @pick-photo="pickPhoto"
        @clear-photo="clearPhoto"
        @del-page="delPage"
        @extra-change="scheduleStretch"
      />
      <div class="canvas-tip">
        导出时在打印对话框里选择「另存为 PDF」，纸张 A4、边距「无」、勾选「背景图形」。
        照片、项目文件、导出 PDF 都保存在服务器的报告包目录里，换电脑也能看到。
      </div>
    </div>

    <!-- ==================== 预览 ==================== -->
    <el-dialog
      v-model="previewVisible"
      fullscreen
      :show-close="false"
      class="rpt-preview-dialog"
      append-to-body
      destroy-on-close
    >
      <template #header>
        <div class="pv-bar">
          <span style="font-weight: 600">预览</span>
          <span class="pv-tip">第 {{ pvPage }} / {{ pvTotal }} 页</span>
          <el-button size="small" @click="gotoPage(-1)">‹ 上一页</el-button>
          <el-button size="small" @click="gotoPage(1)">下一页 ›</el-button>
          <el-button size="small" @click="fitPreview">适应宽度</el-button>
          <el-button size="small" @click="zoomPreview(-0.1)">－</el-button>
          <span class="pv-zoom">{{ Math.round(pvScale * 100) }}%</span>
          <el-button size="small" @click="zoomPreview(0.1)">＋</el-button>
          <div class="sp"></div>
          <el-button size="small" type="primary" @click="printReport">打印 / 导出 PDF</el-button>
          <el-button size="small" @click="previewVisible = false">关闭</el-button>
        </div>
      </template>
      <div ref="pvStageRef" class="pv-stage" @scroll="onPvScroll">
        <div ref="pvBoxRef" class="pv-box" :style="{ transform: `scale(${pvScale})` }">
          <ReportPageSet ref="pvRef" :model="model" :photos="photos" :logo="logo" readonly />
        </div>
      </div>
    </el-dialog>

    <!-- ==================== 打印容器（屏幕外，可测量） ==================== -->
    <Teleport to="body">
      <div id="wb-report-print">
        <ReportPageSet ref="printRef" :model="model" :photos="photos" :logo="logo" readonly />
      </div>
    </Teleport>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import html2canvas from 'html2canvas'
import {
  FolderChecked,
  FolderOpened,
  Picture,
  Printer,
  Select,
  View
} from '@element-plus/icons-vue'
import ReportPageSet from './ReportPageSet.vue'
import {
  reportCreate,
  reportGet,
  reportPrefillByWork,
  reportUpdate,
  tplList,
  bundlePhotos,
  bundleUploadPhoto,
  bundleDeletePhoto,
  bundleSaveJson,
  bundleSavePdf
} from '@/api/report'
import { assetGet } from '@/api/equipment'
import './report.css'

const route = useRoute()
const router = useRouter()

const templates = ref([])
const loading = ref(false)
const saving = ref(false)
const logo = ref('')

const canvasRef = ref(null)
const editRef = ref(null)
const printRef = ref(null)
const pvRef = ref(null)
const pvStageRef = ref(null)
const pvBoxRef = ref(null)

const photos = ref({})
// 待上传的照片：key = `${pi}-${si}`，value = 原始 File（null 表示已删除）
const dirtyPhotos = ref({})

const MAX_EDGE = 1600
const QUALITY = 0.85
const GRID_SLOTS = 6

function today() {
  const d = new Date()
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

function newGridPage(type = 'grid6') {
  const n = type === 'grid6' ? GRID_SLOTS : 1
  return { type, slots: Array.from({ length: n }, () => ({ cap: '' })) }
}

const model = reactive({
  id: null,
  sysCode: '',
  tplCode: '',
  titlePrefix: '',
  reportYear: new Date().getFullYear(),
  reportMonth: new Date().getMonth() + 1,
  status: 'DRAFT',
  docNo: '',
  docVersion: '',
  effDate: '',
  seq: '',
  devNo: '',
  devName: '',
  devModel: '',
  devLoc: '',
  careType: '',
  careTime: '',
  owner: '',
  vendor: '',
  worker: '',
  items: [],
  materials: '',
  testRun: '',
  remark: '',
  extraItems: [''],
  archiveDept: 'OPP0-GC',
  archiveDate: today(),
  archiver: '',
  reviewer: '',
  oppo: false,
  oppoReviewer: '',
  reviewDate: today(),
  photoPages: [newGridPage()],
  workId: null,
  itemId: null,
  eqpId: null
})

const catList = computed(() => templates.value.find((t) => t.sysCode === model.sysCode)?.cats || [])
const yearOptions = computed(() => {
  const y = new Date().getFullYear()
  return [y - 1, y, y + 1, y + 2]
})

// ---------------------------------------------------------------- 模板

async function loadTemplates() {
  templates.value = (await tplList()) || []
}

function splitLines(text) {
  return String(text || '')
    .split(/\r?\n/)
    .map((s) => s.trim())
    .filter(Boolean)
}

function hasPhotos() {
  return Object.keys(photos.value).length > 0
}

async function confirmPhotoReset(what) {
  if (!hasPhotos()) return true
  try {
    await ElMessageBox.confirm(`切换${what}会清空已上传的照片（封面和设备信息会保留），确定继续？`, '提示', {
      type: 'warning'
    })
    return true
  } catch {
    return false
  }
}

function applyCat(cat) {
  if (!cat) return
  model.careType = cat.catName
  model.items = splitLines(cat.items)
  model.materials = cat.materials || ''
}

function applySysDefaults(tpl, cat) {
  if (!tpl) return
  model.titlePrefix = tpl.shortName || ''
  model.docNo = tpl.docNo || ''
  model.docVersion = tpl.docVersion || ''
  model.effDate = tpl.effDate || ''
  applyCat(cat)
}

async function onSysChange() {
  if (!(await confirmPhotoReset('设备系统'))) {
    model.sysCode = route.query.sysCode || model.sysCode
    return
  }
  photos.value = {}
  dirtyPhotos.value = {}
  const tpl = templates.value.find((t) => t.sysCode === model.sysCode)
  model.tplCode = tpl?.cats?.[0]?.catCode || ''
  applySysDefaults(tpl, tpl?.cats?.[0])
  model.photoPages = [newGridPage()]
  scheduleStretch()
}

async function onCatChange() {
  if (!(await confirmPhotoReset('保养类别'))) return
  photos.value = {}
  dirtyPhotos.value = {}
  const tpl = templates.value.find((t) => t.sysCode === model.sysCode)
  applyCat(tpl?.cats?.find((c) => c.catCode === model.tplCode))
  model.photoPages = [newGridPage()]
  scheduleStretch()
}

function onMonthChange() {
  scheduleStretch()
}

// ---------------------------------------------------------------- 载入

async function loadReport(id) {
  loading.value = true
  try {
    const r = await reportGet(id)
    Object.assign(model, {
      id: r.id,
      sysCode: r.sysCode,
      tplCode: r.tplCode,
      titlePrefix: r.titlePrefix || '',
      reportYear: r.reportYear || new Date().getFullYear(),
      reportMonth: r.reportMonth || 1,
      status: r.status || 'DRAFT',
      docNo: r.docNo || '',
      docVersion: r.docVersion || '',
      effDate: r.effDate || '',
      seq: r.seq || '',
      devNo: r.devNo || '',
      devName: r.devName || '',
      devModel: r.devModel || '',
      devLoc: r.devLoc || '',
      careType: r.careType || '',
      careTime: r.careTime || '',
      owner: r.owner || '',
      vendor: r.vendor || '',
      worker: r.worker || '',
      items: splitLines(r.itemsText),
      materials: r.materials || '',
      testRun: r.testRun || '',
      remark: r.remark || '',
      extraItems: splitLines(r.extraItems).length ? splitLines(r.extraItems) : [''],
      archiveDept: r.archiveDept || '',
      archiveDate: r.archiveDate || '',
      archiver: r.archiver || '',
      reviewer: r.reviewer || '',
      oppo: !!r.oppo,
      oppoReviewer: r.oppoReviewer || '',
      reviewDate: r.reviewDate || '',
      photoPages: parsePhotoPages(r.photoPages),
      workId: r.workId,
      itemId: r.itemId,
      eqpId: r.eqpId
    })
    loadPhotos()
    scheduleStretch()
  } finally {
    loading.value = false
  }
}

function parsePhotoPages(text) {
  try {
    const arr = JSON.parse(text || '[]')
    if (!Array.isArray(arr) || !arr.length) return [newGridPage()]
    return arr.map((p) => ({
      type: p.type === 'single' ? 'single' : 'grid6',
      slots: (p.slots || []).map((s) => ({ cap: s.cap || '' }))
    }))
  } catch {
    return [newGridPage()]
  }
}

async function prefillFromWork(workId) {
  loading.value = true
  try {
    const p = await reportPrefillByWork(workId)
    model.workId = p.workId
    model.itemId = p.itemId
    model.eqpId = p.eqpId
    model.reportYear = p.reportYear || model.reportYear
    model.reportMonth = p.reportMonth || model.reportMonth
    model.sysCode = p.sysCode || templates.value[0]?.sysCode || ''
    model.tplCode = p.tplCode || templates.value[0]?.cats?.[0]?.catCode || ''
    model.titlePrefix = p.titlePrefix || ''
    model.docNo = p.docNo || ''
    model.docVersion = p.docVersion || ''
    model.effDate = p.effDate || ''
    model.careType = p.careType || ''
    model.careTime = p.careTime || ''
    model.owner = p.owner || ''
    model.vendor = p.vendor || ''
    model.worker = p.inspector || ''
    model.materials = p.materials || ''
    model.items = splitLines(p.itemsText)
    model.seq = String(p.workId || '')

    // 设备台账信息补齐（模块间不互相依赖，由前端取）
    if (p.eqpId) {
      try {
        const a = await assetGet(p.eqpId)
        model.devNo = a.eqpNo || a.assetNo || ''
        model.devName = a.name || ''
        // 型号只取 model；spec 常是长文本（如保养内容），超过 24 字就不当型号用
        model.devModel = a.model || (a.spec && a.spec.length <= 24 ? a.spec : '') || ''
        model.devLoc = a.installPlace || ''
        model.owner = a.keeper || model.owner
        model.vendor = a.vendor || model.vendor
      } catch {
        /* 设备读不到不影响填报 */
      }
    }
    scheduleStretch()
  } finally {
    loading.value = false
  }
}

// ---------------------------------------------------------------- 照片（存服务端报告包）

// photos 的值现在是对应格子的「显示 URL」（服务端地址或本地 dataURL），不再整包塞 localStorage。
// 服务端照片在 save 之后才可寻址，所以上传后先存 dataURL 显示，保存时统一上传到服务端。

function loadPhotos() {
  // 有 id 时从服务端拉照片索引，没 id 时清空（新报告还没有照片）
  if (!model.id) {
    photos.value = {}
    return
  }
  bundlePhotos(model.id)
    .then((list) => {
      const map = {}
      ;(list || []).forEach((p) => {
        map[`${p.pageNo}-${p.slotNo}`] = p.url
      })
      photos.value = map
    })
    .catch(() => {
      photos.value = {}
    })
}

function compressImage(file) {
  return new Promise((resolve) => {
    const url = URL.createObjectURL(file)
    const img = new Image()
    img.onload = () => {
      const { naturalWidth: w, naturalHeight: h } = img
      const scale = Math.min(1, MAX_EDGE / Math.max(w, h))
      const cw = Math.round(w * scale)
      const ch = Math.round(h * scale)
      const cv = document.createElement('canvas')
      cv.width = cw
      cv.height = ch
      const ctx = cv.getContext('2d')
      ctx.fillStyle = '#fff'
      ctx.fillRect(0, 0, cw, ch)
      ctx.drawImage(img, 0, 0, cw, ch)
      URL.revokeObjectURL(url)
      let out = null
      try {
        out = cv.toDataURL('image/jpeg', QUALITY)
      } catch {
        out = null
      }
      if (!out) {
        const rd = new FileReader()
        rd.onload = () => resolve(rd.result)
        rd.readAsDataURL(file)
        return
      }
      const newSize = Math.round(out.length * 0.75)
      if (scale === 1 && newSize > file.size * 1.05) {
        const rd = new FileReader()
        rd.onload = () => resolve(rd.result)
        rd.readAsDataURL(file)
      } else {
        resolve(out)
      }
    }
    img.onerror = () => {
      URL.revokeObjectURL(url)
      const rd = new FileReader()
      rd.onload = () => resolve(rd.result)
      rd.readAsDataURL(file)
    }
    img.src = url
  })
}

async function compressAll(files, limit = 3) {
  const out = new Array(files.length)
  let next = 0
  async function worker() {
    for (;;) {
      const i = next++
      if (i >= files.length) return
      try {
        out[i] = await compressImage(files[i])
      } catch {
        out[i] = null
      }
    }
  }
  await Promise.all(Array.from({ length: Math.max(1, Math.min(limit, files.length)) }, worker))
  return out
}

function pickPhoto(pi, si) {
  const inp = document.createElement('input')
  inp.type = 'file'
  inp.accept = 'image/*'
  inp.onchange = async () => {
    const f = inp.files[0]
    if (!f) return
    const data = await compressImage(f)
    photos.value = { ...photos.value, [`${pi}-${si}`]: data }
    dirtyPhotos.value[`${pi}-${si}`] = f
  }
  inp.click()
}

function clearPhoto(pi, si) {
  const next = { ...photos.value }
  delete next[`${pi}-${si}`]
  photos.value = next
  dirtyPhotos.value[`${pi}-${si}`] = null
}

function allocateSlots(type, count) {
  const targets = []
  model.photoPages.forEach((pg, pi) => {
    if (pg.type !== type) return
    pg.slots.forEach((s, si) => {
      if (!photos.value[`${pi}-${si}`] && targets.length < count) targets.push({ pi, si })
    })
  })
  while (targets.length < count) {
    const np = newGridPage(type)
    model.photoPages.push(np)
    const pi = model.photoPages.length - 1
    for (let i = 0; i < np.slots.length && targets.length < count; i++) targets.push({ pi, si: i })
  }
  return targets
}

function batchPick(type) {
  if (!model.sysCode || !model.tplCode) {
    ElMessage.warning('请先选择设备系统和保养类别')
    return
  }
  const inp = document.createElement('input')
  inp.type = 'file'
  inp.accept = 'image/*'
  inp.multiple = true
  inp.onchange = async () => {
    const files = [...inp.files]
    if (!files.length) return
    const targets = allocateSlots(type, files.length)
    const datas = await compressAll(files, 3)
    const next = { ...photos.value }
    const dirty = { ...dirtyPhotos.value }
    let ok = 0
    datas.forEach((d, i) => {
      const t = targets[i]
      if (t && d) {
        next[`${t.pi}-${t.si}`] = d
        dirty[`${t.pi}-${t.si}`] = files[i]
        ok++
      }
    })
    photos.value = next
    dirtyPhotos.value = dirty
    ElMessage.success(`已添加 ${ok} 张照片`)
    scheduleStretch()
  }
  inp.click()
}

function addPage(type) {
  model.photoPages.push(newGridPage(type))
  scheduleStretch()
}

function delPage(pi) {
  ElMessageBox.confirm('确定删除该照片页？', '提示', { type: 'warning' })
    .then(() => {
      model.photoPages.splice(pi, 1)
      const next = {}
      Object.entries(photos.value).forEach(([k, v]) => {
        const [p, s] = k.split('-').map(Number)
        if (p < pi) next[k] = v
        else if (p > pi) next[`${p - 1}-${s}`] = v
      })
      photos.value = next
      const nd = {}
      Object.entries(dirtyPhotos.value).forEach(([k, v]) => {
        const [p, s] = k.split('-').map(Number)
        if (p < pi) nd[k] = v
        else if (p > pi) nd[`${p - 1}-${s}`] = v
      })
      dirtyPhotos.value = nd
      scheduleStretch()
    })
    .catch(() => {})
}

// ---------------------------------------------------------------- 拉伸占满整页

let stretchTimer = null
function scheduleStretch() {
  clearTimeout(stretchTimer)
  stretchTimer = setTimeout(() => nextTick(doStretch), 80)
}

function stretchContainer(rootEl) {
  if (!rootEl) return
  const page = [...rootEl.querySelectorAll('.page')].find((p) => p.querySelector('table.form'))
  if (!page) return
  const body = page.querySelector('.page-body')
  const table = page.querySelector('table.form')
  const row = table.rows[3]
  const clip = row?.querySelector('.content-clip')
  if (!clip) return
  clip.style.height = 'auto'
  const scale = page.offsetWidth > 0 ? page.getBoundingClientRect().width / page.offsetWidth : 1
  const bR = body.getBoundingClientRect()
  const sR = page.querySelector('.sign-row').getBoundingClientRect()
  const deficit = (bR.bottom - sR.bottom) / scale
  if (Math.abs(deficit) > 1) {
    clip.style.height = `${clip.offsetHeight + deficit}px`
  }
  clip.style.overflow = 'hidden'
}

function doStretch() {
  stretchContainer(editRef.value?.root)
  stretchContainer(printRef.value?.root)
  stretchContainer(pvRef.value?.root)
}

function onResize() {
  if (model.sysCode) scheduleStretch()
}

// ---------------------------------------------------------------- 保存

function buildPayload(status) {
  return {
    sysCode: model.sysCode,
    tplCode: model.tplCode,
    titlePrefix: model.titlePrefix,
    reportYear: model.reportYear,
    reportMonth: model.reportMonth,
    status: status || model.status,
    seq: model.seq,
    devNo: model.devNo,
    devName: model.devName,
    devModel: model.devModel,
    devLoc: model.devLoc,
    careTime: model.careTime,
    owner: model.owner,
    vendor: model.vendor,
    worker: model.worker,
    materials: model.materials,
    testRun: model.testRun,
    remark: model.remark,
    extraItems: model.extraItems.join('\n'),
    itemsText: model.items.join('\n'),
    archiveDept: model.archiveDept,
    archiveDate: model.archiveDate || null,
    archiver: model.archiver,
    reviewer: model.reviewer,
    oppo: model.oppo ? 1 : 0,
    oppoReviewer: model.oppoReviewer,
    reviewDate: model.reviewDate || null,
    photoPages: JSON.stringify(
      model.photoPages.map((p) => ({ type: p.type, slots: p.slots.map((s) => ({ cap: s.cap || '' })) }))
    ),
    workId: model.workId,
    itemId: model.itemId,
    eqpId: model.eqpId
  }
}

async function save(finalize) {
  if (!model.sysCode || !model.tplCode) {
    ElMessage.warning('请先选择设备系统和保养类别')
    return
  }
  saving.value = true
  try {
    const status = finalize ? 'DONE' : model.status
    if (model.id) {
      await reportUpdate(model.id, buildPayload(status))
    } else {
      const id = await reportCreate(buildPayload(status))
      model.id = id
      router.replace(`/maintenance/reports/${id}`)
    }
    await syncPhotos()
    model.status = status
    ElMessage.success(finalize ? '已保存并定稿' : '已保存')
  } finally {
    saving.value = false
  }
}

// 把本地改动同步到服务端报告包：dirty 里有值就上传，null 就删，之后清空 dirty
async function syncPhotos() {
  if (!model.id) return
  const entries = Object.entries(dirtyPhotos.value)
  if (!entries.length) return
  for (const [k, file] of entries) {
    const [pi, si] = k.split('-').map(Number)
    if (file == null) {
      try {
        await bundleDeletePhoto(model.id, pi, si)
      } catch {
        /* 删失败不阻断，下次保存重试 */
      }
    } else {
      try {
        const vo = await bundleUploadPhoto(model.id, pi, si, file)
        // 换成服务端地址，之后打印/导出走服务端
        if (vo && vo.url) photos.value[k] = vo.url
      } catch {
        /* 上传失败保留 dataURL 继续显示，下次保存重试 */
      }
    }
  }
  dirtyPhotos.value = {}
}

// ---------------------------------------------------------------- 项目文件（含照片）

const PROJECT_APP = 'ifm-maintenance-report'

function exportProject() {
  if (!model.sysCode || !model.tplCode) {
    ElMessage.warning('请先选择设备系统和保养类别')
    return
  }
  const data = {
    app: PROJECT_APP,
    version: 1,
    exportedAt: new Date().toISOString(),
    report: { ...buildPayload() }
  }
  // 照片已在服务端，本地 json 只带报告文本；照片数据走服务端报告包
  const name = `维保报告_${model.titlePrefix || model.sysCode}_${model.reportMonth}月.json`
  const blob = new Blob([JSON.stringify(data)], { type: 'application/json' })

  // 下载到本机
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = name
  document.body.appendChild(a)
  a.click()
  a.remove()
  setTimeout(() => URL.revokeObjectURL(url), 5000)

  // 同时存到服务端报告包目录
  if (model.id) {
    bundleSaveJson(model.id, blob)
      .then(() => ElMessage.success(`已导出：${name}，并保存到报告包`))
      .catch(() => ElMessage.success(`已导出：${name}`))
  } else {
    ElMessage.success(`已导出：${name}`)
  }
}

function importProject() {
  const inp = document.createElement('input')
  inp.type = 'file'
  inp.accept = '.json,application/json'
  inp.onchange = () => {
    const f = inp.files[0]
    if (!f) return
    const rd = new FileReader()
    rd.onload = () => {
      try {
        const d = JSON.parse(String(rd.result))
        if (!d || d.app !== PROJECT_APP) throw new Error('这不是本系统导出的项目文件')
        const r = d.report || {}
        Object.assign(model, {
          sysCode: r.sysCode,
          tplCode: r.tplCode,
          titlePrefix: r.titlePrefix || '',
          reportYear: r.reportYear || model.reportYear,
          reportMonth: r.reportMonth || model.reportMonth,
          seq: r.seq || '',
          devNo: r.devNo || '',
          devName: r.devName || '',
          devModel: r.devModel || '',
          devLoc: r.devLoc || '',
          careType: r.careType || '',
          careTime: r.careTime || '',
          owner: r.owner || '',
          vendor: r.vendor || '',
          worker: r.worker || '',
          items: splitLines(r.itemsText),
          materials: r.materials || '',
          testRun: r.testRun || '',
          remark: r.remark || '',
          extraItems: splitLines(r.extraItems).length ? splitLines(r.extraItems) : [''],
          archiveDept: r.archiveDept || '',
          archiveDate: r.archiveDate || '',
          archiver: r.archiver || '',
          reviewer: r.reviewer || '',
          oppo: !!r.oppo,
          oppoReviewer: r.oppoReviewer || '',
          reviewDate: r.reviewDate || '',
          photoPages: parsePhotoPages(r.photoPages),
          workId: r.workId || null,
          itemId: r.itemId || null,
          eqpId: r.eqpId || null
        })
        // 旧版 json 里可能带 photos（dataURL），仅作兼容保留；新流程照片走服务端
        if (d.photos && typeof d.photos === 'object') {
          photos.value = d.photos
        } else {
          photos.value = {}
        }
        dirtyPhotos.value = {}
        ElMessage.success('已打开项目文件')
        scheduleStretch()
      } catch (e) {
        ElMessage.error(`打开失败：${e.message}`)
      }
    }
    rd.readAsText(f)
  }
  inp.click()
}

// ---------------------------------------------------------------- 预览

const previewVisible = ref(false)
const pvScale = ref(1)
const pvPage = ref(1)
const pvTotal = ref(1)

function openPreview() {
  if (!model.sysCode || !model.tplCode) {
    ElMessage.warning('请先选择设备系统和保养类别')
    return
  }
  previewVisible.value = true
  nextTick(() => {
    pvTotal.value = pvRef.value?.root?.querySelectorAll('.page').length || 1
    pvPage.value = 1
    fitPreview()
    doStretch()
  })
}

function fitPreview() {
  nextTick(() => {
    const stage = pvStageRef.value
    const page = pvRef.value?.root?.querySelector('.page')
    if (!stage || !page) return
    const avail = stage.clientWidth - 40
    pvScale.value = Math.max(0.25, Math.min(2, avail / page.offsetWidth))
  })
}

function zoomPreview(delta) {
  pvScale.value = Math.max(0.25, Math.min(2, pvScale.value + delta))
}

function gotoPage(dir) {
  const box = pvBoxRef.value
  const stage = pvStageRef.value
  if (!box || !stage) return
  const idx = Math.max(0, Math.min(pvTotal.value - 1, pvPage.value - 1 + dir))
  pvPage.value = idx + 1
  const pages = pvRef.value?.root?.querySelectorAll('.page') || []
  const target = pages[idx]
  if (target) stage.scrollTop = target.offsetTop * pvScale.value
}

function onPvScroll() {
  const stage = pvStageRef.value
  const pages = pvRef.value?.root?.querySelectorAll('.page') || []
  if (!stage || !pages.length) return
  const mid = stage.scrollTop + stage.clientHeight / 2
  for (let i = 0; i < pages.length; i++) {
    const top = pages[i].offsetTop * pvScale.value
    const bottom = top + pages[i].offsetHeight * pvScale.value
    if (mid >= top && mid < bottom) {
      pvPage.value = i + 1
      break
    }
  }
}

// ---------------------------------------------------------------- 打印

async function printReport() {
  if (!model.sysCode || !model.tplCode) {
    ElMessage.warning('请先选择设备系统和保养类别')
    return
  }
  previewVisible.value = false
  await nextTick()
  stretchContainer(printRef.value?.root)
  await nextTick()
  await doExportPdf()
  setTimeout(() => window.print(), 150)
}

// 用 html2canvas 把打印容器逐页转成图片，再合成一份 PDF 存到服务端报告包。
// 需要依赖 jsPDF；为避免引入过重，这里先实现「每页 PNG 存包」，PDF 合成留待确认。
async function doExportPdf() {
  if (!model.id) return
  const root = printRef.value?.root
  if (!root) return
  const pages = root.querySelectorAll('.page')
  if (!pages.length) return
  const canvas = await html2canvas(root, {
    scale: 2,
    useCORS: true,
    backgroundColor: '#ffffff',
    logging: false
  })
  const blob = await new Promise((resolve) => canvas.toBlob(resolve, 'image/png'))
  if (!blob) return
  // 单页快照直接转 PDF（多页需要 jsPDF 合成，这里先以单页图片形式归档）
  const { jsPDF } = await import('jspdf')
  const pdf = new jsPDF({ unit: 'px', format: [canvas.width, canvas.height] })
  const dataUrl = canvas.toDataURL('image/png')
  pdf.addImage(dataUrl, 'PNG', 0, 0, canvas.width, canvas.height)
  const pdfBlob = pdf.output('blob')
  try {
    await bundleSavePdf(model.id, pdfBlob)
  } catch {
    /* 存档失败不影响打印 */
  }
}

// ---------------------------------------------------------------- 生命周期

function goBack() {
  router.push('/maintenance/reports')
}

onMounted(async () => {
  window.addEventListener('resize', onResize)
  await loadTemplates()

  const id = route.params.id
  if (id) {
    await loadReport(id)
  } else if (route.query.workId) {
    await prefillFromWork(Number(route.query.workId))
  } else {
    const first = templates.value[0]
    if (first) {
      model.sysCode = first.sysCode
      model.tplCode = first.cats?.[0]?.catCode || ''
      applySysDefaults(first, first.cats?.[0])
    }
  }
  scheduleStretch()
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', onResize)
  clearTimeout(stretchTimer)
})
</script>

<style scoped>
.rpt-editor {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
}

.rpt-bar {
  flex: none;
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  padding: 8px 14px;
  background: #fff;
  border-bottom: 1px solid #e6e8eb;
}

.rpt-bar .sp {
  flex: 1;
}

.rpt-bar .back {
  font-size: 13px;
}

.rpt-canvas {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  background: #525659;
  padding: 4px 0 28px;
}

.empty-tip {
  margin-top: 120px;
  text-align: center;
  color: #dcdfe6;
  font-size: 15px;
  line-height: 2;
}

.empty-tip span {
  font-size: 13px;
  color: #a8adb5;
}

.canvas-tip {
  max-width: 210mm;
  margin: 8px auto 0;
  color: #b9bec6;
  font-size: 12px;
  line-height: 1.7;
  text-align: center;
  padding: 0 16px;
}

.pv-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
}

.pv-bar .sp {
  flex: 1;
}

.pv-tip {
  color: #909399;
  font-size: 12px;
}

.pv-zoom {
  min-width: 44px;
  text-align: center;
  font-size: 12px;
  color: #606266;
}

.pv-stage {
  height: calc(100vh - 96px);
  overflow: auto;
  background: #3c3f43;
  padding: 20px;
  display: flex;
  justify-content: center;
  align-items: flex-start;
}

.pv-box {
  transform-origin: top center;
  transition: transform 0.12s ease;
}
</style>

<style>
.rpt-preview-dialog .el-dialog__header {
  padding: 8px 14px;
  margin: 0;
  border-bottom: 1px solid #e6e8eb;
}
.rpt-preview-dialog .el-dialog__body {
  padding: 0;
}
</style>
