#!/usr/bin/env bash
# =====================================================================
# 校验一个数据根（默认为 ~/pm-data）里「库内记录的文件」与「磁盘上的实体」是否对得上。
# 用途：重新生成演示数据包前后跑一遍，避免打出「库里有、包里没有」的包。
#
# 用法：
#   ./check-attachments.sh                  # 校验 ~/pm-data
#   ./check-attachments.sh /path/to/pm-data # 校验指定数据根
#   H2_JAR=/path/h2-2.2.224.jar ./check-attachments.sh   # 手动指定 H2 驱动
#
# 退出码：0 = 全部命中；1 = 有缺失；2 = 环境不满足（找不到驱动 / 数据根）
#
# 实现说明：用 H2 的 CSVWRITE 导出再比对，不用 `-sql` 直接读——
# H2 Shell 会截断长字段（photo_paths 这种逗号拼接列尤其明显），导致漏检。
# =====================================================================
set -uo pipefail

ROOT="${1:-$HOME/pm-data}"
if [ ! -f "$ROOT/db/pmdb.mv.db" ]; then
  echo "找不到数据库文件：$ROOT/db/pmdb.mv.db" >&2
  exit 2
fi

# ---- 定位 H2 驱动 ----
resolve_h2() {
  if [ -n "${H2_JAR:-}" ] && [ -f "$H2_JAR" ]; then echo "$H2_JAR"; return; fi
  local base j
  for base in "${MAVEN_REPO_LOCAL:-}" "$HOME/.m2/repository"; do
    [ -n "$base" ] || continue
    j="$(ls "$base"/com/h2database/h2/*/h2-*.jar 2>/dev/null | sort -V | tail -1)"
    [ -n "$j" ] && { echo "$j"; return; }
  done
  find "$(cd "$(dirname "$0")/../.." && pwd)/.." -maxdepth 6 \
       -name 'h2-*.jar' -path '*com/h2database/h2/*' 2>/dev/null | sort -V | tail -1
}
H2_JAR="$(resolve_h2)"
if [ -z "${H2_JAR:-}" ]; then
  echo "找不到 H2 驱动（h2-*.jar）。先跑一次 cd pm-server && ./mvnw -DskipTests package 再试，" >&2
  echo "或用 H2_JAR=/path/to/h2-2.2.224.jar 指定。" >&2
  exit 2
fi
if ! command -v python3 >/dev/null 2>&1; then
  echo "需要 python3 解析 CSV 输出。" >&2
  exit 2
fi

URL="jdbc:h2:file:$ROOT/db/pmdb;MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;NON_KEYWORDS=YEAR,MONTH,DAY,HOUR,MINUTE,SECOND"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

csv() { # $1=输出文件 $2=查询（在 SQL 里作为字符串字面量传入，内部单引号要写成两个）
  local err
  err="$(java -cp "$H2_JAR" org.h2.tools.Shell -url "$URL" -user sa -password "" \
        -sql "CALL CSVWRITE('$1', '$2')" 2>&1)"
  # CSVWRITE 成功时会打印 "Update count: N"，失败则是 Error:/异常栈
  if [ ! -s "$1" ]; then
    echo "导出失败：$1" >&2
    echo "$err" | head -3 >&2
    exit 2
  fi
}

csv "$TMP/attach.csv" "select ''mnt_work_attach'' as t, file_path as p from mnt_work_attach where file_path is not null and length(file_path) > 0
  union all select ''trn_attach'', file_path from trn_attach where file_path is not null and length(file_path) > 0
  union all select ''ctr_contract'', file_path from ctr_contract where file_path is not null and length(file_path) > 0
  union all select ''prj_archive'', file_path from prj_archive where file_path is not null and length(file_path) > 0
  union all select ''doc_version'', file_path from doc_version where file_path is not null and length(file_path) > 0
  union all select ''eqp_attach'', file_path from eqp_attach where file_path is not null and length(file_path) > 0"

csv "$TMP/photos.csv" "select id, photo_paths from prj_progress where photo_paths is not null and length(photo_paths) > 0"

csv "$TMP/archive.csv" "select file_path from sys_archive_record where file_path is not null and length(file_path) > 0"

python3 - "$ROOT" "$TMP" <<'PY'
import csv, os, sys
from collections import defaultdict

root, tmp = sys.argv[1], sys.argv[2]
att_dir = os.path.join(root, "attachments")
arc_dir = os.path.join(root, "archive")

def load(name):
    path = os.path.join(tmp, name)
    if not os.path.exists(path):
        return []
    with open(path, newline="", encoding="utf-8") as f:
        return list(csv.reader(f))

rows = []  # (table, relpath)
data = load("attach.csv")
for r in data[1:]:
    if len(r) >= 2 and r[1].strip():
        rows.append((r[0], r[1].strip()))
for r in load("photos.csv")[1:]:
    if len(r) >= 2:
        for p in r[1].split(","):
            p = p.strip()
            if p:
                rows.append(("prj_progress", p))

stats = defaultdict(lambda: [0, 0])  # table -> [found, missing]
missing_examples = []
for table, rel in rows:
    if os.path.isfile(os.path.join(att_dir, rel)):
        stats[table][0] += 1
    else:
        stats[table][1] += 1
        if len(missing_examples) < 5:
            missing_examples.append(f"{table}: {rel}")

total = sum(v[0] + v[1] for v in stats.values())
miss = sum(v[1] for v in stats.values())

print(f"数据根：{root}")
print(f"附件根：{att_dir}")
print()
if not rows:
    print("库里没有任何附件引用。")
else:
    width = max(len(t) for t in stats)
    for table in sorted(stats):
        ok, bad = stats[table]
        mark = "OK  " if bad == 0 else "缺 " + str(bad)
        print(f"  {table.ljust(width)}  命中 {ok:>3} / 共 {ok + bad:>3}   {mark}")
    print()
    if miss == 0:
        print(f"✅ 附件：{total} 条引用全部命中实体文件。")
    else:
        print(f"⚠️  附件：{total} 条引用中 {miss} 条缺实体文件（下载/预览会 404）。")
        for e in missing_examples:
            print(f"     例：{e}")
        if total and miss * 100 // total > 50:
            print("    缺失过半，这个数据根不适合直接打成演示包。")

arch = load("archive.csv")
if len(arch) > 1:
    refs = [r[0].strip() for r in arch[1:] if r and r[0].strip()]
    amiss = [p for p in refs if not os.path.isfile(os.path.join(arc_dir, p))]
    if not refs:
        print("归档：库里没有归档记录。")
    elif not amiss:
        print(f"✅ 归档：{len(refs)} 条引用全部命中实体文件。")
    else:
        print(f"⚠️  归档：{len(refs)} 条引用中 {len(amiss)} 条缺实体文件。")
        for p in amiss[:5]:
            print(f"     例：{p}")

sys.exit(1 if miss or (len(arch) > 1 and any(not os.path.isfile(os.path.join(arc_dir, r[0].strip())) for r in arch[1:] if r and r[0].strip())) else 0)
PY
