#!/usr/bin/env python3
"""
给「点检」模块造一套最小可用演示数据（幂等，重复跑不重复建）。

为什么需要它：DataSeeder 只播账号/角色/部门，点检要看到界面必须有
设备 + 模板 + 版本 + 条目 + 一条待办任务。少了任一层，移动端只能看空态。

覆盖六类控件，正好把移动端 Execute 的每个分支都点亮：
  CHECK 勾选 / NUMBER 数值带上下限 / TEXT 文本 / PHOTO 拍照 / SINGLE 单选 / MULTI 多选

用法：
  python3 tools/seed-demo.py                       # 默认 127.0.0.1:8087
  PM_BASE=http://192.168.1.63:18183/api python3 tools/seed-demo.py
"""
import json
import os
import urllib.error
import urllib.request
from datetime import datetime, timedelta

BASE = os.environ.get('PM_BASE', 'http://127.0.0.1:8087/api')
USER = os.environ.get('PM_USER', 'admin')
PWD = os.environ.get('PM_PWD', 'Admin@123')


def parse_dt(s, default):
    """后端返回 'yyyy-MM-dd HH:mm:ss'；空值表示立即生效，用 datetime.min 当作已生效。"""
    if not s:
        return datetime.min
    try:
        return datetime.fromisoformat(str(s).replace(' ', 'T'))
    except ValueError:
        return default


def call(path, data=None, token=None, method=None):
    body = json.dumps(data).encode() if data is not None else None
    req = urllib.request.Request(BASE + path, data=body, method=method or ('POST' if body else 'GET'))
    req.add_header('Content-Type', 'application/json')
    if token:
        req.add_header('Authorization', 'Bearer ' + token)
    try:
        with urllib.request.urlopen(req, timeout=20) as r:
            return json.loads(r.read().decode())
    except urllib.error.HTTPError as e:
        return {'code': -e.code, 'message': e.read().decode()[:300]}


def need(resp, what):
    if resp.get('code') != 0:
        raise SystemExit(f'[seed] {what} 失败: {resp.get("message") or resp}')
    return resp.get('data')


def main():
    tok = need(call('/system/auth/login', {'username': USER, 'password': PWD}), '登录')['token']
    print(f'[seed] 已登录 {USER} @ {BASE}')

    # 1) 分类：设备必须挂分类，编号前缀也来自它
    cats = need(call('/equipment/categories/tree', token=tok), '查分类') or []
    cat = next((c for c in cats if c.get('code') == 'DEMO_AC'), None)
    if not cat:
        cid = need(call('/equipment/categories', {
            'code': 'DEMO_AC', 'name': '空调机组（演示）', 'system': 'HVAC',
            'abbr': 'DEMO', 'sort': 99, 'active': 1, 'remark': 'seed-demo 脚本创建'
        }, token=tok), '建分类')
        print(f'[seed] 建分类 id={cid}')
        cat = {'id': cid, 'code': 'DEMO_AC'}
    else:
        print(f'[seed] 分类已存在 id={cat["id"]}')

    # 2) 位置：设备必须挂位置（后端报「请选择设备所在位置」）
    locs = need(call('/equipment/locations/tree', token=tok), '查位置') or []
    loc = next((x for x in locs if x.get('code') == 'DEMO-L1'), None)
    if not loc:
        lid = need(call('/equipment/locations', {
            'code': 'DEMO-L1', 'name': '1F 空调机房', 'parentId': 0, 'level': 'ROOM',
            'sort': 99, 'active': 1, 'remark': 'seed-demo 脚本创建'
        }, token=tok), '建位置')
        print(f'[seed] 建位置 id={lid}')
        loc = {'id': lid}
    else:
        print(f'[seed] 位置已存在 id={loc["id"]}')

    # 3) 设备
    page = need(call('/equipment/assets?page=1&size=200', token=tok), '查设备') or {}
    asset = next((a for a in (page.get('list') or []) if a.get('eqpNo') == 'DEMO-EQP-0001'), None)
    if not asset:
        aid = need(call('/equipment/assets', {
            'eqpNo': 'DEMO-EQP-0001', 'name': '1F 空调机组 AHU-01',
            'categoryId': cat['id'], 'system': 'HVAC', 'locationId': loc['id'],
            'installPlace': '1F 空调机房', 'brand': '演示', 'model': 'AHU-1000',
            'status': 'IN_USE', 'critical': 'B'
        }, token=tok), '建设备')
        print(f'[seed] 建设备 id={aid}')
        asset = {'id': aid, 'eqpNo': 'DEMO-EQP-0001'}
    else:
        print(f'[seed] 设备已存在 id={asset["id"]}')

    # 4) 模板 + 版本 + 条目 + 发布
    tpls = need(call('/inspection/templates?page=1&size=100', token=tok), '查模板') or {}
    tpl = next((t for t in (tpls.get('list') or []) if t.get('code') == 'DEMO-AC-M'), None)
    if not tpl:
        tpl_id = need(call('/inspection/templates', {
            'code': 'DEMO-AC-M', 'name': '空调机组月度点检（演示）', 'remark': 'seed-demo 脚本创建'
        }, token=tok), '建模板')
        print(f'[seed] 建模板 id={tpl_id}')
    else:
        tpl_id = tpl['id']
        print(f'[seed] 模板已存在 id={tpl_id}')

    vers = need(call(f'/inspection/templates/{tpl_id}/versions', token=tok), '查版本') or []
    # 只认「已发布且已到生效时间」的版本。publish 不传 effectiveFrom 默认次日 00:00，
    # 当天建的模板当天用不了，会卡在「还没有生效的已发布版本」。
    now = datetime.now()
    effective = [v for v in vers
                 if v.get('status') == 'PUBLISHED' and parse_dt(v.get('effectiveFrom'), now) <= now]
    if effective:
        ver_id = effective[0]['id']
        print(f'[seed] 已有生效版本 id={ver_id}')
    else:
        draft = next((v for v in vers if v.get('editable')), None)
        if draft:
            ver_id = draft['id']
            print(f'[seed] 复用草稿版本 id={ver_id}')
        else:
            # 这个接口没有请求体，必须显式 POST，否则会命中同路径的 GET（返回版本列表）
            ver_id = need(call(f'/inspection/templates/{tpl_id}/versions', {}, token=tok,
                               method='POST'), '建版本')
            print(f'[seed] 建版本 id={ver_id}')

        items = [
            {'itemName': '机组外观是否完好', 'itemType': 'CHECK', 'judgeType': 'NORMAL',
             'required': 1, 'groupName': '外观检查', 'sortNo': 1},
            {'itemName': '出风温度', 'itemType': 'NUMBER', 'judgeType': 'RANGE',
             'unit': '℃', 'numPrecision': 1, 'minVal': 16, 'maxVal': 26,
             'required': 1, 'groupName': '运行参数', 'sortNo': 2},
            {'itemName': '机组运行声音描述', 'itemType': 'TEXT', 'judgeType': 'NONE',
             'required': 0, 'groupName': '运行参数', 'sortNo': 3},
            {'itemName': '现场运行照片', 'itemType': 'PHOTO', 'judgeType': 'NONE',
             'required': 0, 'photoRequired': 1, 'groupName': '现场记录', 'sortNo': 4},
            {'itemName': '运行模式', 'itemType': 'SINGLE', 'judgeType': 'OPTION',
             'options': [{'v': '制冷', 'ok': True}, {'v': '制热', 'ok': False}, {'v': '送风', 'ok': True}],
             'required': 1, 'groupName': '运行参数', 'sortNo': 5},
            {'itemName': '发现的问题（可多选）', 'itemType': 'MULTI', 'judgeType': 'NONE',
             'options': [{'v': '异响', 'ok': False}, {'v': '漏水', 'ok': False},
                         {'v': '振动大', 'ok': False}, {'v': '无异常', 'ok': True}],
             'required': 0, 'groupName': '现场记录', 'sortNo': 6},
        ]
        need(call(f'/inspection/templates/versions/{ver_id}/items', items, token=tok,
                  method='PUT'), '写条目')
        # 日期格式跟后端全局 ObjectMapper 一致（'yyyy-MM-dd HH:mm:ss'），带 T 会被判「请求体格式错误」
        need(call(f'/inspection/templates/versions/{ver_id}/publish',
                  {'changeNote': 'seed-demo 首次发布',
                   'effectiveFrom': now.strftime('%Y-%m-%d 00:00:00')},
                  token=tok), '发布版本')
        print(f'[seed] 已发布 {len(items)} 个条目')

    # 4) 一条待办任务（手工任务，plan_id 为空，不受槽位唯一约束）
    # 窗口要覆盖「现在」：手工任务默认 08:00–10:00，跑脚本时早就过期，
    # 页面会拦一句「任务当前状态：已超时，需由管理员补录」，流程就断在这。
    tasks = need(call('/inspection/mobile/tasks', token=tok), '查我的任务') or {}
    todo = tasks.get('todo') or []
    mine = next((t for t in todo if 'AHU-01' in (t.get('targetName') or '')), None)
    if mine:
        print(f'[seed] 待办任务已存在 id={mine["id"]} {mine.get("taskNo")}')
        task_id = mine['id']
    else:
        hh1 = (datetime.now() - timedelta(hours=1)).strftime('%H:%M')
        hh2 = (datetime.now() + timedelta(hours=3)).strftime('%H:%M')
        task_id = need(call('/inspection/tasks', {
            'targetId': asset['id'], 'tplId': tpl_id, 'note': 'seed-demo 现场演示任务',
            'windowStart': hh1, 'windowEnd': hh2
        }, token=tok), '建手工任务')
        print(f'[seed] 建待办任务 id={task_id}（窗口 {hh1}–{hh2}）')

    print(json.dumps({'assetId': asset['id'], 'tplId': tpl_id, 'verId': ver_id, 'taskId': task_id},
                     ensure_ascii=False))


if __name__ == '__main__':
    main()
