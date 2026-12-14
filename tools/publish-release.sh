#!/usr/bin/env bash
# =====================================================================
# publish-release.sh   把 release/ 里的交付包发到 GitHub Releases
# =====================================================================
# 为什么需要单独一个脚本：加了版本标签只是「一个点」，打包文件得作为 Release 附件
# （asset）上传才有用；而上传走 REST API，需要 token —— git 的 SSH 密钥做不了这件事。
#
# 用法：
#   export GH_TOKEN=github_pat_xxx          # fine-grained，Contents: Read and write
#   ./tools/publish-release.sh              # 发当前 VERSION
#   ./tools/publish-release.sh --notes-file docs/release-notes-1.2.4.md
#   ./tools/publish-release.sh --draft      # 先出草稿，网页上确认再发布
#
# token 最小权限（GitHub → Settings → Developer settings → Fine-grained tokens）：
#   Repository access : Only select repositories → 本仓库
#   Permissions       : Contents = Read and write   （其余全部 No access）
#   Expiration        : 7 天足够，发完就可以删
#
# 脚本做的事：
#   1. 校验 VERSION / 包文件 / sha256 都在
#   2. 建 release（已存在则复用，不报错）
#   3. 上传 .tar.gz 与 .sha256 两个附件
#   4. 打印 release 地址
# =====================================================================
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
VERSION="$(tr -d ' \r\n' < "$REPO_ROOT/VERSION")"
TAG="v$VERSION"
PKG="$REPO_ROOT/release/pm-portal-$VERSION.tar.gz"
SUM="$PKG.sha256"
DRAFT="false"
NOTES_FILE=""

while [ $# -gt 0 ]; do
  case "$1" in
    --draft) DRAFT="true"; shift ;;
    --notes-file) NOTES_FILE="${2:-}"; shift 2 ;;
    -h|--help) sed -n '2,30p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) echo "未知参数：$1" >&2; exit 2 ;;
  esac
done

# ---------- 前置校验 ----------
# 没设环境变量时读 ~/.gh_token（第一行，忽略空行/注释）。
# 这样不必把 token 贴到任何对话或提交里，用完删文件即可。
if [ -z "${GH_TOKEN:-}" ] && [ -f "$HOME/.gh_token" ]; then
  GH_TOKEN="$(grep -vE '^[[:space:]]*(#|$)' "$HOME/.gh_token" | head -1 | tr -d ' \r\n')"
  [ -n "$GH_TOKEN" ] && echo "（token 读自 ~/.gh_token）"
fi

[ -n "${GH_TOKEN:-}" ] || {
  cat >&2 <<'EOF'
缺 GH_TOKEN。

GitHub → 右上头像 → Settings → Developer settings → Personal access tokens
→ Fine-grained tokens → Generate new token：
    Repository access : Only select repositories → Integrated-Facility-Management
    Permissions       : Contents = Read and write（其余 No access）
    Expiration        : 7 days

然后二选一：
    # 方式一：存成文件，脚本自动读（推荐，token 不落对话/提交）
    printf 'github_pat_xxx\n' > ~/.gh_token && chmod 600 ~/.gh_token
    ./tools/publish-release.sh

    # 方式二：临时环境变量
    export GH_TOKEN=github_pat_xxx
    ./tools/publish-release.sh
EOF
  exit 1
}

[ -f "$PKG" ] || { echo "找不到交付包：$PKG（先跑 ./tools/package-release.sh）" >&2; exit 1; }
[ -f "$SUM" ] || { echo "找不到校验和：$SUM" >&2; exit 1; }

# 本地校验和必须与实际文件一致，避免传上去的是个坏包
( cd "$REPO_ROOT/release" && sha256sum -c "$(basename "$SUM")" >/dev/null ) \
  || { echo "sha256 校验不通过：$PKG 与 $SUM 不一致" >&2; exit 1; }

# ---------- 从 remote 推 owner/repo ----------
REMOTE_URL="$(git -C "$REPO_ROOT" remote get-url origin)"
SLUG="$(printf '%s' "$REMOTE_URL" | sed -E 's#^(git@github\.com:|https://github\.com/)##; s#\.git$##')"
OWNER="${SLUG%%/*}"; REPO="${SLUG##*/}"
API="https://api.github.com/repos/$OWNER/$REPO"

echo "仓库    ：$OWNER/$REPO"
echo "标签    ：$TAG"
echo "交付包  ：$(basename "$PKG")（$(du -h "$PKG" | cut -f1)）"

# ---------- 发布说明 ----------
# 有 docs/release-notes-<VERSION>.md 就默认拿它当正文：里面写的是给部署的人看的话
# （升级必读、增量脚本、已知限制），比从 git log 拼提交标题有用得多。
# 显式传 --notes-file 时以显式为准。
if [ -z "$NOTES_FILE" ] && [ -f "$REPO_ROOT/docs/release-notes-$VERSION.md" ]; then
  NOTES_FILE="$REPO_ROOT/docs/release-notes-$VERSION.md"
  echo "发布说明：docs/release-notes-$VERSION.md"
fi

if [ -n "$NOTES_FILE" ] && [ -f "$NOTES_FILE" ]; then
  BODY="$(cat "$NOTES_FILE")"
else
  # tag 可能还没推（本地首发就发包），此时 "vX.Y.Z"^1.."vX.Y.Z" 返回 128。
  # set -e 下这一行会直接把脚本干掉 —— 而且死在「建 release」之前，
  # 现象就是 CI 里 gate 与打包全绿、只有「发布到 Releases」红，release 一个都没建出来。
  BODY="$(git -C "$REPO_ROOT" log --pretty='- %s' "$TAG"^1.."$TAG" 2>/dev/null | head -30 || true)"
  # tag 还不存在 / 就是首个提交：退化成最近 30 个提交，而不是交个空正文出去
  [ -n "$BODY" ] || BODY="$(git -C "$REPO_ROOT" log --pretty='- %s' -30 2>/dev/null || true)"
  [ -n "$BODY" ] || BODY="$(git -C "$REPO_ROOT" log -1 --pretty='%s' 2>/dev/null || true)"
  BODY="$(printf '## 变更\n\n%s\n\n## 交付物\n\n- `%s`\n- `%s`\n\n> 升级见 `deploy/debian/README-安装说明.md`；安装包内已含 `VERSION`、`sql/migrations.conf` 与 jar/web 产物。\n' \
    "$BODY" "$(basename "$PKG")" "$(basename "$SUM")")"
fi

# 构建来源：同一个版本号被重新发布时（每次 push 都会更新），要能看出包来自哪个提交。
# 单独存成 PROV，更新已有 release 时用它替换掉旧的构建块（而不是反复追加）。
PROV=""
if [ -n "${GITHUB_SHA:-}" ]; then
  PROV="$(printf '\n\n---\n构建：commit `%s`' "$(printf '%s' "$GITHUB_SHA" | cut -c1-7)")"
  [ -n "${GITHUB_SERVER_URL:-}" ] && [ -n "${GITHUB_RUN_ID:-}" ] && \
    PROV="$(printf '%s（[workflow run](%s/%s/actions/runs/%s)）' "$PROV" "$GITHUB_SERVER_URL" "${GITHUB_REPOSITORY:-}" "$GITHUB_RUN_ID")"
fi
BODY="${BODY}${PROV}"

auth=(-H "Authorization: Bearer $GH_TOKEN" -H "Accept: application/vnd.github+json" -H "X-GitHub-Api-Version: 2022-11-28")

# ---------- 建 release（已存在则复用） ----------
payload=$(printf '{"tag_name":"%s","name":"%s","body":%s,"draft":%s,"prerelease":false}' \
  "$TAG" "$TAG" "$(printf '%s' "$BODY" | python3 -c 'import json,sys; print(json.dumps(sys.stdin.read()))')" "$DRAFT")

resp="$(curl -sS -w '\n%{http_code}' -X POST "${auth[@]}" -H 'Content-Type: application/json' \
  -d "$payload" "$API/releases")"
code="$(printf '%s' "$resp" | tail -1)"; json="$(printf '%s' "$resp" | sed '$d')"

if [ "$code" = "201" ]; then
  REL_ID="$(printf '%s' "$json" | python3 -c 'import json,sys; print(json.load(sys.stdin)["id"])')"
  UPLOAD="$(printf '%s' "$json" | python3 -c 'import json,sys; d=json.load(sys.stdin); print(d["upload_url"].split("{")[0]); print(d["html_url"])' | sed -n '1p')"
  HTML="$(printf '%s' "$json" | python3 -c 'import json,sys; print(json.load(sys.stdin)["html_url"])')"
  echo "已创建 release（id=$REL_ID）"
elif [ "$code" = "422" ]; then
  # 422 多半是「已存在同 tag 的 release」，取回来复用
  rel="$(curl -sS "${auth[@]}" "$API/releases/tags/$TAG")"
  REL_ID="$(printf '%s' "$rel" | python3 -c 'import json,sys; d=json.load(sys.stdin); print(d.get("id",""))')"
  UPLOAD="$(printf '%s' "$rel" | python3 -c 'import json,sys; d=json.load(sys.stdin); print(d.get("upload_url","").split("{")[0])')"
  HTML="$(printf '%s' "$rel" | python3 -c 'import json,sys; d=json.load(sys.stdin); print(d.get("html_url",""))')"
  [ -n "$REL_ID" ] || { echo "创建 release 失败（422），且取不到已有 release：$json" >&2; exit 1; }
  echo "release 已存在（id=$REL_ID），复用并补传附件"

  # 正文：保留已有说明（可能是人工精修的发布说明），只把旧的「构建：…」块换成这次的
  if [ -n "$PROV" ]; then
    old_body="$(printf '%s' "$rel" | python3 -c 'import json,sys; print(json.load(sys.stdin).get("body") or "")')"
    new_body="$(printf '%s' "$old_body" | python3 -c '
import sys, re
s = sys.stdin.read()
s = re.sub(r"\n\n---\n构建：.*$", "", s, flags=re.S)
sys.stdout.write(s.rstrip())' )"
    new_body="${new_body}${PROV}"
    if [ "$new_body" != "$old_body" ]; then
      bjson="$(printf '%s' "$new_body" | python3 -c 'import json,sys; print(json.dumps(sys.stdin.read()))')"
      curl -sS -X PATCH "${auth[@]}" -H 'Content-Type: application/json' \
        -d "{\"body\":$bjson}" "$API/releases/$REL_ID" >/dev/null
      echo "  已刷新正文的构建信息"
    fi
  fi
else
  echo "创建 release 失败：HTTP $code" >&2
  printf '%s\n' "$json" | head -20 >&2
  exit 1
fi

# ---------- 上传附件（同名已存在则先删） ----------
upload_one() {
  local file="$1" name ctype
  name="$(basename "$file")"
  case "$file" in
    *.gz) ctype="application/gzip" ;;
    *.sha256) ctype="text/plain" ;;
    *) ctype="application/octet-stream" ;;
  esac
  # 删同名旧附件
  local existing
  existing="$(curl -sS "${auth[@]}" "$API/releases/$REL_ID/assets" \
    | python3 -c "import json,sys; print(next((a['id'] for a in json.load(sys.stdin) if a['name']=='$name'), ''))")"
  if [ -n "$existing" ]; then
    curl -sS -X DELETE "${auth[@]}" "$API/releases/assets/$existing" >/dev/null
    echo "  已删除同名旧附件 $name"
  fi
  local r c attempt
  attempt=1
  while [ "$attempt" -le 3 ]; do
    r="$(curl -sS -w '\n%{http_code}' -X POST \
      -H "Authorization: Bearer $GH_TOKEN" \
      -H "Accept: application/vnd.github+json" \
      -H "Content-Type: $ctype" \
      --data-binary "@$file" \
      "$UPLOAD?name=$name")"
    c="$(printf '%s' "$r" | tail -1)"
    if [ "$c" = "201" ]; then
      echo "  已上传 $name（$(du -h "$file" | cut -f1)）"
      return 0
    fi
    # 429/502/503 之类的瞬时错误值得重试
    echo "  第 $attempt 次上传 $name 失败（HTTP $c），重试中…" >&2
    attempt=$((attempt + 1))
    sleep 3
  done
  echo "  上传 $name 失败：已重试 3 次，最后一次 HTTP $c" >&2
  printf '%s\n' "$r" | sed '$d' | head -10 >&2
  echo "  ⚠️ 同名旧附件可能已被删除，请重新运行本脚本补齐" >&2
  return 1
}

echo "上传附件："
upload_one "$PKG"
upload_one "$SUM"

echo
echo "完成：$HTML"
