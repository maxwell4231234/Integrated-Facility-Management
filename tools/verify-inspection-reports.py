#!/usr/bin/env python3
"""点检报表（S7）回归验证：5 张报表口径 + 与任务列表对账 + 导出 + 权限。

覆盖验收断言：
  19  报表完成率与任务列表筛选出的 DONE / 有效任务 一致

用法：
  python3 tools/verify-inspection-reports.py [BASE_URL]
  # 默认 http://127.0.0.1:8089；日期区间可用 PM_REPORT_FROM / PM_REPORT_TO 覆盖（默认 2026-01-01 ~ 2026-12-31）
  # 口令可用 PM_ADMIN_PWD / PM_ENGINEER_PWD / PM_VIEWER_PWD 覆盖
"""
import io
import json
import os
import re
import sys
import urllib.error
import urllib.request
import zipfile
from datetime import datetime

BASE = (sys.argv[1] if len(sys.argv) > 1 else 'http://127.0.0.1:8089').rstrip('/')
ADMIN = ('admin', os.environ.get('PM_ADMIN_PWD', 'Admin@123'))
ENGINEER = ('engineer', os.environ.get('PM_ENGINEER_PWD', 'Test@123'))
VIEWER = ('viewer', os.environ.get('PM_VIEWER_PWD', 'View@123'))
DATE_FROM = os.environ.get('PM_REPORT_FROM', '2026-01-01')
DATE_TO = os.environ.get('PM_REPORT_TO', '2026-12-31')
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


def raw(method, path, token=None, body=None):
    """返回 (status, headers, bytes)"""
    data = json.dumps(body).encode() if body is not None else None
    headers = {}
    if data is not None:
        headers['Content-Type'] = 'application/json'
    if token:
        headers['Authorization'] = 'Bearer ' + token
    req = urllib.request.Request(BASE + '/api' + path, data=data, headers=headers, method=method)
    try:
        with OPENER.open(req, timeout=30) as r:
            return r.status, dict(r.headers), r.read()
    except urllib.error.HTTPError as e:
        return e.code, dict(e.headers), e.read()


def call(method, path, token=None, body=None):
    _, _, b = raw(method, path, token, body)
    try:
        return json.loads(b)
    except Exception:
        return {'code': -1, 'message': b[:200].decode('utf-8', 'ignore')}


def login(u, p):
    r = call('POST', '/system/auth/login', body={'username': u, 'password': p})
    if r.get('code') != 0:
        raise SystemExit('登录失败 %s: %s' % (u, r))
    return r['data']['token']


def data_of(r):
    if r.get('code') != 0:
        raise SystemExit('接口失败: %s' % json.dumps(r, ensure_ascii=False)[:300])
    return r.get('data')


def params(extra=''):
    base = 'dateFrom=%s&dateTo=%s' % (DATE_FROM, DATE_TO)
    return base + (('&' + extra) if extra else '')


def pct(num, den):
    return '—' if den == 0 else '%.1f%%' % (num * 100.0 / den)


def page_all(path, token, size=200):
    out, page = [], 1
    while True:
        d = data_of(call('GET', path + ('&' if '?' in path else '?') + 'page=%d&size=%d' % (page, size), token))
        lst = d.get('list') or []
        out.extend(lst)
        if len(lst) < size or len(out) >= int(d.get('total') or 0):
            break
        page += 1
        if page > 50:
            break
    return out


def main():
    print('== 点检报表（S7）回归：%s（%s ~ %s）==' % (BASE, DATE_FROM, DATE_TO))
    tk_admin = login(*ADMIN)
    tk_eng = login(*ENGINEER)
    tk_viewer = login(*VIEWER)

    # ---------- 任务列表口径基准（断言 19 的对账基准） ----------
    tasks = page_all('/inspection/tasks?dateFrom=%s&dateTo=%s' % (DATE_FROM, DATE_TO), tk_admin)
    valid = [t for t in tasks if t.get('status') != 'VOID']
    done = [t for t in valid if t.get('status') == 'DONE']
    timeout = [t for t in valid if t.get('status') == 'TIMEOUT']
    late_done = [t for t in done if str(t.get('lateFlag')) == '1']

    def parse_dt(s):
        return datetime.strptime(s.replace('T', ' ')[:19], '%Y-%m-%d %H:%M:%S')

    ontime = [t for t in done
              if not t.get('windowEndAt') or not t.get('finishedAt')
              or parse_dt(t['finishedAt']) <= parse_dt(t['windowEndAt'])]
    print('  基准：有效任务 %d，DONE %d，TIMEOUT %d，及时 %d，迟交 DONE %d'
          % (len(valid), len(done), len(timeout), len(ontime), len(late_done)))
    check('基准不为空（区间内有任务数据）', len(valid) > 0, '')

    # 再用接口按状态筛一次（不依赖全量列表）：任务列表口径的 DONE / 全部 / VOID
    done_total = int(data_of(call('GET', '/inspection/tasks?status=DONE&dateFrom=%s&dateTo=%s&page=1&size=1'
                                  % (DATE_FROM, DATE_TO), tk_admin)).get('total') or 0)
    void_total = int(data_of(call('GET', '/inspection/tasks?status=VOID&dateFrom=%s&dateTo=%s&page=1&size=1'
                                  % (DATE_FROM, DATE_TO), tk_admin)).get('total') or 0)
    all_total = int(data_of(call('GET', '/inspection/tasks?dateFrom=%s&dateTo=%s&page=1&size=1'
                                 % (DATE_FROM, DATE_TO), tk_admin)).get('total') or 0)
    check('任务列表按状态筛出 DONE 数 = 基准 DONE', done_total == len(done), '%s vs %s' % (done_total, len(done)))

    # ---------- 1. 点检完成率 ----------
    print('\n[1] 点检完成率（completion）')
    r = call('GET', '/inspection/reports/completion?' + params(), tk_admin)
    check('接口成功', r.get('code') == 0, str(r.get('message')))
    c = r.get('data') or {}
    sm = c.get('summary') or {}
    check('列定义非空且含「完成率」',
          [x.get('label') for x in (c.get('columns') or [])][:4] == ['计划', '应检', '实检', '完成率'],
          str([x.get('label') for x in (c.get('columns') or [])]))
    check('汇总 应检任务 = 有效任务数', int(sm.get('应检任务') or -1) == len(valid),
          '%s vs %s' % (sm.get('应检任务'), len(valid)))
    check('汇总 实检任务 = 任务列表 DONE 数（断言 19）', int(sm.get('实检任务') or -1) == len(done),
          '%s vs %s' % (sm.get('实检任务'), len(done)))
    check('汇总 完成率 = DONE / 有效任务（断言 19）', sm.get('完成率') == pct(len(done), len(valid)),
          '%s vs %s' % (sm.get('完成率'), pct(len(done), len(valid))))
    rows_sum_should = sum(int(x.get('should') or 0) for x in (c.get('rows') or []))
    rows_sum_done = sum(int(x.get('done') or 0) for x in (c.get('rows') or []))
    check('明细行求和 = 汇总（应检 / 实检）',
          rows_sum_should == len(valid) and rows_sum_done == len(done),
          '%s/%s' % (rows_sum_should, rows_sum_done))

    # 再用接口按状态筛一次已在上方取好：done_total / void_total / all_total
    # 注意：Long 型字段被全局 ToStringSerializer 转成了字符串，比较前一律 int()
    check('接口计数复核：DONE / (全部 - VOID) = 汇总完成率',
          int(sm.get('实检任务') or -1) == done_total
          and int(sm.get('应检任务') or -1) == all_total - void_total
          and sm.get('完成率') == pct(done_total, all_total - void_total),
          '%s/%s vs %s/%s' % (sm.get('实检任务'), sm.get('应检任务'), done_total, all_total - void_total))

    # ---------- 2. 及时率 ----------
    print('\n[2] 及时率（timeliness）')
    r = call('GET', '/inspection/reports/timeliness?' + params(), tk_admin)
    c = data_of(r)
    sm = c.get('summary') or {}
    check('汇总 实检 / 及时 = 基准 DONE / 及时',
          int(sm.get('实检任务') or -1) == len(done) and int(sm.get('及时') or -1) == len(ontime),
          '%s/%s vs %s/%s' % (sm.get('实检任务'), sm.get('及时'), len(done), len(ontime)))
    check('汇总 及时率 = 及时 / 实检', sm.get('及时率') == pct(len(ontime), len(done)),
          '%s vs %s' % (sm.get('及时率'), pct(len(ontime), len(done))))
    check('汇总 超时未做 = TIMEOUT 数', int(sm.get('超时未做') or -1) == len(timeout),
          '%s vs %s' % (sm.get('超时未做'), len(timeout)))

    # ---------- 3. 异常统计 ----------
    print('\n[3] 异常统计（abnormal）')
    r = call('GET', '/inspection/reports/abnormal?' + params(), tk_admin)
    c = data_of(r)
    sm = c.get('summary') or {}
    rows = c.get('rows') or []
    sum_rec = sum(int(x.get('records') or 0) for x in rows)
    sum_abn = sum(int(x.get('abnormalRecords') or 0) for x in rows)
    sum_ng = sum(int(x.get('ngItems') or 0) for x in rows)
    check('异常任务率 = 异常任务 / 已检任务',
          sm.get('异常任务率') == pct(int(sm.get('异常任务') or 0), int(sm.get('已检任务') or 0)),
          '%s' % sm.get('异常任务率'))
    check('异常项率 = NG 项数 / 检查项总数',
          sm.get('异常项率') == pct(int(sm.get('NG 项数') or 0), int(sm.get('检查项总数') or 0)),
          '%s' % sm.get('异常项率'))
    check('明细行求和 = 汇总（记录数 / 异常记录 / NG 项）',
          sum_rec == int(sm.get('已检任务') or 0) and sum_abn == int(sm.get('异常任务') or 0)
          and sum_ng == int(sm.get('NG 项数') or 0),
          '%s/%s/%s' % (sum_rec, sum_abn, sum_ng))
    check('带异常单汇总（总数 / 未关闭 / 已关闭）',
          '异常单总数' in sm and '未关闭' in sm and '已关闭' in sm,
          '异常单=%s 未关闭=%s 已关闭=%s' % (sm.get('异常单总数'), sm.get('未关闭'), sm.get('已关闭')))

    # ---------- 4. 超时与漏检明细 ----------
    print('\n[4] 超时与漏检明细（timeout）')
    r = call('GET', '/inspection/reports/timeout?' + params(), tk_admin)
    c = data_of(r)
    sm = c.get('summary') or {}
    rows = c.get('rows') or []
    check('汇总 超时未做 = TIMEOUT 数', int(sm.get('超时未做') or -1) == len(timeout),
          '%s vs %s' % (sm.get('超时未做'), len(timeout)))
    check('汇总 超时完成 = 迟交 DONE 数', int(sm.get('超时完成') or -1) == len(late_done),
          '%s vs %s' % (sm.get('超时完成'), len(late_done)))
    check('明细行数 = 超时未做 + 超时完成', len(rows) == len(timeout) + len(late_done),
          '%s vs %s' % (len(rows), len(timeout) + len(late_done)))
    check('汇总 漏检率 = TIMEOUT / 有效任务', sm.get('漏检率') == pct(len(timeout), len(valid)),
          '%s vs %s' % (sm.get('漏检率'), pct(len(timeout), len(valid))))

    # ---------- 5. 人员工作量 ----------
    print('\n[5] 人员工作量（staff）')
    r = call('GET', '/inspection/reports/staff?' + params(), tk_admin)
    c = data_of(r)
    sm = c.get('summary') or {}
    rows = c.get('rows') or []
    sum_task = sum(int(x.get('taskCnt') or 0) for x in rows)
    sum_done = sum(int(x.get('doneCnt') or 0) for x in rows)
    check('汇总 任务数 / 实检 = 有效任务 / DONE',
          int(sm.get('任务数') or -1) == len(valid) and int(sm.get('实检') or -1) == len(done),
          '%s/%s vs %s/%s' % (sm.get('任务数'), sm.get('实检'), len(valid), len(done)))
    check('明细行求和 = 汇总（任务数 / 实检）',
          sum_task == len(valid) and sum_done == len(done),
          '%s/%s' % (sum_task, sum_done))

    # ---------- 6. 导出 ----------
    print('\n[6] Excel 导出')
    st, hd, body = raw('GET', '/inspection/reports/completion/export?' + params(), tk_admin)
    check('导出返回 200 且不是 JSON 错误', st == 200 and body[:2] == b'PK', 'http=%s magic=%r' % (st, body[:2]))
    cd = hd.get('Content-Disposition', '') or hd.get('content-disposition', '')
    check('响应头带文件名（UTF-8 编码）', "filename*=UTF-8''" in cd, cd[:90])
    try:
        z = zipfile.ZipFile(io.BytesIO(body))
        names = z.namelist()
        # EasyExcel 导出是 inlineStr：表头直接写在 worksheet xml 里，不在 sharedStrings
        xml = ''
        for n in names:
            if n.endswith('.xml') and ('sheet' in n or 'sharedStrings' in n):
                xml += z.read(n).decode('utf-8', 'ignore')
        labels = ['计划', '应检', '实检', '完成率', '超时', '未完成']
        missing = [l for l in labels if l not in xml]
        check('表头列与页面列一致（%s）' % '、'.join(labels), not missing, '缺：%s' % missing if missing else '')
        check('xlsx 内含工作表', any('sheet' in n for n in names), str(names[:4]))
    except Exception as e:
        check('xlsx 可解析', False, str(e))

    # ---------- 7. 权限与参数校验 ----------
    print('\n[7] 权限与参数校验')
    r = call('GET', '/inspection/reports/completion?' + params(), tk_viewer)
    check('viewer（仅 view）可看报表', r.get('code') == 0, str(r.get('code')))
    st, _, body = raw('GET', '/inspection/reports/completion/export?' + params(), tk_viewer)
    try:
        j = json.loads(body)
        vcode = j.get('code')
    except Exception:
        vcode = 'not-json'
    check('viewer 无 export → 1006', vcode == 1006, str(vcode))
    st, _, body = raw('GET', '/inspection/reports/completion/export?' + params(), tk_eng)
    check('engineer（含 export）导出成功', st == 200 and body[:2] == b'PK', 'http=%s' % st)
    r = call('GET', '/inspection/reports/nope?' + params(), tk_admin)
    check('未知报表类型 → 13014', r.get('code') == 13014, str(r.get('code')))
    r = call('GET', '/inspection/reports/completion?dateFrom=2026-12-31&dateTo=2026-12-01', tk_admin)
    check('日期反了 → 13014', r.get('code') == 13014, str(r.get('code')))

    print('\n== 汇总：%d 项通过，%d 项失败 ==' % (ok_count, len(fail)))
    if fail:
        print('失败：' + '；'.join(fail))
        sys.exit(1)


if __name__ == '__main__':
    main()
