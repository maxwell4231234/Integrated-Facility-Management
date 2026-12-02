#!/usr/bin/env bash
# =====================================================================
# IFM 综合设施管理 · 构建容器镜像
#
#   用法：
#     ./deploy/docker/build.sh                 # 用 release/ 里现成的 jar 与 web
#     ./deploy/docker/build.sh --from-source   # 先 mvn/npm 构建再打镜像
#     ./deploy/docker/build.sh --save          # 额外导出 tar（给离线服务器用）
#     ./deploy/docker/build.sh --tag 1.0.1
#
#   产出：
#     pm-portal:<版本>            本地镜像
#     release/pm-portal-<版本>.docker.tar.gz   用 --save 时生成
#
#   构建上下文 = release/pm-portal-<版本>/
#   因为 Dockerfile 里的 COPY 路径是相对包根的（pm-server.jar / web / deploy/docker）。
# =====================================================================
set -euo pipefail

VERSION="${VERSION:-$(cat "$(dirname "$0")/../../release/pm-portal-1.0.0/VERSION" 2>/dev/null || echo 1.0.0)}"
FROM_SOURCE="no"
DO_SAVE="no"

while [ $# -gt 0 ]; do
  case "$1" in
    --from-source) FROM_SOURCE="yes" ;;
    --save)        DO_SAVE="yes" ;;
    --tag)         VERSION="${2:?--tag 需要版本号}"; shift ;;
    -h|--help)     sed -n '2,17p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
    *)             echo "未知参数：$1" >&2; exit 1 ;;
  esac
  shift
done

RED=$'\033[31m'; GRN=$'\033[32m'; YEL=$'\033[33m'; RST=$'\033[0m'
ok()   { echo "  ${GRN}[ OK ]${RST} $*"; }
warn() { echo "  ${YEL}[ !! ]${RST} $*"; }
die()  { echo "${RED}[FAIL]${RST} $*" >&2; exit 1; }
step() { echo; echo "== $* =="; }

REPO_ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
PKG_DIR="$REPO_ROOT/release/pm-portal-$VERSION"
IMAGE="pm-portal:$VERSION"

command -v docker >/dev/null || die "没装 docker。Debian 13 上：apt install docker.io docker-compose-v2（或装官方 docker-ce）"
docker info >/dev/null 2>&1 || die "docker 守护进程不可用（没有权限？试 sudo，或把用户加进 docker 组）"

# ---------------------------------------------------------------------
step "1/4 准备构建上下文"
# ---------------------------------------------------------------------
if [ ! -d "$PKG_DIR" ] || [ "$FROM_SOURCE" = "yes" ]; then
  if [ "$FROM_SOURCE" != "yes" ] && [ -d "$PKG_DIR" ]; then
    ok "使用现成的 $PKG_DIR"
  else
    warn "从源码构建 front/back，需要网络与 JDK/Maven/Node"
    [ -d "$PKG_DIR" ] || die "找不到 $PKG_DIR。先用 install 包流程产出发布目录，或加 --from-source"
  fi
fi

# 镜像构建需要的三个文件必须在上下文里
[ -f "$PKG_DIR/pm-server.jar" ] || die "$PKG_DIR 下没有 pm-server.jar"
[ -d "$PKG_DIR/web" ] || die "$PKG_DIR 下没有 web/"
mkdir -p "$PKG_DIR/deploy/docker"
cp "$REPO_ROOT/deploy/docker/Dockerfile"       "$PKG_DIR/deploy/docker/"
cp "$REPO_ROOT/deploy/docker/entrypoint.sh"    "$PKG_DIR/deploy/docker/"
cp "$REPO_ROOT/deploy/docker/pm.env.docker"    "$PKG_DIR/deploy/docker/"
cp "$REPO_ROOT/deploy/docker/docker-compose.yml" "$PKG_DIR/deploy/docker/"
cp "$REPO_ROOT/deploy/docker/.env.example"     "$PKG_DIR/deploy/docker/" 2>/dev/null || true
cp "$REPO_ROOT/deploy/docker/backup.sh"        "$PKG_DIR/deploy/docker/" 2>/dev/null || true
cp "$REPO_ROOT/deploy/docker/README-Docker部署.md" "$PKG_DIR/deploy/docker/" 2>/dev/null || true
cp "$REPO_ROOT/deploy/docker/.dockerignore"    "$PKG_DIR/.dockerignore"
chmod +x "$PKG_DIR/deploy/docker/"*.sh
ok "上下文：$PKG_DIR（$(du -sh "$PKG_DIR" | cut -f1)）"

# ---------------------------------------------------------------------
step "2/4 构建镜像 $IMAGE"
# ---------------------------------------------------------------------
docker build \
  --file "$PKG_DIR/deploy/docker/Dockerfile" \
  --tag "$IMAGE" \
  --label "org.opencontainers.image.version=$VERSION" \
  "$PKG_DIR"
ok "镜像构建完成：$IMAGE（$(docker image inspect "$IMAGE" --format '{{.Size}}' | awk '{printf "%.0f MB", $1/1024/1024}')）"

# ---------------------------------------------------------------------
step "3/4 冒烟测试"
# ---------------------------------------------------------------------
say_health() { docker run --rm --entrypoint curl "$IMAGE" -fsS --max-time 3 "http://127.0.0.1:8080/api/health" 2>/dev/null || return 1; }

warn "起一个临时容器验证能启动（约 40 秒）"
CID=$(docker run -d --rm -e JWT_SECRET="$(head -c 32 /dev/urandom | od -An -tx1 | tr -d ' \n')" "$IMAGE")
trap 'docker rm -f "$CID" >/dev/null 2>&1 || true' EXIT
READY="no"
for i in $(seq 1 40); do
  if docker exec "$CID" curl -fsS --max-time 3 http://127.0.0.1:8080/api/health >/tmp/pm-docker-health 2>/dev/null; then
    READY="yes"; break
  fi
  sleep 2
done
if [ "$READY" = "yes" ]; then
  ok "启动正常：$(cat /tmp/pm-docker-health)"; rm -f /tmp/pm-docker-health
else
  warn "容器 80 秒内未就绪，看日志："
  docker logs --tail 60 "$CID" || true
  die "镜像不可用"
fi
docker rm -f "$CID" >/dev/null 2>&1 || true
trap - EXIT

# ---------------------------------------------------------------------
step "4/4 导出（可选）"
# ---------------------------------------------------------------------
if [ "$DO_SAVE" = "yes" ]; then
  OUT="$REPO_ROOT/release/pm-portal-$VERSION.docker.tar.gz"
  docker save "$IMAGE" | gzip -9 > "$OUT"
  sha256sum "$OUT" | tee "$OUT.sha256"
  ok "已导出：$OUT（$(du -h "$OUT" | cut -f1)）"
  echo "  服务器上导入：gunzip -c $(basename "$OUT") | docker load"
else
  echo "  要导给离线服务器：$0 --save"
fi

echo
ok "完成。下一步：cd deploy/docker && cp .env.example .env（填 JWT_SECRET）&& docker compose up -d"
