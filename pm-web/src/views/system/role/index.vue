<template>
  <div class="page role-page">
    <h3 class="page-title">角色与权限</h3>
    <p class="page-desc">
      行是<b>子模块</b>（按业务模块分组）、列是动作，勾选即授权——所以「只能填维保报告、不能改报告模板」
      这种口径也能表达。三档口径：<b>查看</b> → <b>新增/修改</b> → <b>删除/作废</b>，删除与新增互不包含；
      <b>批量导入</b>、<b>模板配置</b>属高危动作，一般只给系统管理员。
      <span class="warn">权限写在登录令牌里，保存后相关账号需重新登录才生效。</span>
    </p>

    <div v-loading="loading" class="layout">
      <!-- 左：角色 -->
      <aside class="role-list">
        <div class="list-head">
          <span>角色（{{ roles.length }}）</span>
          <el-button link type="primary" :icon="Plus" @click="openCreate">新建</el-button>
        </div>
        <div
          v-for="r in roles"
          :key="r.id"
          class="role-item"
          :class="{ active: current && r.id === current.id }"
          @click="select(r)"
        >
          <div class="ri-top">
            <span class="ri-name">{{ r.name }}</span>
            <el-tag v-if="r.wildcard" size="small" type="danger" effect="plain">全部</el-tag>
            <el-tag v-else-if="r.builtin" size="small" type="info" effect="plain">内置</el-tag>
          </div>
          <div class="ri-sub">
            <span class="code">{{ r.code }}</span>
            <span class="users">{{ r.userCount }} 人</span>
          </div>
        </div>
        <div v-if="!roles.length" class="list-empty">还没有角色</div>
      </aside>

      <!-- 右：权限矩阵 -->
      <section v-if="current" class="matrix-wrap">
        <div class="matrix-head">
          <div class="mh-left">
            <span class="mh-name">{{ current.name }}</span>
            <span class="mh-code">{{ current.code }}</span>
            <span class="mh-count">{{ checkedCount }} / {{ grantableCount }} 项</span>
            <el-tag v-if="dirty" size="small" type="warning" effect="plain">未保存</el-tag>
            <span class="mh-scope">
              <span class="mh-scope-label">数据范围</span>
              <el-select v-model="scopeValue" size="small" :disabled="readonly" style="width: 148px">
                <el-option v-for="s in dataScopes" :key="s.code" :label="s.label" :value="s.code" />
              </el-select>
            </span>
          </div>
          <div class="mh-ops">
            <el-button size="small" :icon="Edit" @click="openRename">改名</el-button>
            <el-button size="small" :icon="Delete" :disabled="current.builtin" @click="onDeleteRole">删除角色</el-button>
            <el-button size="small" :disabled="readonly" @click="selectAll(true)">全选</el-button>
            <el-button size="small" :disabled="readonly" @click="selectAll(false)">清空</el-button>
            <el-button size="small" type="primary" :disabled="readonly || !dirty" :loading="saving" @click="onSave">
              保存
            </el-button>
          </div>
        </div>

        <el-alert
          v-if="current.wildcard"
          class="wildcard-tip"
          type="warning"
          :closable="false"
          show-icon
          title="系统管理员固定拥有全部权限（*:*），矩阵只读"
          description="这是防止把自己锁在门外的兜底：管理员永远能进系统。要限制管理员，只能新建一个角色给那个账号。"
        />
        <el-alert
          v-else-if="legacyNote"
          class="wildcard-tip"
          type="info"
          :closable="false"
          show-icon
          title="该角色带着老口径授权"
          :description="legacyNote + '。点「保存」即按新口径落库，效果不变。'"
        />

        <div class="table-scroll">
          <table class="perm-table">
            <thead>
              <tr>
                <th class="mod-col">子模块</th>
                <th v-for="col in actionColumns" :key="col.code" :title="col.hint">
                  {{ col.shortLabel || SHORT[col.code] || col.label }}
                </th>
              </tr>
            </thead>
            <tbody>
              <tr
                v-for="(m, i) in modules"
                :key="m.code"
                :class="{ 'group-start': i === 0 || modules[i - 1].module !== m.module }"
              >
                <td class="mod-col">
                  <div v-if="i === 0 || modules[i - 1].module !== m.module" class="grp">
                    <span class="grp-name">{{ m.moduleLabel }}</span>
                    <el-button
                      v-if="!readonly"
                      link
                      type="primary"
                      size="small"
                      class="grp-all"
                      @click="toggleModule(m.module, !moduleAllChecked(m.module))"
                    >
                      {{ moduleAllChecked(m.module) ? '清空' : '全选' }}
                    </el-button>
                  </div>
                  <span class="mod-name">{{ m.label }}</span>
                  <span class="mod-code">{{ m.code }}</span>
                </td>
                <td
                  v-for="col in actionColumns"
                  :key="col.code"
                  class="cell"
                  :class="{ na: !supports(m, col.code), on: supports(m, col.code) && isChecked(m.code, col.code) }"
                >
                  <el-checkbox
                    v-if="supports(m, col.code)"
                    :model-value="isChecked(m.code, col.code)"
                    :disabled="readonly"
                    @change="(v) => toggle(m.code, col.code, v)"
                  />
                  <span v-else>—</span>
                </td>
              </tr>
            </tbody>
          </table>
        </div>

        <div class="matrix-foot">
          <p>
            <b>数据范围</b>：<code>全部数据</code> 不限制；<code>本部门及下级</code> 只能看本部门与下级部门的人录的单据；
            <code>仅本人</code> 只能看自己录的。只作用于维保作业/报告、培训、合同、工程、作业文件，
            不改系统设置与设备台账等公共数据。改完同样要重新登录。
          </p>
          <p>
            <b>敏感字段</b>：<code>金额</code>、<code>联系方式</code> 不勾时，接口直接返回空或掩码
            （如 <code>138****5678</code>），导出文件里也是掩码——不是前端藏起来。
          </p>
          <p>
            <b>动作口径</b>：<code>查看</code> 只读；<code>新增/修改</code> 建单、改单、进度上报、附件上传；
            <code>删除/作废</code> 删除、作废、撤回定稿、回滚、批量重算——都要求管理密码。
          </p>
          <p>
            老库里的 <code>manage</code> 仍被识别为「新增 + 删除」，但界面上不再提供；
            勾选「新增/修改」和「删除/作废」得到的等价效果更细。
          </p>
          <p v-if="current.builtin" class="foot-note">
            <b>{{ current.name }}</b> 是三档模型的内置角色，可以改名，但编码固定；删除需先把账号换到别的角色。
          </p>
        </div>
      </section>
    </div>

    <!-- 新建 / 改名 -->
    <el-dialog v-model="formVisible" :title="form.id ? '编辑角色' : '新建角色'" width="460px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="82px">
        <el-form-item label="角色编码" prop="code">
          <el-input v-model="form.code" :disabled="!!form.id" placeholder="如 AUDITOR，字母开头" maxlength="32" />
        </el-form-item>
        <el-form-item label="角色名称" prop="name">
          <el-input v-model="form.name" placeholder="如 审计员" maxlength="32" />
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="120" show-word-limit />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="formSaving" @click="onSubmitForm">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Delete, Edit, Plus } from '@element-plus/icons-vue'
import {
  roleMeta, roleWithCount, rolePerms, saveRolePerms, roleDataScopes,
  createRole, updateRole, deleteRole
} from '@/api/system'

/** 表头短名兜底：后端已经给了 shortLabel，这里只留一份老口径的兜底 */
const SHORT = {
  view: '查看',
  write: '新增修改',
  delete: '删除作废',
  export: '导出',
  import: '批量导入',
  template: '模板配置',
  execute: '现场执行',
  archive: '归档',
  job: '任务日志',
  user: '用户权限',
  audit: '复核',
  amount: '金额',
  contact: '联系方式'
}

const loading = ref(false)
const saving = ref(false)
const modules = ref([])
const roles = ref([])
const current = ref(null)
const checked = ref(new Set())
const original = ref('')
/** 历史 manage 授权折算提示 */
const legacyNote = ref('')
/** 数据范围 */
const dataScopes = ref([])
const scopeValue = ref('ALL')
const originalScope = ref('ALL')

/** 列的固定顺序：按「查看→改→删→导出→高危→现场执行→复核→敏感字段→系统级」排，不随数据顺序抖动 */
const ACTION_ORDER = ['view', 'write', 'delete', 'export', 'execute', 'audit', 'import', 'template',
  'amount', 'contact', 'user', 'archive', 'job', 'manage']

const actionColumns = computed(() => {
  const seen = new Map()
  for (const m of modules.value) {
    for (const a of m.actions || []) {
      if (!seen.has(a.code)) seen.set(a.code, a)
    }
  }
  return [...seen.values()].sort(
    (a, b) => ACTION_ORDER.indexOf(a.code) - ACTION_ORDER.indexOf(b.code)
  )
})

const readonly = computed(() => !!current.value?.wildcard)

const supports = (m, action) => (m.actions || []).some((a) => a.code === action)

const isChecked = (module, action) => {
  if (readonly.value) return true
  return checked.value.has(`${module}:${action}`)
}

const grantableCount = computed(() =>
  modules.value.reduce((n, m) => n + (m.actions || []).length, 0)
)

const checkedCount = computed(() => (readonly.value ? grantableCount.value : checked.value.size))

const dirty = computed(() => {
  if (readonly.value) return false
  return [...checked.value].sort().join(',') !== original.value || scopeValue.value !== originalScope.value
})

const keyOf = (set) => [...set].sort().join(',')

const scopeLabel = computed(() => dataScopes.value.find((s) => s.code === scopeValue.value)?.label || scopeValue.value)

/**
 * 老库/老接口里的授权折算成新口径，避免「打开一看全空、一保存权限全丢」：
 *  - {@code X:manage} → write + delete（与 manage 的实际效果等价）；
 *  - 模块级 {@code X:action} → 展开成该模块下所有支持该动作的子模块（老数据全是模块级）；
 *  - 真不认识的码只提示、不落库。
 */
function normalize(perms) {
  const set = new Set()
  const unknown = []
  let legacy = 0
  let expanded = 0
  const rowsByModule = new Map()
  for (const m of modules.value) {
    if (!rowsByModule.has(m.module)) rowsByModule.set(m.module, [])
    rowsByModule.get(m.module).push(m)
  }
  const rowOf = (code) => modules.value.find((m) => m.code === code)
  const supports = (code, action) => {
    const row = rowOf(code)
    return !!row && (row.actions || []).some((a) => a.code === action)
  }
  const add = (code, action) => {
    if (supports(code, action)) {
      set.add(`${code}:${action}`)
      return true
    }
    const subs = rowsByModule.get(code) || []
    const hits = subs.filter((r) => (r.actions || []).some((a) => a.code === action))
    if (!hits.length) return false
    hits.forEach((r) => set.add(`${r.code}:${action}`))
    expanded++
    return true
  }
  for (const p of perms || []) {
    const idx = p.lastIndexOf(':')
    if (idx < 0) continue
    const code = p.slice(0, idx)
    const action = p.slice(idx + 1)
    if (action === 'manage') {
      legacy++
      add(code, 'write')
      add(code, 'delete')
      continue
    }
    if (!add(code, action)) unknown.push(p)
  }
  const notes = []
  if (legacy) notes.push(`${legacy} 项历史 manage 授权已折算成「新增/修改 + 删除/作废」`)
  if (expanded) notes.push(`${expanded} 项模块级授权已展开到对应子模块`)
  if (unknown.length) notes.push(`${unknown.length} 项未知授权被忽略（${unknown.join('、')}）`)
  return { set, note: notes.join('；') }
}

async function loadRoles() {
  roles.value = await roleWithCount()
}

async function select(role) {
  current.value = role
  checked.value = new Set()
  original.value = ''
  legacyNote.value = ''
  scopeValue.value = role.dataScope || 'ALL'
  originalScope.value = scopeValue.value
  if (role.wildcard) return
  const data = await rolePerms(role.id)
  const { set, note } = normalize(data.perms)
  checked.value = set
  original.value = keyOf(set)
  scopeValue.value = data.dataScope || 'ALL'
  originalScope.value = scopeValue.value
  legacyNote.value = note
}

function toggle(module, action, on) {
  const key = `${module}:${action}`
  const next = new Set(checked.value)
  if (on) next.add(key)
  else next.delete(key)
  checked.value = next
}

/** 某个模块下的子模块是否已全选 */
function moduleAllChecked(moduleCode) {
  const rows = modules.value.filter((m) => m.module === moduleCode)
  return rows.every((m) => (m.actions || []).every((a) => checked.value.has(`${m.code}:${a.code}`)))
}

/** 整模块勾选/清空：只动这个模块下的子模块 */
function toggleModule(moduleCode, on) {
  if (readonly.value) return
  const next = new Set(checked.value)
  for (const m of modules.value.filter((r) => r.module === moduleCode)) {
    for (const a of m.actions || []) {
      const key = `${m.code}:${a.code}`
      if (on) next.add(key)
      else next.delete(key)
    }
  }
  checked.value = next
}

function selectAll(on) {
  if (readonly.value) return
  const next = new Set()
  if (on) {
    for (const m of modules.value) {
      for (const a of m.actions || []) next.add(`${m.code}:${a.code}`)
    }
  }
  checked.value = next
}

async function onSave() {
  if (!current.value || readonly.value) return
  saving.value = true
  try {
    await saveRolePerms(current.value.id, [...checked.value], scopeValue.value)
    original.value = keyOf(checked.value)
    originalScope.value = scopeValue.value
    ElMessage.success(`已保存 ${checked.value.size} 项权限，数据范围「${scopeLabel.value}」。相关账号需重新登录后生效`)
    await loadRoles()
  } finally {
    saving.value = false
  }
}

// ---------------------------------------------------------------- 角色增删改

const formVisible = ref(false)
const formSaving = ref(false)
const formRef = ref(null)
const form = reactive({ id: null, code: '', name: '', remark: '' })
const rules = {
  code: [
    { required: true, message: '请输入角色编码', trigger: 'blur' },
    { pattern: /^[A-Za-z][A-Za-z0-9_]{1,31}$/, message: '字母开头，字母/数字/下划线，2–32 位', trigger: 'blur' }
  ],
  name: [{ required: true, message: '请输入角色名称', trigger: 'blur' }]
}

function openCreate() {
  Object.assign(form, { id: null, code: '', name: '', remark: '' })
  formVisible.value = true
}

function openRename() {
  Object.assign(form, {
    id: current.value.id,
    code: current.value.code,
    name: current.value.name,
    remark: current.value.remark || ''
  })
  formVisible.value = true
}

async function onSubmitForm() {
  await formRef.value.validate()
  formSaving.value = true
  try {
    if (form.id) {
      await updateRole(form.id, { name: form.name, remark: form.remark })
      ElMessage.success('已更新角色信息')
    } else {
      const id = await createRole({ code: form.code, name: form.name, remark: form.remark })
      ElMessage.success('角色已创建，接着勾权限')
      formVisible.value = false
      await loadRoles()
      const created = roles.value.find((r) => r.id === Number(id))
      if (created) await select(created)
      return
    }
    formVisible.value = false
    await loadRoles()
    const keep = roles.value.find((r) => r.id === current.value.id)
    if (keep) await select(keep)
  } finally {
    formSaving.value = false
  }
}

async function onDeleteRole() {
  await ElMessageBox.confirm(
    `确定删除角色「${current.value.name}」吗？该角色的权限配置会一并清空，不可恢复。`,
    '删除角色',
    { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }
  )
  await deleteRole(current.value.id)
  ElMessage.success('角色已删除')
  await loadRoles()
  const first = roles.value.find((r) => !r.wildcard) || roles.value[0]
  if (first) await select(first)
  else current.value = null
}

onMounted(async () => {
  loading.value = true
  try {
    modules.value = await roleMeta()
    dataScopes.value = (await roleDataScopes()) || []
    await loadRoles()
    const first = roles.value.find((r) => !r.wildcard) || roles.value[0]
    if (first) await select(first)
  } finally {
    loading.value = false
  }
})
</script>

<style scoped>
.role-page .page-desc .warn {
  color: var(--el-color-warning);
  margin-left: 6px;
}
.role-page .page-desc .warn::before {
  content: '⚠ ';
}

.layout {
  display: flex;
  gap: 16px;
  align-items: flex-start;
}

/* 左栏 */
.role-list {
  width: 232px;
  flex: none;
  border: 1px solid var(--el-border-color-light);
  border-radius: 8px;
  overflow: hidden auto;
  max-height: calc(100vh - 300px);
  background: #fff;
}
.list-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 12px;
  font-size: 13px;
  color: var(--el-text-color-secondary);
  border-bottom: 1px solid var(--el-border-color-lighter);
  position: sticky;
  top: 0;
  z-index: 1;
  background: #fff;
}
.role-item {
  padding: 10px 12px;
  cursor: pointer;
  border-left: 3px solid transparent;
  transition: background 0.15s;
}
.role-item + .role-item {
  border-top: 1px solid var(--el-border-color-lighter);
}
.role-item:hover {
  background: var(--el-fill-color-light);
}
.role-item.active {
  background: var(--el-color-primary-light-9);
  border-left-color: var(--el-color-primary);
}
.ri-top {
  display: flex;
  align-items: center;
  gap: 6px;
}
.ri-name {
  font-size: 14px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}
.ri-sub {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 4px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.ri-sub .code {
  font-family: ui-monospace, Menlo, Consolas, monospace;
  letter-spacing: 0.02em;
}
.list-empty {
  padding: 24px 12px;
  text-align: center;
  font-size: 13px;
  color: var(--el-text-color-placeholder);
}

/* 右栏 */
.matrix-wrap {
  flex: 1;
  min-width: 0;
  border: 1px solid var(--el-border-color-light);
  border-radius: 8px;
  background: #fff;
}
.matrix-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 14px;
  border-bottom: 1px solid var(--el-border-color-lighter);
  flex-wrap: wrap;
}
.mh-left {
  display: flex;
  align-items: center;
  gap: 8px;
}
.mh-name {
  font-size: 15px;
  font-weight: 600;
}
.mh-code {
  font-family: ui-monospace, Menlo, Consolas, monospace;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  background: var(--el-fill-color-light);
  padding: 1px 6px;
  border-radius: 4px;
}
.mh-count {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.mh-ops {
  display: flex;
  gap: 8px;
}
.mh-scope {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding-left: 10px;
  margin-left: 2px;
  border-left: 1px solid var(--el-border-color-lighter);
}
.mh-scope-label {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  white-space: nowrap;
}
.wildcard-tip {
  margin: 12px 14px 0;
}

.table-scroll {
  overflow-x: auto;
  padding: 12px 14px 4px;
}
.perm-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}
.perm-table th,
.perm-table td {
  border: 1px solid var(--el-border-color-lighter);
  padding: 7px 6px;
  text-align: center;
  white-space: nowrap;
}
.perm-table thead th {
  background: var(--el-fill-color-light);
  font-weight: 600;
  color: var(--el-text-color-regular);
  font-size: 12px;
}
.perm-table .mod-col {
  text-align: left;
  padding-left: 12px;
  min-width: 176px;
}
/* 模块分组：第一行加一条粗线 + 模块名，视觉上把子模块归到一起 */
.perm-table tr.group-start td {
  border-top: 2px solid var(--el-border-color);
}
.grp {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 2px;
}
.grp-name {
  font-size: 12px;
  font-weight: 600;
  color: var(--el-color-primary);
  letter-spacing: 0.02em;
}
.grp-all {
  font-size: 11px;
  padding: 0;
  height: auto;
}
.mod-name {
  display: block;
  font-weight: 500;
}
.mod-code {
  display: block;
  font-family: ui-monospace, Menlo, Consolas, monospace;
  font-size: 11px;
  color: var(--el-text-color-placeholder);
}
.cell.na {
  background: repeating-linear-gradient(
    -45deg,
    var(--el-fill-color-lighter),
    var(--el-fill-color-lighter) 4px,
    #fff 4px,
    #fff 8px
  );
  color: var(--el-text-color-placeholder);
}
.cell.on {
  background: var(--el-color-primary-light-9);
}
.perm-table :deep(.el-checkbox) {
  margin-right: 0;
  height: auto;
}

.matrix-foot {
  padding: 4px 14px 14px;
  font-size: 12px;
  line-height: 1.7;
  color: var(--el-text-color-secondary);
}
.matrix-foot p {
  margin: 4px 0;
}
.matrix-foot code {
  background: var(--el-fill-color-light);
  padding: 0 4px;
  border-radius: 3px;
  font-size: 11px;
}
.foot-note {
  color: var(--el-text-color-placeholder);
}
</style>
