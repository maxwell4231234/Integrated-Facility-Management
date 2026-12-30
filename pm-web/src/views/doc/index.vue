<template>
  <div class="page">
    <div class="page-head">
      <div class="head-left">
        <h2>文件管理</h2>
        <span class="sub">文件夹归档 → 自定义类别 → 多版本上传 → 发布归档 → 在线预览 → 移动整理</span>
      </div>
      <div class="head-right">
        <el-button v-if="canWrite" :icon="Setting" @click="catVisible = true">类别管理</el-button>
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

    <div class="doc-body">
      <!-- 左侧文件夹树 -->
      <FolderTree :folders="tree.folders" :all-count="tree.allCount" :root-count="tree.rootCount"
                  :current-key="currentKey" :can-write="canWrite" :can-delete="canDelete"
                  @select="onFolderSelect" @refresh="onTreeRefresh" />

      <div class="doc-main">
        <!-- 面包屑 / 搜索范围 -->
        <div class="crumb-bar">
          <template v-if="isSearching">
            <el-tag type="warning" effect="plain" size="small" closable @close="clearKeyword">
              搜索「{{ query.keyword.trim() }}」· 范围为全部文件夹
            </el-tag>
            <span class="crumb-hint">命中 {{ num(total) }} 条</span>
          </template>
          <template v-else>
            <el-breadcrumb separator="/">
              <el-breadcrumb-item v-for="(c, i) in crumbs" :key="c.key">
                <a v-if="i < crumbs.length - 1" class="crumb-link" @click="onFolderSelect(c.key)">{{ c.label }}</a>
                <span v-else class="crumb-cur">{{ c.label }}</span>
              </el-breadcrumb-item>
            </el-breadcrumb>
            <el-checkbox v-if="showIncludeSub" v-model="includeSub" size="small" @change="onSearch">含子文件夹</el-checkbox>
          </template>
        </div>

        <!-- 筛选 -->
        <div class="filter-bar">
          <el-input v-model="query.keyword" placeholder="文件名称 / 编号 / 原始文件名（全库搜索）"
                    clearable style="width: 250px" @keyup.enter="onSearch" @clear="onSearch" />
          <el-select v-model="query.category" placeholder="全部类别" clearable style="width: 132px">
            <el-option v-for="c in meta.categories" :key="c.value" :label="c.label" :value="c.value" />
          </el-select>
          <el-select v-model="query.status" placeholder="默认不含作废" clearable style="width: 128px">
            <el-option v-for="s in meta.statuses" :key="s.value" :label="s.label" :value="s.value" />
          </el-select>
          <el-date-picker v-model="effRange" type="daterange" unlink-panels
                          range-separator="~" start-placeholder="生效起" end-placeholder="生效止"
                          value-format="YYYY-MM-DD" style="width: 214px" />
          <el-checkbox v-model="query.missingFile">只看缺文件</el-checkbox>
          <el-button type="primary" :icon="Search" @click="onSearch">查询</el-button>
          <el-button @click="onReset">重置</el-button>
        </div>

        <!-- 批量操作栏 -->
        <div v-if="selection.length" class="batch-bar">
          <span>已选 <b>{{ selection.length }}</b> 项</span>
          <el-button v-if="canWrite" size="small" type="primary" :icon="Rank" @click="openBatchMove">移动到…</el-button>
          <el-button size="small" link @click="clearSelection">清空选择</el-button>
        </div>

        <!-- 台账 -->
        <el-table ref="tableRef" :data="rows" v-loading="loading" size="small" border class="tbl"
                  :row-class-name="rowClass" style="width: 100%" @selection-change="onSelectionChange">
          <el-table-column v-if="canWrite" type="selection" width="38" />
          <el-table-column prop="fileNo" label="文件编号" width="106" />
          <el-table-column label="文件名称 / 当前文件" min-width="188">
            <template #default="{ row }">
              <div class="nm">
                <template v-for="(p, i) in hlText(row.name)" :key="i">
                  <mark v-if="p.hit" class="hl">{{ p.text }}</mark><template v-else>{{ p.text }}</template>
                </template>
              </div>
              <div class="ct" :title="row.currentName">
                <template v-if="row.currentName">
                  <template v-for="(p, i) in hlText(row.currentName)" :key="i">
                    <mark v-if="p.hit" class="hl">{{ p.text }}</mark><template v-else>{{ p.text }}</template>
                  </template>
                </template>
                <template v-else>尚未上传文件</template>
              </div>
            </template>
          </el-table-column>
          <el-table-column label="类别" width="104">
            <template #default="{ row }">
              <el-tag size="small" effect="plain">{{ row.categoryLabel }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column v-if="showFolderCol" label="所在文件夹" min-width="128">
            <template #default="{ row }">
              <span class="folder-cell" :title="row.folderPath">{{ row.folderPath || '未分类' }}</span>
            </template>
          </el-table-column>
          <el-table-column label="适用岗位" width="112">
            <template #default="{ row }">
              <div class="post" :title="row.applyPost">{{ row.applyPost || '—' }}</div>
            </template>
          </el-table-column>
          <el-table-column label="版本" width="76" align="center">
            <template #default="{ row }">
              <div class="ver">{{ row.versionLabel }}</div>
              <div class="sub-line">共 {{ num(row.versionCount) }} 版</div>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="72" align="center">
            <template #default="{ row }">
              <el-tag size="small" :type="statusTag(row.status)" effect="plain">{{ row.statusLabel }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="发布 / 生效" width="106" align="center">
            <template #default="{ row }">
              <div class="sub-line">{{ row.publishDate || '未发布' }}</div>
              <div class="sub-line" :class="{ green: row.effectiveDate }">{{ row.effectiveDate || '—' }}</div>
            </template>
          </el-table-column>
          <el-table-column label="编制 / 审核" width="90" align="center">
            <template #default="{ row }">
              <div class="sub-line">{{ row.author || '—' }}</div>
              <div class="sub-line">{{ row.reviewer || '—' }}</div>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="232" fixed="right">
            <template #default="{ row }">
              <el-button v-if="canWrite && row.status === 'DRAFT'" link type="primary" @click="openForm(row)">编辑</el-button>
              <el-button link type="primary" @click="openVersions(row)">版本</el-button>
              <el-button link type="primary" :disabled="!row.hasFile" @click="previewCurrent(row)">预览</el-button>
              <el-button v-if="canWrite" link type="primary" @click="openMove(row)">移动</el-button>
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
                         @size-change="onSearch" @current-change="load" />
        </div>
      </div>
    </div>

    <!-- 新增 / 编辑 -->
    <el-dialog v-model="formVisible" :title="form.id ? '编辑文件' : '新增文件'" width="720px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="96px" class="form">
        <div class="grid2">
          <el-form-item label="文件编号" prop="fileNo">
            <el-input v-model="form.fileNo" :placeholder="meta.fileNoRule || '留空自动生成'" maxlength="64" />
          </el-form-item>
          <el-form-item label="文件类别" prop="category">
            <el-select v-model="form.category" style="width: 100%" placeholder="请选择类别">
              <el-option v-for="c in meta.categories" :key="c.value" :label="c.label" :value="c.value" />
            </el-select>
          </el-form-item>
        </div>
        <el-form-item label="文件名称" prop="name">
          <el-input v-model="form.name" maxlength="200" show-word-limit
                    placeholder="如：冷站制冷机组巡检作业指导书" />
        </el-form-item>
        <div class="grid2">
          <el-form-item label="所属文件夹">
            <el-tree-select v-model="form.folderId" :data="folderOptions" check-strictly node-key="id"
                            :render-after-expand="false" placeholder="未分类（根目录）" style="width: 100%" />
          </el-form-item>
          <el-form-item label="适用岗位" prop="applyPost">
            <el-input v-model="form.applyPost" maxlength="200" placeholder="如：制冷工、电工（顿号分隔）" />
          </el-form-item>
        </div>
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
          提示：台账建好后到「版本」里上传第一份文件（PDF / Word / Excel / PPT / 图片均可），再走「发布」。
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
          {{ cur?.categoryLabel }} · {{ cur?.folderPath || '未分类' }} · 适用岗位 {{ cur?.applyPost || '未设置' }} ·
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
    <el-dialog v-model="pubVisible" title="发布文件" width="560px" destroy-on-close>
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
          归档命名：{{ meta.archiveLabel || '文件管理' }}_{{ pubCur?.fileNo }}_V{{ num(pubCur?.versionNo) }}_日期_流水号.pdf
        </div>
      </el-form>
      <template #footer>
        <el-button @click="pubVisible = false">取消</el-button>
        <el-button type="primary" :loading="publishing" @click="doPublish">确认发布</el-button>
      </template>
    </el-dialog>

    <!-- 移动（单个 / 批量） -->
    <FileMoveDialog v-model="moveVisible" :ids="moveIds" :folders="tree.folders" @moved="onMoved" />

    <!-- 类别管理 -->
    <CategoryManageDialog v-model="catVisible" @changed="onCategoryChanged" />

    <!-- 预览 -->
    <PreviewDialog ref="previewRef" />
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Download, Plus, Rank, Search, Setting, UploadFilled } from '@element-plus/icons-vue'
import * as api from '@/api/doc'
import { useUserStore } from '@/store/user'
import FolderTree from './components/FolderTree.vue'
import FileMoveDialog from './components/FileMoveDialog.vue'
import CategoryManageDialog from './components/CategoryManageDialog.vue'
import PreviewDialog from './components/PreviewDialog.vue'

const userStore = useUserStore()
const canWrite = computed(() => userStore.hasPerm('doc', 'write'))
const canDelete = computed(() => userStore.hasPerm('doc', 'delete'))
const canExport = computed(() => userStore.hasPerm('doc', 'export'))

const num = (v) => Number(v || 0)

const DEFAULT_ACCEPT = '.pdf,.doc,.docx,.xls,.xlsx,.ppt,.pptx,.wps,.et,.dps,.jpg,.jpeg,.png,.gif,.webp,.bmp'
const meta = reactive({
  categories: [], statuses: [], defaults: {}, fileNoRule: '', archiveLabel: '文件管理',
  maxUploadMb: 50, accept: DEFAULT_ACCEPT, maxFolderDepth: 5
})
const rowBusy = ref(false)

/** 本地日期 YYYY-MM-DD（不用 toISOString：UTC+8 凌晨会变成前一天） */
function todayStr() {
  const d = new Date()
  const pad = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}
const dash = reactive({ total: 0, active: 0, draft: 0, obsolete: 0, missingFile: 0, recentPublished: 0 })

// ---------------------------------------------------------------- 文件夹 / 视图

const tree = reactive({ allCount: 0, rootCount: 0, folders: [] })
/** 当前文件夹：__all__ 全部文件 / __root__ 未分类（根目录） / 文件夹 id 字符串 */
const currentKey = ref('__all__')
const includeSub = ref(true)

const query = reactive({ keyword: '', category: '', status: '', missingFile: false, page: 1, size: 20 })
const effRange = ref([])
const rows = ref([])
const total = ref(0)
const loading = ref(false)
const tableRef = ref(null)
const selection = ref([])

const isSearching = computed(() => !!query.keyword.trim())
/** 当前文件夹 id：null = 不限；0 = 根目录；>0 = 指定文件夹 */
const currentFolderId = computed(() => {
  if (currentKey.value === '__all__') return null
  if (currentKey.value === '__root__') return 0
  const n = Number(currentKey.value)
  return Number.isFinite(n) && n > 0 ? n : null
})
const showIncludeSub = computed(() => !isSearching.value && currentFolderId.value > 0)
const showFolderCol = computed(() => isSearching.value || currentKey.value === '__all__')

const crumbs = computed(() => {
  if (currentKey.value === '__all__') return [{ key: '__all__', label: '全部文件' }]
  if (currentKey.value === '__root__') {
    return [{ key: '__all__', label: '全部文件' }, { key: '__root__', label: '未分类文件' }]
  }
  const find = (list, trail) => {
    for (const f of list || []) {
      const t = [...trail, { key: String(f.id), label: f.name }]
      if (String(f.id) === currentKey.value) return t
      const sub = find(f.children, t)
      if (sub) return sub
    }
    return null
  }
  const trail = find(tree.folders, [])
  return [{ key: '__all__', label: '全部文件' }, ...(trail || [{ key: '__all__', label: '全部文件' }])]
})

function mapFolderOpt(f) {
  return { id: String(f.id), label: f.name, children: (f.children || []).map(mapFolderOpt) }
}
const folderOptions = computed(() => [
  { id: '0', label: '未分类（根目录）', children: (tree.folders || []).map(mapFolderOpt) }
])

// ---------------------------------------------------------------- 列表

function onSelectionChange(list) {
  selection.value = list || []
}

function clearSelection() {
  tableRef.value?.clearSelection()
  selection.value = []
}

/** 筛选 + 文件夹条件（搜索时按口径不传 folderId = 全库搜索） */
function filterParams() {
  const p = {
    keyword: query.keyword.trim() || undefined,
    category: query.category || undefined,
    status: query.status || undefined,
    missingFile: query.missingFile || undefined,
    effectiveFrom: effRange.value?.[0] || undefined,
    effectiveTo: effRange.value?.[1] || undefined
  }
  if (!isSearching.value) {
    if (currentFolderId.value === 0) {
      p.folderId = 0
    } else if (currentFolderId.value > 0) {
      p.folderId = currentFolderId.value
      p.includeSub = includeSub.value
    }
  }
  return p
}

async function loadMeta() {
  const data = await api.meta()
  Object.assign(meta, data || {})
}

async function loadDash() {
  const data = await api.dashboard()
  Object.assign(dash, data || {})
}

async function loadTree() {
  try {
    const data = await api.folderTree()
    tree.allCount = num(data?.allCount)
    tree.rootCount = num(data?.rootCount)
    tree.folders = data?.folders || []
  } catch (e) { /* 请求拦截器已提示 */ }
}

async function load() {
  loading.value = true
  try {
    const data = await api.page({ ...filterParams(), page: query.page, size: query.size })
    rows.value = data?.list || []
    total.value = num(data?.total)
    selection.value = []
  } catch (e) {
    /* 请求拦截器已提示 */
  } finally {
    loading.value = false
  }
}

async function reloadAll() {
  await Promise.all([load(), loadDash(), loadTree()])
}

function onFolderSelect(key) {
  currentKey.value = key
  query.page = 1
  clearSelection()
  load()
}

function onSearch() {
  query.page = 1
  load()
}

function clearKeyword() {
  query.keyword = ''
  onSearch()
}

function onReset() {
  Object.assign(query, { keyword: '', category: '', status: '', missingFile: false, page: 1 })
  effRange.value = []
  load()
}

async function onExport() {
  try {
    await api.exportLedger(filterParams())
  } catch (e) { /* 请求拦截器已提示 */ }
}

async function onTreeRefresh() {
  await reloadAll()
}

async function onCategoryChanged() {
  // 类别改名/停用后：刷新元数据（下拉文案）、列表（类别名）与统计
  await loadMeta()
  await reloadAll()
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

/** 搜索关键字高亮切分（忽略大小写） */
function hlText(text) {
  const kw = query.keyword.trim()
  if (!text || !kw) return [{ text: text || '', hit: false }]
  const lower = text.toLowerCase()
  const k = kw.toLowerCase()
  const parts = []
  let i = 0
  while (i < text.length) {
    const idx = lower.indexOf(k, i)
    if (idx < 0) {
      parts.push({ text: text.slice(i), hit: false })
      break
    }
    if (idx > i) parts.push({ text: text.slice(i, idx), hit: false })
    parts.push({ text: text.slice(idx, idx + kw.length), hit: true })
    i = idx + kw.length
  }
  return parts.length ? parts : [{ text, hit: false }]
}

// ---------------------------------------------------------------- 表单

const formVisible = ref(false)
const saving = ref(false)
const formRef = ref(null)
const form = reactive({
  id: null, fileNo: '', name: '', category: '', folderId: '0',
  applyPost: '', author: '', reviewer: '', remark: ''
})
const rules = {
  name: [{ required: true, message: '请填写文件名称', trigger: 'blur' }],
  category: [{ required: true, message: '请选择文件类别', trigger: 'change' }]
}

function defaultCategory() {
  return meta.defaults?.category || meta.categories?.[0]?.value || ''
}

function openForm(row) {
  if (row) {
    Object.assign(form, {
      id: row.id,
      fileNo: row.fileNo,
      name: row.name,
      category: row.category,
      folderId: row.folderId != null ? String(row.folderId) : '0',
      applyPost: row.applyPost || '',
      author: row.author || '',
      reviewer: row.reviewer || '',
      remark: row.remark || ''
    })
  } else {
    Object.assign(form, {
      id: null,
      fileNo: '',
      name: '',
      category: defaultCategory(),
      folderId: currentFolderId.value && currentFolderId.value > 0 ? String(currentFolderId.value) : '0',
      applyPost: '',
      author: '',
      reviewer: '',
      remark: ''
    })
  }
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
      folderId: Number(form.folderId || 0),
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
    await reloadAll()
  } catch (e) {
    /* 请求拦截器已提示 */
  } finally {
    saving.value = false
  }
}

// ---------------------------------------------------------------- 移动

const moveVisible = ref(false)
const moveIds = ref([])

function openMove(row) {
  moveIds.value = [row.id]
  moveVisible.value = true
}

function openBatchMove() {
  if (!selection.value.length) return
  moveIds.value = selection.value.map((r) => r.id)
  moveVisible.value = true
}

async function onMoved() {
  clearSelection()
  await reloadAll()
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
    await Promise.all([loadVersions(), reloadAll()])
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
    await reloadAll()
  } catch (e) {
    /* 请求拦截器已提示 */
  } finally {
    publishing.value = false
  }
}

async function onMore(cmd, row) {
  if (rowBusy.value) return
  if (cmd === 'obsolete') {
    const { value } = await ElMessageBox.prompt('作废后默认列表不再展示，历史版本仍可查询。请填写作废原因：', '作废文件', {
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
      await reloadAll()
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
      '删除文件',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    ).catch(() => false)
    if (!ok) return
    rowBusy.value = true
    try {
      await api.remove(row.id)
      ElMessage.success('已删除')
      await reloadAll()
    } catch (e) {
      /* 请求拦截器已提示 */
    } finally {
      rowBusy.value = false
    }
  }
}

// ---------------------------------------------------------------- 预览 / 类别管理

const previewRef = ref(null)
const catVisible = ref(false)

function openPreview(row, v) {
  previewRef.value?.open(row, v)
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
    if (v) openPreview(row, v)
  } catch (e) { /* 请求拦截器已提示 */ }
}

onMounted(async () => {
  await loadMeta()
  await reloadAll()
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

.doc-body { display: flex; gap: 12px; align-items: flex-start; }
.doc-main { flex: 1; min-width: 0; }

.crumb-bar { display: flex; align-items: center; gap: 12px; min-height: 24px; margin-bottom: 8px; }
.crumb-link { color: #409eff; cursor: pointer; font-size: 13px; }
.crumb-link:hover { text-decoration: underline; }
.crumb-cur { font-size: 13px; color: #303133; font-weight: 500; }
.crumb-hint { font-size: 12px; color: #909399; }

.filter-bar { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; margin-bottom: 10px; }
.batch-bar {
  display: flex; align-items: center; gap: 10px; margin-bottom: 8px; padding: 6px 10px;
  background: #ecf5ff; border: 1px solid #d9ecff; border-radius: 4px; font-size: 13px; color: #409eff;
}
.tbl { font-size: 13px; }
.tbl :deep(.el-table__cell .cell .el-button) { font-size: 12px; padding: 0; }
.tbl :deep(.el-table__cell .cell .el-button + .el-button) { margin-left: 8px; }
.tbl :deep(.el-table__cell .cell .el-dropdown) { margin-left: 8px; }
.tbl :deep(.el-table__cell .cell .el-dropdown .el-button) { font-size: 12px; }
.nm { font-weight: 500; }
.ct { font-size: 12px; color: #909399; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.hl { background: #fdf6ec; color: #e6a23c; padding: 0 1px; font-weight: 600; }
.folder-cell { font-size: 12px; color: #606266; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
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
</style>
