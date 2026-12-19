<template>
  <div class="page">
    <div class="page-head">
      <div class="head-left">
        <h2>工程台账</h2>
        <span class="sub">工程台账 → 进度上报与版本归档 → 施工资料完整性 → 逾期提醒</span>
      </div>
      <div class="head-right">
        <el-button v-if="canExport" :icon="Download" @click="onExport">导出</el-button>
        <el-button v-if="canWrite" type="primary" :icon="Plus" @click="openForm()">新增工程</el-button>
      </div>
    </div>

    <!-- 统计卡 -->
    <div class="stat-row">
      <div class="stat-card">
        <div class="stat-label">工程总数</div>
        <div class="stat-value">{{ dash.total }}<span class="unit">个</span></div>
        <div class="stat-foot">金额合计 {{ moneyOr(dash.amountTotal) }}</div>
      </div>
      <div class="stat-card ok">
        <div class="stat-label">施工中</div>
        <div class="stat-value">{{ dash.doing }}<span class="unit">个</span></div>
        <div class="stat-foot">在建金额 {{ moneyOr(dash.amountOpen) }} · 未完工平均进度 {{ dash.avgProgress }}%</div>
      </div>
      <div class="stat-card">
        <div class="stat-label">已完工 / 已验收</div>
        <div class="stat-value">{{ dash.done }}<span class="unit">个</span>
          <span class="stat-extra">已验收 {{ dash.accepted }}</span>
        </div>
        <div class="stat-foot">施工前 {{ dash.planning + dash.bidding + dash.preparing }} 个待推进</div>
      </div>
      <div class="stat-card danger">
        <div class="stat-label">逾期未完工</div>
        <div class="stat-value">{{ dash.overdue }}<span class="unit">个</span></div>
        <div class="stat-foot">计划完工日已过但未结项</div>
      </div>
      <div class="stat-card warn">
        <div class="stat-label">资料不全</div>
        <div class="stat-value">{{ dash.docGap }}<span class="unit">个</span></div>
        <div class="stat-foot">缺必备资料 · 超 {{ staleDays }} 天未上报 {{ dash.stale }} 个</div>
      </div>
    </div>

    <!-- 状态分布：点一下即按该状态筛选 -->
    <div class="status-strip">
      <span class="strip-label">状态分布</span>
      <button v-for="s in meta.statuses" :key="s.value" type="button" class="chip"
              :class="[`chip-${s.value.toLowerCase()}`, { on: query.status === s.value }]"
              @click="filterByStatus(s.value)">
        <span class="dot"></span>{{ s.label }}<b>{{ statusCount(s.value) }}</b>
      </button>
      <button v-if="query.status" type="button" class="chip chip-clear" @click="filterByStatus('')">
        清空筛选
      </button>
    </div>

    <!-- 筛选 -->
    <div class="filter-bar">
      <el-input v-model="query.keyword" placeholder="编号 / 名称 / 单位 / 负责人"
                clearable style="width: 200px" @keyup.enter="onSearch" />
      <el-select v-model="query.type" placeholder="全部类型" clearable style="width: 116px">
        <el-option v-for="t in meta.types" :key="t.value" :label="t.label" :value="t.value" />
      </el-select>
      <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 110px">
        <el-option v-for="s in meta.statuses" :key="s.value" :label="s.label" :value="s.value" />
      </el-select>
      <el-date-picker v-model="planRange" type="daterange" unlink-panels
                      range-separator="~" start-placeholder="计划完工起" end-placeholder="计划完工止"
                      value-format="YYYY-MM-DD" style="width: 232px" />
      <el-checkbox v-model="query.overdue">只看逾期</el-checkbox>
      <el-checkbox v-model="query.docGap">只看资料不全</el-checkbox>
      <el-button type="primary" :icon="Search" @click="onSearch">查询</el-button>
      <el-button @click="onReset">重置</el-button>
    </div>

    <!-- 台账 -->
    <el-table :data="rows" v-loading="loading" size="small" border class="tbl"
              :row-class-name="rowClass" style="width: 100%">
      <el-table-column prop="projectNo" label="工程编号" width="116" />
      <el-table-column label="工程名称 / 施工单位" min-width="192">
        <template #default="{ row }">
          <div class="nm">{{ row.name }}</div>
          <div class="ct" :title="row.contractor">{{ row.contractor || '—' }}</div>
        </template>
      </el-table-column>
      <el-table-column label="类型" width="88">
        <template #default="{ row }">
          <el-tag size="small" effect="plain" :type="typeTag(row.type)">{{ row.typeLabel }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="施工区间" width="164">
        <template #default="{ row }">
          <div class="range">{{ row.rangeLabel }}</div>
          <div class="sub-line" :class="leftClass(row)">{{ leftText(row) }}</div>
        </template>
      </el-table-column>
      <el-table-column label="进度" width="118">
        <template #default="{ row }">
          <el-progress :percentage="Number(row.progress || 0)" :stroke-width="8"
                       :color="progressColor(row)" :show-text="true" />
        </template>
      </el-table-column>
      <el-table-column label="状态" width="78" align="center">
        <template #default="{ row }">
          <el-tag size="small" :type="statusTag(row.status)" effect="plain">{{ row.statusLabel }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="资料" width="84" align="center">
        <template #default="{ row }">
          <el-button link :type="row.docComplete ? 'success' : 'warning'" @click="openDocs(row)">
            {{ row.docComplete ? '齐全' : `缺 ${row.missingCount} 项` }}
          </el-button>
        </template>
      </el-table-column>
      <el-table-column label="最近上报" width="94" align="center">
        <template #default="{ row }">
          <div class="sub-line">{{ row.lastReportDate || '未上报' }}</div>
          <div v-if="row.daysSinceReport !== undefined && row.daysSinceReport !== null"
               class="sub-line" :class="{ orange: row.stale }">{{ row.daysSinceReport }} 天前</div>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="252" fixed="right">
        <template #default="{ row }">
          <el-button v-if="canWrite" link type="primary" @click="openForm(row)">编辑</el-button>
          <el-button v-if="canWrite && !isClosedStatus(row.status)" link type="success"
                     @click="openProgress(row)">上报</el-button>
          <el-button v-if="canWrite && row.status === 'DONE'" link type="success"
                     @click="onAccept(row)">验收</el-button>
          <el-button v-if="canWrite && isClosedStatus(row.status)" link type="warning"
                     :disabled="row.status === 'ACCEPTED'"
                     :title="row.status === 'ACCEPTED' ? '已验收为终态，不能回退进度' : '进度回退 / 修正（需管理密码）'"
                     @click="openAdjust(row)">回退</el-button>
          <el-button link type="primary" @click="openHistory(row)">进度</el-button>
          <el-button link type="primary" @click="openDetail(row)">详情</el-button>
          <el-button v-if="canDelete" link type="danger" @click="onDelete(row)">删除</el-button>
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
    <el-dialog v-model="formVisible" :title="form.id ? '编辑工程' : '新增工程'" width="720px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="96px" class="form">
        <div class="grid2">
          <el-form-item label="工程编号" prop="projectNo">
            <el-input v-model="form.projectNo" :placeholder="meta.projectNoRule || '留空自动生成'" maxlength="64" />
          </el-form-item>
          <el-form-item label="工程类型" prop="type">
            <el-select v-model="form.type" style="width: 100%">
              <el-option v-for="t in meta.types" :key="t.value" :label="t.label" :value="t.value" />
            </el-select>
          </el-form-item>
        </div>
        <el-form-item label="工程名称" prop="name">
          <el-input v-model="form.name" maxlength="200" show-word-limit placeholder="如：地下车库防水修缮工程" />
        </el-form-item>
        <div class="grid2">
          <el-form-item label="施工单位" prop="contractor">
            <el-input v-model="form.contractor" maxlength="200" placeholder="施工单位 / 班组" />
          </el-form-item>
          <el-form-item label="负责人" prop="owner">
            <el-input v-model="form.owner" maxlength="64" placeholder="项目负责人" />
          </el-form-item>
        </div>
        <div class="grid2">
          <el-form-item label="负责人电话" prop="ownerPhone">
            <el-input v-model="form.ownerPhone" maxlength="32" />
          </el-form-item>
          <el-form-item label="工程金额" prop="amount">
            <el-input-number v-model="form.amount" :min="0" :precision="2" :step="1000"
                             :disabled="!canAmount" :placeholder="canAmount ? '' : '无金额权限，保持不变'"
                             controls-position="right" style="width: 100%" />
          </el-form-item>
        </div>
        <div class="grid3">
          <el-form-item label="开工日期" prop="startDate">
            <el-date-picker v-model="form.startDate" type="date" value-format="YYYY-MM-DD"
                            style="width: 100%" />
          </el-form-item>
          <el-form-item label="计划完工" prop="planEndDate">
            <el-date-picker v-model="form.planEndDate" type="date" value-format="YYYY-MM-DD"
                            style="width: 100%" />
          </el-form-item>
          <el-form-item label="状态" prop="status">
            <el-select v-model="form.status" style="width: 100%">
              <el-option v-for="s in (form.id ? meta.statuses : meta.manualStatuses || [])"
                         :key="s.value" :label="s.label" :value="s.value"
                         :disabled="!canPickStatus(s.value)" />
            </el-select>
          </el-form-item>
        </div>
        <el-form-item label="备注" prop="remark">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="500" show-word-limit />
        </el-form-item>
        <div v-if="!form.id" class="tip-line">
          提示：新建后进度为 0%，到「上报」里登记第一次进度；进度到 100% 自动结项并写实际完工日。
        </div>
        <div v-else-if="isClosedStatus(form.status)" class="tip-line">
          已完工 / 已验收：保存后进度自动置为 100%；已完工可再升为「已验收」（列表也有「验收」快捷按钮），已验收为终态不可降；
          已完工如需退回施工请用列表「回退」（需管理密码）。
        </div>
      </el-form>
      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onSave">保存</el-button>
      </template>
    </el-dialog>

    <!-- 进度上报 -->
    <el-dialog v-model="progressVisible" title="上报进度" width="560px" destroy-on-close>
      <div class="dlg-head">
        <span class="dlg-title">{{ cur?.projectNo }} {{ cur?.name }}</span>
        <span class="dlg-sub">当前进度 {{ cur?.progress }}%，进度只能递增；回退请用「进度调整」</span>
      </div>
      <el-form label-width="98px" class="form">
        <div class="grid2">
          <el-form-item label="上报日期" required>
            <el-date-picker v-model="progressForm.reportDate" type="date" value-format="YYYY-MM-DD"
                            style="width: 100%" />
          </el-form-item>
          <el-form-item label="上报后进度" required>
            <el-input-number v-model="progressForm.progress" :min="Number(cur?.progress || 0)" :max="100"
                             :step="5" controls-position="right" style="width: 100%" />
          </el-form-item>
        </div>
        <el-form-item label="进度说明">
          <el-input v-model="progressForm.note" type="textarea" :rows="3" maxlength="1000" show-word-limit
                    placeholder="如：完成防水卷材铺贴 60%，正在进行保护层施工" />
        </el-form-item>
        <el-form-item label="现场照片">
          <div class="photo-box">
            <div v-for="(p, i) in progressForm.photoPaths" :key="p" class="photo-item">
              <img :src="photoSrc[p] || ''" alt="照片" />
              <span class="photo-del" @click="removePhoto(i)">×</span>
            </div>
            <label class="photo-add" v-if="progressForm.photoPaths.length < 6">
              <input type="file" accept="image/*" hidden multiple @change="onPhotoPick" />
              <el-icon><Plus /></el-icon>
              <span>上传照片</span>
            </label>
          </div>
        </el-form-item>
      </el-form>
      <el-alert type="info" :closable="false" show-icon
                title="提交后会更新项目当前进度、最近上报日期，并生成一次版本归档（可在系统「版本归档」里回看）。" />
      <template #footer>
        <el-button @click="openAdjust(cur)">进度回退</el-button>
        <el-button @click="progressVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onReport">提交</el-button>
      </template>
    </el-dialog>

    <!-- 进度回退 -->
    <el-dialog v-model="adjustVisible" title="进度回退 / 修正" width="480px" destroy-on-close>
      <el-alert type="warning" :closable="false" show-icon
                title="回退会留痕（记 rollback 标记与原因），且需要管理密码。回退到 100% 以下时，已完工工程会退回「施工中」并清空实际完工日。" />
      <el-form label-width="86px" class="form" style="margin-top: 12px">
        <el-form-item label="调整日期" required>
          <el-date-picker v-model="adjustForm.reportDate" type="date" value-format="YYYY-MM-DD"
                          style="width: 100%" />
        </el-form-item>
        <el-form-item label="调整后进度" required>
          <el-input-number v-model="adjustForm.progress" :min="0" :max="100" :step="5"
                           controls-position="right" style="width: 100%" />
        </el-form-item>
        <el-form-item label="回退原因" required>
          <el-input v-model="adjustForm.reason" type="textarea" :rows="3" maxlength="500" show-word-limit
                    placeholder="如：上报表单填错，实际只完成 40%" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="adjustVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onAdjust">确认回退</el-button>
      </template>
    </el-dialog>

    <!-- 进度历史 -->
    <el-drawer v-model="historyVisible" title="进度上报历史" size="560px" destroy-on-close>
      <div class="rel-head">
        <span class="rel-title">{{ cur?.projectNo }} {{ cur?.name }}</span>
        <span class="rel-sub">共 {{ history.length }} 次上报，当前 {{ cur?.progress }}%</span>
      </div>
      <el-empty v-if="!history.length" description="还没有进度上报" />
      <el-timeline v-else class="history">
        <el-timeline-item v-for="h in history" :key="h.id"
                          :timestamp="h.reportDate" placement="top"
                          :type="h.rollbackFlag ? 'warning' : 'primary'">
          <div class="his-line">
            <b>{{ h.progress }}%</b>
            <el-tag v-if="h.rollbackFlag" size="small" type="warning" effect="plain">回退</el-tag>
            <span class="his-by">{{ h.submittedBy || '—' }}</span>
          </div>
          <div v-if="h.note" class="his-note">{{ h.note }}</div>
          <div v-if="h.rollbackReason" class="his-note warn">回退原因：{{ h.rollbackReason }}</div>
          <div v-if="h.photos && h.photos.length" class="his-photos">
            <img v-for="p in h.photos" :key="p" :src="photoSrc[p] || ''" alt="现场照片"
                 @click="openPhotoPreview(p)" />
          </div>
        </el-timeline-item>
      </el-timeline>
    </el-drawer>

    <!-- 施工资料 -->
    <el-drawer v-model="docVisible" title="施工资料" size="580px" destroy-on-close>
      <div class="rel-head">
        <span class="rel-title">{{ cur?.projectNo }} {{ cur?.name }}</span>
        <span class="rel-sub">必备资料 4 类：施工方案 / 隐蔽验收 / 竣工资料 / 图纸</span>
      </div>
      <el-alert v-if="missingDocs.length" type="warning" :closable="false" show-icon
                :title="`资料不齐，还缺 ${missingDocs.length} 项：${missingDocs.map((m) => m.label).join('、')}`" />
      <el-alert v-else type="success" :closable="false" show-icon title="必备资料齐全" />
      <div class="doc-groups">
        <div v-for="c in requiredDocCats" :key="c.value" class="doc-group">
          <div class="doc-cat">
            <span class="doc-cat-name">{{ c.label }}</span>
            <el-tag v-if="isRequired(c.value)" size="small" type="danger" effect="plain">必备</el-tag>
            <span class="doc-count">{{ docsOf(c.value).length }} 份</span>
            <label class="doc-upload" v-if="canWrite">
              <input type="file" hidden @change="(e) => onDocPick(e, c.value)" />
              <el-icon><Upload /></el-icon> 上传
            </label>
          </div>
          <div v-if="!docsOf(c.value).length" class="doc-empty">暂无 {{ c.label }}</div>
          <div v-for="d in docsOf(c.value)" :key="d.id" class="doc-row">
            <span class="doc-name" :title="d.fileName">{{ d.fileName }}</span>
            <span class="doc-size">{{ sizeText(d.fileSize) }}</span>
            <el-button link type="primary" @click="previewDoc(d)">预览</el-button>
            <el-button link type="primary" @click="downloadDoc(d)">下载</el-button>
            <el-button v-if="canDelete" link type="danger" @click="onDeleteDoc(d)">删除</el-button>
          </div>
        </div>
      </div>
      <div class="doc-hint">
        工程清单（工程量清单 / 报价清单）不参与资料完整性判定，请在「详情」里上传下载。
      </div>
    </el-drawer>

    <!-- 详情 -->
    <el-drawer v-model="detailVisible" title="工程详情" size="580px" destroy-on-close>
      <el-descriptions :column="1" border size="small" class="detail">
        <el-descriptions-item label="工程编号">{{ cur?.projectNo }}</el-descriptions-item>
        <el-descriptions-item label="工程名称">{{ cur?.name }}</el-descriptions-item>
        <el-descriptions-item label="类型">{{ cur?.typeLabel }}</el-descriptions-item>
        <el-descriptions-item label="施工单位">{{ cur?.contractor || '—' }}</el-descriptions-item>
        <el-descriptions-item label="负责人">{{ cur?.owner || '—' }} {{ cur?.ownerPhone || '' }}</el-descriptions-item>
        <el-descriptions-item label="金额">{{ moneyOr(cur?.amount) }}</el-descriptions-item>
        <el-descriptions-item label="施工区间">{{ cur?.rangeLabel }}</el-descriptions-item>
        <el-descriptions-item label="实际完工">{{ cur?.actualEndDate || '—' }}
          <el-tag v-if="cur?.delayDays" size="small" type="warning" effect="plain">
            延期 {{ cur.delayDays }} 天
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="当前进度">{{ cur?.progress }}%（共 {{ cur?.reportCount }} 次上报）</el-descriptions-item>
        <el-descriptions-item label="状态">
          <el-tag size="small" :type="statusTag(cur?.status)" effect="plain">{{ cur?.statusLabel }}</el-tag>
          <el-tag v-if="cur?.overdue" size="small" type="danger" effect="plain" style="margin-left: 6px">
            逾期 {{ cur.overdueDays }} 天
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="最近上报">
          {{ cur?.lastReportDate || '未上报' }}
          <span v-if="cur?.daysSinceReport !== undefined && cur?.daysSinceReport !== null">
            （{{ cur.daysSinceReport }} 天前）
          </span>
        </el-descriptions-item>
        <el-descriptions-item label="资料情况">
          <el-tag size="small" :type="cur?.docComplete ? 'success' : 'warning'" effect="plain">
            {{ cur?.docComplete ? '资料齐全' : `缺 ${cur?.missingCount} 项` }}
          </el-tag>
          <span v-if="cur?.missingDocs?.length" class="miss-list">{{ cur.missingDocs.join('、') }}</span>
        </el-descriptions-item>
        <el-descriptions-item label="备注">{{ cur?.remark || '—' }}</el-descriptions-item>
      </el-descriptions>

      <!-- 工程清单：工程量清单 / 报价清单，独立于必备资料 -->
      <div class="boq-sec">
        <div class="boq-head">
          <span class="boq-title">工程清单</span>
          <span class="boq-tag">工程量清单 / 报价清单</span>
          <span class="boq-count">{{ boqDocs.length }} 份</span>
          <label v-if="canWrite" class="boq-upload" :class="{ busy: boqUploading }">
            <input type="file" hidden multiple :disabled="boqUploading" @change="onBoqPick" />
            <el-icon><Upload /></el-icon> {{ boqUploading ? '上传中…' : '上传清单' }}
          </label>
        </div>
        <div class="boq-tip">支持 Excel / PDF / Word / 压缩包，可一次选多个文件；不参与「资料齐全」判定。</div>
        <div v-if="!boqDocs.length" class="doc-empty">暂无工程清单</div>
        <div v-for="d in boqDocs" :key="d.id" class="doc-row">
          <span class="doc-name" :title="d.fileName">{{ d.fileName }}</span>
          <span class="doc-size">{{ sizeText(d.fileSize) }}</span>
          <span class="doc-time">{{ (d.createdAt || '').slice(0, 10) }}</span>
          <el-button link type="primary" @click="previewDoc(d)">预览</el-button>
          <el-button link type="primary" @click="downloadDoc(d)">下载</el-button>
          <el-button v-if="canDelete" link type="danger" @click="onDeleteDoc(d)">删除</el-button>
        </div>
      </div>
    </el-drawer>

    <!-- 预览（资料 / 照片） -->
    <el-dialog v-model="previewVisible" :title="previewTitle" width="920px" destroy-on-close @closed="closePreview">
      <iframe v-if="previewUrl && previewKind === 'pdf'" :src="previewUrl" class="preview-frame" />
      <div v-else-if="previewUrl" class="preview-img"><img :src="previewUrl" alt="预览" /></div>
      <div v-else class="preview-empty">该格式暂不支持在线预览，请下载查看。</div>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Download, Plus, Search, Upload } from '@element-plus/icons-vue'
import * as api from '@/api/project'
import { useUserStore } from '@/store/user'

const userStore = useUserStore()
const canWrite = computed(() => userStore.hasPerm('project', 'write'))
const canDelete = computed(() => userStore.hasPerm('project', 'delete'))
// 后端导出注解用 project.projects:export；hasPerm('project','export') 会反向聚合所有 project.* 的 export
const canExport = computed(() => userStore.hasPerm('project.projects', 'export') || userStore.hasPerm('project', 'export'))
// 金额无权限时后端返回 null，这里渲染 ***；电话由后端直接返回掩码，前端不用管
const canAmount = computed(() => userStore.hasPerm('project', 'amount'))
const moneyOr = (v) => (canAmount.value ? `¥${money(v)}` : '***')
const staleDays = ref(15)

const meta = reactive({
  types: [], statuses: [], docCategories: [], manualStatuses: [],
  requiredCategories: [], projectNoRule: ''
})
const dash = reactive({
  total: 0, planning: 0, bidding: 0, preparing: 0, doing: 0, done: 0, accepted: 0,
  overdue: 0, stale: 0, docGap: 0, amountTotal: 0, amountOpen: 0, avgProgress: 0
})

/** 状态 → 统计接口字段，用于顶部「状态分布」小标签 */
const STATUS_DASH_KEY = {
  PLANNING: 'planning', BIDDING: 'bidding', PREPARING: 'preparing',
  DOING: 'doing', DONE: 'done', ACCEPTED: 'accepted'
}
const statusCount = (code) => Number(dash[STATUS_DASH_KEY[code]] || 0)
function filterByStatus(code) {
  query.status = query.status === code ? '' : code
  onSearch()
}

const query = reactive({
  keyword: '', type: '', status: '', overdue: false, docGap: false,
  page: 1, size: 20
})
const planRange = ref([])
const rows = ref([])
const total = ref(0)
const loading = ref(false)
const saving = ref(false)

const money = (v) => Number(v || 0).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
const sizeText = (n) => {
  const size = Number(n || 0)
  if (size < 1024) return size + ' B'
  if (size < 1024 * 1024) return (size / 1024).toFixed(0) + ' KB'
  return (size / 1024 / 1024).toFixed(1) + ' MB'
}

function typeTag(type) {
  if (type === 'RENOVATE') return 'primary'
  if (type === 'REPAIR') return 'warning'
  if (type === 'NEWBUILD') return 'success'
  return 'info'
}
/** 终态：已完工 / 已验收。与后端 PrjConstants.isClosed() 保持一致 */
const CLOSED_STATUSES = ['DONE', 'ACCEPTED']
const isClosedStatus = (status) => CLOSED_STATUSES.includes(status)

function statusTag(status) {
  if (status === 'ACCEPTED') return 'success'
  if (status === 'DONE') return 'success'
  if (status === 'DOING') return 'primary'
  if (status === 'PREPARING') return 'warning'
  if (status === 'BIDDING') return 'warning'
  return 'info' // PLANNING
}
function progressColor(row) {
  if (isClosedStatus(row.status)) return '#67c23a'
  if (row.overdue) return '#f56c6c'
  return '#409eff'
}
function leftText(row) {
  if (isClosedStatus(row.status)) {
    return row.delayDays ? `延期完工 ${row.delayDays} 天` : '按期完工'
  }
  if (row.overdue) return `已逾期 ${row.overdueDays} 天`
  if (!row.planEndDate) return '未定计划完工日'
  return `计划还有 ${Math.max(0, daysUntil(row.planEndDate))} 天`
}
function daysUntil(dateStr) {
  const d = new Date(dateStr + 'T00:00:00')
  const today = new Date()
  today.setHours(0, 0, 0, 0)
  return Math.round((d - today) / 86400000)
}
function leftClass(row) {
  if (isClosedStatus(row.status)) return row.delayDays ? 'orange' : 'green'
  return row.overdue ? 'red' : ''
}
function rowClass({ row }) {
  if (row.overdue) return 'row-overdue'
  if (isClosedStatus(row.status)) return 'row-done'
  return ''
}

// ---------------------------------------------------------------- 列表

async function loadMeta() {
  const data = await api.meta()
  Object.assign(meta, data)
  staleDays.value = data.defaults?.staleDays || 15
}

async function loadDash() {
  const data = await api.dashboard()
  // 后端 Long 会序列化成字符串，统一转成数字，避免 "0" + "1" 变成 "01"
  Object.keys(dash).forEach((k) => { dash[k] = Number(data[k] || 0) })
}

async function load() {
  loading.value = true
  try {
    const params = { ...query }
    if (planRange.value && planRange.value.length === 2) {
      params.planEndFrom = planRange.value[0]
      params.planEndTo = planRange.value[1]
    }
    if (!params.overdue) delete params.overdue
    if (!params.docGap) delete params.docGap
    const data = await api.page(params)
    rows.value = data.list || []
    total.value = Number(data.total || 0)
  } finally {
    loading.value = false
  }
}

function onSearch() {
  query.page = 1
  load()
}
function onReset() {
  Object.assign(query, { keyword: '', type: '', status: '', overdue: false, docGap: false, page: 1 })
  planRange.value = []
  load()
}

/** 确认框取消不抛未捕获 rejection：返回 true/false 由调用方决定 */
async function confirmAction(message, title) {
  try {
    await ElMessageBox.confirm(message, title, { type: 'warning' })
    return true
  } catch (e) {
    return false
  }
}

async function onExport() {
  const params = { ...query }
  if (planRange.value && planRange.value.length === 2) {
    params.planEndFrom = planRange.value[0]
    params.planEndTo = planRange.value[1]
  }
  delete params.page
  delete params.size
  try {
    await api.exportLedger(params)
  } catch (e) { /* 请求拦截器已提示 */ }
}

// ---------------------------------------------------------------- 新增 / 编辑

const formVisible = ref(false)
const formRef = ref()
const emptyForm = () => ({
  id: null, projectNo: '', name: '', type: 'RENOVATE', contractor: '', owner: '',
  ownerPhone: '', amount: 0, startDate: '', planEndDate: '', status: 'PLANNING', remark: ''
})
const form = reactive(emptyForm())
const rules = {
  name: [{ required: true, message: '请填写工程名称', trigger: 'blur' }]
}

const editStatus = ref('')
const STATUS_RANK = { PLANNING: 0, BIDDING: 1, PREPARING: 2, DOING: 3, DONE: 4, ACCEPTED: 5 }
// 编辑弹窗状态可选项：非终态只能向前；已完工仅可升已验收；已验收为终态不可改
function canPickStatus(code) {
  if (!form.id) return true
  const from = editStatus.value
  if (from === code) return true
  if (from === 'ACCEPTED') return false
  if (from === 'DONE') return code === 'ACCEPTED'
  if (isClosedStatus(code)) return true
  return (STATUS_RANK[code] ?? 99) >= (STATUS_RANK[from] ?? 0)
}

function openForm(row) {
  Object.assign(form, emptyForm())
  editStatus.value = ''
  if (row) {
    Object.assign(form, {
      id: row.id, projectNo: row.projectNo, name: row.name, type: row.type,
      contractor: row.contractor, owner: row.owner, ownerPhone: row.ownerPhone,
      // 无金额权限时后端返回 null，保持 null 不参与保存，避免把金额清零
      amount: canAmount.value && row.amount != null ? Number(row.amount) : null,
      startDate: row.startDate, planEndDate: row.planEndDate,
      status: row.status, remark: row.remark
    })
    editStatus.value = row.status || ''
  }
  formVisible.value = true
}

async function onSave() {
  const ok = await formRef.value.validate().catch(() => false)
  if (!ok) return
  saving.value = true
  try {
    const body = { ...form }
    if (canAmount.value) body.amount = Number(form.amount || 0)
    else delete body.amount
    if (!body.projectNo) delete body.projectNo
    if (form.id) await api.update(form.id, body)
    else await api.create(body)
    ElMessage.success('已保存')
    formVisible.value = false
    await Promise.all([load(), loadDash()])
  } catch (e) {
    /* 请求拦截器已提示 */
  } finally {
    saving.value = false
  }
}

async function onAccept(row) {
  if (!(await confirmAction(
    `确认将工程「${row.name}」标记为已验收？已验收为终态，之后不能再改状态或回退进度。`,
    '验收确认'))) return
  try {
    await api.accept(row.id)
    ElMessage.success('已标记为已验收')
    await Promise.all([load(), loadDash()])
  } catch (e) { /* 请求拦截器已提示 */ }
}

async function onDelete(row) {
  if (!(await confirmAction(
    `确定删除工程「${row.name}」？进度记录与施工资料会一并删除，且不可恢复。`, '删除确认'))) return
  try {
    await api.remove(row.id)
    ElMessage.success('已删除')
    await Promise.all([load(), loadDash()])
  } catch (e) { /* 请求拦截器已提示 */ }
}

// ---------------------------------------------------------------- 进度

const cur = ref(null)
const progressVisible = ref(false)
const progressForm = reactive({ reportDate: '', progress: 0, note: '', photoPaths: [] })
const photoSrc = reactive({})

function todayStr() {
  const d = new Date()
  const pad = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}

/** 上报 / 调整日期校验：不晚于今天、不早于开工日（与后端 validateReportDate 一致） */
function checkReportDate(date, row, label = '上报日期') {
  if (!date) {
    ElMessage.warning(`请选择${label}`)
    return false
  }
  if (date > todayStr()) {
    ElMessage.warning(`${label}不能晚于今天（${todayStr()}）`)
    return false
  }
  if (row?.startDate && date < row.startDate) {
    ElMessage.warning(`${label}不能早于开工日期（${row.startDate}）`)
    return false
  }
  return true
}

async function openProgress(row) {
  cur.value = row
  Object.assign(progressForm, {
    reportDate: todayStr(),
    progress: Number(row.progress || 0),
    note: '',
    photoPaths: []
  })
  progressVisible.value = true
}

async function onPhotoPick(e) {
  const files = Array.from(e.target.files || [])
  e.target.value = ''
  try {
    for (const f of files) {
      const ret = await api.uploadPhoto(cur.value.id, f)
      const path = ret.path
      progressForm.photoPaths.push(path)
      photoSrc[path] = await api.photoUrl(cur.value.id, path)
    }
  } catch (err) { /* 请求拦截器已提示 */ }
}

function removePhoto(i) {
  const p = progressForm.photoPaths[i]
  if (photoSrc[p]) URL.revokeObjectURL(photoSrc[p])
  delete photoSrc[p]
  progressForm.photoPaths.splice(i, 1)
}

async function onReport() {
  if (!checkReportDate(progressForm.reportDate, cur.value, '上报日期')) return
  saving.value = true
  try {
    const ret = await api.reportProgress(cur.value.id, {
      reportDate: progressForm.reportDate,
      progress: progressForm.progress,
      note: progressForm.note,
      photoPaths: progressForm.photoPaths
    })
    ElMessage.success(ret.message + (ret.archived ? `（已归档 v${ret.versionNo}）` : ''))
    progressVisible.value = false
    await Promise.all([load(), loadDash()])
  } catch (e) {
    /* 请求拦截器已提示 */
  } finally {
    saving.value = false
  }
}

const adjustVisible = ref(false)
const adjustForm = reactive({ progress: 0, reason: '', reportDate: '' })

/** 打开进度回退弹窗：列表终态行（已完工）与上报弹窗的「进度回退」共用 */
function openAdjust(row) {
  if (!row) return
  cur.value = row
  Object.assign(adjustForm, {
    progress: Number(row.progress || 0),
    reason: '',
    reportDate: todayStr()
  })
  adjustVisible.value = true
}

async function onAdjust() {
  if (!checkReportDate(adjustForm.reportDate, cur.value, '调整日期')) return
  if (!adjustForm.reason.trim()) return ElMessage.warning('请填写回退原因')
  saving.value = true
  try {
    const ret = await api.adjustProgress(cur.value.id, {
      progress: adjustForm.progress,
      reason: adjustForm.reason,
      reportDate: adjustForm.reportDate
    })
    ElMessage.success(ret.message)
    adjustVisible.value = false
    progressVisible.value = false
    await Promise.all([load(), loadDash()])
  } catch (e) {
    /* 请求拦截器已提示 */
  } finally {
    saving.value = false
  }
}

// ---------------------------------------------------------------- 进度历史

const historyVisible = ref(false)
const history = ref([])

async function openHistory(row) {
  cur.value = row
  try {
    history.value = await api.progressList(row.id)
    // 预先取照片 blob
    for (const h of history.value) {
      for (const p of h.photos || []) {
        if (!photoSrc[p]) {
          try {
            photoSrc[p] = await api.photoUrl(row.id, p)
          } catch (e) { /* 文件可能已被清理 */ }
        }
      }
    }
    historyVisible.value = true
  } catch (e) { /* 请求拦截器已提示 */ }
}

// ---------------------------------------------------------------- 施工资料

const docVisible = ref(false)
const docs = ref([])
const missingDocs = ref([])

/** 工程清单类别：与后端 PrjConstants.CAT_BOQ 一致，不参与「资料齐全」判定 */
const BOQ = 'BOQ'
const boqUploading = ref(false)
const docsOf = (cat) => docs.value.filter((d) => d.category === cat)
const isRequired = (cat) => (meta.requiredCategories || []).includes(cat)
/** 施工资料抽屉里不重复展示工程清单（它在「详情」里单独一档） */
const requiredDocCats = computed(() => (meta.docCategories || []).filter((c) => c.value !== BOQ))
const boqDocs = computed(() => docsOf(BOQ))

async function openDocs(row) {
  cur.value = row
  try {
    await refreshDocs()
    docVisible.value = true
  } catch (e) { /* 请求拦截器已提示 */ }
}

async function refreshDocs() {
  const [list, miss] = await Promise.all([api.docList(cur.value.id), api.missingDocs(cur.value.id)])
  docs.value = list || []
  missingDocs.value = miss.items || []
}

/** 工程清单支持一次选多个文件 */
async function onBoqPick(e) {
  const files = Array.from(e.target.files || [])
  e.target.value = ''
  if (!files.length) return
  boqUploading.value = true
  let ok = 0
  try {
    for (const f of files) {
      try {
        await api.uploadDoc(cur.value.id, { category: BOQ, file: f })
        ok += 1
      } catch (err) {
        ElMessage.error(`「${f.name}」上传失败`)
      }
    }
    if (ok) ElMessage.success(`已上传 ${ok} 份工程清单`)
    await refreshDocs()
  } finally {
    boqUploading.value = false
  }
}

async function onDocPick(e, category) {
  const file = (e.target.files || [])[0]
  e.target.value = ''
  if (!file) return
  try {
    await api.uploadDoc(cur.value.id, { category, file })
    ElMessage.success('已上传')
    await Promise.all([refreshDocs(), load(), loadDash()])
  } catch (err) { /* 请求拦截器已提示 */ }
}

async function onDeleteDoc(d) {
  if (!(await confirmAction(`确定删除「${d.fileName}」？`, '删除资料'))) return
  try {
    await api.removeDoc(cur.value.id, d.id)
    ElMessage.success('已删除')
    await Promise.all([refreshDocs(), load(), loadDash()])
  } catch (err) { /* 请求拦截器已提示 */ }
}

async function previewDoc(d) {
  const ext = (d.fileName || '').split('.').pop().toLowerCase()
  const isImg = ['png', 'jpg', 'jpeg', 'gif', 'webp', 'bmp'].includes(ext)
  if (!isImg && !['pdf', 'doc', 'docx', 'xls', 'xlsx', 'ppt', 'pptx', 'wps', 'et', 'dps'].includes(ext)) {
    ElMessage.warning('该格式暂不支持在线预览，请下载查看')
    return
  }
  try {
    previewTitle.value = d.fileName
    previewKind.value = isImg ? 'image' : 'pdf'
    previewUrl.value = await api.docBlobUrl(cur.value.id, d.id, true)
    previewVisible.value = true
  } catch (err) { /* 请求拦截器已提示 */ }
}

async function downloadDoc(d) {
  try {
    const url = await api.docBlobUrl(cur.value.id, d.id, false)
    const a = document.createElement('a')
    a.href = url
    a.download = d.fileName
    a.click()
    setTimeout(() => URL.revokeObjectURL(url), 3000)
  } catch (err) { /* 请求拦截器已提示 */ }
}

// ---------------------------------------------------------------- 详情 / 预览

const detailVisible = ref(false)
async function openDetail(row) {
  cur.value = row
  // 详情里带「工程清单」区块，先取一次资料列表
  await refreshDocs().catch(() => {})
  detailVisible.value = true
}

const previewVisible = ref(false)
const previewUrl = ref('')
const previewTitle = ref('')
const previewKind = ref('pdf')

async function openPhotoPreview(path) {
  previewTitle.value = '现场照片'
  previewKind.value = 'image'
  previewUrl.value = photoSrc[path] || await api.photoUrl(cur.value.id, path)
  previewVisible.value = true
}

function closePreview() {
  if (previewUrl.value && previewUrl.value.startsWith('blob:') && previewKind.value === 'pdf') {
    URL.revokeObjectURL(previewUrl.value)
  }
  previewUrl.value = ''
}

onMounted(async () => {
  await loadMeta()
  await loadDash()
  await load()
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
.stat-extra { margin-left: 8px; font-size: 12px; font-weight: 400; color: #67c23a; }
.stat-foot { margin-top: 2px; font-size: 12px; color: #909399; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }

/* 状态分布：点一下按该状态筛选 */
.status-strip { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; margin: -2px 0 12px; }
.strip-label { font-size: 12px; color: #909399; }
.chip {
  display: inline-flex; align-items: center; gap: 5px; height: 24px; padding: 0 10px;
  font-size: 12px; line-height: 22px; color: #606266; background: #fff;
  border: 1px solid #e4e7ed; border-radius: 12px; cursor: pointer; transition: all .15s;
}
.chip .dot { width: 6px; height: 6px; border-radius: 50%; background: #c0c4cc; }
.chip b { font-weight: 600; color: #303133; }
.chip:hover { border-color: #a0cfff; color: #409eff; }
.chip.on { border-color: #409eff; background: #ecf5ff; color: #409eff; }
.chip.on b { color: #409eff; }
.chip-planning .dot { background: #909399; }
.chip-bidding .dot { background: #e6a23c; }
.chip-preparing .dot { background: #d48806; }
.chip-doing .dot { background: #409eff; }
.chip-done .dot { background: #67c23a; }
.chip-accepted .dot { background: #1a7f37; }
.chip-clear { color: #909399; border-style: dashed; }

.filter-bar { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; margin-bottom: 10px; }
.tbl { font-size: 13px; }
/* 操作列 5 个链接按钮，收紧字距与间距，避免折成两行 */
.tbl :deep(.el-table__cell .cell .el-button) { font-size: 12px; padding: 0; }
.tbl :deep(.el-table__cell .cell .el-button + .el-button) { margin-left: 8px; }
.nm { font-weight: 500; }
.ct { font-size: 12px; color: #909399; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.range { font-size: 12px; white-space: nowrap; }
.sub-line { font-size: 12px; color: #909399; line-height: 1.4; }
.sub-line.red { color: #f56c6c; }
.sub-line.orange { color: #e6a23c; }
.sub-line.green { color: #67c23a; }
:deep(.row-overdue) { background: #fef0f0; }
:deep(.row-done) { color: #909399; }
.pager { display: flex; justify-content: flex-end; margin-top: 10px; }

.form { margin-top: 4px; }
.grid2 { display: grid; grid-template-columns: 1fr 1fr; gap: 0 16px; }
.grid3 { display: grid; grid-template-columns: 1fr 1fr 1fr; gap: 0 12px; }
.tip-line { margin: -4px 0 4px 96px; font-size: 12px; color: #909399; line-height: 1.5; }

.dlg-head { margin-bottom: 10px; }
.dlg-title { font-weight: 600; }
.dlg-sub { display: block; margin-top: 2px; font-size: 12px; color: #909399; }

.photo-box { display: flex; flex-wrap: wrap; gap: 8px; }
.photo-item { position: relative; width: 72px; height: 72px; border-radius: 4px; overflow: hidden; border: 1px solid #ebeef5; }
.photo-item img { width: 100%; height: 100%; object-fit: cover; }
.photo-del {
  position: absolute; top: 0; right: 0; width: 16px; height: 16px; line-height: 14px;
  text-align: center; color: #fff; background: rgba(0, 0, 0, .5); cursor: pointer; font-size: 13px;
}
.photo-add {
  display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 2px;
  width: 72px; height: 72px; border: 1px dashed #dcdfe6; border-radius: 4px;
  color: #909399; font-size: 12px; cursor: pointer;
}
.photo-add:hover { border-color: #409eff; color: #409eff; }

.rel-head { margin-bottom: 10px; }
.rel-title { font-weight: 600; }
.rel-sub { display: block; margin-top: 2px; font-size: 12px; color: #909399; }

.history { padding-left: 4px; margin-top: 12px; }
.his-line { display: flex; align-items: center; gap: 8px; font-size: 13px; }
.his-by { font-size: 12px; color: #909399; }
.his-note { margin-top: 2px; font-size: 12px; color: #606266; }
.his-note.warn { color: #e6a23c; }
.his-photos { display: flex; gap: 6px; margin-top: 6px; flex-wrap: wrap; }
.his-photos img { width: 56px; height: 56px; object-fit: cover; border-radius: 4px; cursor: pointer; border: 1px solid #ebeef5; }

.doc-groups { margin-top: 12px; }
.doc-group { margin-bottom: 14px; }
.doc-cat { display: flex; align-items: center; gap: 8px; padding-bottom: 4px; border-bottom: 1px solid #f0f2f5; }
.doc-cat-name { font-weight: 600; font-size: 13px; }
.doc-count { font-size: 12px; color: #909399; }
.doc-upload { margin-left: auto; display: inline-flex; align-items: center; gap: 2px; font-size: 12px; color: #409eff; cursor: pointer; }
.doc-empty { padding: 6px 0; font-size: 12px; color: #c0c4cc; }
.doc-row { display: flex; align-items: center; gap: 8px; padding: 5px 0; font-size: 12px; }
.doc-name { flex: 1; min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.doc-size { color: #909399; width: 64px; text-align: right; }
.doc-time { color: #909399; width: 78px; text-align: right; }
.doc-hint { margin-top: 4px; font-size: 12px; color: #c0c4cc; }

/* 工程清单（详情抽屉内） */
.boq-sec { margin-top: 14px; padding-top: 10px; border-top: 1px solid #ebeef5; }
.boq-head { display: flex; align-items: center; gap: 8px; }
.boq-title { font-size: 14px; font-weight: 600; }
.boq-tag {
  padding: 0 6px; font-size: 11px; line-height: 18px; color: #909399;
  background: #f4f4f5; border-radius: 3px;
}
.boq-count { font-size: 12px; color: #909399; }
.boq-upload {
  margin-left: auto; display: inline-flex; align-items: center; gap: 3px;
  padding: 2px 10px; font-size: 12px; color: #409eff; cursor: pointer;
  border: 1px solid #b3d8ff; border-radius: 4px; background: #ecf5ff;
}
.boq-upload:hover { background: #409eff; border-color: #409eff; color: #fff; }
.boq-upload.busy { opacity: .7; cursor: not-allowed; }
.boq-tip { margin: 4px 0 6px; font-size: 12px; color: #909399; }

.detail :deep(.el-descriptions__label) { width: 96px; }
.miss-list { margin-left: 6px; font-size: 12px; color: #e6a23c; }

.preview-frame { width: 100%; height: 62vh; border: 0; }
.preview-img { text-align: center; }
.preview-img img { max-width: 100%; max-height: 62vh; }
.preview-empty { padding: 40px 0; text-align: center; color: #909399; }
</style>
