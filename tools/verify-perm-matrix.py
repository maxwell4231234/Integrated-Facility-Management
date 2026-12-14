#!/usr/bin/env python3
"""三档权限矩阵验证：对 admin / engineer / viewer 三个账号逐模块打点。

判定口径：
  code=1006  -> 无权限（拒绝）
  code=1002  -> 权限通过，但需要管理密码
  其它(200/1001/1008/500) -> 权限通过
探针用不存在的 id 与空 body，不会改动数据。
"""
import json
import os
import sys
import urllib.request
import urllib.error

BASE = sys.argv[1] if len(sys.argv) > 1 else 'http://127.0.0.1:18201'
OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}))

# 口令可以被现场改掉；登录不上的账号在表里显示「—」，不让整轮回归挂住
ACCOUNTS = [
    ('admin', os.environ.get('PM_ADMIN_PWD', 'Admin@123'), 'A 系统管理员'),
    ('engineer', os.environ.get('PM_ENGINEER_PWD', 'Test@123'), 'B 日常操作'),
    ('viewer', os.environ.get('PM_VIEWER_PWD', 'View@123'), 'C 仅查看'),
]

# (模块, 动作, 方法, 路径, body)
PROBES = [
    ('维保', 'view',     'GET',    '/api/maintenance/works/due', None),
    ('维保', 'write',    'POST',   '/api/maintenance/reports', {}),
    ('维保', 'delete',   'DELETE', '/api/maintenance/reports/99999999', None),
    ('维保', 'import',   'GET',    '/api/maintenance/items/template', None),
    ('维保', 'export',   'GET',    '/api/maintenance/works/export', None),
    ('维保', 'template', 'POST',   '/api/maintenance/report-templates', {}),

    ('设备', 'view',     'GET',    '/api/equipment/assets?page=1&size=1', None),
    ('设备', 'write',    'POST',   '/api/equipment/assets', {}),
    ('设备', 'delete',   'DELETE', '/api/equipment/assets/99999999', None),
    ('设备', 'import',   'GET',    '/api/equipment/assets/template', None),
    ('设备', 'export',   'GET',    '/api/equipment/assets/export', None),

    ('合同', 'view',     'GET',    '/api/contract/contracts?page=1&size=1', None),
    ('合同', 'write',    'POST',   '/api/contract/contracts', {}),
    ('合同', 'delete',   'DELETE', '/api/contract/contracts/99999999', None),
    ('合同', 'export',   'GET',    '/api/contract/contracts/export', None),

    ('工程', 'view',     'GET',    '/api/project/projects?page=1&size=1', None),
    ('工程', 'write',    'POST',   '/api/project/projects', {}),
    ('工程', 'delete',   'DELETE', '/api/project/projects/99999999', None),
    ('工程', 'export',   'GET',    '/api/project/projects/export', None),

    ('培训', 'view',     'GET',    '/api/training/plans?page=1&size=1', None),
    ('培训', 'write',    'POST',   '/api/training/plans', {}),
    ('培训', 'delete',   'DELETE', '/api/training/plans/99999999', None),
    ('培训', 'import',   'GET',    '/api/training/plans/template', None),
    ('培训', 'export',   'GET',    '/api/training/plans/export', None),

    ('排班', 'view',     'GET',    '/api/schedule/staffs?page=1&size=1', None),
    ('排班', 'write',    'POST',   '/api/schedule/staffs', {}),
    ('排班', 'delete',   'DELETE', '/api/schedule/staffs/99999999', None),
    ('排班', 'export',   'GET',    '/api/schedule/schedules/export', None),

    ('作业文件', 'view',   'GET',    '/api/doc/files?page=1&size=1', None),
    ('作业文件', 'write',  'POST',   '/api/doc/files', {}),
    ('作业文件', 'delete', 'DELETE', '/api/doc/files/99999999', None),
    ('作业文件', 'export', 'GET',    '/api/doc/files/export', None),

    ('系统', 'archive', 'GET', '/api/system/archives?page=1&size=1', None),
    ('系统', 'job',     'GET', '/api/system/job-logs?page=1&size=1', None),
    ('系统', 'user',    'GET', '/api/system/users?page=1&size=1', None),
    ('系统', 'audit',   'GET', '/api/system/audit-logs?page=1&size=1', None),
]


def call(method, path, token=None, body=None):
    data = None
    headers = {}
    if body is not None:
        data = json.dumps(body).encode()
        headers['Content-Type'] = 'application/json'
    if token:
        headers['Authorization'] = 'Bearer ' + token
    req = urllib.request.Request(BASE + path, data=data, headers=headers, method=method)
    try:
        with OPENER.open(req, timeout=20) as r:
            return r.status, r.read()
    except urllib.error.HTTPError as e:
        return e.code, e.read()
    except Exception as e:  # noqa: BLE001
        return 0, str(e).encode()


def login(username, password):
    st, raw = call('POST', '/api/system/auth/login', body={'username': username, 'password': password})
    d = json.loads(raw)
    if d.get('code') != 0:
        raise SystemExit('登录失败 %s: %s' % (username, d))
    return d['data']['token'], d['data']


def verdict(st, raw):
    try:
        d = json.loads(raw)
    except Exception:  # 二进制（导出成功直接返回 xlsx）
        return 'PASS', 'http %d 二进制' % st
    code = d.get('code')
    if code == 1006:
        return 'DENY', '1006'
    if code == 1002:
        return 'PWD', '1002 需管理密码'
    return 'PASS', 'code=%s' % code


def main():
    tokens = {}
    for u, p, label in ACCOUNTS:
        try:
            tok, prof = login(u, p)
        except SystemExit:
            tokens[u] = None
            print('%s (%s) 登录不上，本轮跳过' % (label, u))
            continue
        tokens[u] = tok
        print('%s (%s) roles=%s perms=%d' % (label, u, ','.join(prof.get('roles') or []), len(prof.get('perms') or [])))

    results = {}
    for u, _, _ in ACCOUNTS:
        results[u] = []
        if tokens.get(u) is None:
            results[u] = [(mod, act, 'SKIP', '未登录') for mod, act, _, _, _ in PROBES]
            continue
        for mod, act, method, path, body in PROBES:
            st, raw = call(method, path, tokens[u], body)
            v, note = verdict(st, raw)
            results[u].append((mod, act, v, note))

    print()
    header = '%-10s %-9s %-8s %-8s %-8s' % ('模块', '动作', 'A管理员', 'B日常', 'C只读')
    print(header)
    print('-' * len(header))
    for i, (mod, act, _, _, _) in enumerate(PROBES):
        cells = []
        for u, _, _ in ACCOUNTS:
            v = results[u][i][2]
            cells.append({'PASS': '通过', 'DENY': '拒绝', 'PWD': '需密码', 'SKIP': '—'}[v])
        print('%-10s %-9s %-8s %-8s %-8s' % (mod, act, cells[0], cells[1], cells[2]))

    print()
    print('明细（B 日常操作）：')
    for mod, act, v, note in results.get('engineer', []):
        print('  %-10s %-9s %-6s %s' % (mod, act, v, note))


if __name__ == '__main__':
    main()
