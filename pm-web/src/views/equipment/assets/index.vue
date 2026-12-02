<template>
  <div class="page">
    <div class="page-head">
      <div class="head-left">
        <h2>设备台账</h2>
        <span class="sub">位置 / 分类树 → 一物一码建档 → 技术参数 → 维保履历 → 状态与调拨</span>
      </div>
      <div class="head-right">
        <el-button @click="openDerive" v-if="canManage">从维保项目反推</el-button>
        <el-button @click="openImport" v-if="canImport">导入</el-button>
        <el-button @click="downloadTemplate" v-if="canImport">模板</el-button>
        <el-button @click="onExport" v-if="canExport">导出</el-button>
        <el-button type="primary" :icon="Plus" @click="openForm(null)" v-if="canManage">新增设备</el-button>
      </div>
    </div>

    <!-- 统计条 -->
    <div class="stat-row">
      <div class="stat-card">
        <div class="stat-label">在账设备</div>
        <div class="stat-value">{{ stats.total }}<span class="unit">台</span></div>
        <div class="stat-foot">A 类关键 {{ stats.criticalA }} 台</div>
      </div>
      <div class="stat-card ok">
        <div class="stat-label">在用</div>
        <div class="stat-value">{{ stats.inUse }}<span class="unit">台</span></div>
        <div class="stat-foot">完好率 {{ stats.intactRate || '—' }}</div>
      </div>
      <div class="stat-card warn">
        <div class="stat-label">维修中</div>
        <div class="stat-value">{{ stats.repair }}<span class="unit">台</span></div>
        <div class="stat-foot">闲置 {{ stats.idle }} · 停用 {{ stats.stopped }}</div>
      </div>
      <div class="stat-card danger">
        <div class="stat-label">质保将到期</div>
        <div class="stat-value">{{ stats.warrantySoon }}<span class="unit">台</span></div>
        <div class="stat-foot">超期维保 {{ stats.overdueMaint }} 台</div>
      </div>
      <div class="stat-card muted">
        <div class="stat-label">已报废</div>
        <div class="stat-value">{{ stats.scrapped }}<span class="unit">台</span></div>
        <div class="stat-foot">库存 {{ stats.stock }} 台</div>
      </div>
    </div>

    <div class="body">
      <!-- 左侧树 -->
      <div class="side">
        <el-radio-group v-model="treeMode" size="small" class="tree-mode" @change="onTreeModeChange">
          <el-radio-button value="location">位置</el-radio-button>
          <el-radio-button value="category">分类</el-radio-button>
        </el-radio-group>
        <div class="side-tools">
          <el-input v-model="treeKeyword" placeholder="过滤节点" clearable size="small" style="margin-bottom: 6px" />
          <div class="tree-ops" v-if="canManage">
            <el-button link size="small" type="primary" @click="openLocForm(null)">+ 位置</el-button>
            <el-button link size="small" type="primary" @click="openCatForm(null)">+ 分类</el-button>
          </div>
        </div>
        <el-tree
          ref="treeRef"
          :data="treeData"
          :props="treeProps"
          node-key="id"
          highlight-current
          :expand-on-click-node="false"
          :filter-node-method="filterNode"
          @node-click="onNodeClick"
          class="side-tree"
        >
          <template #default="{ data }">
            <span class="tree-node">
              <span class="node-name">{{ data.name }}</span>
              <span class="node-count">{{ data.assetCount || 0 }}</span>
            </span>
          </template>
        </el-tree>
      </div>

      <!-- 右侧列表 -->
      <div class="main">
        <div class="filter-bar">
          <el-input v-model="query.keyword" placeholder="编号 / 名称 / 资产号 / 铭牌" clearable style="width: 210px"
                    @keyup.enter="search" @clear="search" />
          <el-select v-model="query.system" placeholder="全部系统" clearable style="width: 120px" @change="search">
            <el-option v-for="s in dict.systems" :key="s.value" :label="s.label" :value="s.value" />
          </el-select>
          <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 108px" @change="search">
            <el-option v-for="s in dict.statuses" :key="s.value" :label="s.label" :value="s.value" />
          </el-select>
          <el-select v-model="query.critical" placeholder="关键等级" clearable style="width: 120px" @change="search">
            <el-option v-for="c in dict.criticals" :key="c.value" :label="c.label" :value="c.value" />
          </el-select>
          <el-select v-model="query.active" placeholder="在账状态" clearable style="width: 112px" @change="search">
            <el-option label="只在账" :value="1" />
            <el-option label="只看报废" :value="0" />
          </el-select>
          <el-button :icon="Search" @click="search">查询</el-button>
          <el-button @click="onReset">重置</el-button>
        </div>

        <el-table :data="rows" v-loading="loading" size="small" border class="tbl"
                  :row-class-name="rowClass" empty-text="暂无设备，点右上角新增或从维保项目反推">
          <el-table-column prop="eqpNo" label="设备编号" width="132" show-overflow-tooltip />
          <el-table-column label="设备名称" min-width="172">
            <template #default="{ row }">
              <div class="nm">{{ row.name }}</div>
              <div class="ct">{{ row.brand || '' }} {{ row.model || '' }}</div>
            </template>
          </el-table-column>
          <el-table-column prop="categoryName" label="分类" width="130" show-overflow-tooltip />
          <el-table-column label="所属系统" width="108">
            <template #default="{ row }">
              <el-tag size="small" effect="plain">{{ row.systemLabel }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="位置" min-width="176">
            <template #default="{ row }">
              <div class="loc">{{ row.locationPath || row.locationName }}</div>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="82" align="center">
            <template #default="{ row }">
              <el-tag size="small" :type="statusTag(row.status)" effect="plain">{{ row.statusLabel }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="等级" width="66" align="center">
            <template #default="{ row }">
              <el-tag v-if="row.critical === 'A'" size="small" type="danger" effect="dark">A</el-tag>
              <el-tag v-else-if="row.critical === 'B'" size="small" type="warning" effect="plain">B</el-tag>
              <el-tag v-else size="small" type="info" effect="plain">C</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="维保" width="76" align="center">
            <template #default="{ row }">
              <span class="mnt-num" :class="{ over: row.overdueMaint }">{{ row.mntCount || 0 }}</span>
            </template>
          </el-table-column>
          <el-table-column label="质保" width="92" align="center">
            <template #default="{ row }">
              <span v-if="row.warrantyDays === null || row.warrantyDays === undefined" class="muted">—</span>
              <span v-else :class="warrantyClass(row.warrantyDays)">{{ warrantyText(row.warrantyDays) }}</span>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="196" fixed="right">
            <template #default="{ row }">
              <el-button v-if="canManage" link type="primary" @click="openForm(row)">编辑</el-button>
              <el-button link type="primary" @click="openDetail(row)">详情</el-button>
              <el-dropdown v-if="canManage" trigger="click" @command="(cmd) => onRowCmd(cmd, row)">
                <el-button link type="primary">更多<el-icon class="el-icon--right"><ArrowDown /></el-icon></el-button>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item command="status">变更状态</el-dropdown-item>
                    <el-dropdown-item command="move">调拨位置</el-dropdown-item>
                    <el-dropdown-item command="qr">打印二维码</el-dropdown-item>
                    <el-dropdown-item command="delete" divided>删除</el-dropdown-item>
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
                         @current-change="load" @size-change="search" />
        </div>
      </div>
    </div>

    <!-- 新增 / 编辑设备 -->
    <el-dialog v-model="formVisible" :title="form.id ? '编辑设备' : '新增设备'" width="760px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="92px" class="form">
        <div class="grid2">
          <el-form-item label="设备编号">
            <el-input v-model="form.eqpNo" placeholder="留空自动生成" clearable />
          </el-form-item>
          <el-form-item label="资产编号">
            <el-input v-model="form.assetNo" placeholder="财务资产编号（可选）" clearable />
          </el-form-item>
        </div>
        <el-form-item label="设备名称" prop="name">
          <el-input v-model="form.name" maxlength="200" show-word-limit />
        </el-form-item>
        <div class="grid2">
          <el-form-item label="设备分类" prop="categoryId">
            <el-tree-select v-model="form.categoryId" :data="catOptions" check-strictly node-key="id"
                            :props="{ label: 'name', children: 'children' }" placeholder="选择分类（决定系统与参数模板）"
                            style="width: 100%" @change="onCategoryChange" />
          </el-form-item>
          <el-form-item label="所属系统">
            <el-select v-model="form.system" placeholder="由分类带出，可改" clearable style="width: 100%">
              <el-option v-for="s in dict.systems" :key="s.value" :label="s.label" :value="s.value" />
            </el-select>
          </el-form-item>
        </div>
        <div class="grid2">
          <el-form-item label="安装位置" prop="locationId">
            <el-tree-select v-model="form.locationId" :data="locOptions" check-strictly node-key="id"
                            :props="{ label: 'name', children: 'children' }" placeholder="选择位置" style="width: 100%" />
          </el-form-item>
          <el-form-item label="位置补充">
            <el-input v-model="form.installPlace" placeholder="如「2 号机位」" clearable />
          </el-form-item>
        </div>
        <div class="grid3">
          <el-form-item label="品牌">
            <el-input v-model="form.brand" clearable />
          </el-form-item>
          <el-form-item label="规格型号">
            <el-input v-model="form.model" clearable />
          </el-form-item>
          <el-form-item label="出厂编号">
            <el-input v-model="form.serialNo" clearable />
          </el-form-item>
        </div>
        <div class="grid3">
          <el-form-item label="功率/容量">
            <el-input v-model="form.power" clearable />
          </el-form-item>
          <el-form-item label="责任人">
            <el-input v-model="form.keeper" clearable />
          </el-form-item>
          <el-form-item label="供应商">
            <el-input v-model="form.vendor" clearable />
          </el-form-item>
        </div>
        <div class="grid3">
          <el-form-item label="安装日期">
            <el-date-picker v-model="form.installDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
          </el-form-item>
          <el-form-item label="验收日期">
            <el-date-picker v-model="form.acceptDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
          </el-form-item>
          <el-form-item label="质保到期">
            <el-date-picker v-model="form.warrantyEnd" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
          </el-form-item>
        </div>
        <div class="grid3">
          <el-form-item label="设计寿命">
            <el-input-number v-model="form.designLife" :min="0" :max="120" controls-position="right" style="width: 100%" />
          </el-form-item>
          <el-form-item label="关键等级">
            <el-select v-model="form.critical" style="width: 100%">
              <el-option v-for="c in dict.criticals" :key="c.value" :label="c.label" :value="c.value" />
            </el-select>
          </el-form-item>
          <el-form-item label="初始状态">
            <el-select v-model="form.status" style="width: 100%">
              <el-option v-for="s in dict.statuses" :key="s.value" :label="s.label" :value="s.value" />
            </el-select>
          </el-form-item>
        </div>

        <!-- 技术参数（按分类模板） -->
        <div class="param-block" v-if="paramRows.length">
          <div class="param-title">技术参数</div>
          <div v-for="(p, i) in paramRows" :key="p.code" class="param-row">
            <span class="param-name">{{ p.name }}</span>
            <el-input v-model="p.value" :placeholder="p.name" class="param-val" />
            <span class="param-unit">{{ p.unit || '' }}</span>
          </div>
        </div>

        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="500" show-word-limit />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onSave">保存</el-button>
      </template>
    </el-dialog>

    <!-- 状态变更 -->
    <el-dialog v-model="statusVisible" title="变更状态" width="480px" destroy-on-close>
      <el-alert v-if="statusRow?.status === 'SCRAPPED'" type="warning" :closable="false" show-icon
                title="报废为不可逆操作，会停用该设备上所有维保项目。" style="margin-bottom: 10px" />
      <el-form label-width="86px" class="status-form">
        <el-form-item label="设备">
          <span>{{ statusRow?.eqpNo }} {{ statusRow?.name }}</span>
        </el-form-item>
        <el-form-item label="当前状态">
          <el-tag size="small" :type="statusTag(statusRow?.status)" effect="plain">{{ statusRow?.statusLabel }}</el-tag>
        </el-form-item>
        <el-form-item label="变更为" required>
          <el-select v-model="statusForm.status" style="width: 100%">
            <el-option v-for="s in dict.statuses" :key="s.value" :label="s.label" :value="s.value"
                       :disabled="s.value === statusRow?.status" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="statusForm.status === 'SCRAPPED'" label="报废日期">
          <el-date-picker v-model="statusForm.scrapDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
        </el-form-item>
        <el-form-item label="变更原因" required>
          <el-input v-model="statusForm.reason" type="textarea" :rows="3" maxlength="500" show-word-limit
                    placeholder="必填，如：电机异响，送厂检修" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="statusVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onSaveStatus">确认变更</el-button>
      </template>
    </el-dialog>

    <!-- 调拨 -->
    <el-dialog v-model="moveVisible" title="位置调拨" width="480px" destroy-on-close>
      <el-alert type="info" :closable="false" show-icon
                title="调拨只改位置，设备编号保持不变。" style="margin-bottom: 10px" />
      <el-form label-width="86px" class="move-form">
        <el-form-item label="设备">
          <span>{{ moveRow?.eqpNo }} {{ moveRow?.name }}</span>
        </el-form-item>
        <el-form-item label="当前位置">
          <span>{{ moveRow?.locationPath || moveRow?.locationName || '—' }}</span>
        </el-form-item>
        <el-form-item label="新位置" required>
          <el-tree-select v-model="moveForm.locationId" :data="locOptions" check-strictly node-key="id"
                          :props="{ label: 'name', children: 'children' }" placeholder="选择新位置" style="width: 100%" />
        </el-form-item>
        <el-form-item label="位置补充">
          <el-input v-model="moveForm.installPlace" placeholder="可选" clearable />
        </el-form-item>
        <el-form-item label="调拨原因">
          <el-input v-model="moveForm.reason" type="textarea" :rows="2" maxlength="500" show-word-limit
                    placeholder="可选" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="moveVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onSaveMove">确认调拨</el-button>
      </template>
    </el-dialog>

    <!-- 导入 -->
    <el-dialog v-model="importVisible" title="Excel 导入设备" width="560px" destroy-on-close>
      <el-alert type="info" :closable="false" show-icon
                title="按「设备编号」判重：重复时跳过或覆盖。分类 / 位置不存在会自动创建（AUTO- / 未分配位置）。"
                style="margin-bottom: 10px" />
      <el-upload drag :show-file-list="false" :http-request="onImportUpload" :disabled="importing">
        <el-icon class="el-icon--upload"><UploadFilled /></el-icon>
        <div class="el-upload__text">拖拽 Excel 到此处，或<em>点击上传</em></div>
        <template #tip>
          <div class="el-upload__tip">支持 .xlsx / .xls，先下载模板按列填写</div>
        </template>
      </el-upload>
      <div class="import-opts">
        <el-checkbox v-model="importOverwrite">已存在编号时覆盖更新</el-checkbox>
      </div>
      <div v-if="importResult" class="import-result">
        <el-divider content-position="left">导入结果</el-divider>
        <div class="result-line">共 {{ importResult.total }} 行 · 新建 {{ importResult.created }} · 更新 {{ importResult.updated }} · 跳过 {{ importResult.skipped }}</div>
        <div v-if="importResult.errors?.length" class="result-errors">
          <div v-for="(e, i) in importResult.errors" :key="i" class="err-line">第 {{ e.row }} 行{{ e.field ? '（' + e.field + '）' : '' }}：{{ e.message }}</div>
        </div>
      </div>
    </el-dialog>

    <!-- 反推 -->
    <el-dialog v-model="deriveVisible" title="从维保项目反推设备" width="680px" destroy-on-close>
      <el-alert type="info" :closable="false" show-icon
                title="从维保项目名称解析出设备：同「系统 + 设备名」复用同一台，未关联项目的优先。先预演看清单，再确认落库。"
                style="margin-bottom: 10px" />
      <div class="derive-opts">
        <el-checkbox v-model="deriveOnlyUnlinked">仅处理未关联设备的维保项目</el-checkbox>
      </div>
      <div v-if="deriveResult" class="derive-result">
        <el-divider content-position="left">{{ deriveResult.dryRun ? '预演结果（未落库）' : '落库结果' }}</el-divider>
        <div class="result-line">识别 {{ deriveResult.total }} · 新建 {{ deriveResult.created }} · 关联 {{ deriveResult.linked }} · 跳过 {{ deriveResult.skipped }} · 失败 {{ deriveResult.failed }}</div>
        <el-table v-if="deriveResult.rows?.length" :data="deriveResult.rows" size="small" border style="margin-top: 8px" max-height="320">
          <el-table-column prop="parsedName" label="识别设备" min-width="120" />
          <el-table-column prop="parsedSystem" label="系统" width="90" />
          <el-table-column prop="itemName" label="来源维保项目" min-width="150" show-overflow-tooltip />
          <el-table-column prop="statusLabel" label="动作" width="86" align="center">
            <template #default="{ row }">
              <el-tag size="small" :type="row.status === 'MATCH' ? 'success' : (row.status === 'SKIPPED' || row.status === 'FAIL' ? 'danger' : 'info')">
                {{ row.statusLabel }}
              </el-tag>
            </template>
          </el-table-column>
        </el-table>
      </div>
      <template #footer>
        <el-button @click="deriveVisible = false">关闭</el-button>
        <el-button :loading="deriving" @click="onDerive(true)">预演</el-button>
        <el-button v-if="deriveResult && deriveResult.total" type="primary" :loading="deriving" @click="onDerive(false)">确认落库</el-button>
      </template>
    </el-dialog>

    <!-- 二维码标签打印 -->
    <el-dialog v-model="qrVisible" title="二维码标签" width="720px" destroy-on-close>
      <div class="qr-grid">
        <div v-for="r in qrRows" :key="r.id" class="qr-tag">
          <div class="qr-title">{{ r.name }}</div>
          <div class="qr-no">{{ r.eqpNo }}</div>
          <div class="qr-img"><img :src="qrDataUrl(r.eqpNo)" alt="qr" /></div>
          <div class="qr-loc">{{ r.locationPath || r.locationName }}</div>
        </div>
      </div>
      <template #footer>
        <el-button @click="qrVisible = false">关闭</el-button>
        <el-button type="primary" :loading="qrPrinting" @click="onPrintQr">打印</el-button>
      </template>
    </el-dialog>

    <!-- 详情抽屉 -->
    <el-drawer v-model="detailVisible" title="设备详情" size="620px" destroy-on-close>
      <div v-if="detail" v-loading="detailLoading">
        <el-descriptions :column="2" border size="small" title="基本信息">
          <el-descriptions-item label="设备编号">{{ detail.eqpNo }}</el-descriptions-item>
          <el-descriptions-item label="资产编号">{{ detail.assetNo || '—' }}</el-descriptions-item>
          <el-descriptions-item label="设备名称" :span="2">{{ detail.name }}</el-descriptions-item>
          <el-descriptions-item label="分类">{{ detail.categoryName }}</el-descriptions-item>
          <el-descriptions-item label="所属系统">
            <el-tag size="small" effect="plain">{{ detail.systemLabel }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="位置" :span="2">{{ detail.locationPath || detail.locationName }}</el-descriptions-item>
          <el-descriptions-item label="品牌">{{ detail.brand || '—' }}</el-descriptions-item>
          <el-descriptions-item label="规格型号">{{ detail.model || '—' }}</el-descriptions-item>
          <el-descriptions-item label="出厂编号">{{ detail.serialNo || '—' }}</el-descriptions-item>
          <el-descriptions-item label="功率/容量">{{ detail.power || '—' }}</el-descriptions-item>
          <el-descriptions-item label="责任人">{{ detail.keeper || '—' }}</el-descriptions-item>
          <el-descriptions-item label="供应商">{{ detail.vendor || '—' }}</el-descriptions-item>
          <el-descriptions-item label="安装日期">{{ detail.installDate || '—' }}</el-descriptions-item>
          <el-descriptions-item label="验收日期">{{ detail.acceptDate || '—' }}</el-descriptions-item>
          <el-descriptions-item label="质保到期">{{ detail.warrantyEnd || '—' }}</el-descriptions-item>
          <el-descriptions-item label="设计寿命">{{ detail.designLife ? detail.designLife + ' 年' : '—' }}</el-descriptions-item>
          <el-descriptions-item label="状态">
            <el-tag size="small" :type="statusTag(detail.status)" effect="plain">{{ detail.statusLabel }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="关键等级">{{ detail.criticalLabel }}</el-descriptions-item>
          <el-descriptions-item label="使用年限">{{ detail.ageYears != null ? detail.ageYears + ' 年' : '—' }}</el-descriptions-item>
          <el-descriptions-item label="备注" :span="2">{{ detail.remark || '—' }}</el-descriptions-item>
        </el-descriptions>

        <el-descriptions v-if="detail.params?.length" :column="2" border size="small" title="技术参数" class="detail-sec">
          <el-descriptions-item v-for="p in detail.params" :key="p.id" :label="p.name">
            {{ p.value || '—' }} <span v-if="p.unit" class="muted">{{ p.unit }}</span>
          </el-descriptions-item>
        </el-descriptions>

        <div class="detail-sec">
          <div class="sec-title">维保项目与履历</div>
          <el-table v-if="detail.mntItems?.length" :data="detail.mntItems" size="small" border>
            <el-table-column prop="name" label="维保项目" min-width="160" show-overflow-tooltip />
            <el-table-column prop="cycleLabel" label="周期" width="70" align="center" />
            <el-table-column prop="modeLabel" label="方式" width="84" align="center" />
            <el-table-column prop="lastDate" label="上次实施" width="100" align="center" />
            <el-table-column prop="nextDate" label="下次计划" width="100" align="center" />
            <el-table-column label="状态" width="76" align="center">
              <template #default="{ row }">
                <el-tag v-if="row.overdue" size="small" type="danger">已超期</el-tag>
                <el-tag v-else-if="!row.active" size="small" type="info">停用</el-tag>
                <el-tag v-else size="small" type="success">正常</el-tag>
              </template>
            </el-table-column>
          </el-table>
          <div v-else class="muted sec-empty">暂无关联维保项目</div>
        </div>

        <div class="detail-sec">
          <div class="sec-title">变更履历</div>
          <el-timeline v-if="detail.logs?.length" class="log-timeline">
            <el-timeline-item v-for="l in detail.logs" :key="l.id" :timestamp="l.createdAt" :type="logType(l.type)">
              <div class="log-summary">{{ l.summary }}</div>
              <div v-if="l.reason" class="log-reason">原因：{{ l.reason }}</div>
              <div class="log-operator">操作人：{{ l.operator || '—' }}</div>
            </el-timeline-item>
          </el-timeline>
          <div v-else class="muted sec-empty">暂无履历</div>
        </div>

        <div class="detail-sec">
          <div class="sec-title">附件</div>
          <div class="attach-list" v-if="detail.attaches?.length">
            <div v-for="a in detail.attaches" :key="a.id" class="attach-row">
              <span class="attach-name">{{ a.fileName }}</span>
              <span class="attach-meta">{{ a.kindLabel }} · {{ a.sizeLabel }}</span>
              <span class="attach-actions">
                <el-button link size="small" type="primary" @click="previewAttach(a)">预览</el-button>
                <el-button link size="small" @click="downloadAttach(a)">下载</el-button>
                <el-button v-if="canManage" link size="small" type="danger" @click="removeAttach(a)">删除</el-button>
              </span>
            </div>
          </div>
          <div v-else class="muted sec-empty">暂无附件</div>
          <el-upload v-if="canManage" :show-file-list="false" multiple :http-request="onAttachUpload" style="margin-top: 8px">
            <el-button size="small" type="primary" plain>上传附件（铭牌 / 合格证 / 说明书 / 验收单）</el-button>
          </el-upload>
        </div>
      </div>
    </el-drawer>

    <!-- 位置 / 分类 树管理抽屉 -->
    <el-drawer v-model="treeManageVisible" :title="treeManageTitle" size="560px" destroy-on-close>
      <div class="tm-tools">
        <el-input v-model="tmKeyword" placeholder="过滤节点" clearable size="small" style="width: 180px" />
      </div>
      <el-tree :data="tmTreeData" :props="treeProps" node-key="id" default-expand-all highlight-current
               :filter-node-method="filterNode" @node-click="onTmNodeClick" class="tm-tree">
        <template #default="{ data }">
          <span class="tree-node">
            <span class="node-name">{{ data.name }}</span>
            <span class="node-count">{{ data.assetCount || 0 }}</span>
            <span class="node-ops" @click.stop>
              <el-button link size="small" type="primary" @click="openTmForm('child', data)">+子</el-button>
              <el-button link size="small" @click="openTmForm('edit', data)">编辑</el-button>
              <el-button link size="small" type="danger" @click="deleteTmNode(data)">删除</el-button>
            </span>
          </span>
        </template>
      </el-tree>
      <template #footer>
        <el-button @click="treeManageVisible = false">关闭</el-button>
        <el-button type="primary" @click="openTmForm('root', null)">新增根节点</el-button>
      </template>
    </el-drawer>

    <!-- 位置 / 分类 表单 -->
    <el-dialog v-model="tmFormVisible" :title="tmFormTitle" width="520px" destroy-on-close>
      <el-form ref="tmFormRef" :model="tmForm" :rules="tmRules" label-width="92px">
        <el-form-item label="编码" prop="code">
          <el-input v-model="tmForm.code" placeholder="如 CHILL / A-B1" clearable />
        </el-form-item>
        <el-form-item label="名称" prop="name">
          <el-input v-model="tmForm.name" clearable />
        </el-form-item>
        <el-form-item v-if="treeMode === 'location'" label="层级">
          <el-select v-model="tmForm.level" style="width: 100%">
            <el-option v-for="l in dict.levels" :key="l.value" :label="l.label" :value="l.value" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="treeMode === 'category'" label="所属系统">
          <el-select v-model="tmForm.system" clearable style="width: 100%">
            <el-option v-for="s in dict.systems" :key="s.value" :label="s.label" :value="s.value" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="treeMode === 'category'" label="编号前缀">
          <el-input v-model="tmForm.abbr" placeholder="留空按系统缩写" clearable />
        </el-form-item>
        <div class="grid2" v-if="treeMode === 'category'">
          <el-form-item label="建议周期">
            <el-select v-model="tmForm.defaultCycle" clearable style="width: 100%">
              <el-option v-for="c in dict.cycles" :key="c.value" :label="c.label" :value="c.value" />
            </el-select>
          </el-form-item>
          <el-form-item label="执行方式">
            <el-select v-model="tmForm.defaultMode" clearable style="width: 100%">
              <el-option v-for="m in dict.modes" :key="m.value" :label="m.label" :value="m.value" />
            </el-select>
          </el-form-item>
        </div>
        <el-form-item v-if="treeMode === 'location'" label="负责人">
          <el-input v-model="tmForm.manager" clearable />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="tmForm.sort" :min="0" controls-position="right" style="width: 140px" />
        </el-form-item>
        <el-form-item v-if="treeMode === 'category'" label="参数模板">
          <el-input v-model="tmForm.paramTemplate" type="textarea" :rows="3"
                    placeholder='JSON 数组，如 [{"code":"cooling","name":"制冷量","unit":"kW"}]' />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="tmForm.remark" type="textarea" :rows="2" maxlength="500" show-word-limit />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="tmFormVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="onSaveTm">保存</el-button>
      </template>
    </el-dialog>

    <!-- 附件预览 -->
    <el-dialog v-model="previewVisible" :title="previewTitle" width="920px" destroy-on-close @closed="closePreview">
      <iframe v-if="previewUrl" :src="previewUrl" class="preview-frame" />
      <div v-else class="preview-empty">该格式暂不支持在线预览，请下载查看。</div>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowDown, Plus, Search, UploadFilled } from '@element-plus/icons-vue'
import { useUserStore } from '@/store/user'
import * as api from '@/api/equipment'

const userStore = useUserStore()
const canManage = computed(() => userStore.hasPerm('equipment', 'manage'))
const canExport = computed(() => userStore.hasPerm('equipment', 'export'))
const canImport = computed(() => userStore.hasPerm('equipment', 'import'))

// ---------------------------------------------------------------- 字典
const dict = reactive({ systems: [], statuses: [], criticals: [], levels: [], cycles: [], modes: [] })

// ---------------------------------------------------------------- 树
const treeMode = ref('location')
const treeKeyword = ref('')
const treeData = ref([])
const treeRef = ref()
const treeProps = { label: 'name', children: 'children' }

const locOptions = ref([])
const catOptions = ref([])

function filterNode(value, data) {
  if (!value) return true
  return String(data.name || '').includes(value)
}

watch(treeKeyword, (v) => treeRef.value?.filter(v))

function onTreeModeChange() {
  query.locationId = null
  query.categoryId = null
  loadTree()
  search()
}

async function loadTree() {
  try {
    if (treeMode.value === 'location') {
      const t = await api.locationTree()
      treeData.value = t || []
      locOptions.value = t || []
    } else {
      const t = await api.categoryTree()
      treeData.value = t || []
      catOptions.value = t || []
    }
  } catch (e) { /* ignore */ }
}

function onNodeClick(data) {
  if (treeMode.value === 'location') query.locationId = data.id
  else query.categoryId = data.id
  search()
}

// ---------------------------------------------------------------- 列表
const loading = ref(false)
const rows = ref([])
const total = ref(0)
const stats = ref({})
const query = reactive({
  page: 1, size: 20, keyword: '', system: null, status: null, critical: null,
  active: null, locationId: null, categoryId: null
})

function statusTag(s) {
  return s === 'IN_USE' ? 'success'
    : s === 'REPAIR' ? 'warning'
      : s === 'STOCK' ? 'info'
        : s === 'IDLE' ? 'primary'
          : s === 'STOPPED' ? 'info'
            : 'danger'
}

function rowClass({ row }) {
  if (row.active === 0) return 'row-scrapped'
  if (row.status === 'REPAIR') return 'row-repair'
  return ''
}

function warrantyText(d) {
  if (d < 0) return `过期 ${-d} 天`
  if (d === 0) return '今天到期'
  return `剩 ${d} 天`
}
function warrantyClass(d) {
  if (d < 0) return 'red'
  if (d <= 30) return 'orange'
  return ''
}

async function load() {
  loading.value = true
  try {
    const data = await api.assetPage(query)
    rows.value = data.list || []
    total.value = data.total || 0
  } finally {
    loading.value = false
  }
}

async function loadStats() {
  try {
    stats.value = await api.assetStats()
  } catch (e) { /* ignore */ }
}

function search() {
  query.page = 1
  load()
}

function onReset() {
  query.keyword = ''
  query.system = null
  query.status = null
  query.critical = null
  query.active = null
  query.locationId = null
  query.categoryId = null
  treeRef.value?.setCurrentKey(null)
  search()
}

function onExport() {
  api.assetExport(query)
}

// ---------------------------------------------------------------- 表单
const formVisible = ref(false)
const saving = ref(false)
const formRef = ref()
const form = reactive({
  id: null, eqpNo: '', assetNo: '', name: '', categoryId: null, system: null,
  locationId: null, installPlace: '', brand: '', model: '', serialNo: '', power: '',
  keeper: '', vendor: '', installDate: null, acceptDate: null, warrantyEnd: null,
  designLife: null, status: 'IN_USE', critical: 'C', remark: ''
})
const paramRows = ref([])
const rules = { name: [{ required: true, message: '请填写设备名称', trigger: 'blur' }] }

function onCategoryChange(catId) {
  const node = findNode(catOptions.value, catId)
  if (!node) return
  if (node.system) form.system = node.system
  paramRows.value = buildParamRows(node.paramTemplate)
}

function findNode(nodes, id) {
  for (const n of nodes) {
    if (String(n.id) === String(id)) return n
    if (n.children?.length) {
      const r = findNode(n.children, id)
      if (r) return r
    }
  }
  return null
}

function buildParamRows(template) {
  if (!template) return []
  try {
    const arr = typeof template === 'string' ? JSON.parse(template) : template
    return (arr || []).map((p) => ({ code: p.code, name: p.name, unit: p.unit || '', value: '' }))
  } catch (e) {
    return []
  }
}

async function openForm(row) {
  await ensureOptions()
  formVisible.value = true
  if (row) {
    const d = await api.assetGet(row.id)
    Object.assign(form, {
      id: d.id, eqpNo: d.eqpNo || '', assetNo: d.assetNo || '', name: d.name,
      categoryId: d.categoryId, system: d.system, locationId: d.locationId,
      installPlace: d.installPlace || '', brand: d.brand || '', model: d.model || '',
      serialNo: d.serialNo || '', power: d.power || '', keeper: d.keeper || '',
      vendor: d.vendor || '', installDate: d.installDate, acceptDate: d.acceptDate,
      warrantyEnd: d.warrantyEnd, designLife: d.designLife, status: d.status,
      critical: d.critical || 'C', remark: d.remark || ''
    })
    paramRows.value = (d.params || []).map((p) => ({ code: p.code, name: p.name, unit: p.unit || '', value: p.value || '' }))
  } else {
    Object.assign(form, {
      id: null, eqpNo: '', assetNo: '', name: '', categoryId: null, system: null,
      locationId: null, installPlace: '', brand: '', model: '', serialNo: '', power: '',
      keeper: '', vendor: '', installDate: null, acceptDate: null, warrantyEnd: null,
      designLife: null, status: 'IN_USE', critical: 'C', remark: ''
    })
    paramRows.value = []
  }
}

async function onSave() {
  await formRef.value.validate()
  saving.value = true
  try {
    const payload = {
      eqpNo: form.eqpNo?.trim() || null,
      assetNo: form.assetNo?.trim() || null,
      name: form.name, categoryId: form.categoryId, system: form.system,
      locationId: form.locationId, installPlace: form.installPlace, brand: form.brand,
      model: form.model, serialNo: form.serialNo, power: form.power, keeper: form.keeper,
      vendor: form.vendor, installDate: form.installDate, acceptDate: form.acceptDate,
      warrantyEnd: form.warrantyEnd, designLife: form.designLife, status: form.status,
      critical: form.critical, remark: form.remark,
      params: paramRows.value.length ? paramRows.value.map((p) => ({ ...p })) : null
    }
    if (form.id) {
      await api.assetUpdate(form.id, payload)
      ElMessage.success('设备已更新')
    } else {
      const id = await api.assetCreate(payload)
      ElMessage.success(`设备已建档（编号自动生成）：${id}`)
    }
    formVisible.value = false
    await Promise.all([load(), loadStats(), loadTree()])
  } finally {
    saving.value = false
  }
}

async function onRowCmd(cmd, row) {
  if (cmd === 'status') openStatus(row)
  else if (cmd === 'move') openMove(row)
  else if (cmd === 'qr') openQr([row])
  else if (cmd === 'delete') onDelete(row)
}

async function onDelete(row) {
  await ElMessageBox.confirm(
    `确定删除设备「${row.eqpNo} ${row.name}」？其技术参数、履历与附件一并删除。`,
    '删除设备', { type: 'warning', confirmButtonText: '删除' })
  await api.assetDelete(row.id)
  ElMessage.success('已删除')
  await Promise.all([load(), loadStats(), loadTree()])
}

// ---------------------------------------------------------------- 状态
const statusVisible = ref(false)
const statusRow = ref(null)
const statusForm = reactive({ status: '', reason: '', scrapDate: null })

function openStatus(row) {
  statusRow.value = row
  statusForm.status = ''
  statusForm.reason = ''
  statusForm.scrapDate = new Date().toISOString().slice(0, 10)
  statusVisible.value = true
}

async function onSaveStatus() {
  if (!statusForm.status) {
    ElMessage.warning('请选择目标状态')
    return
  }
  if (!statusForm.reason?.trim()) {
    ElMessage.warning('请填写变更原因')
    return
  }
  saving.value = true
  try {
    const ret = await api.assetChangeStatus(statusRow.value.id, {
      status: statusForm.status,
      reason: statusForm.reason.trim(),
      scrapDate: statusForm.status === 'SCRAPPED' ? statusForm.scrapDate : null
    })
    if (ret?.pausedMnt) ElMessage.success(`状态已变更，停用 ${ret.pausedMnt} 个维保项目`)
    else ElMessage.success('状态已变更')
    statusVisible.value = false
    await Promise.all([load(), loadStats()])
  } finally {
    saving.value = false
  }
}

// ---------------------------------------------------------------- 调拨
const moveVisible = ref(false)
const moveRow = ref(null)
const moveForm = reactive({ locationId: null, installPlace: '', reason: '' })

async function openMove(row) {
  await ensureOptions()
  moveRow.value = row
  moveForm.locationId = row.locationId
  moveForm.installPlace = row.installPlace || ''
  moveForm.reason = ''
  moveVisible.value = true
}

async function onSaveMove() {
  if (!moveForm.locationId) {
    ElMessage.warning('请选择新位置')
    return
  }
  saving.value = true
  try {
    await api.assetMove(moveRow.value.id, {
      locationId: moveForm.locationId,
      installPlace: moveForm.installPlace,
      reason: moveForm.reason
    })
    ElMessage.success('已调拨')
    moveVisible.value = false
    await Promise.all([load(), loadTree()])
  } finally {
    saving.value = false
  }
}

// ---------------------------------------------------------------- 导入
const importVisible = ref(false)
const importing = ref(false)
const importOverwrite = ref(false)
const importResult = ref(null)

function openImport() {
  importResult.value = null
  importOverwrite.value = false
  importVisible.value = true
}

function downloadTemplate() {
  api.assetTemplate()
}

async function onImportUpload({ file }) {
  importing.value = true
  importResult.value = null
  try {
    importResult.value = await api.assetImport(file, importOverwrite.value)
    ElMessage.success('导入完成')
    await Promise.all([load(), loadStats(), loadTree()])
  } finally {
    importing.value = false
  }
}

// ---------------------------------------------------------------- 反推
const deriveVisible = ref(false)
const deriving = ref(false)
const deriveOnlyUnlinked = ref(true)
const deriveResult = ref(null)
const deriveDryRun = ref(true)

function openDerive() {
  deriveResult.value = null
  deriveDryRun.value = true
  deriveVisible.value = true
}

async function onDerive(dryRun) {
  deriving.value = true
  try {
    deriveResult.value = await api.assetDerive({ dryRun, onlyUnlinked: deriveOnlyUnlinked.value })
    deriveDryRun.value = dryRun
    if (!dryRun) {
      ElMessage.success(`反推完成：新建 ${deriveResult.value.created}，关联 ${deriveResult.value.linked}`)
      await Promise.all([load(), loadStats(), loadTree()])
    }
  } finally {
    deriving.value = false
  }
}

// ---------------------------------------------------------------- 二维码
const qrVisible = ref(false)
const qrRows = ref([])
const qrPrinting = ref(false)

function qrDataUrl(text) {
  return `https://api.qrserver.com/v1/create-qr-code/?size=80x80&data=${encodeURIComponent(text || '')}`
}

function openQr(rows) {
  qrRows.value = rows
  qrVisible.value = true
}

async function onPrintQr() {
  qrPrinting.value = true
  try {
    await api.assetMarkQr(qrRows.value.map((r) => r.id))
    window.print()
    ElMessage.success('已记录打印时间')
  } finally {
    qrPrinting.value = false
  }
}

// ---------------------------------------------------------------- 详情
const detailVisible = ref(false)
const detail = ref(null)
const detailLoading = ref(false)

async function openDetail(row) {
  detailVisible.value = true
  detailLoading.value = true
  try {
    detail.value = await api.assetGet(row.id)
  } finally {
    detailLoading.value = false
  }
}

function logType(t) {
  return t === 'CREATE' ? 'success'
    : t === 'STATUS' ? 'warning'
      : t === 'MOVE' ? 'primary'
        : t === 'DELETE' ? 'danger'
          : 'info'
}

// ---------------------------------------------------------------- 附件
const previewVisible = ref(false)
const previewUrl = ref('')
const previewTitle = ref('')

async function previewAttach(a) {
  try {
    const url = await api.attachBlobUrl(a.id, true)
    previewUrl.value = url
    previewTitle.value = a.fileName || '附件预览'
    previewVisible.value = true
  } catch (e) {
    ElMessage.warning('该格式暂不支持在线预览，请下载查看')
  }
}

function closePreview() {
  if (previewUrl.value) URL.revokeObjectURL(previewUrl.value)
  previewUrl.value = ''
}

function downloadAttach(a) {
  api.attachDownload(a.id, a.fileName || 'attachment')
}

async function removeAttach(a) {
  await ElMessageBox.confirm(`确定删除附件「${a.fileName}」？`, '删除附件', { type: 'warning' })
  await api.attachDelete(a.id)
  ElMessage.success('已删除')
  detail.value = await api.assetGet(detail.value.id)
}

async function onAttachUpload({ file }) {
  try {
    await api.attachUpload(detail.value.id, [file])
    ElMessage.success('附件已上传')
    detail.value = await api.assetGet(detail.value.id)
  } catch (e) { /* 错误已在 request 层提示 */ }
}

// ---------------------------------------------------------------- 树管理
const treeManageVisible = ref(false)
const treeManageTitle = ref('')
const tmKeyword = ref('')
const tmTreeData = ref([])
const tmFormVisible = ref(false)
const tmFormRef = ref()
const tmFormTitle = ref('')
const tmForm = reactive({
  id: null, code: '', name: '', parentId: null, level: 'ROOM', manager: '',
  sort: 100, active: 1, remark: '', system: null, abbr: '', defaultCycle: null,
  defaultMode: null, paramTemplate: ''
})
const tmRules = {
  code: [{ required: true, message: '请填写编码', trigger: 'blur' }],
  name: [{ required: true, message: '请填写名称', trigger: 'blur' }]
}

async function openLocForm(node) {
  await switchTreeManage('location')
  openTmForm(node ? 'edit' : 'root', node)
}

async function openCatForm(node) {
  await switchTreeManage('category')
  openTmForm(node ? 'edit' : 'root', node)
}

async function switchTreeManage(mode) {
  const prev = treeMode.value
  treeMode.value = mode
  await loadTree()
  tmTreeData.value = treeData.value
  treeMode.value = prev
}

function openTmForm(mode, node) {
  tmFormTitle.value = mode === 'root' ? `新增${treeMode.value === 'location' ? '位置' : '分类'}` : `编辑${treeMode.value === 'location' ? '位置' : '分类'}`
  if (mode === 'edit' && node) {
    Object.assign(tmForm, {
      id: node.id, code: node.code || '', name: node.name,
      parentId: node.parentId || null,
      level: node.level || 'ROOM', manager: node.manager || '',
      sort: node.sort ?? 100, active: node.active ?? 1, remark: node.remark || '',
      system: node.system || null, abbr: node.abbr || '',
      defaultCycle: node.defaultCycle || null, defaultMode: node.defaultMode || null,
      paramTemplate: node.paramTemplate || ''
    })
  } else {
    Object.assign(tmForm, {
      id: null, code: '', name: '',
      parentId: mode === 'child' ? node.id : null,
      level: 'ROOM', manager: '', sort: 100, active: 1, remark: '',
      system: null, abbr: '', defaultCycle: null, defaultMode: null, paramTemplate: ''
    })
  }
  tmFormVisible.value = true
}

async function onSaveTm() {
  await tmFormRef.value.validate()
  saving.value = true
  try {
    const isLoc = treeMode.value === 'location'
    const payload = isLoc
      ? { code: tmForm.code, name: tmForm.name, parentId: tmForm.parentId, level: tmForm.level, manager: tmForm.manager, sort: tmForm.sort, active: tmForm.active, remark: tmForm.remark }
      : { code: tmForm.code, name: tmForm.name, parentId: tmForm.parentId, system: tmForm.system, abbr: tmForm.abbr, defaultCycle: tmForm.defaultCycle, defaultMode: tmForm.defaultMode, paramTemplate: tmForm.paramTemplate, sort: tmForm.sort, active: tmForm.active, remark: tmForm.remark }
    if (tmForm.id) {
      await (isLoc ? api.locationUpdate(tmForm.id, payload) : api.categoryUpdate(tmForm.id, payload))
      ElMessage.success('已更新')
    } else {
      await (isLoc ? api.locationCreate(payload) : api.categoryCreate(payload))
      ElMessage.success('已创建')
    }
    tmFormVisible.value = false
    await loadTree()
    tmTreeData.value = treeData.value
  } finally {
    saving.value = false
  }
}

async function deleteTmNode(node) {
  const isLoc = treeMode.value === 'location'
  await ElMessageBox.confirm(
    `确定删除${isLoc ? '位置' : '分类'}「${node.name}」？${node.assetCount ? `其下挂有 ${node.assetCount} 台设备，请先处理。` : ''}`,
    '删除节点', { type: 'warning', confirmButtonText: '删除' })
  await (isLoc ? api.locationDelete(node.id) : api.categoryDelete(node.id))
  ElMessage.success('已删除')
  await loadTree()
  tmTreeData.value = treeData.value
}

watch(tmKeyword, (v) => {
  // 简单过滤：重建树用前端过滤，这里借助 el-tree 的 filter 需 ref，简化处理为不实时过滤
})

function onTmNodeClick() { /* 树管理里点击不跳转 */ }

async function ensureOptions() {
  if (!locOptions.value.length) locOptions.value = await api.locationTree()
  if (!catOptions.value.length) catOptions.value = await api.categoryTree()
}

onMounted(async () => {
  const m = await api.meta()
  Object.assign(dict, {
    systems: m.systems || [], statuses: m.statuses || [], criticals: m.criticals || [],
    levels: m.levels || [], cycles: m.cycles || [], modes: m.modes || []
  })
  await loadTree()
  await loadStats()
  await load()
})
</script>

<style scoped>
.page { padding: 14px 16px 20px; }
.page-head { display: flex; align-items: center; justify-content: space-between; gap: 8px; flex-wrap: wrap; margin-bottom: 10px; }
.page-head h2 { margin: 0; font-size: 18px; }
.sub { color: #909399; font-size: 12px; margin-left: 10px; }
.head-right { display: flex; gap: 8px; align-items: center; flex-wrap: wrap; }

.stat-row { display: grid; grid-template-columns: repeat(5, 1fr); gap: 12px; margin-bottom: 12px; }
.stat-card { background: #fff; border-radius: 8px; padding: 12px 16px; border-left: 3px solid #409eff; box-shadow: 0 1px 4px rgba(0,0,0,0.04); }
.stat-card.ok { border-left-color: #67c23a; }
.stat-card.warn { border-left-color: #e6a23c; }
.stat-card.danger { border-left-color: #f56c6c; }
.stat-card.muted { border-left-color: #909399; }
.stat-label { color: #909399; font-size: 13px; }
.stat-value { font-size: 24px; font-weight: 600; color: #303133; line-height: 1.45; }
.stat-value .unit { font-size: 12px; font-weight: 400; color: #909399; margin-left: 3px; }
.stat-foot { font-size: 12px; color: #a8abb2; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }

.body { display: flex; gap: 12px; align-items: flex-start; }
.side { width: 240px; flex: none; background: #fff; border: 1px solid #ebeef5; border-radius: 8px; padding: 10px; }
.tree-mode { display: flex; width: 100%; margin-bottom: 8px; }
.tree-mode :deep(.el-radio-button__inner) { flex: 1; padding: 8px 0; }
.side-tools { margin-bottom: 4px; }
.tree-ops { display: flex; gap: 4px; margin-bottom: 4px; }
.side-tree { max-height: calc(100vh - 320px); overflow: auto; }
.tree-node { display: flex; align-items: center; flex: 1; min-width: 0; }
.node-name { flex: 1; min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.node-count { font-size: 11px; color: #909399; background: #f0f2f5; border-radius: 8px; padding: 0 6px; margin-left: 6px; flex: none; }
.node-ops { display: none; flex: none; margin-left: 4px; }
.tree-node:hover .node-ops { display: inline-flex; }

.main { flex: 1; min-width: 0; }
.filter-bar { display: flex; gap: 8px; align-items: center; background: #fff; border: 1px solid #ebeef5; border-radius: 8px; padding: 10px 14px; margin-bottom: 10px; flex-wrap: wrap; }
.tbl :deep(.row-scrapped) { color: #a8abb2; background: #fafafa; }
.tbl :deep(.row-repair) { background: #fdf6ec; }
.nm { font-weight: 500; line-height: 1.35; }
.ct { color: #909399; font-size: 12px; line-height: 1.3; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
.loc { font-size: 12px; line-height: 1.3; }
.mnt-num { font-weight: 600; color: #409eff; }
.mnt-num.over { color: #f56c6c; }
.red { color: #f56c6c; }
.orange { color: #e6a23c; }
.muted { color: #909399; }
.pager { display: flex; justify-content: flex-end; margin-top: 12px; }

.form .grid2 { display: grid; grid-template-columns: 1fr 1fr; gap: 0 12px; }
.form .grid3 { display: grid; grid-template-columns: 1fr 1fr 1fr; gap: 0 12px; }
.param-block { border: 1px dashed #dcdfe6; border-radius: 6px; padding: 10px 12px; margin-bottom: 16px; }
.param-title { font-size: 13px; font-weight: 600; color: #606266; margin-bottom: 8px; }
.param-row { display: flex; align-items: center; gap: 8px; margin-bottom: 8px; }
.param-name { width: 90px; flex: none; color: #606266; font-size: 13px; }
.param-val { flex: 1; }
.param-unit { width: 40px; flex: none; color: #909399; font-size: 12px; }

.status-form, .move-form { margin-top: 8px; }
.import-opts { margin-top: 10px; }
.import-result .result-line { font-size: 14px; font-weight: 600; }
.import-result .result-errors { margin-top: 8px; max-height: 180px; overflow: auto; }
.err-line { color: #f56c6c; font-size: 12px; line-height: 1.6; }
.derive-opts { margin-bottom: 4px; }
.derive-result .result-line { font-size: 14px; font-weight: 600; }

.qr-grid { display: grid; grid-template-columns: repeat(3, 1fr); gap: 12px; }
.qr-tag { border: 1px solid #ebeef5; border-radius: 6px; padding: 12px; text-align: center; }
.qr-title { font-weight: 600; font-size: 13px; }
.qr-no { color: #909399; font-size: 12px; margin: 4px 0 8px; }
.qr-img img { width: 80px; height: 80px; }
.qr-loc { color: #909399; font-size: 12px; margin-top: 6px; }

.detail-sec { margin-top: 16px; }
.sec-title { font-size: 14px; font-weight: 600; margin-bottom: 8px; }
.sec-empty { color: #909399; padding: 12px 0; }
.log-timeline { padding-left: 4px; }
.log-summary { font-size: 13px; color: #303133; }
.log-reason { font-size: 12px; color: #e6a23c; margin-top: 2px; }
.log-operator { font-size: 12px; color: #909399; margin-top: 2px; }

.attach-list { border: 1px solid #ebeef5; border-radius: 6px; }
.attach-row { display: flex; align-items: center; gap: 10px; padding: 8px 12px; border-bottom: 1px solid #f0f2f5; }
.attach-row:last-child { border-bottom: none; }
.attach-name { flex: 1; min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.attach-meta { color: #909399; font-size: 12px; flex: none; }
.attach-actions { flex: none; }

.tm-tools { margin-bottom: 8px; }
.tm-tree { max-height: calc(100vh - 200px); overflow: auto; }

.preview-frame { width: 100%; height: 62vh; border: 1px solid #ebeef5; border-radius: 4px; }
.preview-empty { color: #909399; padding: 40px 0; text-align: center; }
</style>
