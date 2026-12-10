#!/usr/bin/env bash
# =====================================================================
# check-migrations.sh   增量脚本清单自检
# =====================================================================
# 检查 sql/migrations.conf（唯一清单）与 sql/ 目录是否一致，双向核对：
#   ① 清单里写的文件名必须真实存在 —— 防改名/删文件后漏更新
#   ② sql/ 下该登记的脚本必须出现在清单里 —— 防新增模块忘了登记
#
# 为什么要单独一个脚本：
#   · 打包前要跑（tools/package-release.sh 会调它）
#   · 推代码前也该跑（tools/install-hooks.sh 装的 pre-push 钩子会调它）
#   · CI 里也要跑 —— 同一份逻辑，三处复用，避免各写一遍又漂移
#
# 用法：
#   ./tools/check-migrations.sh          # 通过则退出码 0，失败 1
#   ./tools/check-migrations.sh --quiet  # 成功时不打印 OK 行（给钩子用）
#
# 背景：这一类漏发生过四次——1.2.0 漏 11/12、tsk_ 无增量脚本、供应商 13 漏两处、
#       08 只登记了升级链路导致全新装库缺 mnt_report_photo。
# =====================================================================
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
MIG_CONF="$REPO_ROOT/sql/migrations.conf"
QUIET=no
[ "${1:-}" = "--quiet" ] && QUIET=yes

if [ ! -f "$MIG_CONF" ]; then
  echo "[!!] 缺少 sql/migrations.conf —— upgrade.sh 和 install.sh 都靠它，必须有" >&2
  exit 1
fi

missing=0

# 不在清单里、也不需要进清单的脚本，附理由
exempt_reason() {
  case "$1" in
    01) echo "建库脚本本体，install.sh 直接导入" ;;
    03|04|05) echo "1.0.x→1.1 一次性补丁，表结构已并入 01-schema" ;;
    06) echo "权限口径数据迁移，upgrade.sh 单独处理（H2 需手工跑）" ;;
    *) echo "" ;;
  esac
}

# 清单里是否有这一行（去掉注释与空白后精确匹配）
conf_has() {
  sed 's/#.*//' "$MIG_CONF" | tr -d ' \t\r' | grep -qxF -- "$1"
}

# ① 清单 → 文件
while IFS= read -r _m <&3; do
  _m="${_m%%#*}"
  _m="$(printf '%s' "$_m" | tr -d ' \t\r')"
  [ -n "$_m" ] || continue
  if [ ! -f "$REPO_ROOT/sql/$_m" ]; then
    echo "  [!!] migrations.conf 登记了 $_m，但 sql/ 下没有这个文件" >&2
    missing=1
  fi
done 3< "$MIG_CONF"

# ② 文件 → 清单
for f in "$REPO_ROOT"/sql/[0-9][0-9]-*.sql; do
  [ -e "$f" ] || continue
  base="$(basename "$f")"
  # 回滚脚本人工执行，绝不进清单：跟着 upgrade.sh 自动跑会把刚建的表删掉
  case "$base" in *-rollback.sql) continue ;; esac
  nn="$(printf '%s' "$base" | cut -c1-2)"
  [ -n "$(exempt_reason "$nn")" ] && continue
  if ! conf_has "$base"; then
    echo "  [!!] $base 没登记进 sql/migrations.conf —— 升级和全新安装都会缺表" >&2
    echo "       修法：在 sql/migrations.conf 末尾加一行 $base（顺序即执行顺序）" >&2
    missing=1
  fi
done

if [ "$missing" = "1" ]; then
  echo >&2
  echo "迁移脚本自检失败。这张表是付费买来的教训，别绕过：" >&2
  echo "  1.2.0 漏 11/12 → 14 张表没建；供应商 13 漏两处 → 页面打不开；08 漏装库 → 缺表" >&2
  exit 1
fi

[ "$QUIET" = "yes" ] || echo "  [OK] sql/migrations.conf 与 sql/ 目录一致，共 $(grep -vcE '^[[:space:]]*(#|$)' "$MIG_CONF" || echo 0) 个增量脚本"
