#!/usr/bin/env python3
"""权限动作拆分：把 @RequirePermission(action="manage") 按语义拆成 write / delete。

规则：
  1. @DeleteMapping 且 action=manage            -> delete（保留管理密码）
  2. 方法名属于高危集（作废/撤回/终止/撤销/回滚/批量重算） -> delete（保留管理密码）
  3. 其余写接口                                  -> write（移除 @RequireManagePassword）
  4. system 模块暂不动（批次 3 单独拆 archive/job/user/audit）
"""
import re
import sys
import pathlib

ROOT = pathlib.Path(__file__).resolve().parents[1] / 'pm-server'

# 高危方法名：作废、撤回、终止、撤销、回滚、批量重算
HIGH_RISK = {
    'unpublish', 'obsolete', 'terminate', 'undo',
    'rollback', 'generate', 'auto', 'reset',
}

# 保留管理密码的写接口：设备状态流转含「报废」，属于台账管理动作，不对日常操作档开放
KEEP_PWD = {
    ('AssetController.java', 'changeStatus'),
}


def annotation_block(lines, idx):
    b0 = idx
    while b0 - 1 >= 0 and lines[b0 - 1].strip().startswith('@'):
        b0 -= 1
    b1 = idx
    while b1 + 1 < len(lines) and lines[b1 + 1].strip().startswith('@'):
        b1 += 1
    return b0, b1


def method_name(lines, b1):
    for j in range(b1 + 1, min(b1 + 8, len(lines))):
        s = lines[j]
        if re.search(r'\b(public|protected)\s', s):
            m = re.search(r'\b(\w+)\s*\(', s)
            if m:
                return m.group(1)
    return '?'


def plan_file(path):
    src = path.read_text(encoding='utf-8')
    lines = src.split('\n')
    edits = []          # (line_idx, new_line)
    drops = set()       # 要删除的行号
    report = []
    for i, line in enumerate(lines):
        if '@RequirePermission(' not in line or 'action = "manage"' not in line:
            continue
        b0, b1 = annotation_block(lines, i)
        block = lines[b0:b1 + 1]
        has_delete_map = any(l.strip().startswith('@DeleteMapping') for l in block)
        has_pwd = any(l.strip().startswith('@RequireManagePassword') for l in block)
        is_system = 'module = SysConstants.MODULE' in line or 'module = "system"' in line
        m = method_name(lines, b1)
        if is_system:
            report.append((m, 'manage', 'skip(system)', has_pwd))
            continue
        if has_delete_map or m in HIGH_RISK:
            new = 'delete'
        else:
            new = 'write'
        new_line = line.replace('action = "manage"', 'action = "%s"' % new)
        edits.append((i, new_line))
        removed = False
        if new == 'write' and has_pwd and (path.name, m) not in KEEP_PWD:
            for j in range(b0, b1 + 1):
                if lines[j].strip().startswith('@RequireManagePassword'):
                    drops.add(j)
                    removed = True
        report.append((m, new, 'drop-pwd' if removed else ('keep-pwd' if has_pwd else ''), has_pwd))
    return lines, edits, drops, report


def main():
    apply = '--apply' in sys.argv
    files = [p for p in ROOT.rglob('*.java') if '/target/' not in str(p) and '/test/' not in str(p)]
    total = {'write': 0, 'delete': 0, 'skip': 0, 'drop': 0}
    for path in sorted(files):
        lines, edits, drops, report = plan_file(path)
        if not report:
            continue
        rel = path.relative_to(ROOT)
        print('=' * 78)
        print(rel)
        for m, act, note, has_pwd in report:
            print('  %-28s -> %-7s %s' % (m, act, note))
            if act == 'write':
                total['write'] += 1
            elif act == 'delete':
                total['delete'] += 1
            else:
                total['skip'] += 1
            if note == 'drop-pwd':
                total['drop'] += 1
        if apply and (edits or drops):
            new_lines = list(lines)
            for idx, new_line in edits:
                new_lines[idx] = new_line
            out = [l for k, l in enumerate(new_lines) if k not in drops]
            path.write_text('\n'.join(out), encoding='utf-8')
    print('=' * 78)
    print('write %d  delete %d  skip %d  移除管理密码 %d' % (
        total['write'], total['delete'], total['skip'], total['drop']))
    print('模式：' + ('已写入' if apply else '演练（加 --apply 才写盘）'))


if __name__ == '__main__':
    main()
