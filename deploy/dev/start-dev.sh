#!/usr/bin/env bash
# =====================================================================
# 本地开发一键启动（H2 文件库 + Vite 热更新，不碰生产库）
# 用法：./deploy/dev/start-dev.sh
# 端口与 JVM 参数会先读仓库根的 .env（没有则用默认值）：
#   BACK_PORT / WEB_PORT / JAVA_OPTS / VITE_API_TARGET
# =====================================================================
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"

if [ -f "$ROOT/.env" ]; then
  set -a
  # shellcheck disable=SC1091
  . "$ROOT/.env"
  set +a
  echo "      已加载 $ROOT/.env"
fi

JAVA_BIN="${JAVA_HOME:+$JAVA_HOME/bin/}java"
# 优先用 MAVEN_HOME / PATH 里的 mvn；都没有就退回仓库自带的 Maven Wrapper
if [ -n "${MAVEN_HOME:-}" ]; then
  MVN_BIN="$MAVEN_HOME/bin/mvn"
elif command -v mvn >/dev/null 2>&1; then
  MVN_BIN="mvn"
else
  MVN_BIN="$ROOT/pm-server/mvnw"
fi
BACK_PORT="${BACK_PORT:-8080}"
WEB_PORT="${WEB_PORT:-5173}"
JAVA_OPTS="${JAVA_OPTS:--Xms256m -Xmx512m}"
VITE_API_TARGET="${VITE_API_TARGET:-http://127.0.0.1:$BACK_PORT}"

cd "$ROOT/pm-server"
echo "[1/3] 编译后端"
$MVN_BIN -q -DskipTests package

echo "[2/3] 启动后端 :$BACK_PORT（H2 文件库）"
# shellcheck disable=SC2086
$JAVA_BIN $JAVA_OPTS -Dfile.encoding=UTF-8 -Duser.timezone=Asia/Shanghai \
  -jar pm-boot/target/pm-server.jar --server.port="$BACK_PORT" \
  > /tmp/pm-server.log 2>&1 &
echo $! > /tmp/pm-server.pid
echo "      日志：tail -f /tmp/pm-server.log"

echo "[3/3] 启动前端 :$WEB_PORT（/api 代理到 $VITE_API_TARGET）"
cd "$ROOT/pm-web"
[ -d node_modules ] || npm install
VITE_API_TARGET="$VITE_API_TARGET" npm run dev -- --port "$WEB_PORT"
