<template>
  <div class="page">
    <div class="page-head">
      <div class="head-left">
        <h2>作业文件</h2>
        <span class="sub">文件台账 → 多版本上传 → 发布归档 → 作废留档 → 在线预览</span>
      </div>
      <div class="head-right">
        <el-button v-if="canExport" :icon="Download" @click="onExport">导出</el-button>
        <el-button v-if="canWrite" type="primary" :icon="Plus" @click="openForm()">新增文件</el-button>
      </div>
    </div>

    <!-- 统计卡 -->
    <div class="stat-row">
      <div class="stat-card">
        <div class="stat-label">文件总数</div>
        <div class="stat-value">{{ num(dash.total) }}<span class="unit">份</span></div>
        <div class="stat-foot">近 30 天发布 {{ num(dash.recentPublished) }} 份</div>
      </div>
      <div class="stat-card ok">
        <div class="stat-label">已发布</div>
        <div class="stat-value">{{ num(dash.active) }}<span class="unit">份</span></div>
        <div class="stat-foot">现场可查的现行版本</div>
      </div>
      <div class="stat-card warn">
        <div class="stat-label">待发布</div>
        <div class="stat-value">{{ num(dash.draft) }}<span class="unit">份</span></div>
        <div class="stat-foot">已上传但未走发布流程</div>
      </div>
      <div class="stat-card danger">
        <div class="stat-label">缺文件</div>
        <div class="stat-value">{{ num(dash.missingFile) }}<span class="unit">份</span></div>
        <div class="stat-foot">台账已建，一版文件都没传</div>
      </div>
      <div class="stat-card">
        <div class="stat-label">已作废</div>
        <div class="stat-value">{{ num(dash.obsolete) }}<span class="unit">份</span></div>
        <div class="stat-foot">默认列表不展示，按状态可查</div>
      </div>
    </div>

    <!-- 筛选 -->
    <div class="filter-bar">
      <el-input v-model="query.keyword" placeholder="编号 / 名称 / 岗位 / 编制人"
                clearable style="width: 200px" @keyup.enter="onSearch" />
      <el-select v-model="query.category" placeholder="全部类别" clearable style="width: 118px">
        <el-option v-for="c in meta.categories" :key="c.value" :label="c.label" :value="c.value" />
      </el-select>
      <el-select v-model="query.status" placeholder="默认不含作废" clearable style="width: 132px">
        <el-option v-for="s in meta.statuses" :key="s.value" :label="s.label" :value="s.value" />
      </el-select>
      <el-date-picker v-model="effRange" type="daterange" unlink-panels
                      range-separator="~" start-placeholder="生效起" end-placeholder="生效止"
                      value-format="YYYY-MM-DD" style="width: 214px" />
      <el-checkbox v-model="query.missingFile">只看缺文件</el-checkbox>
      <el-button type="primary" :icon="Search" @click="onSearch">查询</el-button>
      <el-button @click="onReset">重置</el-button>
    </div>

    <!-- 台账 -->
    <el-table :data="rows" v-loading="loading" size="small" border class="tbl"
              :row-class-name="rowClass" style="width: 100%">
      <el-table-column prop="fileNo" label="文件编号" width="108" />
      <el-table-column label="文件名称 / 当前文件" min-width="180">
        <template #default="{ row }">
          <div class="nm">{{ row.name }}</div>
          <div class="ct" :title="row.currentName">{{ row.currentName || '尚未上传文件' }}</div>
        </template>
      </el-table-column>
      <el-table-column label="类别" width="104">
        <template #default="{ row }">
          <el-tag size="small" effect="plain">{{ row.categoryLabel }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="适用岗位" width="122">
        <template #default="{ row }">
          <div class="post" :title="row.applyPost">{{ row.applyPost || '—' }}</div>
        </template>
      </el-table-column>
      <el-table-column label="版本" width="80" align="center">
        <template #default="{ row }">
          <div class="ver">{{ row.versionLabel }}</div>
          <div class="sub-line">共 {{ num(row.versionCount) }} 版</div>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="74" align="center">
        <template #default="{ row }">
          <el-tag size="small" :type="statusTag(row.status)" effect="plain">{{ row.statusLabel }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="发布 / 生效" width="110" align="center">
        <template #default="{ row }">
          <div class="sub-line">{{ row.publishDate || '未发布' }}</div>
          <div class="sub-line" :class="{ green: row.effectiveDate }">{{ row.effectiveDate || '—' }}</div>
        </template>
      </el-table-column>
      <el-table-column label="编制 / 审核" width="94" align="center">
        <template #default="{ row }">
          <div class="sub-line">{{ row.author || '—' }}</div>
          <div class="sub-line">{{ row.reviewer || '—' }}</div>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="196" fixed="right">
        <template #default="{ row }">
          <el-button v-if="canWrite && row.status === 'DRAFT'" link type="primary" @click="openForm(row)">编辑</el-button>
          <el-button link type="primary" @click="openVersions(row)">版本</el-button>
          <el-button link type="primary" :disabled="!row.hasFile" @click="previewCurrent(row)">预览</el-button>
          <el-button v-if="canWrite && row.status !== 'OBSOLETE' && row.hasFile" link type="success"
                     @click="openPublish(row)">{{ row.status === 'ACTIVE' ? '重发' : '发布' }}</el-button>
          <el-dropdown v-if="canDelete" trigger="click" class="more" @command="onMore($event, row)">
            <el-button link type="primary" :disabled="rowBusy">更多</el-button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item v-if="row.status !== 'OBSOLETE'" command="obsolete" :disabled="rowBusy">
                  作废
                </el-dropdown-item>
                <el-dropdown-item command="delete" divided :disabled="rowBusy">删除</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </template>
      </el-table-column>
    </el-table>

    <div class="pager">
      <el-pagination v-model:current-page="query.page" v-model:page-size="query.size"
                     :total="total" :page-sizes="[10, 20, 50, 100]"
                     layout="total, sizes, prev, pager, next" background
                     @size-change="load" @current-change="load" />
    </div>

    <!-- 新增 / 编辑 -->
    <el-dialog v-model="formVisible" :title="form.id ? '编辑作业文件' : '新增作业文件'" width="720px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="96px" class="form">
        <div class="grid2">
          <el-form-item label="文件编号" prop="fileNo">
            <el-input v-model="form.fileNo" :placeholder="meta.fileNoRule || '留空自动生成'" maxlength="64" />
          </el-form-item>
          <el-form-item label="文件类别" prop="category">
            <el-select v-model="form.category" style="width: 100%">
              <el-option v-for="c in meta.categories" :key="c.value" :label="c.label" :value="c.value" />
            </el-select>
          </el-form-item>
        </div>
        <el-form-item label="文件名称" prop="name">
          <el-input v-model="form.name" maxlength="200" show-word-limit
                    placeholder="如：冷站制冷机组巡检作业指导书" />
        </el-form-item>
        <el-form-item label="适用岗位" prop="applyPost">
          <el-input v-model="form.applyPost" maxlength="200"
                    placeholder="如：制冷工、电工（多个用顿号分隔）" />
        </el-form-item>
        <div class="grid2">
          <el-form-item label="编制人" prop="author">
            <el-input v-model="form.author" maxlength="64" />
          </el-form-item>
          <el-form-item label="审核人" prop="reviewer">
            <el-input v-model="form.reviewer" maxlength="64" />
          </el-form-item>
        </div>
        <el-form-item label="备注" prop="remark">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="500" show-word-limit />
        </el-form-item>
        <div v-if="!form.id" class="tip-line">
          提示：台账建好后到「版本」里上传第一份文件（PDF / Word / Excel 均可），再走「发布」。
        </div>
      </el-form>
      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onSave">保存</el-button>
      </template>
    </el-dialog>

    <!-- 版本管理 -->
    <el-drawer v-model="verVisible" size="760px" :title="`版本管理 · ${cur?.fileNo || ''}`" destroy-on-close>
      <div class="dlg-head">
        <span class="dlg-title">{{ cur?.name }}</span>
        <span class="dlg-sub">
          {{ cur?.categoryLabel }} · 适用岗位 {{ cur?.applyPost || '未设置' }} ·
          当前版本 {{ cur?.versionLabel }}（{{ cur?.statusLabel }}）
        </span>
      </div>

      <div v-if="canWrite && cur?.status !== 'OBSOLETE'" class="upload-box">
        <el-upload drag :auto-upload="false" :show-file-list="false" :on-change="onVersionFile"
                   :accept="meta.accept || DEFAULT_ACCEPT">
          <div class="up-inner">
            <el-icon><UploadFilled /></el-icon>
            <div class="up-text">{{ verFile ? verFile.name : '拖拽或点击选择新版本文件' }}</div>
            <div class="up-hint">支持 PDF / Word / Excel / PPT / WPS / 图片，单个不超过 {{ meta.maxUploadMb || 50 }} MB</div>
          </div>
        </el-upload>
        <div class="up-row">
          <el-input v-model="verNote" maxlength="500" placeholder="版本变更说明（本次改了什么，可留空）" />
          <el-button type="primary" :loading="uploading" :disabled="!verFile" @click="doUpload">
            上传为新版本
          </el-button>
        </div>
        <div class="tip-line2">
          上传后版本号自动 +1，文件状态回到「待发布」；内容变更必须重新发布才会生成新归档。
        </div>
      </div>

      <el-table :data="verList" v-loading="verLoading" size="small" border class="tbl">
        <el-table-column prop="versionLabel" label="版本" width="66" align="center" />
        <el-table-column label="文件" min-width="188">
          <template #default="{ row }">
            <div class="nm">{{ row.fileName }}</div>
            <div class="sub-line">{{ sizeText(row.fileSize) }}</div>
          </template>
        </el-table-column>
        <el-table-column label="当前" width="58" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.current" size="small" type="success" effect="plain">当前</el-tag>
            <span v-else class="sub-line">历史</span>
          </template>
        </el-table-column>
        <el-table-column label="变更说明" min-width="132">
          <template #default="{ row }">
            <span class="sub-line">{{ row.changeNote || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="上传" width="108">
          <template #default="{ row }">
            <div class="sub-line">{{ row.uploadedBy || '—' }}</div>
            <div class="sub-line">{{ (row.uploadedAt || '').replace('T', ' ').slice(5, 16) }}</div>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="96" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openPreview(cur, row)">预览</el-button>
            <el-button link type="primary" @click="onDownload(cur, row)">下载</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div v-if="!verList.length" class="doc-empty">还没有任何版本，先上传第一份文件。</div>
    </el-drawer>

    <!-- 发布 -->
    <el-dialog v-model="pubVisible" title="发布作业文件" width="560px" destroy-on-close>
      <div class="dlg-head">
        <span class="dlg-title">{{ pubCur?.fileNo }} {{ pubCur?.name }}</span>
        <span class="dlg-sub">将发布 V{{ num(pubCur?.versionNo) }}，发布需管理密码；发布后生成归档 PDF</span>
      </div>
      <el-form label-width="96px" class="form">
        <div class="grid2">
          <el-form-item label="发布日期" required>
            <el-date-picker v-model="pubForm.publishDate" type="date" value-format="YYYY-MM-DD"
                            style="width: 100%" />
          </el-form-item>
          <el-form-item label="生效日期" required>
            <el-date-picker v-model="pubForm.effectiveDate" type="date" value-format="YYYY-MM-DD"
                            style="width: 100%" />
          </el-form-item>
        </div>
        <el-form-item label="发布说明">
          <el-input v-model="pubForm.note" maxlength="200" placeholder="如：年度修订版发布" />
        </el-form-item>
        <div class="tip-line">
          归档命名：{{ meta.archiveLabel || '作业文件' }}_{{ pubCur?.fileNo }}_V{{ num(pubCur?.versionNo) }}_日期_流水号.pdf
        </div>
      </el-form>
      <template #footer>
        <el-button @click="pubVisible = false">取消</el-button>
        <el-button type="primary" :loading="publishing" @click="doPublish">确认发布</el-button>
      </template>
    </el-dialog>

    <!-- 预览 -->
    <el-dialog v-model="previewVisible" :title="previewTitle" width="960px" destroy-on-close
               @closed="clearPreview">
      <div v-if="previewKind === 'pdf'" class="preview-wrap">
        <iframe :src="previewSrc" class="preview-frame" />
      </div>
      <div v-else-if="previewKind === 'img'" class="preview-img">
        <img :src="previewSrc" alt="预览" />
      </div>
      <div v-else class="preview-empty">{{ previewHint }}</div>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Download, Plus, Search, UploadFilled } from '@element-plus/icons-vue'
import * as api from '@/api/doc'
import { useUserStore } from '@/store/user'

const userStore = useUserStore()
const canWrite = computed(() => userStore.hasPerm('doc', 'write'))
const canDelete = computed(() => userStore.hasPerm('doc', 'delete'))
const canExport = computed(() => userStore.hasPerm('doc', 'export'))

const num = (v) => Number(v || 0)

const DEFAULT_ACCEPT = '.pdf,.doc,.docx,.xls,.xlsx,.ppt,.pptx,.wps,.et,.dps,.jpg,.jpeg,.png,.gif,.webp,.bmp'
const meta = reactive({
  categories: [], statuses: [], fileNoRule: '', archiveLabel: '作业文件', maxUploadMb: 50,
  accept: DEFAULT_ACCEPT
})
const rowBusy = ref(false)

/** 本地日期 YYYY-MM-DD（不用 toISOString：UTC+8 凌晨会变成前一天） */
function todayStr() {
  const d = new Date()
  const pad = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}
const dash = reactive({ total: 0, active: 0, draft: 0, obsolete: 0, missingFile: 0, recentPublished: 0 })

const query = reactive({ keyword: '', category: '', status: '', missingFile: false, page: 1, size: 20 })
const effRange = ref([])
const rows = ref([])
const total = ref(0)
const loading = ref(false)

async function loadMeta() {
  const data = await api.meta()
  Object.assign(meta, data || {})
}

async function loadDash() {
  const data = await api.dashboard()
  Object.assign(dash, data || {})
}

async function load() {
  loading.value = true
  try {
    const data = await api.page({
      ...query,
      effectiveFrom: effRange.value?.[0] || undefined,
      effectiveTo: effRange.value?.[1] || undefined
    })
    rows.value = data?.list || []
    total.value = num(data?.total)
  } catch (e) {
    /* 请求拦截器已提示 */
  } finally {
    loading.value = false
  }
}

function onSearch() {
  query.page = 1
  load()
}

function onReset() {
  Object.assign(query, { keyword: '', category: '', status: '', missingFile: false, page: 1 })
  effRange.value = []
  load()
}

async function onExport() {
  try {
    await api.exportLedger({
      ...query,
      effectiveFrom: effRange.value?.[0] || undefined,
      effectiveTo: effRange.value?.[1] || undefined
    })
  } catch (e) { /* 请求拦截器已提示 */ }
}

function statusTag(st) {
  if (st === 'ACTIVE') return 'success'
  if (st === 'DRAFT') return 'warning'
  return 'info'
}

function rowClass({ row }) {
  if (row.status === 'OBSOLETE') return 'row-obsolete'
  if (row.status === 'DRAFT') return 'row-draft'
  return ''
}

// ---------------------------------------------------------------- 表单

const formVisible = ref(false)
const saving = ref(false)
const formRef = ref(null)
const form = reactive({ id: null, fileNo: '', name: '', category: 'GUIDE', applyPost: '', author: '', reviewer: '', remark: '' })
const rules = {
  name: [{ required: true, message: '请填写文件名称', trigger: 'blur' }],
  category: [{ required: true, message: '请选择文件类别', trigger: 'change' }]
}

function openForm(row) {
  Object.assign(form, row
    ? {
        id: row.id,
        fileNo: row.fileNo,
        name: row.name,
        category: row.category,
        applyPost: row.applyPost || '',
        author: row.author || '',
        reviewer: row.reviewer || '',
        remark: row.remark || ''
      }
    : { id: null, fileNo: '', name: '', category: 'GUIDE', applyPost: '', author: '', reviewer: '', remark: '' })
  formVisible.value = true
}

async function onSave() {
  const ok = await formRef.value.validate().catch(() => false)
  if (!ok) return
  saving.value = true
  try {
    const payload = {
      fileNo: form.fileNo || null,
      name: form.name,
      category: form.category,
      applyPost: form.applyPost || null,
      author: form.author || null,
      reviewer: form.reviewer || null,
      remark: form.remark || null
    }
    if (form.id) {
      await api.update(form.id, payload)
      ElMessage.success('已保存')
    } else {
      const id = await api.create(payload)
      ElMessage.success(`已新增（id=${id}），接着到「版本」上传文件`)
    }
    formVisible.value = false
    await Promise.all([load(), loadDash()])
  } catch (e) {
    /* 请求拦截器已提示 */
  } finally {
    saving.value = false
  }
}

// ---------------------------------------------------------------- 版本

const verVisible = ref(false)
const verLoading = ref(false)
const verList = ref([])
const verFile = ref(null)
const verNote = ref('')
const uploading = ref(false)
const cur = ref(null)

async function openVersions(row) {
  cur.value = row
  verFile.value = null
  verNote.value = ''
  verVisible.value = true
  try {
    await loadVersions()
  } catch (e) { /* 请求拦截器已提示 */ }
}

async function loadVersions() {
  if (!cur.value) return
  verLoading.value = true
  try {
    verList.value = (await api.versions(cur.value.id)) || []
  } finally {
    verLoading.value = false
  }
}

function onVersionFile(file) {
  const raw = file.raw
  const maxMb = meta.maxUploadMb || 50
  if (raw && raw.size > maxMb * 1024 * 1024) {
    ElMessage.warning(`文件大小不能超过 ${maxMb} MB`)
    verFile.value = null
    return
  }
  verFile.value = raw
}

async function doUpload() {
  if (!verFile.value) return
  uploading.value = true
  try {
    const ret = await api.uploadVersion(cur.value.id, { file: verFile.value, changeNote: verNote.value })
    ElMessage.success(`已上传 ${ret.versionLabel}，状态已回到待发布`)
    verFile.value = null
    verNote.value = ''
    await Promise.all([loadVersions(), load(), loadDash()])
    // 台账行需要刷新，版本抽屉头部同步最新状态
    const fresh = rows.value.find((r) => r.id === cur.value.id)
    if (fresh) cur.value = fresh
  } catch (e) {
    /* 请求拦截器已提示 */
  } finally {
    uploading.value = false
  }
}

function sizeText(size) {
  const n = num(size)
  if (!n) return '—'
  if (n < 1024) return `${n} B`
  if (n < 1024 * 1024) return `${(n / 1024).toFixed(1)} KB`
  return `${(n / 1024 / 1024).toFixed(1)} MB`
}

async function onDownload(row, v) {
  await api.downloadVersion(row.id, v.id, v.fileName)
}

// ---------------------------------------------------------------- 发布 / 作废 / 删除

const pubVisible = ref(false)
const publishing = ref(false)
const pubCur = ref(null)
const pubForm = reactive({ publishDate: '', effectiveDate: '', note: '' })

function openPublish(row) {
  pubCur.value = row
  const today = todayStr()
  Object.assign(pubForm, {
    publishDate: row.publishDate || today,
    effectiveDate: row.effectiveDate || row.publishDate || today,
    note: ''
  })
  pubVisible.value = true
}

async function doPublish() {
  if (!pubForm.publishDate) return ElMessage.warning('请选择发布日期')
  if (!pubForm.effectiveDate) return ElMessage.warning('请选择生效日期')
  if (pubForm.effectiveDate < pubForm.publishDate) {
    return ElMessage.warning('生效日期不能早于发布日期')
  }
  publishing.value = true
  try {
    const ret = await api.publish(pubCur.value.id, { ...pubForm })
    ElMessage.success(ret?.message || '已发布')
    pubVisible.value = false
    await Promise.all([load(), loadDash()])
  } catch (e) {
    /* 请求拦截器已提示 */
  } finally {
    publishing.value = false
  }
}

async function onMore(cmd, row) {
  if (rowBusy.value) return
  if (cmd === 'obsolete') {
    const { value } = await ElMessageBox.prompt('作废后默认列表不再展示，历史版本仍可查询。请填写作废原因：', '作废作业文件', {
      inputPlaceholder: '如：工艺调整，并入新文件',
      inputValidator: (v) => (v && v.trim() ? true : '请填写作废原因'),
      confirmButtonText: '确认作废',
      cancelButtonText: '取消'
    }).catch(() => ({ value: null }))
    if (!value) return
    rowBusy.value = true
    try {
      const ret = await api.obsolete(row.id, { reason: value.trim() })
      ElMessage.success(ret?.message || '已作废')
      await Promise.all([load(), loadDash()])
    } catch (e) {
      /* 请求拦截器已提示 */
    } finally {
      rowBusy.value = false
    }
    return
  }
  if (cmd === 'delete') {
    const ok = await ElMessageBox.confirm(
      `删除「${row.name}」会连同全部历史版本一起清理，且不可恢复（编号仍被占用）。确认删除？`,
      '删除作业文件',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    ).catch(() => false)
    if (!ok) return
    rowBusy.value = true
    try {
      await api.remove(row.id)
      ElMessage.success('已删除')
      await Promise.all([load(), loadDash()])
    } catch (e) {
      /* 请求拦截器已提示 */
    } finally {
      rowBusy.value = false
    }
  }
}

// ---------------------------------------------------------------- 预览

const previewVisible = ref(false)
const previewKind = ref('')
const previewSrc = ref('')
const previewTitle = ref('')
const previewHint = ref('')

function clearPreview() {
  if (previewSrc.value) {
    URL.revokeObjectURL(previewSrc.value)
  }
  previewSrc.value = ''
  previewKind.value = ''
  previewHint.value = ''
}

async function openPreview(row, v) {
  if (!row || !v) return
  previewTitle.value = `${row.fileNo} · ${v.versionLabel} · ${v.fileName}`
  previewHint.value = ''
  previewKind.value = ''
  previewVisible.value = true
  const ext = (v.fileName || '').split('.').pop().toLowerCase()
  const isImg = ['png', 'jpg', 'jpeg', 'gif', 'webp', 'bmp'].includes(ext)
  const isPdf = ext === 'pdf'
  const isOffice = ['doc', 'docx', 'xls', 'xlsx', 'ppt', 'pptx', 'wps', 'et', 'dps'].includes(ext)
  if (!isImg && !isPdf && !isOffice) {
    previewHint.value = '该格式暂不支持在线预览，请下载后查看。'
    return
  }
  try {
    const url = await api.previewBlob(row.id, v.id)
    if (!url) {
      previewHint.value = '服务端未能转换为 PDF（可能未安装 LibreOffice），请下载后查看。'
      return
    }
    previewSrc.value = url
    previewKind.value = isImg && !isPdf ? 'img' : 'pdf'
  } catch (e) {
    previewHint.value = '预览失败，请下载后查看。'
  }
}

async function previewCurrent(row) {
  if (!row.hasFile) {
    ElMessage.warning('该文件还没有上传任何版本')
    return
  }
  // 当前版本 = 版本号最大的那条
  try {
    const list = await api.versions(row.id)
    const v = (list || [])[0]
    if (v) await openPreview(row, v)
  } catch (e) { /* 请求拦截器已提示 */ }
}

onMounted(async () => {
  await loadMeta()
  await Promise.all([load(), loadDash()])
})
</script>

<style scoped>
.page { padding: 14px 16px 24px; }
.page-head { display: flex; align-items: flex-start; justify-content: space-between; margin-bottom: 10px; }
.page-head h2 { margin: 0; font-size: 18px; font-weight: 600; }
.page-head .sub { display: block; margin-top: 2px; font-size: 12px; color: #909399; }

.stat-row { display: flex; gap: 12px; margin-bottom: 12px; }
.stat-card {
  flex: 1; min-width: 0; padding: 10px 14px; border-radius: 6px;
  background: #f5f7fa; border-left: 3px solid #c0c4cc;
}
.stat-card.ok { border-left-color: #67c23a; }
.stat-card.warn { border-left-color: #e6a23c; }
.stat-card.danger { border-left-color: #f56c6c; }
.stat-label { font-size: 12px; color: #909399; }
.stat-value { margin-top: 2px; font-size: 22px; font-weight: 600; line-height: 1.2; }
.stat-value .unit { margin-left: 2px; font-size: 12px; font-weight: 400; color: #909399; }
.stat-foot { margin-top: 2px; font-size: 12px; color: #909399; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }

.filter-bar { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; margin-bottom: 10px; }
.tbl { font-size: 13px; }
.tbl :deep(.el-table__cell .cell .el-button) { font-size: 12px; padding: 0; }
.tbl :deep(.el-table__cell .cell .el-button + .el-button) { margin-left: 8px; }
.tbl :deep(.el-table__cell .cell .el-dropdown) { margin-left: 8px; }
.tbl :deep(.el-table__cell .cell .el-dropdown .el-button) { font-size: 12px; }
.nm { font-weight: 500; }
.ct { font-size: 12px; color: #909399; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.post { font-size: 12px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.ver { font-weight: 600; }
.sub-line { font-size: 12px; color: #909399; line-height: 1.4; }
.sub-line.green { color: #67c23a; }
:deep(.row-obsolete) { color: #c0c4cc; }
:deep(.row-draft) { background: #fdf6ec; }
.pager { display: flex; justify-content: flex-end; margin-top: 10px; }

.form { margin-top: 4px; }
.grid2 { display: grid; grid-template-columns: 1fr 1fr; gap: 0 16px; }
.tip-line { margin: -4px 16px 4px 96px; font-size: 12px; color: #909399; line-height: 1.5; word-break: break-all; }

.dlg-head { margin-bottom: 10px; }
.dlg-title { font-weight: 600; }
.dlg-sub { display: block; margin-top: 2px; font-size: 12px; color: #909399; }

.upload-box { margin-bottom: 12px; }
.up-inner { padding: 10px 0; }
.up-inner .el-icon { font-size: 26px; color: #a8abb2; }
.up-text { margin-top: 4px; font-size: 13px; color: #606266; }
.up-hint { margin-top: 2px; font-size: 12px; color: #a8abb2; }
.up-row { display: flex; gap: 8px; margin-top: 8px; }
.tip-line2 { margin-top: 6px; font-size: 12px; color: #909399; }
.doc-empty { padding: 10px 0; font-size: 12px; color: #c0c4cc; }

.preview-frame { width: 100%; height: 62vh; border: 0; }
.preview-img { text-align: center; }
.preview-img img { max-width: 100%; max-height: 62vh; }
.preview-empty { padding: 40px 0; text-align: center; color: #909399; }
</style>
