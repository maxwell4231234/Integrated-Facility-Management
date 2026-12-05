<template>
  <div class="page">
    <div class="page-head">
      <div class="head-left">
        <h2>维保报告模板配置</h2>
        <span class="sub">改模板只影响之后新建或换模板的报告；已保存的报告保留自己的检查项快照</span>
      </div>
      <div class="head-right">
        <el-button @click="$router.push('/maintenance/reports')">返回列表</el-button>
        <el-button :icon="RefreshLeft" @click="onReset">恢复内置模板</el-button>
        <el-button type="primary" :icon="Plus" @click="addSystem">新增设备系统</el-button>
      </div>
    </div>

    <div class="tpl-body">
      <!-- 左：设备系统列表 -->
      <div class="tpl-left">
        <el-input v-model="filter" placeholder="搜索系统" clearable size="small" style="margin-bottom: 8px" />
        <div
          v-for="s in filteredSystems"
          :key="s.sysCode"
          class="sys-item"
          :class="{ active: editing && editing.sysCode === s.sysCode, disabled: s.active === 0 }"
          @click="select(s)"
        >
          <div class="sys-main">
            <span class="sys-name">{{ s.sysName }}</span>
            <span class="sys-code">{{ s.sysCode }}</span>
          </div>
          <span class="sys-count">{{ s.cats?.length || 0 }} 类</span>
        </div>
        <div v-if="!filteredSystems.length" class="left-empty">暂无模板</div>
      </div>

      <!-- 右：编辑区 -->
      <div v-if="editing" class="tpl-right">
        <div class="section">
          <div class="section-title">基本信息</div>
          <el-form label-width="92px" size="small">
            <div class="grid2">
              <el-form-item label="模板代码" required>
                <el-input v-model="editing.sysCode" :disabled="!isNew" placeholder="如 elevator，创建后不可改" />
              </el-form-item>
              <el-form-item label="系统名称" required>
                <el-input v-model="editing.sysName" placeholder="如 电梯系统" />
              </el-form-item>
              <el-form-item label="标题前缀">
                <el-input v-model="editing.shortName" placeholder="如 电梯，报告标题用" />
              </el-form-item>
              <el-form-item label="对应维保系统">
                <el-select v-model="editing.mntSystem" style="width: 100%">
                  <el-option v-for="m in mntSystems" :key="m.value" :label="m.label" :value="m.value" />
                </el-select>
              </el-form-item>
              <el-form-item label="表单编号">
                <el-input v-model="editing.docNo" placeholder="如 CRML-C-TY-GC-008-F01" />
              </el-form-item>
              <el-form-item label="版本">
                <el-input v-model="editing.docVersion" placeholder="如 02" />
              </el-form-item>
              <el-form-item label="生效日期">
                <el-input v-model="editing.effDate" placeholder="如 2022年12月28日" />
              </el-form-item>
              <el-form-item label="启用">
                <el-switch v-model="editing.active" :active-value="1" :inactive-value="0" />
              </el-form-item>
            </div>
          </el-form>
        </div>

        <div class="section">
          <div class="section-title">
            保养类别
            <el-button link type="primary" :icon="Plus" @click="addCat">新增类别</el-button>
          </div>

          <div v-if="!editing.cats.length" class="cat-empty">还没有保养类别，至少加一个才能保存</div>

          <el-collapse v-model="openCats">
            <el-collapse-item v-for="(c, i) in editing.cats" :key="i" :name="i">
              <template #title>
                <span class="cat-title">{{ c.catName || '未命名类别' }}</span>
                <span class="cat-code">{{ c.catCode }}</span>
                <el-button
                  link
                  type="danger"
                  size="small"
                  style="margin-left: auto; margin-right: 12px"
                  @click.stop="removeCat(i)"
                >
                  删除
                </el-button>
              </template>
              <div class="cat-form">
                <div class="grid2">
                  <el-form-item label="类别代码" label-width="92px" size="small" required>
                    <el-input v-model="c.catCode" placeholder="如 halfMonth" />
                  </el-form-item>
                  <el-form-item label="类别名称" label-width="92px" size="small" required>
                    <el-input v-model="c.catName" placeholder="如 半月保" />
                  </el-form-item>
                </div>
                <el-form-item label="检查（保养）内容" label-width="92px" size="small">
                  <el-input
                    v-model="c.items"
                    type="textarea"
                    :rows="8"
                    placeholder="一项一行，导出时自动加序号与（　　）"
                  />
                </el-form-item>
                <el-form-item label="维修（保养）材料" label-width="92px" size="small">
                  <el-input v-model="c.materials" type="textarea" :rows="3" placeholder="可多行" />
                </el-form-item>
                <div class="cat-tip">检查项 {{ lineCount(c.items) }} 条</div>
              </div>
            </el-collapse-item>
          </el-collapse>
        </div>

        <div class="actions">
          <el-button v-if="!isNew" type="danger" plain @click="onDelete">删除该系统</el-button>
          <div class="sp"></div>
          <el-button @click="selectCurrent">放弃修改</el-button>
          <el-button type="primary" :loading="saving" @click="onSave">保存</el-button>
        </div>
      </div>

      <div v-else class="tpl-empty">左侧选择一个设备系统开始编辑，或点「新增设备系统」</div>
    </div>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, RefreshLeft } from '@element-plus/icons-vue'
import { tplCreate, tplDelete, tplList, tplReset, tplUpdate } from '@/api/report'

const systems = ref([])
const editing = ref(null)
const isNew = ref(false)
const saving = ref(false)
const filter = ref('')
const openCats = ref([0])

const mntSystems = [
  { value: 'HVAC', label: '暖通空调' },
  { value: 'PLUMBING', label: '给排水系统' },
  { value: 'ELECTRIC', label: '电气系统' },
  { value: 'FIRE', label: '消防系统' },
  { value: 'ELEVATOR', label: '电梯系统' },
  { value: 'WEAK_CURRENT', label: '弱电智能化' },
  { value: 'BUILDING', label: '建筑本体' },
  { value: 'GAS', label: '燃气系统' },
  { value: 'KITCHEN', label: '厨房排油烟' },
  { value: 'SPECIAL', label: '特种设备' },
  { value: 'OTHER', label: '其他' }
]

const filteredSystems = computed(() => {
  const k = filter.value.trim().toLowerCase()
  if (!k) return systems.value
  return systems.value.filter(
    (s) => s.sysName.toLowerCase().includes(k) || s.sysCode.toLowerCase().includes(k)
  )
})

function lineCount(text) {
  return String(text || '')
    .split(/\r?\n/)
    .filter((s) => s.trim()).length
}

async function load(keepCode) {
  systems.value = (await tplList()) || []
  const target = keepCode ? systems.value.find((s) => s.sysCode === keepCode) : null
  if (target) {
    select(target)
  } else if (systems.value.length) {
    select(systems.value[0])
  } else {
    editing.value = null
  }
}

function select(s) {
  isNew.value = false
  editing.value = JSON.parse(JSON.stringify(s))
  openCats.value = [0]
}

function selectCurrent() {
  const cur = systems.value.find((s) => s.sysCode === editing.value?.sysCode)
  if (cur) select(cur)
}

function addSystem() {
  isNew.value = true
  editing.value = {
    sysCode: '',
    sysName: '',
    shortName: '',
    mntSystem: 'OTHER',
    docNo: '',
    docVersion: '',
    effDate: '',
    active: 1,
    cats: [{ catCode: 'common', catName: '例行保养', items: '', materials: '' }]
  }
  openCats.value = [0]
}

function addCat() {
  editing.value.cats.push({ catCode: '', catName: '', items: '', materials: '' })
  openCats.value = [editing.value.cats.length - 1]
}

function removeCat(i) {
  editing.value.cats.splice(i, 1)
}

async function onSave() {
  const e = editing.value
  if (!e.sysCode.trim()) return ElMessage.warning('模板代码不能为空')
  if (!e.sysName.trim()) return ElMessage.warning('系统名称不能为空')
  if (!e.cats.length) return ElMessage.warning('至少需要一个保养类别')
  for (const c of e.cats) {
    if (!c.catCode.trim()) return ElMessage.warning('类别代码不能为空')
    if (!c.catName.trim()) return ElMessage.warning('类别名称不能为空')
  }
  const codes = e.cats.map((c) => c.catCode.trim())
  if (new Set(codes).size !== codes.length) return ElMessage.warning('同一系统内类别代码不能重复')

  saving.value = true
  try {
    const payload = { ...e, cats: e.cats.map((c, i) => ({ ...c, sortNo: i })) }
    if (isNew.value) {
      await tplCreate(payload)
    } else {
      await tplUpdate(e.id, payload)
    }
    ElMessage.success('已保存')
    await load(e.sysCode.trim())
  } finally {
    saving.value = false
  }
}

async function onDelete() {
  await ElMessageBox.confirm(
    `确定删除「${editing.value.sysName}」及其全部保养类别？已保存的报告不受影响。`,
    '删除模板',
    { type: 'warning' }
  )
  await tplDelete(editing.value.id)
  ElMessage.success('已删除')
  editing.value = null
  await load()
}

async function onReset() {
  await ElMessageBox.confirm(
    '恢复内置模板会清空当前所有设备模板并重新灌入出厂的 10 类，已保存的报告不受影响。确定继续？',
    '恢复内置模板',
    { type: 'warning' }
  )
  await tplReset()
  ElMessage.success('已恢复内置模板')
  await load()
}

onMounted(() => load())
</script>

<style scoped>
.page {
  padding: 14px 16px 20px;
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
}

.page-head {
  flex: none;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.head-left h2 {
  margin: 0 0 4px;
  font-size: 18px;
}

.head-left .sub {
  color: #909399;
  font-size: 12.5px;
}

.head-right {
  display: flex;
  gap: 8px;
}

.tpl-body {
  flex: 1;
  min-height: 0;
  display: flex;
  gap: 14px;
}

.tpl-left {
  width: 232px;
  flex: none;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 6px;
  padding: 10px;
  overflow-y: auto;
}

.sys-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 8px 10px;
  border-radius: 6px;
  cursor: pointer;
  margin-bottom: 2px;
}

.sys-item:hover {
  background: #f5f7fa;
}

.sys-item.active {
  background: #ecf5ff;
  color: #409eff;
}

.sys-item.disabled {
  opacity: 0.5;
}

.sys-main {
  display: flex;
  flex-direction: column;
  line-height: 1.4;
  min-width: 0;
}

.sys-name {
  font-size: 13.5px;
  font-weight: 600;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.sys-code {
  font-size: 11.5px;
  color: #a8abb2;
}

.sys-count {
  font-size: 12px;
  color: #909399;
  flex: none;
}

.left-empty {
  color: #c0c4cc;
  font-size: 12.5px;
  text-align: center;
  padding: 24px 0;
}

.tpl-right {
  flex: 1;
  min-width: 0;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 6px;
  padding: 14px 18px 18px;
  overflow-y: auto;
}

.tpl-empty {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #c0c4cc;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 6px;
}

.section {
  margin-bottom: 18px;
}

.section-title {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 14px;
  font-weight: 600;
  margin-bottom: 10px;
  padding-left: 8px;
  border-left: 3px solid #409eff;
}

.grid2 {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0 18px;
}

.cat-title {
  font-weight: 600;
  margin-right: 8px;
}

.cat-code {
  color: #a8abb2;
  font-size: 12px;
}

.cat-form {
  padding: 4px 4px 0;
}

.cat-tip {
  color: #a8abb2;
  font-size: 12px;
  text-align: right;
}

.cat-empty {
  color: #c0c4cc;
  font-size: 13px;
  padding: 12px 0;
}

.actions {
  display: flex;
  align-items: center;
  gap: 8px;
  padding-top: 12px;
  border-top: 1px solid #f0f2f5;
  position: sticky;
  bottom: 0;
  background: #fff;
}

.actions .sp {
  flex: 1;
}
</style>
