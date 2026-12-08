#!/usr/bin/env bash
# =====================================================================
# install-hooks.sh   给本机装 pre-push 钩子（一次性，每台机器各装一次）
# =====================================================================
# 钩子内容很简单：push 之前跑 tools/check-migrations.sh，不通过就拒绝推送。
#
# 为什么需要：钩子存在 .git/hooks 里，**不会随仓库同步**，所以每台开发机都要各装一次。
# 装了以后，另一台机器加了 sql/NN-*.sql 却忘记登记 migrations.conf 的提交，
# 在 push 那一刻就会被拦下来 —— 不用等到这台机器 pull 回来、打包、上线才发现。
#
# 用法：
#   ./tools/install-hooks.sh          # 安装（覆盖同名钩子，会先备份）
#   ./tools/install-hooks.sh --remove # 卸载
# =====================================================================
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
HOOK="$REPO_ROOT/.git/hooks/pre-push"

if [ ! -d "$REPO_ROOT/.git" ]; then
  echo "不是 git 仓库（找不到 .git）：$REPO_ROOT" >&2
  exit 1
fi

if [ "${1:-}" = "--remove" ]; then
  rm -f "$HOOK"
  echo "已卸载 pre-push 钩子"
  exit 0
fi

mkdir -p "$REPO_ROOT/.git/hooks"
[ -f "$HOOK" ] && { cp "$HOOK" "$HOOK.bak.$(date +%s)"; echo "已有钩子已备份"; }

cat > "$HOOK" <<'HOOKEOF'
#!/usr/bin/env bash
# 由 tools/install-hooks.sh 生成：推送前跑迁移脚本自检
# 想临时跳过：git push --no-verify（但请先想清楚为什么）
set -uo pipefail
root="$(git rev-parse --show-toplevel)"
chk="$root/tools/check-migrations.sh"
[ -x "$chk" ] || [ -f "$chk" ] || exit 0        # 老分支没有这个脚本就放行
exec bash "$chk"
HOOKEOF

chmod +x "$HOOK"
echo "已安装：$HOOK"
echo
echo "验证一下（当前仓库应当是 OK）："
bash "$REPO_ROOT/tools/check-migrations.sh" || true
