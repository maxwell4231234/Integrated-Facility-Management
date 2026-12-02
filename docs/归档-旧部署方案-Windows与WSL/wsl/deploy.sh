#!/usr/bin/env bash
# =====================================================================
# 发布：后端 jar + 前端 dist + nginx 配置
# 在 WSL 里执行：sudo ./deploy.sh [--skip-build]
#   默认会先构建（mvn package + npm run build），--skip-build 则直接用已有产物
# =====================================================================
set -euo pipefail

APP_DIR=/opt/pm
WEB_DIR=/var/www/pm
RUN_USER=pm
SRC_DIR="$(cd "$(dirname "$0")/../.." && pwd)"
JAR="$SRC_DIR/pm-server/pm-boot/target/pm-server.jar"
DIST="$SRC_DIR/pm-web/dist"

RED=$'\033[31m'; GRN=$'\033[32m'; YEL=$'\033[33m'; RST=$'\033[0m'
ok()   { echo "${GRN}[ OK ]${RST} $*"; }
warn() { echo "${YEL}[ !! ]${RST} $*"; }
die()  { echo "${RED}[FAIL]${RST} $*" >&2; exit 1; }

[ "$(id -u)" -eq 0 ] || die "请用 sudo 执行"

SKIP_BUILD=0
[ "${1:-}" = "--skip-build" ] && SKIP_BUILD=1

# ---------------------------------------------------------------------
if [ "$SKIP_BUILD" -eq 0 ]; then
  echo "== 1/5 构建后端 =="
  cd "$SRC_DIR/pm-server"
  mvn -q -DskipTests package || die "后端构建失败"
  ok "后端构建完成"

  echo "== 2/5 构建前端 =="
  cd "$SRC_DIR/pm-web"
  [ -d node_modules ] || npm install
  npm run build || die "前端构建失败"
  ok "前端构建完成"
else
  echo "== 1-2/5 跳过构建 =="
fi

[ -f "$JAR" ]  || die "找不到 $JAR"
[ -d "$DIST" ] || die "找不到 $DIST"

# ---------------------------------------------------------------------
echo "== 3/5 发布后端 jar =="
STAMP="$(date +%Y%m%d%H%M%S)"
[ -f "$APP_DIR/pm-server.jar" ] && cp -a "$APP_DIR/pm-server.jar" "$APP_DIR/pm-server.jar.$STAMP.bak"
install -m 644 -o "$RUN_USER" -g "$RUN_USER" "$JAR" "$APP_DIR/pm-server.jar"
ok "已发布到 $APP_DIR/pm-server.jar（旧版备份 .$STAMP.bak）"
# 只保留最近 3 个备份
ls -1t "$APP_DIR"/pm-server.jar.*.bak 2>/dev/null | tail -n +4 | xargs -r rm -f

echo "== 4/5 发布前端 dist =="
find "$WEB_DIR" -mindepth 1 -delete
cp -r "$DIST"/. "$WEB_DIR"/
chown -R "$RUN_USER:$RUN_USER" "$WEB_DIR"
ok "已发布到 $WEB_DIR（$(find "$WEB_DIR" -name index.html | wc -l) 个入口）"

echo "== 5/5 重载服务 =="
install -m 644 "$(dirname "$0")/nginx-pm.conf" /etc/nginx/sites-available/pm-portal.conf
nginx -t && nginx -s reload
ok "nginx 已重载"

if [ -d /run/systemd/system ]; then
  systemctl restart pm-server
  sleep 2
  if systemctl is-active --quiet pm-server; then
    ok "pm-server 已重启"
  else
    die "pm-server 未启动，查看：journalctl -u pm-server -e --no-pager"
  fi
else
  install -m 755 "$(dirname "$0")/bootstrap.sh" "$APP_DIR/bootstrap.sh"
  "$APP_DIR/bootstrap.sh" restart
  ok "pm-server 已重启（bootstrap 模式）"
fi

echo
echo "发布完成。宿主机内验证："
echo "  curl -s -o /dev/null -w '%{http_code}\\n' http://127.0.0.1/"
echo "  tail -f /var/log/pm/pm-server.out"
