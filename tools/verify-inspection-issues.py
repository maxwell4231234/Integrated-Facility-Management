#!/usr/bin/env python3
"""点检异常处理（S6）回归验证：状态机全链路 / 权限分档 / 自动建单 / 设备履历 / 超期升级。

覆盖验收断言：
  10  数值超上限判 NG 并自动建异常单（提交记录 → ins_issue 恰好一张，重放不重复建）
  15  OPEN→ACK→PROCESSING→RESOLVED→CLOSED 全通；非法迁移返回 13011
  16  关闭异常无 audit 权限返回 1006
  17  记录提交后设备履历多一条 CHECK

用法：
  python3 tools/verify-inspection-issues.py [BASE_URL]
  # 默认 http://127.0.0.1:8089；口令可用 PM_ADMIN_PWD / PM_VIEWER_PWD 覆盖
"""
import json
import os
import sys
import urllib.error
import urllib.request
import uuid
from datetime import datetime, timedelta

BASE = (sys.argv[1] if len(sys.argv) > 1 else 'http://127.0.0.1:8089').rstrip('/')
ADMIN = ('admin', os.environ.get('PM_ADMIN_PWD', 'Admin@123'))
VIEWER = ('viewer', os.environ.get('PM_VIEWER_PWD', 'View@123'))
OPENER = urllib.request.build_opener(urllib.request.ProxyHandler({}))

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


def call(method, path, token=None, body=None):
    data = json.dumps(body).encode() if body is not None else None
    headers = {}
    if data is not None:
        headers['Content-Type'] = 'application/json'
    if token:
        headers['Authorization'] = 'Bearer ' + token
    req = urllib.request.Request(BASE + '/api' + path, data=data, headers=headers, method=method)
    try:
        with OPENER.open(req, timeout=20) as r:
            return json.loads(r.read())
    except urllib.error.HTTPError as e:
        try:
            return json.loads(e.read())
        except Exception:
            return {'code': e.code}


def login(u, p):
    r = call('POST', '/system/auth/login', body={'username': u, 'password': p})
    if r.get('code') != 0:
        raise SystemExit('登录失败 %s: %s' % (u, r))
    return r['data']['token']


def data_of(r):
    if r.get('code') != 0:
        raise SystemExit('接口失败: %s' % json.dumps(r, ensure_ascii=False)[:300])
    return r.get('data')


def stamp():
    return datetime.now().strftime('%H%M%S')


def main():
    print('== 点检异常处理（S6）回归：%s ==' % BASE)
    tk_admin = login(*ADMIN)
    tk_viewer = login(*VIEWER)

    # ---------- 准备：取一台在用设备 ----------
    assets = data_of(call('GET', '/equipment/assets?page=1&size=50', tk_admin)).get('list') or []
    asset = next((a for a in assets if a.get('status') == 'IN_USE' and a.get('active') == 1), None)
    if not asset:
        raise SystemExit('没有在用设备，无法联调（先在设备台账建一台 IN_USE 设备）')
    asset_id = int(asset['id'])
    print('  设备：%s（id=%s）' % (asset.get('name'), asset_id))

    # ---------- 1. 人工上报 ----------
    print('\n[1] 人工上报 + 建单日志')
    t = stamp()
    r = call('POST', '/inspection/issues', tk_admin, {
        'targetId': asset_id, 'title': '[S6SMK] 现场异响 ' + t,
        'description': '点检项无异常但设备异响', 'level': 'HIGH'})
    check('人工上报返回成功', r.get('code') == 0, str(r.get('message')))
    issue = r.get('data') or {}
    iid = issue.get('id')
    check('单号形如 YC-yyyyMMdd-0001', str(issue.get('issueNo', '')).startswith('YC-'), issue.get('issueNo'))
    check('初始状态 OPEN / 来源 MANUAL / 等级 HIGH',
          issue.get('status') == 'OPEN' and issue.get('source') == 'MANUAL' and issue.get('level') == 'HIGH',
          '%s/%s/%s' % (issue.get('status'), issue.get('source'), issue.get('level')))
    check('默认要求完成时间已给（建单 +24h）', bool(issue.get('deadline')), str(issue.get('deadline')))

    detail = data_of(call('GET', '/inspection/issues/%s' % iid, tk_admin))
    check('详情带时间轴 1 条（CREATE）',
          len(detail.get('logs') or []) == 1 and detail['logs'][0].get('action') == 'CREATE',
          str([l.get('action') for l in detail.get('logs') or []]))

    # ---------- 2. 非法迁移 ----------
    print('\n[2] 非法迁移 13011')
    r = call('POST', '/inspection/issues/%s/close' % iid, tk_admin, {'note': '越级关闭'})
    check('OPEN 直接 close → 13011', r.get('code') == 13011, str(r.get('code')))
    r = call('POST', '/inspection/issues/%s/resolve' % iid, tk_admin, {'note': '越级完成'})
    check('OPEN 直接 resolve → 13011', r.get('code') == 13011, str(r.get('code')))

    # ---------- 3. 状态机全链路（断言 15） ----------
    print('\n[3] 状态机全链路（断言 15）')
    r = call('POST', '/inspection/issues/%s/ack' % iid, tk_admin, {'note': '收到，安排处理'})
    d = r.get('data') or {}
    check('ack → ACK，写 ack_at 与受理人',
          r.get('code') == 0 and d.get('status') == 'ACK' and d.get('ackAt') and d.get('assigneeName'),
          '%s ackAt=%s 受理人=%s' % (d.get('status'), d.get('ackAt'), d.get('assigneeName')))

    r = call('POST', '/inspection/issues/%s/start' % iid, tk_admin, {})
    d = r.get('data') or {}
    check('start → PROCESSING', r.get('code') == 0 and d.get('status') == 'PROCESSING', str(d.get('status')))

    r = call('POST', '/inspection/issues/%s/resolve' % iid, tk_admin, {})
    check('resolve 不填处理结果 → 13014', r.get('code') == 13014, str(r.get('code')))
    r = call('POST', '/inspection/issues/%s/resolve' % iid, tk_admin, {'note': '更换轴承，异响消除'})
    d = r.get('data') or {}
    check('resolve → RESOLVED，写 resolved_at',
          r.get('code') == 0 and d.get('status') == 'RESOLVED' and d.get('resolvedAt'),
          '%s resolvedAt=%s' % (d.get('status'), d.get('resolvedAt')))

    r = call('POST', '/inspection/issues/%s/reject' % iid, tk_admin, {})
    check('reject 不填原因 → 13014', r.get('code') == 13014, str(r.get('code')))
    r = call('POST', '/inspection/issues/%s/reject' % iid, tk_admin, {'note': '[S6SMK] 复测仍有异响，退回'})
    d = r.get('data') or {}
    check('reject → PROCESSING（清掉 resolvedAt）',
          r.get('code') == 0 and d.get('status') == 'PROCESSING' and d.get('resolvedAt') is None,
          '%s resolvedAt=%s' % (d.get('status'), d.get('resolvedAt')))

    r = call('POST', '/inspection/issues/%s/resolve' % iid, tk_admin, {'note': '[S6SMK] 再次处理后复测正常'})
    check('再次 resolve → RESOLVED', r.get('code') == 0 and (r.get('data') or {}).get('status') == 'RESOLVED')

    # ---------- 4. 权限分档（断言 16） ----------
    print('\n[4] 权限分档（断言 16）')
    r = call('POST', '/inspection/issues/%s/close' % iid, tk_viewer, {'note': '只读账号尝试关闭'})
    check('viewer 关闭异常 → 1006（无 audit）', r.get('code') == 1006, str(r.get('code')))
    r = call('POST', '/inspection/issues/%s/close' % iid, tk_admin, {})
    check('close 不填确认意见 → 13014', r.get('code') == 13014, str(r.get('code')))
    r = call('POST', '/inspection/issues/%s/close' % iid, tk_admin, {'note': '[S6SMK] 复核通过，关闭'})
    d = r.get('data') or {}
    check('close → CLOSED，写 closed_at 与 close_note',
          r.get('code') == 0 and d.get('status') == 'CLOSED' and d.get('closedAt')
          and (d.get('closeNote') or '').find('复核通过') >= 0,
          '%s closedAt=%s' % (d.get('status'), d.get('closedAt')))
    r = call('POST', '/inspection/issues/%s/close' % iid, tk_admin, {'note': '再关一次'})
    check('CLOSED 再 close → 13011', r.get('code') == 13011, str(r.get('code')))

    logs = (data_of(call('GET', '/inspection/issues/%s' % iid, tk_admin)).get('logs') or [])
    check('时间轴 7 条（CREATE/ACK/START/RESOLVE/REJECT/RESOLVE/CLOSE）',
          [l.get('action') for l in logs] == ['CREATE', 'ACK', 'START', 'RESOLVE', 'REJECT', 'RESOLVE', 'CLOSE'],
          str([l.get('action') for l in logs]))

    # ---------- 5. 超期升级（S6-07） ----------
    print('\n[5] 超期升级作业')
    r = call('POST', '/inspection/issues', tk_admin, {
        'targetId': asset_id, 'title': '[S6SMK] 超期升级测试 ' + t, 'level': 'UNDEFINED-LEVEL'})
    # 等级非法 → 13014；顺手验证校验
    check('非法等级 → 13014', r.get('code') == 13014, str(r.get('code')))
    r = call('POST', '/inspection/issues', tk_admin, {
        'targetId': asset_id, 'title': '[S6SMK] 超期升级测试 ' + t, 'level': 'MEDIUM'})
    iid2 = (r.get('data') or {}).get('id')
    past = (datetime.now() - timedelta(days=2)).strftime('%Y-%m-%d %H:%M:%S')
    call('POST', '/inspection/issues/%s/ack' % iid2, tk_admin, {'deadline': past, 'note': '承诺时间已过'})
    r = call('POST', '/inspection/jobs/issues/run', tk_admin)
    check('立即跑升级作业返回成功', r.get('code') == 0, str(r.get('data')))
    d2 = data_of(call('GET', '/inspection/issues/%s' % iid2, tk_admin))
    check('超期单 escalated_at 已打标', bool(d2.get('escalatedAt')), str(d2.get('escalatedAt')))
    check('超期单 overdue=true 且时间轴含 ESCALATE',
          d2.get('overdue') is True and any(l.get('action') == 'ESCALATE' for l in d2.get('logs') or []),
          str([l.get('action') for l in d2.get('logs') or []]))

    # ---------- 6. 记录提交自动建单 + 设备履历（断言 10 / 17） ----------
    print('\n[6] NG 自动建单 + 设备履历 CHECK（断言 10 / 17）')
    tpls = data_of(call('GET', '/inspection/templates?page=1&size=50', tk_admin)).get('list') or []
    tpl = next((x for x in tpls if x.get('status') == 'PUBLISHED'), tpls[0] if tpls else None)
    if not tpl:
        raise SystemExit('没有点检模板，无法联调自动建单')
    r = call('POST', '/inspection/tasks', tk_admin, {'targetId': asset_id, 'tplId': int(tpl['id'])})
    task_id = None
    if r.get('code') == 0:
        task_id = r.get('data') if not isinstance(r.get('data'), dict) else (r['data'].get('id') or r['data'].get('taskId'))
    if not task_id:
        raise SystemExit('无法创建手工任务：%s' % json.dumps(r, ensure_ascii=False)[:300])
    task = data_of(call('GET', '/inspection/tasks/%s' % task_id, tk_admin))
    ver_id = task.get('tplVerId')
    items = data_of(call('GET', '/inspection/templates/versions/%s/items' % ver_id, tk_admin)) or []
    answers = []
    ng_item = None
    for it in items:
        if it.get('itemType') == 'NUMBER':
            v = it.get('maxVal') if it.get('maxVal') is not None else 100
            answers.append({'tplItemId': int(it['id']), 'valueNum': float(v) + 10,
                            'remark': '[S6SMK] 数值超上限'})
            ng_item = it
            break
        if it.get('itemType') == 'CHECK':
            answers.append({'tplItemId': int(it['id']), 'valueText': 'ABNORMAL',
                            'remark': '[S6SMK] 勾选异常'})
            ng_item = it
            break
    if not ng_item:
        raise SystemExit('模板项里没有可判 NG 的 NUMBER/CHECK 项：%s' % [i.get('itemType') for i in items])
    # 其余项补齐为合格值（模板项必须全覆盖，不能少传）
    for it in items:
        if any(a['tplItemId'] == int(it['id']) for a in answers):
            continue
        a = {'tplItemId': int(it['id'])}
        if it.get('itemType') == 'NUMBER':
            a['valueNum'] = float(it.get('minVal') if it.get('minVal') is not None else 20)
        elif it.get('itemType') == 'CHECK':
            a['valueText'] = 'OK'
        elif it.get('itemType') == 'PHOTO':
            # 没拍照：photoRequired 的项交给服务端拦截，这里跳过
            continue
        elif it.get('itemType') in ('SINGLE', 'MULTI', 'TEXT'):
            a['valueText'] = 'OK'
        answers.append(a)

    client_id = str(uuid.uuid4())
    started = (datetime.now() - timedelta(minutes=2)).strftime('%Y-%m-%d %H:%M:%S')
    payload = {'taskId': int(task_id), 'clientRecordId': client_id, 'startedAt': started, 'items': answers}
    r = call('POST', '/inspection/records', tk_admin, payload)
    if r.get('code') == 13014 and ng_item.get('itemType') == 'PHOTO':
        raise SystemExit('模板含必拍项，脚本无法构造照片：%s' % r.get('message'))
    check('提交 NG 记录成功且结果 ABNORMAL',
          r.get('code') == 0 and (r.get('data') or {}).get('result') == 'ABNORMAL',
          'code=%s result=%s' % (r.get('code'), (r.get('data') or {}).get('result')))
    rec = r.get('data') or {}
    record_no = rec.get('recordNo')

    listed = data_of(call('GET', '/inspection/issues?taskId=%s&size=50' % task_id, tk_admin)).get('list') or []
    rec_issues = [x for x in listed if x.get('source') == 'RECORD']
    check('一个 NG 项恰好产出一张异常单（source=RECORD，MEDIUM）',
          len(rec_issues) == 1 and rec_issues[0].get('level') == 'MEDIUM'
          and rec_issues[0].get('status') == 'OPEN',
          str([(x.get('issueNo'), x.get('level'), x.get('title')) for x in rec_issues]))
    ng_row = next((it for it in (rec.get('items') or []) if it.get('judge') == 'NG'), {})
    check('异常单 sourceId 指向 NG 明细',
          bool(rec_issues) and str(rec_issues[0].get('sourceId')) == str(ng_row.get('id')),
          'sourceId=%s ngItemId=%s' % (rec_issues[0].get('sourceId') if rec_issues else None, ng_row.get('id')))

    # 幂等重放：同 clientRecordId 再提交一次不会重复建单
    r2 = call('POST', '/inspection/records', tk_admin, payload)
    listed2 = data_of(call('GET', '/inspection/issues?taskId=%s&size=50' % task_id, tk_admin)).get('list') or []
    check('重放同 clientRecordId 不重复建单',
          r2.get('code') == 0 and len([x for x in listed2 if x.get('source') == 'RECORD']) == 1,
          'issues=%d' % len(listed2))

    # 设备履历
    adetail = data_of(call('GET', '/equipment/assets/%s' % asset_id, tk_admin))
    logs = adetail.get('logs') or []
    chk = next((l for l in logs if l.get('type') == 'CHECK' and (l.get('reason') or '').find(record_no or '###') >= 0), None)
    check('设备履历多一条 CHECK（reason 带记录号）', chk is not None,
          '%s | %s' % ((chk or {}).get('typeLabel'), (chk or {}).get('reason')))

    # 人工上报缺设备 → 参数错误
    r = call('POST', '/inspection/issues', tk_admin, {'title': '无设备上报'})
    check('人工上报不指定设备 → 13014', r.get('code') == 13014, str(r.get('code')))

    # ---------- 8. 菜单角标口径（S6-06） ----------
    print('\n[8] 菜单待办角标')
    me = data_of(call('GET', '/system/auth/me', tk_admin))
    uid = int(me['userId'])
    badge = data_of(call('GET', '/inspection/meta/todo-count', tk_admin))
    t1 = int(data_of(call('GET', '/inspection/tasks?status=PENDING&assigneeId=%d&size=1' % uid, tk_admin)).get('total') or 0)
    t2 = int(data_of(call('GET', '/inspection/tasks?status=IN_PROGRESS&assigneeId=%d&size=1' % uid, tk_admin)).get('total') or 0)
    check('角标 todo = 我的待办数（PENDING + IN_PROGRESS）',
          int(badge.get('todo')) == t1 + t2, '%s vs %s+%s' % (badge.get('todo'), t1, t2))
    check('角标 timeout ≤ todo（超时是待办的子集）',
          int(badge.get('timeout')) <= int(badge.get('todo')), '%s ≤ %s' % (badge.get('timeout'), badge.get('todo')))
    all_total = int(data_of(call('GET', '/inspection/issues?size=1', tk_admin)).get('total') or 0)
    closed = int(data_of(call('GET', '/inspection/issues?status=CLOSED&size=1', tk_admin)).get('total') or 0)
    cancelled = int(data_of(call('GET', '/inspection/issues?status=CANCELLED&size=1', tk_admin)).get('total') or 0)
    check('角标 issue = 未关闭异常单数（全量 - CLOSED - CANCELLED）',
          int(badge.get('issue')) == all_total - closed - cancelled,
          '%s vs %s' % (badge.get('issue'), all_total - closed - cancelled))

    print('\n== 汇总：%d 项通过，%d 项失败 ==' % (ok_count, len(fail)))
    if fail:
        print('失败：' + '；'.join(fail))
        sys.exit(1)


if __name__ == '__main__':
    main()
