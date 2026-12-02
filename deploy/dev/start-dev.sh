#!/usr/bin/env bash
# =====================================================================
# 本地开发一键启动（H2 文件库 + Vite 热更新，不碰生产库）
# 用法：./deploy/dev/start-dev.sh
# =====================================================================
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
JAVA_BIN="${JAVA_HOME:+$JAVA_HOME/bin/}java"
MVN_BIN="${MAVEN_HOME:+$MAVEN_HOME/bin/}mvn"
BACK_PORT="${BACK_PORT:-8080}"
WEB_PORT="${WEB_PORT:-5173}"

cd "$ROOT/pm-server"
echo "[1/3] 编译后端"
$MVN_BIN -q -DskipTests package

echo "[2/3] 启动后端 :$BACK_PORT（H2 文件库）"
$JAVA_BIN -Xms256m -Xmx512m -Dfile.encoding=UTF-8 -Duser.timezone=Asia/Shanghai \
  -jar pm-boot/target/pm-server.jar --server.port="$BACK_PORT" \
  > /tmp/pm-server.log 2>&1 &
echo $! > /tmp/pm-server.pid
echo "      日志：tail -f /tmp/pm-server.log"

echo "[3/3] 启动前端 :$WEB_PORT（/api 代理到 $BACK_PORT）"
cd "$ROOT/pm-web"
[ -d node_modules ] || npm install
VITE_API_TARGET="http://127.0.0.1:$BACK_PORT" npm run dev
