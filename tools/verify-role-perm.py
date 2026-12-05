#!/usr/bin/env python3
"""角色与权限配置接口验证。

覆盖：
  1. 元数据 / 角色列表 / 权限读取
  2. ADMIN 角色权限不可改
  3. 非法权限点被拒（未知模块、未知动作、manage）
  4. 越权调用（engineer / viewer 调配置接口）被拒 1006
  5. 改 engineer 权限 → 重新登录后生效，再改回来
  6. 新建角色 → 配权限 → 删除；有用户绑定时删除被拒
"""
import json
import sys
import urllib.request
import urllib.error

# 用法：python3 tools/verify-role-perm.py [BASE_URL]
BASE = sys.argv[1] if len(sys.argv) > 1 else 'http://127.0.0.1:18202'
OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}))


def call(method, path, token=None, body=None):
    data = json.dumps(body).encode() if body is not None else None
    headers = {}
    if data:
        headers['Content-Type'] = 'application/json'
    if token:
        headers['Authorization'] = 'Bearer ' + token
    req = urllib.request.Request(BASE + path, data=data, headers=headers, method=method)
    try:
        with OPENER.open(req, timeout=20) as r:
            return json.loads(r.read())
    except urllib.error.HTTPError as e:
        try:
            return json.loads(e.read())
        except Exception:
            return {'code': e.code}


def login(u, p):
    r = call('POST', '/api/system/auth/login', body={'username': u, 'password': p})
    if r.get('code') != 0:
        raise SystemExit('登录失败 %s: %s' % (u, r))
    return r['data']['token']



def probe_export(token):
    """导出口是二进制：拿到 PK 头说明放行，拿到 JSON 说明被拦。"""
    req = urllib.request.Request(BASE + '/api/maintenance/works/export',
                                 headers={'Authorization': 'Bearer ' + token}, method='GET')
    try:
        with OPENER.open(req, timeout=20) as r:
            body = r.read()
            if body[:2] == b'PK':
                return 'xlsx'
            try:
                return 'deny:%s' % json.loads(body).get('code')
            except Exception:
                return 'other'
    except urllib.error.HTTPError as e:
        body = e.read()
        try:
            return 'deny:%s' % json.loads(body).get('code')
        except Exception:
            return 'http:%d' % e.code


ok_count = 0
fail = []


def check(name, cond, detail=''):
    global ok_count
    if cond:
        ok_count += 1
        print('  ✓ %s %s' % (name, detail))
    else:
        fail.append(name)
        print('  ✗ %s %s' % (name, detail))


admin = login('admin', 'Admin@123')
eng = login('engineer', 'Test@123')
viewer = login('viewer', 'View@123')

# 改权限/建角色都要求管理密码，先让 admin 会话进入管理态（30 分钟）
r = call('POST', '/api/system/manage-auth/verify', admin, {'password': 'Manage@123'})
if r.get('code') != 0:
    raise SystemExit('管理密码校验失败：%s' % r)
print('管理态已就绪\n')

print('1. 元数据与角色列表')
meta = call('GET', '/api/system/roles/meta', admin)
mods = meta['data']
check('模块数 8', len(mods) == 8, '实际 %d' % len(mods))
codes = [m['code'] for m in mods]
check('模块编码齐全', codes == ['maintenance', 'training', 'contract', 'project',
                             'schedule', 'doc', 'equipment', 'system'], str(codes))
sys_mod = [m for m in mods if m['code'] == 'system'][0]
check('system 用 4 个专用动作', [a['code'] for a in sys_mod['actions']] == ['archive', 'job', 'user', 'audit'],
      str([a['code'] for a in sys_mod['actions']]))
mt = [m for m in mods if m['code'] == 'maintenance'][0]
check('maintenance 有 import + template',
      'import' in [a['code'] for a in mt['actions']] and 'template' in [a['code'] for a in mt['actions']])

roles = call('GET', '/api/system/roles', admin)['data']
bycode = {r['code']: r for r in roles}
check('三个内置角色', set(['ADMIN', 'ENGINEER', 'OPERATOR']) <= set(bycode))
check('ADMIN 是通配', bycode['ADMIN']['wildcard'] is True)
check('ENGINEER 非通配', bycode['ENGINEER']['wildcard'] is False)
check('角色带用户数', int(bycode['ENGINEER']['userCount']) >= 1, 'engineer 用户数=%s' % bycode['ENGINEER']['userCount'])

print('2. 权限读取')
p = call('GET', '/api/system/roles/%d/perms' % int(bycode['ENGINEER']['id']), admin)['data']
# 7 模块 × (view+write+export) = 21，+ system:archive/job = 23，
# + contract/project 的 amount/contact 各 2 = 27
check('engineer 权限 27 项', len(p['perms']) == 27, '实际 %d' % len(p['perms']))
check('engineer 无 delete', not any(x.endswith(':delete') for x in p['perms']))

print('3. ADMIN 权限不可改')
r = call('PUT', '/api/system/roles/%d/perms' % int(bycode['ADMIN']['id']), admin, {'perms': ['maintenance:view']})
check('拒绝修改 ADMIN', r.get('code') == 1001, str(r.get('message')))

print('4. 非法权限点被拒')
for bad, desc in [(['nope:view'], '未知模块'), (['maintenance:fly'], '未知动作'),
                  (['maintenance:manage'], '历史 manage 动作'), (['maintenance'], '缺冒号')]:
    r = call('PUT', '/api/system/roles/%d/perms' % int(bycode['ENGINEER']['id']), admin, {'perms': bad})
    check('拒绝 ' + desc, r.get('code') == 1001, str(r.get('message')))

print('5. 越权调用')
for name, tok in [('engineer', eng), ('viewer', viewer)]:
    r = call('GET', '/api/system/roles', tok)
    check('%s 不能读角色列表' % name, r.get('code') == 1006, str(r.get('code')))
    r = call('PUT', '/api/system/roles/%d/perms' % int(bycode['OPERATOR']['id']), tok, {'perms': []})
    check('%s 不能改权限' % name, r.get('code') == 1006, str(r.get('code')))

print('6. 改 engineer 权限 → 生效 → 还原')
eng_id = int(bycode['ENGINEER']['id'])
orig = p['perms']
new_perms = [x for x in orig if x != 'maintenance:export'] + ['contract:delete']
r = call('PUT', '/api/system/roles/%d/perms' % eng_id, admin, {'perms': new_perms})
check('保存成功', r.get('code') == 0, str(r.get('message')))

after = call('GET', '/api/system/roles/%d/perms' % eng_id, admin)['data']['perms']
check('落库条数一致', len(after) == len(set(new_perms)), '%d vs %d' % (len(after), len(set(new_perms))))
check('export 已移除', 'maintenance:export' not in after)
check('contract:delete 已加入', 'contract:delete' in after)

# 权限写在 JWT 里：旧令牌仍带 export，重新登录后才是新权限
check('旧令牌仍可导出（JWT 内嵌）', probe_export(eng) == 'xlsx', probe_export(eng))
eng2 = login('engineer', 'Test@123')
new_tok_perms = call('GET', '/api/system/auth/me', eng2)['data']['perms']
check('重新登录后 export 被收回', probe_export(eng2).startswith('deny'), probe_export(eng2))
check('重新登录后 contract:delete 生效', 'contract:delete' in new_tok_perms,
      '共 %d 项' % len(new_tok_perms))

r = call('PUT', '/api/system/roles/%d/perms' % eng_id, admin, {'perms': orig})
check('已还原', r.get('code') == 0)

print('7. 角色增删')
import random
import string
SUFFIX = ''.join(random.choice(string.ascii_uppercase) for _ in range(4))
CODE = 'AUD' + SUFFIX
TMP_USER = 'tmp_perm_' + SUFFIX.lower()
r = call('POST', '/api/system/roles', admin, {'code': CODE, 'name': '审计员', 'remark': '只读审计'})
check('新建角色', r.get('code') == 0, str(r.get('message')))
new_id = r.get('data')
r = call('POST', '/api/system/roles', admin, {'code': CODE, 'name': '重复'})
check('重复编码被拒', r.get('code') == 1009, str(r.get('message')))
r = call('POST', '/api/system/roles', admin, {'code': 'ADMIN', 'name': '撞内置'})
check('撞内置编码被拒', r.get('code') == 1001, str(r.get('message')))

r = call('PUT', '/api/system/roles/%d/perms' % int(new_id), admin,
         {'perms': ['maintenance:view', 'maintenance:export', 'system:audit']})
check('新角色配权限', r.get('code') == 0, str(r.get('message')))
np = call('GET', '/api/system/roles/%d/perms' % int(new_id), admin)['data']['perms']
check('新角色权限 3 项', len(np) == 3, str(np))

r = call('PUT', '/api/system/roles/%d' % int(new_id), admin, {'name': '审计员（改）', 'remark': ''})
check('改名成功', r.get('code') == 0, str(r.get('message')))

# 自定义角色 + 绑一个账号，验证「有用户就不能删」
r = call('POST', '/api/system/roles', admin, {'code': 'TMP' + CODE[3:], 'name': '临时角色', 'remark': ''})
tmp_role = int(r.get('data'))
r = call('POST', '/api/system/users', admin, {
    'username': TMP_USER, 'realName': '临时账号', 'post': '测试',
    'password': 'Test@123', 'status': 1, 'roleIds': [tmp_role]
})
check('建临时账号绑定临时角色', r.get('code') == 0, str(r.get('message')))
tmp_uid = int(r.get('data'))
r = call('DELETE', '/api/system/roles/%d' % tmp_role, admin)
check('删有用户的角色被拒', r.get('code') == 1009, str(r.get('message')))
# 把账号换回「仅查看」档，再删角色
r = call('PUT', '/api/system/users/%d' % tmp_uid, admin, {
    'username': TMP_USER, 'realName': '临时账号', 'post': '测试',
    'status': 1, 'roleIds': [int(bycode['OPERATOR']['id'])]
})
check('账号换回仅查看档', r.get('code') == 0, str(r.get('message')))
r = call('DELETE', '/api/system/roles/%d' % tmp_role, admin)
check('解绑后可以删', r.get('code') == 0, str(r.get('message')))
r = call('DELETE', '/api/system/roles/%d' % int(bycode['ADMIN']['id']), admin)
check('删内置角色被拒', r.get('code') == 1001, str(r.get('message')))
r = call('DELETE', '/api/system/roles/%d' % int(new_id), admin)
check('删空角色成功', r.get('code') == 0, str(r.get('message')))
r = call('GET', '/api/system/roles/%d/perms' % int(new_id), admin)
check('删后查不到', r.get('code') == 1008, str(r.get('code')))

print()
print('通过 %d 项，失败 %d 项' % (ok_count, len(fail)))
if fail:
    print('失败：', fail)
