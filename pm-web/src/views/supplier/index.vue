<template>
  <div class="page">
    <div class="page-head">
      <div class="head-left">
        <h2>供应商管理</h2>
        <span class="sub">一商一码，合同与出入库单统一引用本主档</span>
      </div>
    </div>

    <div class="filter-bar">
      <el-input v-model="query.keyword" placeholder="编码 / 名称 / 联系人" clearable style="width: 200px"
                @keyup.enter="search" @clear="search" />
      <el-select v-model="query.supplierType" placeholder="全部类型" clearable style="width: 120px" @change="search">
        <el-option v-for="(label, code) in types" :key="code" :label="label" :value="code" />
      </el-select>
      <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 120px" @change="search">
        <el-option v-for="(label, code) in statuses" :key="code" :label="label" :value="code" />
      </el-select>
      <el-select v-model="query.level" placeholder="全部等级" clearable style="width: 110px" @change="search">
        <el-option v-for="g in ['A', 'B', 'C', 'D']" :key="g" :label="g + ' 级'" :value="g" />
      </el-select>
      <el-select v-model="query.active" placeholder="全部" clearable style="width: 110px" @change="search">
        <el-option label="仅启用" :value="1" />
        <el-option label="仅停用" :value="0" />
      </el-select>
      <el-button :icon="Search" @click="search">查询</el-button>
      <div class="grow"></div>
      <el-button v-if="canWrite" type="primary" :icon="Plus" @click="openCreate">新增供应商</el-button>
    </div>

    <el-table :data="rows" v-loading="loading" size="small" border class="tbl" empty-text="暂无供应商">
      <el-table-column prop="code" label="编码" width="110" />
      <el-table-column label="供应商" min-width="200">
        <template #default="{ row }">
          <el-button link type="primary" class="nm" @click="showDetail(row)">{{ row.name }}</el-button>
          <div class="ct">{{ row.shortName || row.creditCode || '—' }}</div>
        </template>
      </el-table-column>
      <el-table-column prop="supplierTypeLabel" label="类型" width="90" align="center" />
      <el-table-column label="准入状态" width="100" align="center">
        <template #default="{ row }">
          <el-tag size="small" :type="statusTag(row.status)">{{ row.statusLabel }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="等级" width="64" align="center">
        <template #default="{ row }">{{ row.level || '—' }}</template>
      </el-table-column>
      <el-table-column label="联系人" width="130">
        <template #default="{ row }">
          <div>{{ row.contact || '—' }}</div>
          <div class="ct">{{ row.phone || '' }}</div>
        </template>
      </el-table-column>
      <el-table-column label="资质到期" width="90" align="center">
        <template #default="{ row }">
          <el-tag v-if="row.expiringQualCount > 0" size="small" type="warning">{{ row.expiringQualCount }} 项</el-tag>
          <span v-else>—</span>
        </template>
      </el-table-column>
      <el-table-column label="合作起始" width="110" align="center">
        <template #default="{ row }">{{ row.cooperateStart || '—' }}</template>
      </el-table-column>
      <el-table-column label="操作" width="196" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click="showDetail(row)">详情</el-button>
          <el-button v-if="canAudit" link type="warning" @click="openStatus(row)">状态</el-button>
          <el-button v-if="canWrite" link type="primary" @click="openEdit(row)">编辑</el-button>
          <el-button v-if="canDelete" link type="danger" @click="remove(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <div class="pager">
      <el-pagination :current-page="query.page" :page-size="query.size" :total="Number(total) || 0"
                     :page-sizes="[20, 50, 100]" layout="total, sizes, prev, pager, next, jumper"
                     @update:current-page="onPageChange" @update:page-size="onSizeChange" />
    </div>

    <!-- 详情抽屉：基本信息 / 资质证照 / 联系人 -->
    <el-drawer v-model="detailVisible" :title="`供应商详情 - ${current.name || ''}`" size="780px">
      <template v-if="current.id">
        <el-tabs v-model="detailTab">
          <el-tab-pane label="基本信息" name="base">
            <div v-if="canAudit" class="tab-bar">
              <span class="hint">准入状态只能在此流转，每次变更都会记下原因与操作人。</span>
              <el-button type="warning" size="small" @click="openStatus(current)">变更准入状态</el-button>
            </div>
            <el-descriptions :column="2" border size="small">
              <el-descriptions-item label="编码">{{ current.code }}</el-descriptions-item>
              <el-descriptions-item label="准入状态">
                <el-tag size="small" :type="statusTag(current.status)">{{ current.statusLabel }}</el-tag>
              </el-descriptions-item>
              <el-descriptions-item label="名称" :span="2">{{ current.name }}</el-descriptions-item>
              <el-descriptions-item label="简称">{{ current.shortName || '—' }}</el-descriptions-item>
              <el-descriptions-item label="信用代码">{{ current.creditCode || '—' }}</el-descriptions-item>
              <el-descriptions-item label="类型">{{ current.supplierTypeLabel }}</el-descriptions-item>
              <el-descriptions-item label="等级">{{ current.level || '—' }}</el-descriptions-item>
              <el-descriptions-item label="联系人">{{ current.contact || '—' }}</el-descriptions-item>
              <el-descriptions-item label="电话">{{ current.phone || '—' }}</el-descriptions-item>
              <el-descriptions-item label="邮箱">{{ current.email || '—' }}</el-descriptions-item>
              <el-descriptions-item label="准入日期">{{ current.enterDate || '—' }}</el-descriptions-item>
              <el-descriptions-item label="税号">{{ current.taxNo || '—' }}</el-descriptions-item>
              <el-descriptions-item label="开户行">{{ current.bankName || '—' }}</el-descriptions-item>
              <el-descriptions-item label="银行账号">{{ current.bankAccount || '—' }}</el-descriptions-item>
              <el-descriptions-item label="地址" :span="2">{{ current.address || '—' }}</el-descriptions-item>
              <el-descriptions-item label="备注" :span="2">{{ current.remark || '—' }}</el-descriptions-item>
            </el-descriptions>
          </el-tab-pane>

          <el-tab-pane :label="`资质证照 (${quals.length})`" name="qual">
            <div class="tab-bar">
              <span class="hint">到期前 30 天标黄，已过期标红。过期只提醒，不会自动改准入状态。</span>
              <el-button v-if="canWrite" type="primary" size="small" :icon="Plus" @click="openQualCreate">
                新增证照
              </el-button>
            </div>
            <el-table :data="quals" v-loading="qualLoading" size="small" border empty-text="暂无资质证照">
              <el-table-column label="类型" width="104">
                <template #default="{ row }">{{ row.qualTypeLabel }}</template>
              </el-table-column>
              <el-table-column label="证照" min-width="150">
                <template #default="{ row }">
                  <div>{{ row.qualName }}</div>
                  <div class="ct">{{ row.qualNo || '无编号' }}</div>
                </template>
              </el-table-column>
              <el-table-column label="发证日" width="104" align="center">
                <template #default="{ row }">{{ row.issueDate || '—' }}</template>
              </el-table-column>
              <el-table-column label="到期日" width="104" align="center">
                <template #default="{ row }">{{ row.expireDate || '长期' }}</template>
              </el-table-column>
              <el-table-column label="状态" width="96" align="center">
                <template #default="{ row }">
                  <el-tag size="small" :type="expireTag(row.expireState)">{{ row.expireStateLabel }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="扫描件" width="120" align="center">
                <template #default="{ row }">
                  <template v-if="row.hasFile">
                    <el-button link type="primary" @click="previewQual(row)">预览</el-button>
                    <el-button link type="primary" @click="downloadQual(row)">下载</el-button>
                  </template>
                  <span v-else class="ct">未上传</span>
                </template>
              </el-table-column>
              <el-table-column label="操作" width="130" align="center">
                <template #default="{ row }">
                  <el-button v-if="canWrite" link type="primary" @click="openQualEdit(row)">编辑</el-button>
                  <el-button v-if="canDelete" link type="danger" @click="removeQual(row)">删除</el-button>
                </template>
              </el-table-column>
            </el-table>
          </el-tab-pane>

          <el-tab-pane :label="`联系人 (${contacts.length})`" name="contact">
            <div class="tab-bar">
              <span class="hint">主联系人只有一个，列表里的「联系人 / 电话」就是主联系人的快照。</span>
              <el-button v-if="canWrite" type="primary" size="small" :icon="Plus" @click="openContactCreate">
                新增联系人
              </el-button>
            </div>
            <el-table :data="contacts" v-loading="contactLoading" size="small" border empty-text="暂无联系人">
              <el-table-column label="姓名" width="130">
                <template #default="{ row }">
                  {{ row.name }}
                  <el-tag v-if="row.isPrimary === 1" size="small" type="success" class="tag-mini">主</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="职务" width="120">
                <template #default="{ row }">{{ row.position || '—' }}</template>
              </el-table-column>
              <el-table-column label="电话" width="130">
                <template #default="{ row }">{{ row.phone || '—' }}</template>
              </el-table-column>
              <el-table-column label="邮箱" min-width="150">
                <template #default="{ row }">{{ row.email || '—' }}</template>
              </el-table-column>
              <el-table-column label="操作" width="180" align="center">
                <template #default="{ row }">
                  <el-button v-if="canWrite && row.isPrimary !== 1" link type="primary"
                             @click="setPrimary(row)">设为主</el-button>
                  <el-button v-if="canWrite" link type="primary" @click="openContactEdit(row)">编辑</el-button>
                  <el-button v-if="canDelete" link type="danger" @click="removeContact(row)">删除</el-button>
                </template>
              </el-table-column>
            </el-table>
          </el-tab-pane>
          <el-tab-pane :label="`状态流转 (${logs.length})`" name="log">
            <div class="tab-bar">
              <span class="hint">只增不改。谁在什么时候、因为什么改了准入状态，都在这儿。</span>
            </div>
            <el-timeline v-if="logs.length" class="log-line">
              <el-timeline-item v-for="l in logs" :key="l.id" :timestamp="fmtTime(l.createdAt)"
                                placement="top" :type="statusTag(l.toStatus)">
                <div class="log-head">
                  <el-tag size="small" :type="statusTag(l.fromStatus)">{{ l.fromStatusLabel }}</el-tag>
                  <span class="arrow">→</span>
                  <el-tag size="small" :type="statusTag(l.toStatus)">{{ l.toStatusLabel }}</el-tag>
                  <span class="ct ml8">操作人：{{ l.operatorName || '—' }}</span>
                </div>
                <div class="log-reason">{{ l.reason || '未填写原因' }}</div>
              </el-timeline-item>
            </el-timeline>
            <el-empty v-else description="暂无流转记录" />
          </el-tab-pane>
          <el-tab-pane :label="`履约评价 (${evals.length})`" name="eval">
            <div class="tab-bar">
              <span class="hint">加权口径：质量 40% / 交付 30% / 服务 20% / 价格 10%；≥90 A、≥80 B、≥70 C、其余 D。等级回写主档。</span>
              <el-button v-if="canWrite" type="primary" size="small" :icon="Plus" @click="openEvalCreate">
                录入评价
              </el-button>
            </div>
            <el-table :data="evals" v-loading="evalLoading" size="small" border empty-text="暂无评价">
              <el-table-column prop="period" label="周期" width="88" />
              <el-table-column label="质量" width="66" align="center">
                <template #default="{ row }">{{ fmtScore(row.scoreQuality) }}</template>
              </el-table-column>
              <el-table-column label="交付" width="66" align="center">
                <template #default="{ row }">{{ fmtScore(row.scoreDelivery) }}</template>
              </el-table-column>
              <el-table-column label="服务" width="66" align="center">
                <template #default="{ row }">{{ fmtScore(row.scoreService) }}</template>
              </el-table-column>
              <el-table-column label="价格" width="66" align="center">
                <template #default="{ row }">{{ fmtScore(row.scorePrice) }}</template>
              </el-table-column>
              <el-table-column label="总分" width="70" align="center">
                <template #default="{ row }"><b>{{ fmtScore(row.totalScore) }}</b></template>
              </el-table-column>
              <el-table-column label="等级" width="66" align="center">
                <template #default="{ row }">
                  <el-tag size="small" :type="gradeTag(row.grade)">{{ row.grade || '—' }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="评价日" width="100" align="center">
                <template #default="{ row }">{{ row.evalDate || '—' }}</template>
              </el-table-column>
              <el-table-column label="评价人" width="100">
                <template #default="{ row }">{{ row.evaluatorName || '—' }}</template>
              </el-table-column>
              <el-table-column label="备注" min-width="110" show-overflow-tooltip>
                <template #default="{ row }">{{ row.remark || '—' }}</template>
              </el-table-column>
              <el-table-column label="操作" width="72" align="center">
                <template #default="{ row }">
                  <el-button v-if="canDelete" link type="danger" @click="removeEval(row)">删除</el-button>
                </template>
              </el-table-column>
            </el-table>
          </el-tab-pane>
        </el-tabs>
      </template>
      <el-empty v-else description="暂未选择供应商" />
    </el-drawer>

    <!-- 准入状态流转 -->
    <el-dialog v-model="statusVisible" title="变更准入状态" width="520px" destroy-on-close>
      <div class="status-head">
        <span class="ct">当前</span>
        <el-tag size="small" :type="statusTag(statusTarget.status)">{{ statusTarget.statusLabel }}</el-tag>
        <span class="ct" style="margin-left: 12px">{{ statusTarget.name }}</span>
      </div>
      <el-form :model="statusForm" label-width="88px">
        <el-form-item label="变更为" required>
          <el-select v-model="statusForm.toStatus" placeholder="请选择目标状态" style="width: 100%">
            <el-option v-for="s in nextStatuses" :key="s" :label="statuses[s]" :value="s" />
          </el-select>
        </el-form-item>
        <el-form-item label="变更原因" required>
          <el-input v-model="statusForm.reason" type="textarea" :rows="3" maxlength="500"
                    show-word-limit :placeholder="reasonHint" />
        </el-form-item>
      </el-form>
      <div class="status-tip">
        <div v-if="statusTarget.status === 'PENDING' && statusForm.toStatus === 'QUALIFIED'">
          准入前需有<b>未过期</b>的营业执照，否则后端会直接拒绝（12005）。
        </div>
        <div v-if="statusTarget.status === 'BLACKLIST' && statusForm.toStatus === 'SUSPENDED'">
          解除黑名单属于管理动作，提交时会要求输入<b>全局管理密码</b>。
        </div>
        <div v-if="statusTarget.status === 'QUALIFIED'">
          暂停或拉黑不影响已签合同的履约，只影响新合同引用。
        </div>
      </div>
      <template #footer>
        <el-button @click="statusVisible = false">取消</el-button>
        <el-button type="primary" :loading="statusSaving" :disabled="!statusForm.toStatus" @click="submitStatus">
          确认变更
        </el-button>
      </template>
    </el-dialog>

    <!-- 履约评价 -->
    <el-dialog v-model="evalVisible" title="录入履约评价" width="560px" destroy-on-close>
      <el-form :model="evalForm" label-width="96px">
        <el-form-item label="评价周期" required>
          <el-input v-model="evalForm.period" placeholder="2026 或 2026-H1" maxlength="7" style="width: 180px" />
          <span class="ct ml8">年度填 2026，半年度填 2026-H1</span>
        </el-form-item>
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="质量 40%" required>
              <el-input-number v-model="evalForm.scoreQuality" :min="0" :max="100" :precision="1"
                               :step="1" controls-position="right" style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="交付 30%" required>
              <el-input-number v-model="evalForm.scoreDelivery" :min="0" :max="100" :precision="1"
                               :step="1" controls-position="right" style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="服务 20%" required>
              <el-input-number v-model="evalForm.scoreService" :min="0" :max="100" :precision="1"
                               :step="1" controls-position="right" style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="价格 10%" required>
              <el-input-number v-model="evalForm.scorePrice" :min="0" :max="100" :precision="1"
                               :step="1" controls-position="right" style="width: 100%" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="评价日期">
          <el-date-picker v-model="evalForm.evalDate" type="date" value-format="YYYY-MM-DD"
                          style="width: 100%" placeholder="留空取当天" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="evalForm.remark" type="textarea" :rows="2" maxlength="500" />
        </el-form-item>
      </el-form>
      <div class="status-tip">
        <span v-if="evalPreview">
          试算：总分 <b>{{ evalPreview.total }}</b>，等级 <b>{{ evalPreview.grade }}</b>（以保存后后端计算为准）
        </span>
        <span v-else>四项评分填完后显示试算结果。</span>
      </div>
      <template #footer>
        <el-button @click="evalVisible = false">取消</el-button>
        <el-button type="primary" :loading="evalSaving" @click="saveEval">保存</el-button>
      </template>
    </el-dialog>

    <!-- 主档表单 -->
    <el-dialog v-model="formVisible" :title="editId ? '编辑供应商' : '新增供应商'" width="720px" destroy-on-close>
      <el-form :model="form" label-width="104px" size="default">
        <el-row :gutter="16">
          <el-col :span="12">
            <el-form-item label="供应商名称" required>
              <el-input v-model="form.name" placeholder="营业执照上的全称" maxlength="128" @blur="checkName" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="简称">
              <el-input v-model="form.shortName" maxlength="64" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="信用代码">
              <el-input v-model="form.creditCode" placeholder="统一社会信用代码，非空时唯一" maxlength="32" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="供应商类型">
              <el-select v-model="form.supplierType" style="width: 100%">
                <el-option v-for="(label, code) in types" :key="code" :label="label" :value="code" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="联系人">
              <el-input v-model="form.contact" maxlength="64" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="联系电话">
              <el-input v-model="form.phone" maxlength="32" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="邮箱">
              <el-input v-model="form.email" maxlength="128" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="税号">
              <el-input v-model="form.taxNo" maxlength="64" />
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item label="地址">
              <el-input v-model="form.address" maxlength="200" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="开户行">
              <el-input v-model="form.bankName" maxlength="128" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="银行账号">
              <el-input v-model="form.bankAccount" maxlength="64" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="合作起始">
              <el-date-picker v-model="form.cooperateStart" type="date" value-format="YYYY-MM-DD"
                              style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="启用">
              <el-switch v-model="form.active" :active-value="1" :inactive-value="0" />
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item label="备注">
              <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="500" />
            </el-form-item>
          </el-col>
        </el-row>
        <div class="tip">新建后准入状态为「待准入」，需在详情里审批准入后才能被合同引用。</div>
      </el-form>
      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>

    <!-- 资质证照表单 -->
    <el-dialog v-model="qualVisible" :title="qualEditId ? '编辑证照' : '新增证照'" width="560px" destroy-on-close>
      <el-form :model="qualForm" label-width="96px">
        <el-form-item label="资质类型" required>
          <el-select v-model="qualForm.qualType" style="width: 100%">
            <el-option v-for="(label, code) in qualTypes" :key="code" :label="label" :value="code" />
          </el-select>
        </el-form-item>
        <el-form-item label="证照名称" required>
          <el-input v-model="qualForm.qualName" maxlength="128" placeholder="如：建筑业企业资质证书" />
        </el-form-item>
        <el-form-item label="证书编号">
          <el-input v-model="qualForm.qualNo" maxlength="64" placeholder="同类型下唯一" />
        </el-form-item>
        <el-form-item label="发证日">
          <el-date-picker v-model="qualForm.issueDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
        </el-form-item>
        <el-form-item label="到期日">
          <el-date-picker v-model="qualForm.expireDate" type="date" value-format="YYYY-MM-DD"
                          style="width: 100%" placeholder="留空表示长期有效" />
        </el-form-item>
        <el-form-item label="扫描件">
          <el-upload :auto-upload="false" v-model:file-list="qualFileList"
                     :on-change="onQualFileChange" :on-remove="onQualFileRemove"
                     accept=".jpg,.jpeg,.png,.gif,.webp,.bmp,.pdf,.doc,.docx,.xls,.xlsx">
            <el-button :icon="Upload">{{ qualEditId && qualFileName ? '替换扫描件' : '选择扫描件' }}</el-button>
          </el-upload>
          <div v-if="qualEditId && qualFileName && !qualFile" class="ct">当前：{{ qualFileName }}</div>
          <div v-else-if="!qualEditId" class="ct">保存后自动上传，也可稍后再补</div>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="qualForm.remark" type="textarea" :rows="2" maxlength="500" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="qualVisible = false">取消</el-button>
        <el-button type="primary" :loading="qualSaving" @click="saveQual">保存</el-button>
      </template>
    </el-dialog>

    <!-- 联系人表单 -->
    <el-dialog v-model="contactVisible" :title="contactEditId ? '编辑联系人' : '新增联系人'" width="520px"
               destroy-on-close>
      <el-form :model="contactForm" label-width="88px">
        <el-form-item label="姓名" required>
          <el-input v-model="contactForm.name" maxlength="64" />
        </el-form-item>
        <el-form-item label="职务">
          <el-input v-model="contactForm.position" maxlength="64" />
        </el-form-item>
        <el-form-item label="电话">
          <el-input v-model="contactForm.phone" maxlength="32" />
        </el-form-item>
        <el-form-item label="邮箱">
          <el-input v-model="contactForm.email" maxlength="128" />
        </el-form-item>
        <el-form-item label="主联系人">
          <el-switch v-model="contactForm.isPrimary" :active-value="1" :inactive-value="0" />
          <span class="ct ml8">设为是会自动取消原主联系人</span>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="contactForm.remark" type="textarea" :rows="2" maxlength="500" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="contactVisible = false">取消</el-button>
        <el-button type="primary" :loading="contactSaving" @click="saveContact">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Search, Upload } from '@element-plus/icons-vue'
import {
  contactCreate, contactDelete, contactList, contactSetPrimary, contactUpdate,
  evalCreate, evalDelete, evalList,
  qualBlobUrl, qualCreate, qualDelete, qualDownload, qualList, qualUpdate, qualUpload,
  supplierChangeStatus, supplierCheck, supplierCreate, supplierDelete, supplierGet, supplierPage,
  supplierStatusLogs, supplierUpdate
} from '@/api/supplier'
import { useUserStore } from '@/store/user'

const userStore = useUserStore()
const canWrite = computed(() => userStore.hasPerm('supplier', 'write'))
const canDelete = computed(() => userStore.hasPerm('supplier', 'delete'))
// 准入审批只给管理员：能录供应商不等于能批自己录的
const canAudit = computed(() => userStore.hasPerm('supplier', 'audit'))

// 字典与后端 SupConstants 保持一致；后续可切 dictStore
const types = {
  SERVICE: '服务类', ENGINEERING: '工程类', MATERIAL: '物资类', LEASE: '租赁类', OTHER: '其他'
}
const statuses = {
  PENDING: '待准入', QUALIFIED: '合格', SUSPENDED: '暂停', BLACKLIST: '黑名单'
}
const qualTypes = {
  BUSINESS_LICENSE: '营业执照', QUAL_CERT: '资质证书', SAFETY_CERT: '安全生产许可证',
  ISO: '体系认证', OTHER: '其他'
}

const loading = ref(false)
const rows = ref([])
const total = ref(0)
const query = reactive({ page: 1, size: 20, keyword: '', supplierType: null, status: null, level: null, active: null })

const detailVisible = ref(false)
const detailTab = ref('base')
const current = ref({})

function statusTag(s) {
  return { QUALIFIED: 'success', PENDING: 'info', SUSPENDED: 'warning', BLACKLIST: 'danger' }[s] || 'info'
}

function expireTag(s) {
  return { OK: 'success', WARN: 'warning', EXPIRED: 'danger', LONG_TERM: 'info' }[s] || 'info'
}

async function load() {
  loading.value = true
  try {
    const res = await supplierPage(query)
    rows.value = res.list || []
    total.value = Number(res.total || 0)
  } finally {
    loading.value = false
  }
}

function search() { query.page = 1; load() }
function onPageChange(p) { query.page = p; load() }
function onSizeChange(s) { query.size = s; query.page = 1; load() }

async function showDetail(row) {
  detailVisible.value = true
  detailTab.value = 'base'
  current.value = await supplierGet(row.id)
  loadQuals()
  loadContacts()
  loadEvals()
  loadLogs()
}

// ---------------------------------------------------------------- 履约评价

const evalLoading = ref(false)
const evals = ref([])
const evalVisible = ref(false)
const evalSaving = ref(false)
const evalForm = reactive({})

function gradeTag(g) {
  return { A: 'success', B: 'primary', C: 'warning', D: 'danger' }[g] || 'info'
}

function fmtScore(v) {
  return v == null ? '—' : Number(v).toFixed(1)
}

// 只用于弹窗里给个即时反馈，落库值一律以后端计算为准
const evalPreview = computed(() => {
  const arr = [evalForm.scoreQuality, evalForm.scoreDelivery, evalForm.scoreService, evalForm.scorePrice]
  if (arr.some((x) => x === null || x === undefined || x === '')) return null
  const total = arr[0] * 0.4 + arr[1] * 0.3 + arr[2] * 0.2 + arr[3] * 0.1
  const t = Math.round(total * 100) / 100
  const grade = t >= 90 ? 'A' : t >= 80 ? 'B' : t >= 70 ? 'C' : 'D'
  return { total: t.toFixed(2), grade }
})

async function loadEvals() {
  if (!current.value.id) return
  evalLoading.value = true
  try {
    evals.value = (await evalList(current.value.id)) || []
  } finally {
    evalLoading.value = false
  }
}

function openEvalCreate() {
  Object.assign(evalForm, {
    period: String(new Date().getFullYear()),
    scoreQuality: null, scoreDelivery: null, scoreService: null, scorePrice: null,
    evalDate: null, remark: ''
  })
  evalVisible.value = true
}

async function saveEval() {
  const p = (evalForm.period || '').trim()
  if (!/^\d{4}(-H[12])?$/.test(p)) {
    ElMessage.warning('评价周期格式应为 2026 或 2026-H1 / 2026-H2')
    return
  }
  if ([evalForm.scoreQuality, evalForm.scoreDelivery, evalForm.scoreService, evalForm.scorePrice]
    .some((x) => x === null || x === undefined)) {
    ElMessage.warning('四项评分都要填')
    return
  }
  evalSaving.value = true
  try {
    await evalCreate({ ...evalForm, period: p, supplierId: current.value.id })
    ElMessage.success('评价已保存，主档等级已回写')
    evalVisible.value = false
    await loadEvals()
    // level 变了，主档与列表都要刷新
    current.value = await supplierGet(current.value.id)
    load()
  } finally {
    evalSaving.value = false
  }
}

async function removeEval(row) {
  await ElMessageBox.confirm(`确定删除 ${row.period} 的评价吗？删除后主档等级会按剩余最新一期重算。`, '删除确认',
    { type: 'warning' })
  await evalDelete(row.id)
  ElMessage.success('已删除')
  await loadEvals()
  current.value = await supplierGet(current.value.id)
  load()
}

// ---------------------------------------------------------------- 状态流转

// 与后端 SupConstants.TRANSITIONS 保持一致。前端只是不给用户点错，
// 真正的白名单校验在后端，两边不同步时以后端为准。
const transitions = {
  PENDING: ['QUALIFIED'],
  QUALIFIED: ['SUSPENDED', 'BLACKLIST'],
  SUSPENDED: ['QUALIFIED', 'BLACKLIST'],
  BLACKLIST: ['SUSPENDED']
}

const statusVisible = ref(false)
const statusSaving = ref(false)
const statusTarget = ref({})
const statusForm = reactive({ toStatus: null, reason: '' })
const nextStatuses = computed(() => transitions[statusTarget.value.status] || [])

const reasonHint = computed(() => ({
  QUALIFIED: '例：营业执照、资质证书审核通过，准予准入',
  SUSPENDED: '例：连续两次交付逾期，暂停新合同，待整改复查',
  BLACKLIST: '例：提供虚假资质材料，列入黑名单'
}[statusForm.toStatus] || '请填写本次状态变更的依据'))

async function openStatus(row) {
  statusTarget.value = row
  statusForm.toStatus = null
  statusForm.reason = ''
  // 详情抽屉里点进来的只有 id，补齐展示需要的字段
  if (!row.status && row.id) {
    statusTarget.value = await supplierGet(row.id)
  }
  statusVisible.value = true
}

async function submitStatus() {
  if (!statusForm.toStatus) return
  if (!statusForm.reason || !statusForm.reason.trim()) {
    ElMessage.warning('请填写变更原因')
    return
  }
  statusSaving.value = true
  try {
    await supplierChangeStatus(statusTarget.value.id, {
      toStatus: statusForm.toStatus,
      reason: statusForm.reason.trim()
    })
    ElMessage.success(`已变更为「${statuses[statusForm.toStatus]}」`)
    statusVisible.value = false
    if (current.value.id === statusTarget.value.id) {
      current.value = await supplierGet(current.value.id)
      loadLogs()
    }
    load()
  } finally {
    statusSaving.value = false
  }
}

const logs = ref([])

async function loadLogs() {
  if (!current.value.id) return
  logs.value = (await supplierStatusLogs(current.value.id)) || []
}

function fmtTime(v) {
  if (!v) return ''
  return String(v).replace('T', ' ').slice(0, 16)
}

// ---------------------------------------------------------------- 资质证照

const qualLoading = ref(false)
const quals = ref([])

async function loadQuals() {
  if (!current.value.id) return
  qualLoading.value = true
  try {
    quals.value = (await qualList(current.value.id)) || []
  } finally {
    qualLoading.value = false
  }
}

const qualVisible = ref(false)
const qualSaving = ref(false)
const qualEditId = ref(null)
const qualFileName = ref('')
const qualFile = ref(null)
const qualFileList = ref([])
const qualForm = reactive({})

function resetQualForm() {
  Object.assign(qualForm, {
    qualType: 'BUSINESS_LICENSE', qualName: '', qualNo: '', issueDate: null, expireDate: null, remark: ''
  })
  qualFile.value = null
  qualFileList.value = []
  qualFileName.value = ''
}

function openQualCreate() {
  qualEditId.value = null
  resetQualForm()
  qualVisible.value = true
}

function openQualEdit(row) {
  qualEditId.value = row.id
  resetQualForm()
  Object.assign(qualForm, {
    qualType: row.qualType, qualName: row.qualName, qualNo: row.qualNo,
    issueDate: row.issueDate, expireDate: row.expireDate, remark: row.remark
  })
  qualFileName.value = row.fileName || ''
  qualVisible.value = true
}

function onQualFileChange(file) {
  qualFile.value = file.raw || null
  // limit=1 时新选的文件会追加，手工只留最后一个
  qualFileList.value = [file]
}

function onQualFileRemove() {
  qualFile.value = null
}

async function saveQual() {
  if (!qualForm.qualName || !qualForm.qualName.trim()) {
    ElMessage.warning('请填写证照名称')
    return
  }
  qualSaving.value = true
  try {
    let id = qualEditId.value
    if (id) {
      await qualUpdate(id, qualForm)
    } else {
      id = await qualCreate(current.value.id, qualForm)
    }
    if (qualFile.value) {
      await qualUpload(id, qualFile.value)
    }
    ElMessage.success('已保存')
    qualVisible.value = false
    loadQuals()
    load()
  } finally {
    qualSaving.value = false
  }
}

async function previewQual(row) {
  const url = await qualBlobUrl(row.id)
  if (!url) {
    ElMessage.warning('该文件暂不支持在线预览，请下载查看')
    return
  }
  window.open(url, '_blank')
  // 新窗口已经打开，60 秒后回收 blob，避免长期占内存
  setTimeout(() => URL.revokeObjectURL(url), 60000)
}

async function downloadQual(row) {
  await qualDownload(row.id, row.fileName || row.qualName)
}

async function removeQual(row) {
  await ElMessageBox.confirm(`确定删除证照「${row.qualName}」吗？扫描件文件将由清理任务回收。`, '删除确认',
    { type: 'warning' })
  await qualDelete(row.id)
  ElMessage.success('已删除')
  loadQuals()
  load()
}

// ---------------------------------------------------------------- 联系人

const contactLoading = ref(false)
const contacts = ref([])

async function loadContacts() {
  if (!current.value.id) return
  contactLoading.value = true
  try {
    contacts.value = (await contactList(current.value.id)) || []
  } finally {
    contactLoading.value = false
  }
}

const contactVisible = ref(false)
const contactSaving = ref(false)
const contactEditId = ref(null)
const contactForm = reactive({})

function resetContactForm() {
  Object.assign(contactForm, { name: '', position: '', phone: '', email: '', isPrimary: 0, remark: '' })
}

function openContactCreate() {
  contactEditId.value = null
  resetContactForm()
  // 还没有联系人时，第一个自动成为主联系人
  if (contacts.value.length === 0) contactForm.isPrimary = 1
  contactVisible.value = true
}

function openContactEdit(row) {
  contactEditId.value = row.id
  resetContactForm()
  Object.assign(contactForm, {
    name: row.name, position: row.position, phone: row.phone, email: row.email,
    isPrimary: row.isPrimary, remark: row.remark
  })
  contactVisible.value = true
}

async function saveContact() {
  if (!contactForm.name || !contactForm.name.trim()) {
    ElMessage.warning('请填写联系人姓名')
    return
  }
  contactSaving.value = true
  try {
    if (contactEditId.value) {
      await contactUpdate(contactEditId.value, contactForm)
    } else {
      await contactCreate(current.value.id, contactForm)
    }
    ElMessage.success('已保存')
    contactVisible.value = false
    await loadContacts()
    // 主联系人会回写主档，列表与详情都要刷新
    current.value = await supplierGet(current.value.id)
    load()
  } finally {
    contactSaving.value = false
  }
}

async function setPrimary(row) {
  await contactSetPrimary(row.id)
  ElMessage.success(`已将「${row.name}」设为主联系人`)
  await loadContacts()
  current.value = await supplierGet(current.value.id)
  load()
}

async function removeContact(row) {
  await ElMessageBox.confirm(`确定删除联系人「${row.name}」吗？`, '删除确认', { type: 'warning' })
  await contactDelete(row.id)
  ElMessage.success('已删除')
  await loadContacts()
  current.value = await supplierGet(current.value.id)
  load()
}

// ---------------------------------------------------------------- 新增 / 编辑

const formVisible = ref(false)
const saving = ref(false)
const editId = ref(null)
const form = reactive({})

function resetForm() {
  Object.assign(form, {
    name: '', shortName: '', creditCode: '', supplierType: 'SERVICE', contact: '', phone: '',
    email: '', address: '', taxNo: '', bankName: '', bankAccount: '',
    cooperateStart: null, active: 1, remark: ''
  })
}

function openCreate() {
  editId.value = null
  resetForm()
  formVisible.value = true
}

async function openEdit(row) {
  editId.value = row.id
  resetForm()
  // 列表行不含税号/银行/品类，先取详情再开弹窗，避免保存时把这些字段清空
  const d = await supplierGet(row.id)
  Object.assign(form, {
    name: d.name, shortName: d.shortName, creditCode: d.creditCode,
    supplierType: d.supplierType, contact: d.contact, phone: d.phone, email: d.email,
    address: d.address, taxNo: d.taxNo, bankName: d.bankName, bankAccount: d.bankAccount,
    categoryScope: d.categoryScope, cooperateStart: d.cooperateStart,
    active: d.active == null ? 1 : d.active, remark: d.remark
  })
  formVisible.value = true
}

let nameWarned = false
async function checkName() {
  if (!form.name || editId.value) return
  const r = await supplierCheck({ name: form.name })
  if (r?.nameDup && !nameWarned) {
    nameWarned = true
    ElMessage.warning('已存在同名供应商，请确认不是重复录入（不同主体可同名）')
  }
}

async function save() {
  if (!form.name || !form.name.trim()) {
    ElMessage.warning('请填写供应商名称')
    return
  }
  saving.value = true
  try {
    if (editId.value) {
      await supplierUpdate(editId.value, form)
      ElMessage.success('已保存')
    } else {
      await supplierCreate(form)
      ElMessage.success('已新增，请在详情中完成准入审批')
      nameWarned = false
    }
    formVisible.value = false
    load()
  } finally {
    saving.value = false
  }
}

async function remove(row) {
  await ElMessageBox.confirm(
    `确定删除供应商「${row.name}」吗？删除后合同与历史单据的引用将不可追溯。`, '删除确认', { type: 'warning' })
  await supplierDelete(row.id)
  ElMessage.success('已删除')
  load()
}

onMounted(load)
</script>

<style scoped>
.page { padding: 16px; }
.page-head { margin-bottom: 16px; }
.page-head h2 { margin: 0 0 4px; font-size: 20px; }
.sub { color: #909399; font-size: 13px; }
.filter-bar { display: flex; gap: 8px; margin-bottom: 12px; flex-wrap: wrap; }
.grow { flex: 1; }
.tip { color: #909399; font-size: 12px; padding-left: 104px; }
.tbl { width: 100%; }
.nm { font-weight: 500; padding: 0; }
.ct { color: #909399; font-size: 12px; }
.pager { margin-top: 12px; display: flex; justify-content: flex-end; }
.tab-bar { display: flex; align-items: center; gap: 8px; margin-bottom: 10px; }
.tab-bar .hint { color: #909399; font-size: 12px; flex: 1; }
.tag-mini { margin-left: 6px; }
.ml8 { margin-left: 8px; }
.status-head { display: flex; align-items: center; gap: 8px; margin-bottom: 14px; }
.status-tip { color: #909399; font-size: 12px; line-height: 1.7; padding-left: 88px; }
.log-line { padding-left: 2px; margin-top: 4px; }
.log-head { display: flex; align-items: center; gap: 6px; }
.log-head .arrow { color: #909399; }
.log-reason { color: #606266; font-size: 13px; margin-top: 4px; }
</style>
