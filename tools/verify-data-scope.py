#!/usr/bin/env python3
"""批次 5 验证：数据范围（部门 / 角色范围）与字段脱敏。

覆盖：
  1. 部门树 CRUD：建子部门、同名拦截、环路拦截、有下级/有账号不许删
  2. 账号分配部门 → /me 回显部门名
  3. 角色数据范围读写：ALL / DEPT / SELF，非法值被拒，ADMIN 不许改
  4. 数据范围生效：
     - DEPT：只能看到本部门及下级部门的人录的单据（engineer 在维保组，viewer 在上级部门时能看到）
     - SELF：只看自己录的
     - ALL / 管理员：不受限
     - 未分配部门的 DEPT 账号：失败关闭，看不到任何数据
  5. 字段脱敏：
     - 无 contract:amount → 列表与看板的 amount 为 null
     - 有 contract:amount → 金额原值
     - 无 contract:contact → phone 返回 138****5678 形式
     - 导出：有 export 无 amount 时，xlsx 里金额是 ***（不是原值）
  6. 不受数据范围影响的表：设备台账/维保项目等选项源仍可全量读取

用法：
    python3 tools/verify-data-scope.py [BASE_URL]
默认 BASE_URL = http://127.0.0.1:18301
"""
import io
import json
import sys
import urllib.error
import urllib.request
import zipfile

BASE = sys.argv[1] if len(sys.argv) > 1 else 'http://127.0.0.1:18301'
OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}))

ok_count = 0
fail = []


def check(name, cond, detail=''):
    global ok_count
    if cond:
        ok_count += 1
        print('  \u2713 %s %s' % (name, detail))
    else:
        fail.append(name)
        print('  \u2717 %s %s' % (name, detail))


def call(method, path, token=None, body=None):
    data = json.dumps(body).encode() if body is not None else None
    headers = {}
    if data:
        headers['Content-Type'] = 'application/json'
    if token:
        headers['Authorization'] = 'Bearer ' + token
    req = urllib.request.Request(BASE + path, data=data, headers=headers, method=method)
    try:
        with OPENER.open(req, timeout=30) as r:
            return json.loads(r.read())
    except urllib.error.HTTPError as e:
        try:
            return json.loads(e.read())
        except Exception:
            return {'code': e.code}


def raw(path, token):
    """拿二进制（导出），返回 (bytes, 是否 xlsx)"""
    req = urllib.request.Request(BASE + path, headers={'Authorization': 'Bearer ' + token}, method='GET')
    try:
        with OPENER.open(req, timeout=60) as r:
            body = r.read()
            return body, body[:2] == b'PK'
    except urllib.error.HTTPError as e:
        return e.read(), False


def manage_ok(token):
    """部门/角色/用户写操作都要管理密码，按登录会话隔离，验证一次够用"""
    r = call('POST', '/api/system/manage-auth/verify', token, {'password': 'Manage@123'})
    if r.get('code') != 0:
        raise SystemExit('管理密码验证失败：%s' % r)
    return token


def login(u, p):
    r = call('POST', '/api/system/auth/login', body={'username': u, 'password': p})
    if r.get('code') != 0:
        raise SystemExit('登录失败 %s: %s' % (u, r))
    return r['data']['token']


def xlsx_text(body):
    """把 xlsx 里的字符串全捞出来，用来断言导出内容有没有被打码"""
    z = zipfile.ZipFile(io.BytesIO(body))
    out = []
    for name in z.namelist():
        if name.endswith('.xml'):
            out.append(z.read(name).decode('utf-8', 'ignore'))
    return '\n'.join(out)


# ---------------------------------------------------------------- 准备
print('\n== 登录 ==')
admin = login('admin', 'Admin@123')
manage_ok(admin)
engineer = login('engineer', 'Test@123')
viewer = login('viewer', 'View@123')

me_admin = call('GET', '/api/system/auth/me', admin)['data']
check('管理员数据范围 = ALL', me_admin.get('dataScope') == 'ALL', me_admin.get('dataScope'))
check('管理员已挂部门', bool(me_admin.get('deptName')), me_admin.get('deptName'))

print('\n== 部门树 ==')
tree = call('GET', '/api/system/depts', admin)['data']
check('部门树非空', isinstance(tree, list) and len(tree) > 0, '根节点 %d 个' % len(tree))

root = tree[0]
root_id = int(root['id'])
children = root.get('children') or []
check('根部门有下级', len(children) >= 2, '%s 下 %d 个' % (root['name'], len(children)))

# 建一个临时子部门
r = call('POST', '/api/system/depts', admin,
         {'parentId': root_id, 'name': '验证组', 'code': 'VTEST', 'sortNo': 99})
check('新建子部门', r.get('code') == 0, str(r.get('message') or r.get('data')))
tmp_dept = int(r['data'])

r = call('POST', '/api/system/depts', admin, {'parentId': root_id, 'name': '验证组'})
check('同级同名被拒 1009', r.get('code') == 1009, str(r.get('message')))

r = call('PUT', '/api/system/depts/%d' % root_id, admin,
         {'parentId': tmp_dept, 'name': root['name']})
check('上级选自己的下级被拒（防环）', r.get('code') == 1001, str(r.get('message')))

opts = call('GET', '/api/system/depts/options', admin)['data']
check('部门下拉带层级缩进', any('label' in o and o['label'].startswith('\u3000') for o in opts),
      '共 %d 项' % len(opts))

# ---------------------------------------------------------------- 账号挂部门
print('\n== 账号挂部门 ==')
users = call('GET', '/api/system/users?page=1&size=50', admin)['data']['list']
by_name = {u['username']: u for u in users}
eng = by_name.get('engineer')
vw = by_name.get('viewer')
check('engineer / viewer 都在用户列表', eng is not None and vw is not None)
check('engineer 已有部门', bool(eng.get('deptName')), eng.get('deptName'))
eng_dept = int(eng['deptId'])
vw_dept = int(vw['deptId'])

# 把 viewer 换到临时部门下（先记原值，最后还原）
orig_viewer = {
    'id': vw['id'], 'username': vw['username'], 'realName': vw['realName'],
    'post': vw.get('post'), 'phone': vw.get('phone'), 'deptId': vw_dept,
    'roleIds': vw.get('roleIds') or [], 'status': vw.get('status')
}

r = call('PUT', '/api/system/users/%s' % vw['id'], admin,
         dict(orig_viewer, deptId=tmp_dept))
check('把 viewer 调到临时部门', r.get('code') == 0, str(r.get('message')))

r = call('DELETE', '/api/system/depts/%d' % tmp_dept, admin)
check('部门下还有账号时不许删 1009', r.get('code') == 1009, str(r.get('message')))

# ---------------------------------------------------------------- 角色数据范围
print('\n== 角色数据范围 ==')
scopes = call('GET', '/api/system/roles/data-scopes', admin)['data']
codes = [s['code'] for s in scopes]
check('数据范围选项 = ALL/DEPT/SELF', codes == ['ALL', 'DEPT', 'SELF'], str(codes))

roles = call('GET', '/api/system/roles', admin)['data']
role_by_code = {x['code']: x for x in roles}
op_role = role_by_code['OPERATOR']
eng_role = role_by_code['ENGINEER']
adm_role = role_by_code['ADMIN']

r = call('PUT', '/api/system/roles/%s/perms' % adm_role['id'], admin,
         {'perms': [], 'dataScope': 'ALL'})
check('ADMIN 角色不许改（含数据范围）', r.get('code') == 1001, str(r.get('message')))

perm_body = call('GET', '/api/system/roles/%s/perms' % op_role['id'], admin)['data']
orig_op_perms = perm_body['perms']
orig_op_scope = perm_body.get('dataScope')

r = call('PUT', '/api/system/roles/%s/perms' % op_role['id'], admin,
         {'perms': orig_op_perms, 'dataScope': 'BOGUS'})
check('非法数据范围被拒 1001', r.get('code') == 1001, str(r.get('message')))

# ---------------------------------------------------------------- 造数据
print('\n== 造两张合同（admin 一张、engineer 一张）==')


def mk_contract(token, name, amount, phone):
    body = {
        'name': name, 'partyB': '验证供应商', 'type': 'SERVICE',
        'effectiveStart': '2026-01-01', 'effectiveEnd': '2026-12-31',
        'amount': amount, 'payMethod': 'YEAR', 'contact': '张三', 'phone': phone,
    }
    r = call('POST', '/api/contract/contracts', token, body)
    if r.get('code') != 0:
        raise SystemExit('建合同失败：%s' % r)
    return int(r['data'])


cid_admin = mk_contract(admin, 'VERIFY-管理员合同', 111111.00, '13800001111')
cid_eng = mk_contract(engineer, 'VERIFY-工程师合同', 222222.00, '13900002222')
check('两张合同已建', cid_admin and cid_eng, '%s / %s' % (cid_admin, cid_eng))


def visible_names(token):
    r = call('GET', '/api/contract/contracts?page=1&size=200', token)
    if r.get('code') != 0:
        return None
    return [x['name'] for x in r['data']['list']]


def set_op(scope, perms=None):
    body = {'perms': perms if perms is not None else orig_op_perms, 'dataScope': scope}
    return call('PUT', '/api/system/roles/%s/perms' % op_role['id'], admin, body)


# ---------------------------------------------------------------- 数据范围生效
print('\n== 数据范围生效（viewer 挂 OPERATOR 角色）==')

# ALL：两张都看得到
set_op('ALL')
viewer = login('viewer', 'View@123')
names = visible_names(viewer)
check('ALL 范围看得到两张', names is not None and 'VERIFY-管理员合同' in names and 'VERIFY-工程师合同' in names,
      str(len(names) if names else None))

# SELF：只看自己录的（viewer 一张都没录）
set_op('SELF')
viewer = login('viewer', 'View@123')
names = visible_names(viewer)
check('SELF 范围看不到别人录的', names == [], str(names))

# DEPT：viewer 在临时部门（工程管理部的下级），engineer 在维保组（同级）
set_op('DEPT')
viewer = login('viewer', 'View@123')
names = visible_names(viewer)
check('DEPT 范围：临时部门看不到维保组的单', names == [], str(names))

# 把 viewer 挪到根部门 → 根部门含维保组，应该能看到 engineer 的单
r = call('PUT', '/api/system/users/%s' % vw['id'], admin, dict(orig_viewer, deptId=root_id))
check('把 viewer 挪到根部门', r.get('code') == 0, str(r.get('message')))
viewer = login('viewer', 'View@123')
names = visible_names(viewer)
check('DEPT 范围：上级部门能看到下级的单', 'VERIFY-工程师合同' in (names or []),
      '看到 %s' % (names,))
# admin 也在根部门，所以管理员那张本来就该可见——换成「兄弟部门看不到」更有意义，
# 见上面「临时部门看不到维保组的单」那条；这里只断言两张都在
check('DEPT 范围：同部门的数据也可见', 'VERIFY-管理员合同' in (names or []), '')

# engineer 自己在维保组，DEPT 范围只能看到自己的
eng_names = visible_names(engineer)
check('engineer（DEPT 未设，仍是 ALL）看得到两张',
      eng_names is not None and len(eng_names) >= 2, str(len(eng_names) if eng_names else None))

# 管理员不受限
adm_names = visible_names(admin)
check('管理员不受数据范围影响',
      'VERIFY-管理员合同' in adm_names and 'VERIFY-工程师合同' in adm_names, str(len(adm_names)))

# 未分配部门的 DEPT 账号 → 失败关闭
r = call('PUT', '/api/system/users/%s' % vw['id'], admin, dict(orig_viewer, deptId=None))
check('把 viewer 的部门清空', r.get('code') == 0, str(r.get('message')))
viewer = login('viewer', 'View@123')
names = visible_names(viewer)
check('DEPT 但未分配部门 → 看不到任何数据（失败关闭）', names == [], str(names))

# ---------------------------------------------------------------- 脱敏
print('\n== 字段脱敏 ==')

# 先恢复 viewer 到根部门，方便按 DEPT 看得到 engineer 的单
call('PUT', '/api/system/users/%s' % vw['id'], admin, dict(orig_viewer, deptId=root_id))

viewer = login('viewer', 'View@123')
r = call('GET', '/api/contract/contracts/%d' % cid_eng, viewer)
check('viewer 能读到合同详情（DEPT 可见）', r.get('code') == 0, str(r.get('message')))
if r.get('code') == 0:
    d = r['data']
    check('无 contract:amount → 金额为 null', d.get('amount') is None, str(d.get('amount')))
    phone = d.get('phone') or ''
    check('无 contract:contact → 电话打码', '****' in phone, phone)
    contact = d.get('contact') or ''
    check('无 contract:contact → 联系人打码', contact.endswith('*'), contact)

# 给 OPERATOR 开 amount + contact（不碰 view）
granted = list(orig_op_perms) + ['contract:amount', 'contract:contact']
set_op('DEPT', granted)
viewer = login('viewer', 'View@123')
r = call('GET', '/api/contract/contracts/%d' % cid_eng, viewer)
if r.get('code') == 0:
    d = r['data']
    check('有 contract:amount → 金额原值', float(d.get('amount') or 0) == 222222.0, str(d.get('amount')))
    check('有 contract:contact → 电话原值', d.get('phone') == '13900002222', str(d.get('phone')))

# 列表侧同样判
r = call('GET', '/api/contract/contracts?page=1&size=200', viewer)
row = next((x for x in r['data']['list'] if x['name'] == 'VERIFY-工程师合同'), None)
check('列表里金额也按权限给', row is not None and float(row.get('amount') or 0) == 222222.0,
      str(row.get('amount') if row else None))

# 看板合计
dash = call('GET', '/api/contract/dashboard', viewer)
check('看板金额合计可见', dash.get('code') == 0 and dash['data'].get('amountTotal') is not None,
      str((dash.get('data') or {}).get('amountTotal')))

# 收回 amount，但保留 export：导出里必须是 *** 而不是原值
only_export = [p for p in orig_op_perms] + ['contract:export']
set_op('DEPT', only_export)
viewer = login('viewer', 'View@123')
dash = call('GET', '/api/contract/dashboard', viewer)
check('收回 amount 后看板合计为 null', (dash.get('data') or {}).get('amountTotal') is None,
      str((dash.get('data') or {}).get('amountTotal')))

body, is_xlsx = raw('/api/contract/contracts/export', viewer)
check('有 export 权限 → 导出拿到 xlsx', is_xlsx, '%d 字节' % len(body))
if is_xlsx:
    text = xlsx_text(body)
    check('导出文件里金额被打码', '***' in text, '')
    check('导出文件里没有明文金额', '222222' not in text and '111111' not in text, '')

# 恢复 OPERATOR 原样
set_op(orig_op_scope or 'ALL', orig_op_perms)
call('PUT', '/api/system/users/%s' % vw['id'], admin, dict(orig_viewer, deptId=vw_dept))

# ---------------------------------------------------------------- 不受影响的表
print('\n== 不受数据范围影响的公共表 ==')
r = call('GET', '/api/equipment/assets?page=1&size=5', admin)
check('设备台账接口正常（管理员）', r.get('code') == 0, str(r.get('message')))
r = call('GET', '/api/maintenance/items/options', viewer)
check('维保项目选项仍可全量读取（被别的模块引用，不能拦）', r.get('code') == 0, str(r.get('message')))

# ---------------------------------------------------------------- 清理
print('\n== 清理 ==')
for cid in (cid_admin, cid_eng):
    call('POST', '/api/system/manage-auth/verify', admin, {'password': 'Manage@123'})
    r = call('DELETE', '/api/contract/contracts/%d' % cid, admin)
    check('删除验证合同 %d' % cid, r.get('code') == 0, str(r.get('message')))

call('POST', '/api/system/manage-auth/verify', admin, {'password': 'Manage@123'})
r = call('DELETE', '/api/system/depts/%d' % tmp_dept, admin)
check('删除临时部门', r.get('code') == 0, str(r.get('message')))

print('\n通过 %d 项，失败 %d 项' % (ok_count, len(fail)))
if fail:
    print('失败项：' + '、'.join(fail))
sys.exit(1 if fail else 0)
