<template>
  <div class="page">
    <h2 class="page-title">审批中心</h2>
    <p class="page-desc">请假审批（批准不改已发布排班，标记冲突并生成待重排变更）、调班/替班/单向调整（8 类校验 + 覆盖校验）、变更影响分析与重排、站内通知。</p>

    <el-tabs v-model="tab" type="card">
      <!-- ==================================================== 请假 -->
      <el-tab-pane v-if="can('leaves', 'view')" label="请假审批" name="leaves">
        <div class="toolbar">
          <el-select v-model="leaveQuery.status" placeholder="全部状态" clearable style="width: 130px" @change="loadLeaves">
            <el-option v-for="o in labels.leaveStatuses" :key="o.value" :label="o.label" :value="o.value" />
          </el-select>
          <el-select v-model="leaveQuery.personId" placeholder="全部人员" clearable filterable style="width: 160px" @change="loadLeaves">
            <el-option v-for="p in meta.persons" :key="p.id" :label="p.name" :value="p.id" />
          </el-select>
          <el-input v-model="leaveQuery.keyword" placeholder="姓名 / 工号 / 原因" clearable style="width: 180px" @keyup.enter="loadLeaves" />
          <el-button :icon="Search" @click="loadLeaves">查询</el-button>
          <el-button v-if="can('leaves', 'write')" type="primary" :icon="Plus" @click="openLeaveForm">代提交请假</el-button>
        </div>
        <el-card shadow="never">
          <el-table :data="leaves" v-loading="leaveLoading" stripe>
            <el-table-column prop="personName" label="人员" width="100" />
            <el-table-column prop="teamName" label="班组" width="110">
              <template #default="{ row }">{{ row.teamName || '-' }}</template>
            </el-table-column>
            <el-table-column prop="leaveTypeLabel" label="类型" width="80" />
            <el-table-column label="请假时间" width="200">
              <template #default="{ row }">
                {{ row.startDate }}<span v-if="row.endDate && row.endDate !== row.startDate"> ~ {{ row.endDate }}</span>
                <span v-if="row.startTime" class="sub"> {{ row.startTime }}-{{ row.endTime }}</span>
                <span class="sub">（{{ row.days ?? 1 }} 天）</span>
              </template>
            </el-table-column>
            <el-table-column prop="reason" label="原因" min-width="140" show-overflow-tooltip />
            <el-table-column label="状态" width="100" align="center">
              <template #default="{ row }">
                <el-tag :type="leaveStatusTag(row.status)" size="small">{{ row.statusLabel }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="排班冲突" width="120" align="center">
              <template #default="{ row }">
                <el-popover v-if="row.conflictCount > 0" placement="left" :width="380" trigger="hover">
                  <template #reference>
                    <el-tag type="danger" size="small" style="cursor: pointer">冲突 {{ row.conflictCount }} 格</el-tag>
                  </template>
                  <div v-for="(t, i) in row.conflictTexts" :key="i" class="conflict-line">{{ t }}</div>
                  <div class="sub" style="margin-top: 4px">批准请假不会静默改已发布排班；可到「变更重排」生成新草稿版本。</div>
                </el-popover>
                <span v-else class="muted">-</span>
              </template>
            </el-table-column>
            <el-table-column label="审批" min-width="160">
              <template #default="{ row }">
                <template v-if="row.approverName || row.approvedAt">
                  <div>{{ row.approverName || '-' }}</div>
                  <div class="sub">{{ fmtTime(row.approvedAt) }} {{ row.approveRemark ? '· ' + row.approveRemark : '' }}</div>
                </template>
                <span v-else class="muted">-</span>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="220" fixed="right">
              <template #default="{ row }">
                <template v-if="can('leaves', 'write')">
                  <el-button v-if="row.status === 'PENDING'" link type="success" @click="openLeaveApprove(row)">审批</el-button>
                  <el-button v-if="row.status === 'PENDING'" link type="warning" @click="onCancelLeave(row)">取消</el-button>
                </template>
                <el-button v-if="can('leaves', 'delete')" link type="danger" @click="onDeleteLeave(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-tab-pane>

      <!-- ==================================================== 调班 -->
      <el-tab-pane v-if="can('swaps', 'view')" label="调班 / 替班" name="swaps">
        <div class="toolbar">
          <el-select v-model="swapQuery.status" placeholder="全部状态" clearable style="width: 130px" @change="loadSwaps">
            <el-option v-for="o in labels.swapStatuses" :key="o.value" :label="o.label" :value="o.value" />
          </el-select>
          <el-select v-model="swapQuery.personId" placeholder="全部人员" clearable filterable style="width: 160px" @change="loadSwaps">
            <el-option v-for="p in meta.persons" :key="p.id" :label="p.name" :value="p.id" />
          </el-select>
          <el-button :icon="Search" @click="loadSwaps">查询</el-button>
          <el-button v-if="can('swaps', 'write')" type="primary" :icon="Plus" @click="openSwapForm">发起调班</el-button>
        </div>
        <el-card shadow="never">
          <el-table :data="swaps" v-loading="swapLoading" stripe>
            <el-table-column prop="swapTypeLabel" label="类型" width="90" />
            <el-table-column prop="requesterName" label="发起人" width="100" />
            <el-table-column label="原班次" min-width="190">
              <template #default="{ row }">
                <div>{{ row.originDate }} · {{ row.originPositionName }}</div>
                <div class="sub">{{ row.originShiftName || '-' }}</div>
              </template>
            </el-table-column>
            <el-table-column label="目标人员 / 班次" min-width="190">
              <template #default="{ row }">
                <div>{{ row.targetPersonName || '-' }}<span v-if="row.targetDate" class="sub"> · {{ row.targetDate }}</span></div>
                <div class="sub">{{ row.targetShiftName || (row.swapType === 'COVER' ? '承接原班次' : '-') }}</div>
              </template>
            </el-table-column>
            <el-table-column prop="reason" label="原因" min-width="120" show-overflow-tooltip />
            <el-table-column label="校验" width="100" align="center">
              <template #default="{ row }">
                <el-tag v-if="row.valid === true" type="success" size="small">通过</el-tag>
                <el-tag v-else-if="row.valid === false" type="danger" size="small">未通过</el-tag>
                <span v-else class="muted">-</span>
              </template>
            </el-table-column>
            <el-table-column label="状态" width="100" align="center">
              <template #default="{ row }">
                <el-tag :type="swapStatusTag(row.status)" size="small">{{ row.statusLabel }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="250" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="showChecks(row)">校验项</el-button>
                <template v-if="can('swaps', 'write')">
                  <el-button v-if="row.status === 'PENDING'" link type="success" @click="openSwapApprove(row)">审批</el-button>
                  <el-button v-if="row.status === 'PENDING'" link type="warning" @click="onCancelSwap(row)">取消</el-button>
                </template>
                <el-button v-if="can('swaps', 'delete')" link type="danger" @click="onDeleteSwap(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-tab-pane>

      <!-- ==================================================== 变更与重排 -->
      <el-tab-pane v-if="can('changes', 'view')" label="变更与重排" name="changes">
        <div class="toolbar">
          <el-select v-model="changeQuery.status" placeholder="全部状态" clearable style="width: 130px" @change="loadChanges">
            <el-option v-for="o in labels.changeStatuses" :key="o.value" :label="o.label" :value="o.value" />
          </el-select>
          <el-select v-model="changeQuery.changeType" placeholder="全部类型" clearable style="width: 160px" @change="loadChanges">
            <el-option v-for="o in labels.changeTypes" :key="o.value" :label="o.label" :value="o.value" />
          </el-select>
          <el-button :icon="Search" @click="loadChanges">查询</el-button>
          <el-button v-if="can('changes', 'write')" type="primary" :icon="Plus" @click="openChangeForm">新建变更单</el-button>
          <el-button v-if="can('changes', 'write')" :icon="Aim" @click="onDetect">自动巡检（离职 / 资质过期）</el-button>
        </div>
        <el-card shadow="never">
          <el-table :data="changes" v-loading="changeLoading" stripe>
            <el-table-column prop="changeTypeLabel" label="变更类型" width="120" />
            <el-table-column prop="targetName" label="对象" width="110" />
            <el-table-column label="影响期间" width="200">
              <template #default="{ row }">{{ row.dateFrom }} ~ {{ row.dateTo }}</template>
            </el-table-column>
            <el-table-column prop="description" label="说明" min-width="180" show-overflow-tooltip />
            <el-table-column label="影响分析" min-width="230">
              <template #default="{ row }">
                <template v-if="row.impact">
                  <span class="impact-chip">受影响 {{ row.impact.affectedAssignments }} 条 / {{ row.impact.affectedPlans }} 个版本 / 缺口 {{ row.impact.gapCount }} 项</span>
                </template>
                <span v-else class="muted">未分析</span>
              </template>
            </el-table-column>
            <el-table-column label="状态" width="100" align="center">
              <template #default="{ row }">
                <el-tag :type="changeStatusTag(row.status)" size="small">{{ row.statusLabel }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="处理结果" min-width="150">
              <template #default="{ row }">
                <template v-if="row.resultPlanId">
                  <el-button link type="primary" @click="goPlan(row.resultPlanId)">查看生成草稿 #{{ row.resultPlanId }}</el-button>
                </template>
                <span v-else class="muted">-</span>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="230" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="showImpact(row)">影响分析</el-button>
                <template v-if="can('changes', 'write')">
                  <el-button v-if="row.status !== 'CLOSED'" link type="success" @click="openReschedule(row)">重排</el-button>
                  <el-button v-if="row.status !== 'CLOSED'" link type="warning" @click="onCloseChange(row)">关闭</el-button>
                </template>
                <el-button v-if="can('changes', 'delete')" link type="danger" @click="onDeleteChange(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-tab-pane>

      <!-- ==================================================== 通知 -->
      <el-tab-pane v-if="can('notices', 'view')" label="站内通知" name="notices">
        <div class="toolbar">
          <el-select v-model="noticeQuery.kind" placeholder="全部类型" clearable style="width: 140px" @change="loadNotices">
            <el-option v-for="o in labels.noticeKinds" :key="o.value" :label="o.label" :value="o.value" />
          </el-select>
          <el-select v-model="noticeQuery.readFlag" placeholder="全部" clearable style="width: 110px" @change="loadNotices">
            <el-option label="未读" :value="0" />
            <el-option label="已读" :value="1" />
          </el-select>
          <el-select v-model="noticeQuery.receiverId" placeholder="全部接收人" clearable filterable style="width: 160px" @change="loadNotices">
            <el-option v-for="p in meta.persons" :key="p.id" :label="p.name" :value="p.id" />
          </el-select>
          <el-button :icon="Search" @click="loadNotices">查询</el-button>
          <el-button v-if="can('notices', 'write')" type="primary" :icon="Bell" @click="openNoticeSend">发送通知</el-button>
          <el-button v-if="can('notices', 'write')" @click="onReadAll">全部标为已读</el-button>
        </div>
        <el-card shadow="never">
          <el-table :data="notices" v-loading="noticeLoading" stripe>
            <el-table-column prop="receiverName" label="接收人" width="100" />
            <el-table-column label="类型" width="100">
              <template #default="{ row }">
                <el-tag size="small" effect="plain">{{ row.kindLabel || row.kind }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="title" label="标题" min-width="200" show-overflow-tooltip />
            <el-table-column prop="content" label="内容" min-width="300" show-overflow-tooltip />
            <el-table-column label="时间" width="150">
              <template #default="{ row }">{{ fmtTime(row.createdAt) }}</template>
            </el-table-column>
            <el-table-column label="状态" width="80" align="center">
              <template #default="{ row }">
                <el-tag :type="row.readFlag === 1 ? 'info' : 'danger'" size="small">{{ row.readFlag === 1 ? '已读' : '未读' }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="100" fixed="right">
              <template #default="{ row }">
                <el-button v-if="row.readFlag !== 1" link type="primary" @click="onReadNotice(row)">标为已读</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-tab-pane>
    </el-tabs>

    <!-- ============ 请假：代提交 ============ -->
    <el-dialog v-model="leaveFormVisible" title="代提交请假" width="560px" destroy-on-close>
      <el-form label-width="96px">
        <el-form-item label="人员" required>
          <el-select v-model="leaveForm.personId" filterable style="width: 100%">
            <el-option v-for="p in meta.persons" :key="p.id" :label="`${p.name}（${p.teamName || '-'}）`" :value="p.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="请假类型">
          <el-select v-model="leaveForm.leaveType" style="width: 100%">
            <el-option v-for="o in labels.leaveTypes" :key="o.value" :label="o.label" :value="o.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="开始日期" required>
          <el-date-picker v-model="leaveForm.startDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
        </el-form-item>
        <el-form-item label="结束日期" required>
          <el-date-picker v-model="leaveForm.endDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
        </el-form-item>
        <el-form-item label="时段（可选）">
          <div class="time-row">
            <el-time-picker v-model="leaveForm.startTime" value-format="HH:mm" format="HH:mm" placeholder="开始" clearable />
            <span class="muted">至</span>
            <el-time-picker v-model="leaveForm.endTime" value-format="HH:mm" format="HH:mm" placeholder="结束" clearable />
            <span class="sub">不填为全天</span>
          </div>
        </el-form-item>
        <el-form-item label="原因">
          <el-input v-model="leaveForm.reason" type="textarea" :rows="2" maxlength="200" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="leaveFormVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitLeave">提交</el-button>
      </template>
    </el-dialog>

    <!-- ============ 请假：审批 ============ -->
    <el-dialog v-model="leaveApproveVisible" title="请假审批" width="560px" destroy-on-close>
      <template v-if="leaveTarget">
        <el-descriptions :column="2" border size="small" style="margin-bottom: 12px">
          <el-descriptions-item label="人员">{{ leaveTarget.personName }}（{{ leaveTarget.teamName || '-' }}）</el-descriptions-item>
          <el-descriptions-item label="类型">{{ leaveTarget.leaveTypeLabel }}</el-descriptions-item>
          <el-descriptions-item label="期间">{{ leaveTarget.startDate }} ~ {{ leaveTarget.endDate }}{{ leaveTarget.startTime ? ' ' + leaveTarget.startTime + '-' + leaveTarget.endTime : ' 全天' }}</el-descriptions-item>
          <el-descriptions-item label="天数">{{ leaveTarget.days ?? 1 }} 天</el-descriptions-item>
          <el-descriptions-item label="原因" :span="2">{{ leaveTarget.reason || '-' }}</el-descriptions-item>
        </el-descriptions>
        <el-alert v-if="leaveTarget.conflictCount > 0" type="warning" :closable="false" style="margin-bottom: 10px">
          <template #title>该请假期间已有 {{ leaveTarget.conflictCount }} 个排班格，批准后将标记为「请假冲突」且不会自动改排班，同时生成待重排变更单：{{ leaveTarget.conflictTexts?.join('；') }}</template>
        </el-alert>
        <el-form label-width="80px">
          <el-form-item label="审批结果">
            <el-radio-group v-model="leaveApproveForm.approved">
              <el-radio :value="true">批准</el-radio>
              <el-radio :value="false">驳回</el-radio>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="审批意见">
            <el-input v-model="leaveApproveForm.remark" type="textarea" :rows="2" maxlength="200" />
          </el-form-item>
        </el-form>
      </template>
      <template #footer>
        <el-button @click="leaveApproveVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitLeaveApprove">确定</el-button>
      </template>
    </el-dialog>

    <!-- ============ 调班：发起（带校验预览） ============ -->
    <el-dialog v-model="swapFormVisible" title="发起调班 / 替班 / 单向调整" width="720px" destroy-on-close top="4vh">
      <el-alert type="info" :closable="false" style="margin-bottom: 10px">
        <template #title>系统会实时校验：原班次存在与归属、是否锁定、目标人员状态、岗位匹配、资质、夜班限制、请假冲突、时间重叠、休息/工时规则、覆盖需求。校验不通过不可提交。</template>
      </el-alert>
      <el-form label-width="104px">
        <el-form-item label="调班类型">
          <el-radio-group v-model="swapForm.swapType">
            <el-radio-button value="SWAP">互换</el-radio-button>
            <el-radio-button value="COVER">替班</el-radio-button>
            <el-radio-button value="ADJUST">单向调整</el-radio-button>
          </el-radio-group>
          <span class="sub" style="margin-left: 8px">{{ swapTypeHint }}</span>
        </el-form-item>
        <el-row :gutter="12">
          <el-col :span="12">
            <el-form-item label="发起人" required>
              <el-select v-model="swapForm.requesterPersonId" filterable style="width: 100%">
                <el-option v-for="p in meta.persons" :key="p.id" :label="p.name" :value="p.id" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="原班次日期" required>
              <el-date-picker v-model="swapForm.originDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="原班次" required>
              <el-select v-model="swapForm.originShiftId" style="width: 100%">
                <el-option v-for="s in meta.shifts" :key="s.id" :label="`${s.name}（${s.timeLabel}）`" :value="s.id" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="12" v-if="swapForm.swapType !== 'ADJUST'">
            <el-form-item label="目标人员" required>
              <el-select v-model="swapForm.targetPersonId" filterable style="width: 100%">
                <el-option v-for="p in meta.persons" :key="p.id" :label="`${p.name}（${p.teamName || '-'}）`" :value="p.id" />
              </el-select>
            </el-form-item>
          </el-col>
          <template v-if="swapForm.swapType === 'SWAP'">
            <el-col :span="12">
              <el-form-item label="目标日期" required>
                <el-date-picker v-model="swapForm.targetDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item label="目标班次" required>
                <el-select v-model="swapForm.targetShiftId" style="width: 100%">
                  <el-option v-for="s in meta.shifts" :key="s.id" :label="`${s.name}（${s.timeLabel}）`" :value="s.id" />
                </el-select>
              </el-form-item>
            </el-col>
          </template>
          <el-col :span="12" v-if="swapForm.swapType === 'ADJUST'">
            <el-form-item label="调整为班次" required>
              <el-select v-model="swapForm.targetShiftId" style="width: 100%">
                <el-option v-for="s in meta.shifts" :key="s.id" :label="`${s.name}（${s.timeLabel}）`" :value="s.id" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="24">
            <el-form-item label="原因">
              <el-input v-model="swapForm.reason" maxlength="200" placeholder="如：家中有事 / 技能互补" />
            </el-form-item>
          </el-col>
        </el-row>
      </el-form>

      <template v-if="swapPreview">
        <el-divider content-position="left">校验结果：{{ swapPreview.valid ? '全部通过' : '存在未通过项' }}</el-divider>
        <div class="checks-grid">
          <div v-for="c in swapPreview.checks" :key="c.code" class="check-item" :class="{ fail: !c.pass }">
            <span class="check-mark">{{ c.pass ? '✓' : '✗' }}</span>
            <div>
              <div class="check-label">{{ c.label }} <span class="check-code">{{ c.code }}</span></div>
              <div v-if="c.message" class="check-msg">{{ c.message }}</div>
            </div>
          </div>
        </div>
      </template>

      <template #footer>
        <el-button @click="swapFormVisible = false">取消</el-button>
        <el-button :loading="previewing" @click="runSwapPreview">仅预览校验</el-button>
        <el-button type="primary" :loading="saving" :disabled="!swapPreview?.valid" @click="submitSwap">提交申请</el-button>
      </template>
    </el-dialog>

    <!-- ============ 调班：审批 ============ -->
    <el-dialog v-model="swapApproveVisible" title="调班审批" width="640px" destroy-on-close>
      <template v-if="swapTarget">
        <el-descriptions :column="2" border size="small" style="margin-bottom: 10px">
          <el-descriptions-item label="类型">{{ swapTarget.swapTypeLabel }}</el-descriptions-item>
          <el-descriptions-item label="发起人">{{ swapTarget.requesterName }}</el-descriptions-item>
          <el-descriptions-item label="原班次">{{ swapTarget.originDate }} {{ swapTarget.originPositionName }} / {{ swapTarget.originShiftName }}</el-descriptions-item>
          <el-descriptions-item label="目标">{{ swapTarget.targetPersonName || '-' }}{{ swapTarget.targetDate ? ' · ' + swapTarget.targetDate : '' }}{{ swapTarget.targetShiftName ? ' / ' + swapTarget.targetShiftName : '' }}</el-descriptions-item>
        </el-descriptions>
        <div class="checks-grid" style="margin-bottom: 12px">
          <div v-for="c in swapTarget.checks" :key="c.code" class="check-item" :class="{ fail: !c.pass }">
            <span class="check-mark">{{ c.pass ? '✓' : '✗' }}</span>
            <div>
              <div class="check-label">{{ c.label }}</div>
              <div v-if="!c.pass" class="check-msg">{{ c.message }}</div>
            </div>
          </div>
        </div>
        <el-alert v-if="swapTarget.valid" type="success" :closable="false" style="margin-bottom: 10px">
          <template #title>通过后不会修改已发布排班，而是生成一个新草稿版本（可到「排班计划与版本」校验并发布）。</template>
        </el-alert>
        <el-form label-width="80px">
          <el-form-item label="审批结果">
            <el-radio-group v-model="swapApproveForm.approved">
              <el-radio :value="true">批准</el-radio>
              <el-radio :value="false">驳回</el-radio>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="审批意见">
            <el-input v-model="swapApproveForm.remark" type="textarea" :rows="2" maxlength="200" />
          </el-form-item>
        </el-form>
      </template>
      <template #footer>
        <el-button @click="swapApproveVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitSwapApprove">确定</el-button>
      </template>
    </el-dialog>

    <!-- ============ 校验项查看 ============ -->
    <el-dialog v-model="checksVisible" title="调班校验明细" width="600px" destroy-on-close>
      <div v-if="checksTarget" class="checks-grid">
        <div v-for="c in checksTarget.checks" :key="c.code" class="check-item" :class="{ fail: !c.pass }">
          <span class="check-mark">{{ c.pass ? '✓' : '✗' }}</span>
          <div>
            <div class="check-label">{{ c.label }} <span class="check-code">{{ c.code }}</span></div>
            <div v-if="c.message" class="check-msg">{{ c.message }}</div>
          </div>
        </div>
      </div>
      <template #footer><el-button @click="checksVisible = false">关闭</el-button></template>
    </el-dialog>

    <!-- ============ 变更：新建 ============ -->
    <el-dialog v-model="changeFormVisible" title="新建变更单" width="560px" destroy-on-close>
      <el-form label-width="96px">
        <el-form-item label="变更类型" required>
          <el-select v-model="changeForm.changeType" style="width: 100%">
            <el-option v-for="o in labels.changeTypes" :key="o.value" :label="o.label" :value="o.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="对象类型">
          <el-radio-group v-model="changeForm.targetType" @change="changeForm.targetId = null">
            <el-radio-button value="PERSON">人员</el-radio-button>
            <el-radio-button value="POSITION">岗位</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="变更对象" required>
          <el-select v-model="changeForm.targetId" filterable style="width: 100%">
            <el-option v-for="o in (changeForm.targetType === 'PERSON' ? meta.persons : meta.positions)" :key="o.id" :label="o.name" :value="o.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="影响开始" required>
          <el-date-picker v-model="changeForm.dateFrom" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
        </el-form-item>
        <el-form-item label="影响结束" required>
          <el-date-picker v-model="changeForm.dateTo" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="changeForm.description" type="textarea" :rows="2" maxlength="200" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="changeFormVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitChange">创建并分析</el-button>
      </template>
    </el-dialog>

    <!-- ============ 变更：影响分析 ============ -->
    <el-dialog v-model="impactVisible" title="变更影响分析" width="860px" destroy-on-close top="5vh">
      <template v-if="impactTarget">
        <el-alert :type="impactTarget.impact?.gapCount > 0 ? 'warning' : 'info'" :closable="false" style="margin-bottom: 10px">
          <template #title>
            {{ impactTarget.changeTypeLabel }} · {{ impactTarget.targetName }}（{{ impactTarget.dateFrom }} ~ {{ impactTarget.dateTo }}）：
            {{ impactTarget.impact?.summary || '暂无分析' }}
          </template>
        </el-alert>
        <div class="section-title">受影响排班（{{ impactTarget.impact?.affectedAssignments ?? 0 }} 条 / {{ impactTarget.impact?.affectedPlans ?? 0 }} 个版本）</div>
        <el-table :data="impactTarget.impact?.affected || []" size="small" border max-height="200" empty-text="没有受影响的排班">
          <el-table-column prop="date" label="日期" width="100" />
          <el-table-column prop="personName" label="人员" width="100" />
          <el-table-column prop="positionName" label="岗位" width="110" />
          <el-table-column prop="shiftName" label="班次" width="110" />
          <el-table-column prop="planName" label="版本" min-width="160" />
          <el-table-column prop="planStatus" label="版本状态" width="100" />
        </el-table>
        <div class="section-title">预计覆盖缺口（{{ impactTarget.impact?.gapCount ?? 0 }} 项）</div>
        <el-table :data="impactTarget.impact?.gaps || []" size="small" border max-height="180" empty-text="没有覆盖缺口">
          <el-table-column prop="date" label="日期" width="100" />
          <el-table-column prop="positionName" label="岗位" width="120" />
          <el-table-column prop="shiftName" label="班次" width="120" />
          <el-table-column label="需求/已排/缺" width="130" align="center">
            <template #default="{ row }">{{ row.required }} / {{ row.got }} / <b class="danger">{{ row.missing }}</b></template>
          </el-table-column>
        </el-table>
        <div class="section-title">处理建议</div>
        <ul class="suggestions">
          <li v-for="(s, i) in impactTarget.impact?.suggestions || []" :key="i">{{ s }}</li>
        </ul>
      </template>
      <template #footer>
        <el-button @click="impactVisible = false">关闭</el-button>
        <el-button v-if="can('changes', 'write') && impactTarget?.status !== 'CLOSED'" type="primary" @click="impactVisible = false; openReschedule(impactTarget)">局部重排生成草稿</el-button>
      </template>
    </el-dialog>

    <!-- ============ 变更：重排 ============ -->
    <el-dialog v-model="rescheduleVisible" title="变更重排（生成新草稿版本）" width="560px" destroy-on-close>
      <template v-if="rescheduleTarget">
        <el-alert type="info" :closable="false" style="margin-bottom: 10px">
          <template #title>
            变更单 #{{ rescheduleTarget.id }}（{{ rescheduleTarget.changeTypeLabel }} · {{ rescheduleTarget.targetName }}）：
            将复制最新版本为新草稿，仅对受影响范围内未锁定排班局部重排；已发布且已确认的班次默认锁定不改。
          </template>
        </el-alert>
        <el-form label-width="96px">
          <el-form-item label="重排策略">
            <el-select v-model="rescheduleForm.strategy" style="width: 100%">
              <el-option label="均衡优先 BALANCE" value="BALANCE" />
              <el-option label="公平优先 FAIR" value="FAIR" />
              <el-option label="尽量不变 PRESERVE" value="PRESERVE" />
              <el-option label="连续优先 COMPACT" value="COMPACT" />
            </el-select>
          </el-form-item>
          <el-form-item label="随机种子">
            <el-input v-model="rescheduleForm.seed" placeholder="留空默认；相同种子可复现" />
          </el-form-item>
          <el-form-item label="备注">
            <el-input v-model="rescheduleForm.remark" maxlength="200" />
          </el-form-item>
        </el-form>
      </template>
      <template #footer>
        <el-button @click="rescheduleVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitReschedule">开始重排</el-button>
      </template>
    </el-dialog>

    <!-- ============ 重排结果 ============ -->
    <el-dialog v-model="rescheduleResultVisible" title="重排结果" width="760px" destroy-on-close>
      <template v-if="rescheduleResult">
        <el-alert :type="rescheduleResult.unfilledCount > 0 ? 'warning' : 'success'" :closable="false" show-icon style="margin-bottom: 10px">
          <template #title>
            已生成草稿 v{{ rescheduleResult.versionNo }}（{{ rescheduleResult.planStatus }}）：新增 {{ rescheduleResult.assignmentsCreated }} 条，保留 {{ rescheduleResult.keptCount }} 条，缺口 {{ rescheduleResult.unfilledCount }} 项，软得分 {{ rescheduleResult.softScore }}。
          </template>
        </el-alert>
        <div v-if="rescheduleResult.explanations?.length" class="suggestions">
          <div v-for="(e, i) in rescheduleResult.explanations" :key="i">· {{ e }}</div>
        </div>
        <el-table v-if="rescheduleResult.unfilled?.length" :data="rescheduleResult.unfilled" size="small" border max-height="240">
          <el-table-column prop="date" label="日期" width="100" />
          <el-table-column prop="positionName" label="岗位" width="110" />
          <el-table-column prop="shiftName" label="班次" width="110" />
          <el-table-column label="需求/已排/缺" width="120" align="center">
            <template #default="{ row }">{{ row.required }} / {{ row.got }} / <b class="danger">{{ row.missing }}</b></template>
          </el-table-column>
          <el-table-column prop="reason" label="原因" min-width="200" />
        </el-table>
      </template>
      <template #footer>
        <el-button @click="rescheduleResultVisible = false">关闭</el-button>
        <el-button type="primary" @click="goResultPlan">查看草稿排班表</el-button>
      </template>
    </el-dialog>

    <!-- ============ 通知：发送 ============ -->
    <el-dialog v-model="noticeSendVisible" title="发送站内通知" width="560px" destroy-on-close>
      <el-form label-width="92px">
        <el-form-item label="接收人">
          <el-select v-model="noticeSendForm.receiverIds" multiple filterable collapse-tags placeholder="留空 = 全部在职员工" style="width: 100%">
            <el-option v-for="p in meta.persons" :key="p.id" :label="p.name" :value="p.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="通知类型">
          <el-select v-model="noticeSendForm.kind" style="width: 100%">
            <el-option v-for="o in labels.noticeKinds" :key="o.value" :label="o.label" :value="o.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="标题" required>
          <el-input v-model="noticeSendForm.title" maxlength="80" />
        </el-form-item>
        <el-form-item label="内容" required>
          <el-input v-model="noticeSendForm.content" type="textarea" :rows="3" maxlength="500" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="noticeSendVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitNoticeSend">发送</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Aim, Bell, Plus, Search } from '@element-plus/icons-vue'
import {
  leaveList, leaveCreate, leaveApprove, leaveCancel, leaveDelete,
  swapList, swapPreview as swapPreviewApi, swapCreate, swapApprove, swapCancel, swapDelete,
  changeList, changeDetail, changeCreate, changeAnalyze, changeReschedule, changeClose, changeDelete, changeDetect,
  noticeList, noticeSend, noticeRead, noticeReadAll,
  getLabels, getMeta
} from '@/api/schedule'
import { useUserStore } from '@/store/user'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const can = (sub, action) => userStore.hasPerm(`schedule.${sub}`, action)

const tab = ref('leaves')
const saving = ref(false)
const labels = reactive({
  leaveStatuses: [], leaveTypes: [], swapStatuses: [], swapTypes: [], changeTypes: [], changeStatuses: [], noticeKinds: []
})
const meta = reactive({ persons: [], positions: [], shifts: [] })

// ---------------- 请假 ----------------
const leaves = ref([])
const leaveLoading = ref(false)
const leaveQuery = reactive({ status: '', personId: null, keyword: '' })
const leaveFormVisible = ref(false)
const leaveForm = reactive({ personId: null, leaveType: 'PERSONAL', startDate: '', endDate: '', startTime: '', endTime: '', reason: '' })
const leaveApproveVisible = ref(false)
const leaveTarget = ref(null)
const leaveApproveForm = reactive({ approved: true, remark: '' })

// ---------------- 调班 ----------------
const swaps = ref([])
const swapLoading = ref(false)
const swapQuery = reactive({ status: '', personId: null })
const swapFormVisible = ref(false)
const swapForm = reactive({ swapType: 'COVER', requesterPersonId: null, originDate: '', originShiftId: null, targetPersonId: null, targetDate: '', targetShiftId: null, reason: '' })
const swapPreview = ref(null)
const previewing = ref(false)
const swapApproveVisible = ref(false)
const swapTarget = ref(null)
const swapApproveForm = reactive({ approved: true, remark: '' })
const checksVisible = ref(false)
const checksTarget = ref(null)

// ---------------- 变更 ----------------
const changes = ref([])
const changeLoading = ref(false)
const changeQuery = reactive({ status: '', changeType: '' })
const changeFormVisible = ref(false)
const changeForm = reactive({ changeType: 'STAFF_ADD', targetType: 'PERSON', targetId: null, dateFrom: '', dateTo: '', description: '' })
const impactVisible = ref(false)
const impactTarget = ref(null)
const rescheduleVisible = ref(false)
const rescheduleTarget = ref(null)
const rescheduleForm = reactive({ strategy: 'BALANCE', seed: '', remark: '' })
const rescheduleResultVisible = ref(false)
const rescheduleResult = ref(null)

// ---------------- 通知 ----------------
const notices = ref([])
const noticeLoading = ref(false)
const noticeQuery = reactive({ kind: '', readFlag: null, receiverId: null })
const noticeSendVisible = ref(false)
const noticeSendForm = reactive({ receiverIds: [], kind: 'SYSTEM', title: '', content: '' })

const swapTypeHint = computed(() => ({
  SWAP: '两人互换各自当天的班次',
  COVER: '目标人员顶替发起人当天的班次',
  ADJUST: '只调整发起人当天班次，不涉及他人'
}[swapForm.swapType] || ''))

function fmtTime(t) {
  return t ? String(t).replace('T', ' ').slice(0, 16) : '-'
}
function leaveStatusTag(s) {
  return { PENDING: 'warning', APPROVED: 'success', REJECTED: 'danger', CANCELLED: 'info' }[s] || 'info'
}
function swapStatusTag(s) {
  return { PENDING: 'warning', APPROVED: 'success', REJECTED: 'danger', CANCELLED: 'info' }[s] || 'info'
}
function changeStatusTag(s) {
  return { OPEN: 'warning', ANALYZED: 'primary', RESOLVED: 'success', CLOSED: 'info' }[s] || 'info'
}

async function loadLeaves() {
  if (!can('leaves', 'view')) return
  leaveLoading.value = true
  try {
    leaves.value = await leaveList({ status: leaveQuery.status || undefined, personId: leaveQuery.personId || undefined, keyword: leaveQuery.keyword || undefined })
  } finally {
    leaveLoading.value = false
  }
}
async function loadSwaps() {
  if (!can('swaps', 'view')) return
  swapLoading.value = true
  try {
    swaps.value = await swapList({ status: swapQuery.status || undefined, personId: swapQuery.personId || undefined })
  } finally {
    swapLoading.value = false
  }
}
async function loadChanges() {
  if (!can('changes', 'view')) return
  changeLoading.value = true
  try {
    changes.value = await changeList({ status: changeQuery.status || undefined, changeType: changeQuery.changeType || undefined })
  } finally {
    changeLoading.value = false
  }
}
async function loadNotices() {
  if (!can('notices', 'view')) return
  noticeLoading.value = true
  try {
    notices.value = await noticeList({
      kind: noticeQuery.kind || undefined, readFlag: noticeQuery.readFlag ?? undefined,
      receiverType: noticeQuery.receiverId ? 'PERSON' : undefined, receiverId: noticeQuery.receiverId || undefined
    })
  } finally {
    noticeLoading.value = false
  }
}

function loadTab(t) {
  if (t === 'leaves') loadLeaves()
  else if (t === 'swaps') loadSwaps()
  else if (t === 'changes') loadChanges()
  else if (t === 'notices') loadNotices()
}
watch(tab, (t) => loadTab(t))

// ---------------- 请假操作 ----------------
function openLeaveForm() {
  const today = new Date().toISOString().slice(0, 10)
  Object.assign(leaveForm, { personId: null, leaveType: 'PERSONAL', startDate: today, endDate: today, startTime: '', endTime: '', reason: '' })
  leaveFormVisible.value = true
}
async function submitLeave() {
  if (!leaveForm.personId) return ElMessage.warning('请选择人员')
  if (!leaveForm.startDate || !leaveForm.endDate) return ElMessage.warning('请选择请假起止日期')
  saving.value = true
  try {
    await leaveCreate({
      personId: leaveForm.personId, leaveType: leaveForm.leaveType, startDate: leaveForm.startDate,
      endDate: leaveForm.endDate, reason: leaveForm.reason || undefined,
      startTime: leaveForm.startTime || undefined, endTime: leaveForm.endTime || undefined
    })
    ElMessage.success('已提交')
    leaveFormVisible.value = false
    await loadLeaves()
  } finally {
    saving.value = false
  }
}
function openLeaveApprove(row) {
  leaveTarget.value = row
  leaveApproveForm.approved = true
  leaveApproveForm.remark = ''
  leaveApproveVisible.value = true
}
async function submitLeaveApprove() {
  saving.value = true
  try {
    const res = await leaveApprove(leaveTarget.value.id, { approved: leaveApproveForm.approved, remark: leaveApproveForm.remark })
    if (leaveApproveForm.approved) {
      ElMessage.success(res?.conflictCount > 0 ? `已批准：${res.conflictCount} 个排班标记为请假冲突，并生成待重排变更单` : '已批准')
    } else {
      ElMessage.success('已驳回')
    }
    leaveApproveVisible.value = false
    await loadLeaves()
    if (can('changes', 'view')) await loadChanges()
  } finally {
    saving.value = false
  }
}
async function onCancelLeave(row) {
  await ElMessageBox.confirm(`确定取消 ${row.personName} 的请假申请？`, '取消确认', { type: 'warning' })
  await leaveCancel(row.id)
  ElMessage.success('已取消')
  await loadLeaves()
}
async function onDeleteLeave(row) {
  await ElMessageBox.confirm(`确定删除 ${row.personName} 的请假记录？`, '删除确认', { type: 'warning' })
  await leaveDelete(row.id)
  ElMessage.success('已删除')
  await loadLeaves()
}

// ---------------- 调班操作 ----------------
function swapPayload() {
  const f = swapForm
  const p = {
    swapType: f.swapType, requesterPersonId: f.requesterPersonId,
    originDate: f.originDate, originShiftId: f.originShiftId, reason: f.reason || undefined
  }
  if (f.swapType !== 'ADJUST') p.targetPersonId = f.targetPersonId
  if (f.swapType === 'SWAP') {
    p.targetDate = f.targetDate
    p.targetShiftId = f.targetShiftId
  }
  if (f.swapType === 'ADJUST') p.targetShiftId = f.targetShiftId
  return p
}
function openSwapForm() {
  const today = new Date().toISOString().slice(0, 10)
  Object.assign(swapForm, { swapType: 'COVER', requesterPersonId: null, originDate: today, originShiftId: null, targetPersonId: null, targetDate: today, targetShiftId: null, reason: '' })
  swapPreview.value = null
  swapFormVisible.value = true
}
async function runSwapPreview() {
  if (!swapForm.requesterPersonId || !swapForm.originDate || !swapForm.originShiftId) {
    return ElMessage.warning('请填写发起人、原班次日期与原班次')
  }
  if (swapForm.swapType !== 'ADJUST' && !swapForm.targetPersonId) return ElMessage.warning('请选择目标人员')
  if (swapForm.swapType === 'SWAP' && (!swapForm.targetDate || !swapForm.targetShiftId)) return ElMessage.warning('请填写目标日期与目标班次')
  if (swapForm.swapType === 'ADJUST' && !swapForm.targetShiftId) return ElMessage.warning('请选择调整为班次')
  previewing.value = true
  try {
    swapPreview.value = await swapPreviewApi(swapPayload())
  } finally {
    previewing.value = false
  }
}
async function submitSwap() {
  saving.value = true
  try {
    await swapCreate(swapPayload())
    ElMessage.success('调班申请已提交，等待审批')
    swapFormVisible.value = false
    await loadSwaps()
  } finally {
    saving.value = false
  }
}
function showChecks(row) {
  checksTarget.value = row
  checksVisible.value = true
}
function openSwapApprove(row) {
  swapTarget.value = row
  swapApproveForm.approved = true
  swapApproveForm.remark = ''
  swapApproveVisible.value = true
}
async function submitSwapApprove() {
  saving.value = true
  try {
    const res = await swapApprove(swapTarget.value.id, { approved: swapApproveForm.approved, remark: swapApproveForm.remark })
    if (swapApproveForm.approved) ElMessage.success(`已批准并生成新草稿版本（v${res?.resultPlanId ? '见版本列表' : ''}）`)
    else ElMessage.success('已驳回')
    swapApproveVisible.value = false
    await loadSwaps()
    await loadNoticesSafe()
  } finally {
    saving.value = false
  }
}
async function onCancelSwap(row) {
  await ElMessageBox.confirm('确定取消该调班申请？', '取消确认', { type: 'warning' })
  await swapCancel(row.id)
  ElMessage.success('已取消')
  await loadSwaps()
}
async function onDeleteSwap(row) {
  await ElMessageBox.confirm('确定删除该调班记录？', '删除确认', { type: 'warning' })
  await swapDelete(row.id)
  ElMessage.success('已删除')
  await loadSwaps()
}

// ---------------- 变更操作 ----------------
function openChangeForm() {
  const today = new Date()
  const from = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}-01`
  const end = new Date(today.getFullYear(), today.getMonth() + 2, 0)
  const to = `${end.getFullYear()}-${String(end.getMonth() + 1).padStart(2, '0')}-${String(end.getDate()).padStart(2, '0')}`
  Object.assign(changeForm, { changeType: 'STAFF_ADD', targetType: 'PERSON', targetId: null, dateFrom: from, dateTo: to, description: '' })
  changeFormVisible.value = true
}
async function submitChange() {
  if (!changeForm.targetId) return ElMessage.warning('请选择变更对象')
  saving.value = true
  try {
    const id = await changeCreate({
      changeType: changeForm.changeType, targetType: changeForm.targetType, targetId: changeForm.targetId,
      dateFrom: changeForm.dateFrom || undefined, dateTo: changeForm.dateTo || undefined, description: changeForm.description || undefined
    })
    ElMessage.success('变更单已创建并完成影响分析')
    changeFormVisible.value = false
    await loadChanges()
    const d = await changeDetail(id)
    impactTarget.value = d
    impactVisible.value = true
  } finally {
    saving.value = false
  }
}
async function showImpact(row) {
  const d = await changeDetail(row.id)
  impactTarget.value = d
  impactVisible.value = true
}
function openReschedule(row) {
  rescheduleTarget.value = row
  Object.assign(rescheduleForm, { strategy: 'BALANCE', seed: '', remark: '' })
  rescheduleVisible.value = true
}
async function submitReschedule() {
  saving.value = true
  try {
    rescheduleResult.value = await changeReschedule(rescheduleTarget.value.id, {
      strategy: rescheduleForm.strategy, remark: rescheduleForm.remark || undefined,
      seed: rescheduleForm.seed ? Number(rescheduleForm.seed) : undefined
    })
    rescheduleVisible.value = false
    rescheduleResultVisible.value = true
    await loadChanges()
  } finally {
    saving.value = false
  }
}
function goResultPlan() {
  rescheduleResultVisible.value = false
  const pid = rescheduleResult.value?.planId
  if (pid) router.push({ path: '/schedule/board', query: { planId: pid } })
}
async function onCloseChange(row) {
  await ElMessageBox.confirm(`确定关闭变更单 #${row.id}？`, '关闭确认', { type: 'warning' })
  await changeClose(row.id)
  ElMessage.success('已关闭')
  await loadChanges()
}
async function onDeleteChange(row) {
  await ElMessageBox.confirm(`确定删除变更单 #${row.id}？`, '删除确认', { type: 'warning' })
  await changeDelete(row.id)
  ElMessage.success('已删除')
  await loadChanges()
}
async function onDetect() {
  const list = await changeDetect()
  ElMessage.success(`巡检完成，新建 ${list?.length || 0} 个变更单`)
  await loadChanges()
}

// ---------------- 通知操作 ----------------
function openNoticeSend() {
  Object.assign(noticeSendForm, { receiverIds: [], kind: 'SYSTEM', title: '', content: '' })
  noticeSendVisible.value = true
}
async function submitNoticeSend() {
  if (!noticeSendForm.title?.trim() || !noticeSendForm.content?.trim()) return ElMessage.warning('请填写标题与内容')
  saving.value = true
  try {
    const n = await noticeSend({
      receiverType: 'PERSON', receiverIds: noticeSendForm.receiverIds.length ? noticeSendForm.receiverIds : undefined,
      kind: noticeSendForm.kind, title: noticeSendForm.title.trim(), content: noticeSendForm.content.trim()
    })
    ElMessage.success(`已发送 ${n ?? 0} 条通知`)
    noticeSendVisible.value = false
    await loadNotices()
  } finally {
    saving.value = false
  }
}
async function onReadNotice(row) {
  await noticeRead(row.id)
  await loadNotices()
}
async function onReadAll() {
  const n = await noticeReadAll({ receiverType: noticeQuery.receiverId ? 'PERSON' : undefined, receiverId: noticeQuery.receiverId || undefined })
  ElMessage.success(`已标记 ${n ?? 0} 条为已读`)
  await loadNotices()
}
async function loadNoticesSafe() {
  if (can('notices', 'view')) await loadNotices()
}

function goPlan(id) {
  router.push({ path: '/schedule/board', query: { planId: id } })
}

onMounted(async () => {
  const [lbl, m] = await Promise.all([getLabels(), getMeta().catch(() => ({}))])
  Object.assign(labels, {
    leaveStatuses: lbl?.leaveStatuses || [], leaveTypes: lbl?.leaveTypes || [],
    swapStatuses: lbl?.swapStatuses || [], swapTypes: lbl?.swapTypes || [],
    changeTypes: lbl?.changeTypes || [], changeStatuses: lbl?.changeStatuses || [],
    noticeKinds: lbl?.noticeKinds || []
  })
  meta.persons = m?.persons || []
  meta.positions = m?.positions || []
  meta.shifts = (m?.shifts || []).filter((s) => s.active !== 0)
  // 默认落在第一个有权限的页签
  const order = ['leaves', 'swaps', 'changes', 'notices']
  tab.value = route.query.tab && order.includes(route.query.tab) && can(route.query.tab, 'view')
    ? route.query.tab
    : (order.find((t) => can(t, 'view')) || 'leaves')
  loadTab(tab.value)
})
</script>

<style scoped>
.muted, .sub { color: #7a8599; font-size: 12px; }
.danger { color: #f56c6c; }
.time-row { display: flex; align-items: center; gap: 8px; }
.conflict-line { font-size: 12px; line-height: 1.8; color: #4b5565; }
.impact-chip { font-size: 12px; color: #4b5565; }
.section-title { font-weight: 600; margin: 10px 0 6px; font-size: 13px; }
.suggestions { margin: 0; padding-left: 18px; color: #4b5565; font-size: 13px; line-height: 1.9; }
.checks-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 8px; }
.check-item { display: flex; gap: 8px; padding: 7px 10px; border: 1px solid #e4f0dc; background: #f6fbf3; border-radius: 6px; font-size: 12px; }
.check-item.fail { border-color: #fbd5d5; background: #fef4f4; }
.check-mark { font-weight: 700; color: #3d8b26; }
.check-item.fail .check-mark { color: #c45656; }
.check-label { font-weight: 600; color: #1f2633; }
.check-code { font-weight: 400; color: #8a94a6; font-size: 11px; }
.check-msg { color: #4b5565; margin-top: 2px; line-height: 1.5; word-break: break-all; }
</style>
