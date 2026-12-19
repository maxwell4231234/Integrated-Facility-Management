<template>
  <div class="page">
    <div class="page-head">
      <div class="head-left">
        <h2>合同台账</h2>
        <span class="sub">合同台账 → 到期提醒 → 维保项目关联 → 扫描件与版本归档</span>
      </div>
      <div class="head-right">
        <el-button v-if="canWrite" :icon="Refresh" @click="onRefreshStatus">刷新到期状态</el-button>
        <el-button v-if="canExport" @click="onExport">导出</el-button>
        <el-button v-if="canWrite" type="primary" :icon="Plus" @click="openForm(null)">新增合同</el-button>
      </div>
    </div>

    <div class="stat-row">
      <div class="stat-card">
        <div class="stat-label">合同总数</div>
        <div class="stat-value">{{ dash.total }}<span class="unit">份</span></div>
        <div class="stat-foot">金额合计 {{ moneyOr(dash.amountTotal) }}</div>
      </div>
      <div class="stat-card ok">
        <div class="stat-label">生效中</div>
        <div class="stat-value">{{ dash.active }}<span class="unit">份</span></div>
        <div class="stat-foot">在履金额 {{ moneyOr(dash.activeAmount) }}</div>
      </div>
      <div class="stat-card warn">
        <div class="stat-label">90 天内到期</div>
        <div class="stat-value">{{ dash.expiring }}<span class="unit">份</span></div>
        <div class="stat-foot">
          <template v-for="b in dash.buckets || []" :key="b.days">
            <span v-if="b.days !== 90" class="bucket">{{ b.days }} 天 {{ b.count }}</span>
          </template>
        </div>
      </div>
      <div class="stat-card danger">
        <div class="stat-label">已到期</div>
        <div class="stat-value">{{ dash.expired }}<span class="unit">份</span></div>
        <div class="stat-foot">到期未续签需处理</div>
      </div>
      <div class="stat-card muted">
        <div class="stat-label">已终止</div>
        <div class="stat-value">{{ dash.terminated }}<span class="unit">份</span></div>
        <div class="stat-foot">人工终止，不再提醒</div>
      </div>
    </div>

    <div class="filter-bar">
      <el-input v-model="query.keyword" placeholder="合同编号 / 名称 / 乙方 / 联系人" clearable style="width: 230px"
                @keyup.enter="search" @clear="search" />
      <el-select v-model="query.type" placeholder="全部类型" clearable style="width: 112px" @change="search">
        <el-option v-for="t in types" :key="t.value" :label="t.label" :value="t.value" />
      </el-select>
      <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 112px" @change="search">
        <el-option v-for="s in statuses" :key="s.value" :label="s.label" :value="s.value" />
      </el-select>
      <el-select v-model="query.supplierId" placeholder="全部供应商" clearable filterable style="width: 168px"
                 @change="search">
        <el-option v-for="s in supplierOpts" :key="s.id" :label="`${s.code} ${s.name}`" :value="s.id" />
      </el-select>
      <el-select v-model="query.expiringDays" placeholder="到期档位" clearable style="width: 124px" @change="search">
        <el-option v-for="b in expiryBuckets" :key="b.days" :label="b.label" :value="b.days" />
      </el-select>
      <el-date-picker v-model="startRange" type="daterange" value-format="YYYY-MM-DD" start-placeholder="生效起"
                      end-placeholder="生效止" style="width: 236px" @change="onRangeChange" />
      <el-button :icon="Search" @click="search">查询</el-button>
      <el-button @click="onReset">重置</el-button>
    </div>

    <el-table :data="rows" v-loading="loading" size="small" border class="tbl"
              :row-class-name="rowClass"
              empty-text="还没有合同，点右上角新增">
      <el-table-column prop="contractNo" label="合同编号" width="120" show-overflow-tooltip />
      <el-table-column label="合同名称" min-width="172">
        <template #default="{ row }">
          <div class="nm">{{ row.name }}</div>
          <div class="ct" :title="row.partyB">
            <span v-if="row.supplierCode" class="sup-code">{{ row.supplierCode }}</span>{{ row.partyB || '—' }}
          </div>
        </template>
      </el-table-column>
      <el-table-column label="类型" width="74" align="center">
        <template #default="{ row }">
          <el-tag size="small" effect="plain"
                  :type="row.type === 'ENGINEERING' ? 'warning' : (row.type === 'PURCHASE' ? 'info' : 'primary')">
            {{ row.typeLabel }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="生效区间" width="176">
        <template #default="{ row }">
          <div class="range">{{ row.effectiveLabel }}</div>
          <div class="sub-line" :class="leftClass(row)">{{ leftText(row) }}</div>
        </template>
      </el-table-column>
      <el-table-column label="金额（元）" width="106" align="right">
        <template #default="{ row }">{{ moneyOr(row.amount) }}</template>
      </el-table-column>
      <el-table-column label="状态" width="76" align="center">
        <template #default="{ row }">
          <el-tag size="small" :type="statusTag(row.status)" effect="plain">{{ row.statusLabel }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="关联项目" width="92" align="center">
        <template #default="{ row }">
          <el-button link type="primary" @click="openRel(row)">
            {{ row.itemCount ? `${row.itemCount} 个` : '未关联' }}
          </el-button>
        </template>
      </el-table-column>
      <el-table-column label="扫描件" width="66" align="center">
        <template #default="{ row }">
          <el-button link :type="row.hasFile ? 'success' : 'info'" @click="openFile(row)">
            {{ row.hasFile ? '已上传' : (canWrite ? '上传' : '未上传') }}
          </el-button>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="196" fixed="right">
        <template #default="{ row }">
          <el-button v-if="canWrite" link type="primary" @click="openForm(row)">编辑</el-button>
          <el-button v-if="canDelete && row.status !== 'TERMINATED'" link type="warning"
                     @click="openTerminate(row)">终止</el-button>
          <el-button link type="primary" @click="openDetail(row)">详情</el-button>
          <el-button v-if="canDelete" link type="danger" @click="onDelete(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <div class="pager">
      <el-pagination v-model:current-page="query.page" v-model:page-size="query.size"
                     :total="total" :page-sizes="[10, 20, 50, 100]"
                     layout="total, sizes, prev, pager, next" background
                     @current-change="load" @size-change="search" />
    </div>

    <!-- 新增 / 编辑 -->
    <el-dialog v-model="formVisible" :title="form.id ? '编辑合同' : '新增合同'" width="700px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="92px" class="form">
        <div class="grid2">
          <el-form-item label="合同编号" prop="contractNo">
            <el-input v-model="form.contractNo" placeholder="留空自动生成 HT-年-序号" clearable />
          </el-form-item>
          <el-form-item label="合同类型" prop="type">
            <el-select v-model="form.type" style="width: 100%">
              <el-option v-for="t in types" :key="t.value" :label="t.label" :value="t.value" />
            </el-select>
          </el-form-item>
        </div>
        <el-form-item label="合同名称" prop="name">
          <el-input v-model="form.name" maxlength="200" show-word-limit />
        </el-form-item>
        <div class="grid2">
          <el-form-item label="乙方供应商">
            <el-select v-model="form.supplierId" filterable clearable placeholder="选供应商（不选则手填）"
                       style="width: 100%" @change="onSupplierChange">
              <el-option v-for="s in supplierOpts" :key="s.id" :label="`${s.code} ${s.name}`" :value="s.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="乙方名称">
            <el-input v-model="form.partyB" :disabled="!!form.supplierId"
                      :placeholder="form.supplierId ? '由供应商主档带出' : '服务 / 施工单位'" />
          </el-form-item>
        </div>
        <div class="grid3">
          <el-form-item label="签订日期">
            <el-date-picker v-model="form.signDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
          </el-form-item>
          <el-form-item label="生效日期">
            <el-date-picker v-model="form.effectiveStart" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
          </el-form-item>
          <el-form-item label="到期日期">
            <el-date-picker v-model="form.effectiveEnd" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
          </el-form-item>
        </div>
        <div class="grid2">
          <el-form-item label="合同金额">
            <el-input-number v-model="form.amount" :min="0" :precision="2" :step="1000" controls-position="right"
                             style="width: 100%" />
          </el-form-item>
          <el-form-item label="付款方式">
            <el-select v-model="form.payMethod" clearable style="width: 100%">
              <el-option v-for="p in payMethods" :key="p.value" :label="p.label" :value="p.value" />
            </el-select>
          </el-form-item>
        </div>
        <div class="grid2">
          <el-form-item label="联系人">
            <el-input v-model="form.contact" />
          </el-form-item>
          <el-form-item label="联系电话">
            <el-input v-model="form.phone" />
          </el-form-item>
        </div>
        <el-form-item label="关联项目">
          <el-select v-model="form.itemIds" multiple filterable collapse-tags collapse-tags-tooltip
                     placeholder="委外维保项目（可不选）" style="width: 100%">
            <el-option v-for="i in itemOpts" :key="i.id" :label="i.label || i.name" :value="Number(i.id)" />
          </el-select>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="500" show-word-limit />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onSave">保存</el-button>
      </template>
    </el-dialog>

    <!-- 终止 -->
    <el-dialog v-model="termVisible" title="终止合同" width="480px" destroy-on-close>
      <el-alert type="warning" :closable="false" show-icon
                title="终止后不再参与到期提醒，关联的维保项目会解除合同反写；历史记录与归档保留。" />
      <el-form label-width="86px" class="term-form">
        <el-form-item label="合同">
          <span>{{ termRow?.contractNo }} {{ termRow?.name }}</span>
        </el-form-item>
        <el-form-item label="终止日期">
          <el-date-picker v-model="termForm.terminateDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
        </el-form-item>
        <el-form-item label="终止原因" required>
          <el-input v-model="termForm.reason" type="textarea" :rows="3" maxlength="500" show-word-limit
                    placeholder="必填，例如：合同期满不再续签 / 供应商违约提前解除" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="termVisible = false">取消</el-button>
        <el-button type="warning" :loading="saving" @click="onTerminate">确认终止</el-button>
      </template>
    </el-dialog>

    <!-- 关联维保项目 -->
    <el-drawer v-model="relVisible" title="关联维保项目" size="520px" destroy-on-close>
      <div class="rel-head">
        <span class="rel-title">{{ relRow?.contractNo }} {{ relRow?.name }}</span>
        <span class="rel-sub">一个项目同一时间只能被一份有效合同覆盖</span>
      </div>
      <el-input v-model="relKeyword" placeholder="搜索项目名称 / 系统" clearable style="margin-bottom: 10px" />
      <el-checkbox-group v-model="relChecked" class="rel-list" :disabled="!canWrite">
        <el-checkbox v-for="i in filteredItems" :key="i.id" :value="Number(i.id)" class="rel-item">
          <span class="rel-name">{{ i.name }}</span>
          <span class="rel-sys">{{ sysLabel(i) }}</span>
        </el-checkbox>
      </el-checkbox-group>
      <template #footer>
        <el-button @click="relVisible = false">取消</el-button>
        <el-button v-if="canWrite" type="primary" :loading="saving" @click="onSaveRel">保存关联</el-button>
      </template>
    </el-drawer>

    <!-- 扫描件 -->
    <el-dialog v-model="fileVisible" title="合同扫描件" width="520px" destroy-on-close>
      <div class="file-row">
        <span class="file-name">{{ fileRow?.fileName || '尚未上传' }}</span>
        <el-upload v-if="canWrite && fileRow?.status !== 'TERMINATED'" :show-file-list="false"
                   :http-request="onUpload">
          <el-button size="small" type="primary">{{ fileRow?.hasFile ? '重新上传' : '上传' }}</el-button>
        </el-upload>
      </div>
      <div v-if="fileRow?.status === 'TERMINATED'" class="file-tip">合同已终止，扫描件只读：仍可预览/下载，不能再上传或删除。</div>
      <div class="file-tip">支持 PDF / 图片 / Office（Office 预览依赖本机 soffice，转换失败时请下载查看）。</div>
      <div class="file-actions">
        <el-button size="small" :disabled="!fileRow?.hasFile" @click="onPreview(fileRow)">预览</el-button>
        <el-button size="small" :disabled="!fileRow?.hasFile" @click="onDownload(fileRow)">下载</el-button>
        <el-button v-if="canDelete && fileRow?.status !== 'TERMINATED'" size="small" type="danger" plain
                   :disabled="!fileRow?.hasFile" @click="onDeleteFile(fileRow)">删除</el-button>
      </div>
    </el-dialog>

    <!-- 预览 -->
    <el-dialog v-model="previewVisible" :title="previewTitle" width="920px" destroy-on-close @closed="closePreview">
      <iframe v-if="previewUrl" :src="previewUrl" class="preview-frame" />
      <div v-else class="preview-empty">该格式暂不支持在线预览，请下载查看。</div>
    </el-dialog>

    <!-- 详情 -->
    <el-drawer v-model="detailVisible" title="合同详情" size="520px" destroy-on-close>
      <el-descriptions v-if="detail" :column="1" border size="small">
        <el-descriptions-item label="合同编号">{{ detail.contractNo }}</el-descriptions-item>
        <el-descriptions-item label="合同名称">{{ detail.name }}</el-descriptions-item>
        <el-descriptions-item label="乙方">{{ detail.partyB || '—' }}</el-descriptions-item>
        <el-descriptions-item v-if="detail.supplierId" label="供应商">
          {{ detail.supplierCode || '—' }} {{ detail.supplierName || '' }}
        </el-descriptions-item>
        <el-descriptions-item label="类型">{{ detail.typeLabel }}</el-descriptions-item>
        <el-descriptions-item label="签订日期">{{ detail.signDate || '—' }}</el-descriptions-item>
        <el-descriptions-item label="生效区间">{{ detail.effectiveLabel }}</el-descriptions-item>
        <el-descriptions-item label="剩余天数">{{ leftText(detail) }}</el-descriptions-item>
        <el-descriptions-item label="金额">{{ moneyOr(detail.amount) }}</el-descriptions-item>
        <el-descriptions-item label="付款方式">{{ detail.payMethodLabel || '—' }}</el-descriptions-item>
        <el-descriptions-item label="联系人">{{ detail.contact || '—' }} {{ detail.phone || '' }}</el-descriptions-item>
        <el-descriptions-item label="状态">
          <el-tag size="small" :type="statusTag(detail.status)" effect="plain">{{ detail.statusLabel }}</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="关联项目">
          {{ detail.itemNames?.length ? detail.itemNames.join('、') : '未关联' }}
        </el-descriptions-item>
        <el-descriptions-item label="扫描件">{{ detail.fileName || '未上传' }}</el-descriptions-item>
        <el-descriptions-item v-if="detail.terminateReason" label="终止原因">
          {{ detail.terminateReason }}（{{ detail.terminateDate }}）
        </el-descriptions-item>
        <el-descriptions-item label="备注">{{ detail.remark || '—' }}</el-descriptions-item>
        <el-descriptions-item label="创建时间">{{ detail.createdAt || '—' }}</el-descriptions-item>
      </el-descriptions>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Refresh, Search } from '@element-plus/icons-vue'
import { useUserStore } from '@/store/user'
import * as api from '@/api/contract'
import { itemOptions } from '@/api/maintenance'
import { supplierAll } from '@/api/supplier'

const userStore = useUserStore()
const canWrite = computed(() => userStore.hasPerm('contract', 'write'))
const canDelete = computed(() => userStore.hasPerm('contract', 'delete'))
const canExport = computed(() => userStore.hasPerm('contract', 'export'))
// 金额没有权限时后端返回 null（值根本没出库），这里渲染成 *** 而不是 ¥0.00
const canAmount = computed(() => userStore.hasPerm('contract', 'amount'))
const moneyOr = (v) => (canAmount.value ? `¥${money(v)}` : '***')

const loading = ref(false)
const saving = ref(false)
const rows = ref([])
const total = ref(0)
const dash = ref({})

const types = ref([])
const statuses = ref([])
const payMethods = ref([])
const expiryBuckets = ref([{ days: 90, label: '90 天内' }, { days: 30, label: '30 天内' }, { days: 7, label: '7 天内' }])

const query = reactive({
  page: 1, size: 20, keyword: '', type: null, status: null, expiringDays: null,
  supplierId: null, startFrom: null, startTo: null
})
/** 乙方供应商下拉（只含合格且启用的，后端 /supplier/suppliers/all 默认口径） */
const supplierOpts = ref([])
const startRange = ref(null)

const money = (v) => Number(v || 0).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

/** 本地日期 YYYY-MM-DD（不用 toISOString：UTC+8 凌晨会拿到昨天） */
function todayStr() {
  const d = new Date()
  const p = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`
}

/** 统一确认框：取消返回 false，不把 cancel rejection 抛到控制台 */
async function confirmAction(message, title, opts = {}) {
  try {
    await ElMessageBox.confirm(message, title, opts)
    return true
  } catch (e) {
    return false
  }
}

function statusTag(s) {
  return s === 'ACTIVE' ? 'success' : (s === 'EXPIRED' ? 'danger' : 'info')
}
function leftText(row) {
  if (row.daysLeft === null || row.daysLeft === undefined) return '长期有效'
  if (row.daysLeft < 0) return `已过期 ${-row.daysLeft} 天`
  if (row.daysLeft === 0) return '今天到期'
  return `剩 ${row.daysLeft} 天`
}
function leftClass(row) {
  if (row.daysLeft === null || row.daysLeft === undefined) return ''
  if (row.daysLeft < 0) return 'red'
  if (row.daysLeft <= 7) return 'red'
  if (row.daysLeft <= 30) return 'orange'
  return ''
}
function rowClass({ row }) {
  if (row.status === 'TERMINATED') return 'row-off'
  if (row.status === 'EXPIRED') return 'row-expired'
  if (row.expiring) return 'row-warn'
  return ''
}

async function loadMeta() {
  try {
    const m = await api.meta()
    types.value = m.types || []
    statuses.value = m.statuses || []
    payMethods.value = m.payMethods || []
    if (m.expiryBuckets?.length) expiryBuckets.value = m.expiryBuckets
  } catch (e) { /* 取不到就用本地兜底 */ }
}

async function loadDash() {
  try {
    dash.value = await api.dashboard()
  } catch (e) { /* 概览失败不影响列表 */ }
}

async function load() {
  loading.value = true
  try {
    const data = await api.page(query)
    rows.value = data.list || []
    total.value = data.total || 0
  } finally {
    loading.value = false
  }
}

function search() {
  query.page = 1
  load()
}

function onReset() {
  query.keyword = ''
  query.type = null
  query.status = null
  query.expiringDays = null
  query.supplierId = null
  query.startFrom = null
  query.startTo = null
  startRange.value = null
  search()
}

function onRangeChange(v) {
  query.startFrom = v?.[0] || null
  query.startTo = v?.[1] || null
  search()
}

async function onRefreshStatus() {
  try {
    const ret = await api.refreshStatus()
    ElMessage.success(ret.message || '状态已刷新')
    await Promise.all([load(), loadDash()])
  } catch (e) { /* 拦截器已提示 */ }
}

// ---------------------------------------------------------------- 表单

const formVisible = ref(false)
const formRef = ref()
const form = reactive({
  id: null, contractNo: '', name: '', partyB: '', supplierId: null, type: 'SERVICE',
  signDate: null, effectiveStart: null, effectiveEnd: null,
  amount: 0, payMethod: null, contact: '', phone: '', remark: '', itemIds: []
})
const itemOpts = ref([])

const rules = {
  name: [{ required: true, message: '请填写合同名称', trigger: 'blur' }]
}

async function loadItems() {
  if (itemOpts.value.length) return
  try {
    itemOpts.value = await itemOptions()
  } catch (e) { itemOpts.value = [] }
}

async function openForm(row) {
  await loadItems()
  formVisible.value = true
  if (row) {
    Object.assign(form, {
      id: row.id, contractNo: row.contractNo, name: row.name, partyB: row.partyB || '',
      supplierId: row.supplierId ? Number(row.supplierId) : null,
      type: row.type || 'SERVICE', signDate: row.signDate, effectiveStart: row.effectiveStart,
      effectiveEnd: row.effectiveEnd, amount: Number(row.amount || 0),
      payMethod: row.payMethod, contact: row.contact || '', phone: row.phone || '',
      remark: row.remark || '', itemIds: (row.itemIds || []).map(Number)
    })
  } else {
    Object.assign(form, {
      id: null, contractNo: '', name: '', partyB: '', supplierId: null, type: 'SERVICE',
      signDate: null, effectiveStart: null, effectiveEnd: null,
      amount: 0, payMethod: null, contact: '', phone: '', remark: '', itemIds: []
    })
  }
}

async function onSave() {
  await formRef.value.validate()
  if (form.effectiveStart && form.effectiveEnd && form.effectiveStart > form.effectiveEnd) {
    ElMessage.warning('生效日期不能晚于到期日期')
    return
  }
  saving.value = true
  try {
    const payload = {
      contractNo: form.contractNo?.trim() || null,
      name: form.name, partyB: form.partyB, supplierId: form.supplierId, type: form.type,
      signDate: form.signDate, effectiveStart: form.effectiveStart, effectiveEnd: form.effectiveEnd,
      amount: form.amount, payMethod: form.payMethod,
      contact: form.contact, phone: form.phone, remark: form.remark,
      itemIds: form.itemIds
    }
    if (form.id) {
      await api.update(form.id, payload)
      ElMessage.success('合同已更新')
    } else {
      const id = await api.create(payload)
      ElMessage.success(`合同已创建${payload.contractNo ? '' : '（编号自动生成）'}：${id}`)
    }
    formVisible.value = false
    await Promise.all([load(), loadDash()])
  } catch (e) {
    /* 拦截器已提示 */
  } finally {
    saving.value = false
  }
}

async function onDelete(row) {
  const okGo = await confirmAction(
    `确定删除合同「${row.contractNo} ${row.name}」？关联的维保项目会解除合同反写，扫描件一并删除。`,
    '删除合同', { type: 'warning', confirmButtonText: '删除' })
  if (!okGo) return
  try {
    await api.remove(row.id)
    ElMessage.success('已删除')
    await Promise.all([load(), loadDash()])
  } catch (e) { /* 拦截器已提示 */ }
}

// ---------------------------------------------------------------- 终止

const termVisible = ref(false)
const termRow = ref(null)
const termForm = reactive({ reason: '', terminateDate: null })

function openTerminate(row) {
  termRow.value = row
  termForm.reason = ''
  termForm.terminateDate = todayStr()
  termVisible.value = true
}

async function onTerminate() {
  if (!termForm.reason?.trim()) {
    ElMessage.warning('请填写终止原因')
    return
  }
  saving.value = true
  try {
    const ret = await api.terminate(termRow.value.id, {
      reason: termForm.reason.trim(), terminateDate: termForm.terminateDate
    })
    ElMessage.success(`已终止${ret.archived ? '，并生成归档 ' + ret.archived : ''}`)
    termVisible.value = false
    await Promise.all([load(), loadDash()])
  } catch (e) {
    /* 拦截器已提示 */
  } finally {
    saving.value = false
  }
}

// ---------------------------------------------------------------- 关联项目

const relVisible = ref(false)
const relRow = ref(null)
const relChecked = ref([])
const relKeyword = ref('')

const filteredItems = computed(() => {
  const kw = relKeyword.value.trim()
  if (!kw) return itemOpts.value
  return itemOpts.value.filter((i) =>
    String(i.name || '').includes(kw) ||
    String(i.label || '').includes(kw) ||
    sysLabel(i).includes(kw))
})

/** 系统中文名：选项 label 形如「[电气系统] 配电房月度巡检」，取方括号里的部分 */
function sysLabel(item) {
  const m = String(item?.label || '').match(/^\[(.+?)\]/)
  return m ? m[1] : (item?.system || '')
}

async function openRel(row) {
  await loadItems()
  relRow.value = row
  relChecked.value = (row.itemIds || []).map(Number)
  relKeyword.value = ''
  relVisible.value = true
}

async function onSaveRel() {
  if (!canWrite.value) return
  saving.value = true
  try {
    const ret = await api.saveItems(relRow.value.id, relChecked.value)
    ElMessage.success(ret.message || '已保存关联')
    relVisible.value = false
    await Promise.all([load(), loadDash()])
  } catch (e) {
    /* 拦截器已提示 */
  } finally {
    saving.value = false
  }
}

// ---------------------------------------------------------------- 扫描件

const fileVisible = ref(false)
const fileRow = ref(null)

function openFile(row) {
  fileRow.value = row
  fileVisible.value = true
}

async function onUpload({ file }) {
  saving.value = true
  try {
    const vo = await api.uploadFile(fileRow.value.id, file)
    fileRow.value = vo
    ElMessage.success('扫描件已上传')
    await load()
  } catch (e) {
    /* 拦截器已提示（如已终止合同 1009） */
  } finally {
    saving.value = false
  }
}

async function onDeleteFile(row) {
  const okGo = await confirmAction('确定删除该合同的扫描件？', '删除扫描件', { type: 'warning' })
  if (!okGo) return
  try {
    await api.deleteFile(row.id)
    ElMessage.success('已删除')
    fileRow.value = { ...row, hasFile: false, fileName: null }
    await load()
  } catch (e) { /* 拦截器已提示 */ }
}

const previewVisible = ref(false)
const previewUrl = ref('')
const previewTitle = ref('')

async function onPreview(row) {
  if (!row?.hasFile) return
  try {
    const url = await api.fileBlobUrl(row.id, true)
    if (!url) {
      // 后端 204（Office 转换失败/无内容）、415（格式不支持）或空文件：给提示不白屏
      ElMessage.warning('该格式暂不支持在线预览，请下载查看')
      return
    }
    previewUrl.value = url
    previewTitle.value = row.fileName || '扫描件预览'
    previewVisible.value = true
  } catch (e) {
    ElMessage.warning('该格式暂不支持在线预览，请下载查看')
  }
}

function closePreview() {
  if (previewUrl.value) URL.revokeObjectURL(previewUrl.value)
  previewUrl.value = ''
}

async function onDownload(row) {
  try {
    await api.fileDownload(row.id, row.fileName || `${row.contractNo}.pdf`)
  } catch (e) { /* 拦截器已提示 */ }
}

// ---------------------------------------------------------------- 详情 / 导出

const detailVisible = ref(false)
const detail = ref(null)

async function openDetail(row) {
  try {
    detail.value = await api.get(row.id)
    detailVisible.value = true
  } catch (e) { /* 拦截器已提示 */ }
}

async function onExport() {
  try {
    await api.exportLedger(query)
  } catch (e) { /* 拦截器已提示 */ }
}

function onSupplierChange(id) {
  const s = supplierOpts.value.find((x) => x.id === id)
  if (s) form.partyB = s.name
}

async function loadSuppliers() {
  try {
    supplierOpts.value = (await supplierAll() || []).map((s) => ({ ...s, id: Number(s.id) }))
  } catch (e) {
    // 没有 supplier:view 权限或接口异常时降级：仍可手填乙方，不阻塞合同页
    supplierOpts.value = []
  }
}

onMounted(async () => {
  await loadMeta()
  await loadSuppliers()
  await loadDash()
  if (canWrite.value) {
    try {
      await api.refreshStatus()
      await loadDash()
    } catch (e) { /* 刷新失败不阻塞列表 */ }
  }
  await load()
})
</script>

<style scoped>
.page {
  padding: 14px 16px 20px;
}
.page-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 10px;
}
.page-head h2 {
  margin: 0;
  font-size: 18px;
}
.sub {
  color: #909399;
  font-size: 12px;
  margin-left: 10px;
}
.head-right {
  display: flex;
  gap: 8px;
  align-items: center;
}
.stat-row {
  display: grid;
  grid-template-columns: repeat(5, 1fr);
  gap: 12px;
  margin-bottom: 12px;
}
.stat-card {
  background: #fff;
  border-radius: 8px;
  padding: 12px 16px;
  border-left: 3px solid #409eff;
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.04);
}
.stat-card.ok {
  border-left-color: #67c23a;
}
.stat-card.warn {
  border-left-color: #e6a23c;
}
.stat-card.danger {
  border-left-color: #f56c6c;
}
.stat-card.muted {
  border-left-color: #909399;
}
.stat-label {
  color: #909399;
  font-size: 13px;
}
.stat-value {
  font-size: 24px;
  font-weight: 600;
  color: #303133;
  line-height: 1.45;
}
.stat-value .unit {
  font-size: 12px;
  font-weight: 400;
  color: #909399;
  margin-left: 3px;
}
.stat-foot {
  font-size: 12px;
  color: #a8abb2;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.bucket {
  margin-right: 8px;
}
.filter-bar {
  display: flex;
  gap: 8px;
  align-items: center;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 8px;
  padding: 10px 14px;
  margin-bottom: 10px;
  flex-wrap: wrap;
}
.tbl :deep(.row-off) {
  color: #a8abb2;
  background: #fafafa;
}
.tbl :deep(.row-expired) {
  background: #fef0f0;
}
.tbl :deep(.row-warn) {
  background: #fdf6ec;
}
.nm {
  font-weight: 500;
  line-height: 1.35;
}
.ct {
  color: #909399;
  font-size: 12px;
  line-height: 1.3;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.range {
  font-size: 12px;
  line-height: 1.3;
  white-space: nowrap;
}
.sub-line {
  font-size: 12px;
  color: #909399;
  line-height: 1.3;
}
.sub-line.red {
  color: #f56c6c;
}
.sub-line.orange {
  color: #e6a23c;
}
.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 12px;
}
.sup-code {
  display: inline-block;
  margin-right: 6px;
  padding: 0 4px;
  border-radius: 3px;
  background: var(--el-fill-color);
  color: var(--el-text-color-secondary);
  font-size: 11px;
}

.grid2 {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0 12px;
}
.grid3 {
  display: grid;
  grid-template-columns: 1fr 1fr 1fr;
  gap: 0 12px;
}
.term-form {
  margin-top: 12px;
}
.rel-head {
  margin-bottom: 10px;
}
.rel-title {
  font-weight: 600;
  display: block;
}
.rel-sub {
  color: #909399;
  font-size: 12px;
}
.rel-list {
  display: flex;
  flex-direction: column;
  gap: 2px;
  max-height: calc(100vh - 260px);
  overflow: auto;
}
.rel-item {
  width: 100%;
  height: 30px;
}
.rel-name {
  margin-right: 8px;
}
.rel-sys {
  color: #909399;
  font-size: 12px;
}
.file-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 8px 0;
  border-bottom: 1px solid #f0f2f5;
}
.file-name {
  color: #303133;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.file-tip {
  color: #909399;
  font-size: 12px;
  margin: 10px 0;
}
.file-actions {
  display: flex;
  gap: 8px;
}
.preview-frame {
  width: 100%;
  height: 62vh;
  border: 1px solid #ebeef5;
  border-radius: 4px;
}
.preview-empty {
  color: #909399;
  padding: 40px 0;
  text-align: center;
}
</style>
