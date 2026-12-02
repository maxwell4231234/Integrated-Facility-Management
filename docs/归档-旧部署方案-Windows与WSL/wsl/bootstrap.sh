#!/usr/bin/env bash
# =====================================================================
# 无 systemd 环境下的启动脚本（Windows 10 LTSC 上的老版本 WSL 常见）
# 挂到 /etc/wsl.conf：
#   [boot]
#   command=/opt/pm/bootstrap.sh start
# 也可手动：sudo /opt/pm/bootstrap.sh {start|stop|restart|status}
# =====================================================================
set -uo pipefail

APP_DIR=/opt/pm
RUN_USER=pm
PIDFILE=/opt/pm/pm.pid
ENVFILE=/opt/pm/pm.env
LOG_DIR=/var/log/pm
OUT="$LOG_DIR/pm-server.out"
JAR="$APP_DIR/pm-server.jar"
JAVA_BIN=/usr/bin/java

log() { echo "[$(date +'%F %T')] $*" | tee -a "$OUT"; }

need_env() {
  [ -f "$ENVFILE" ] || { log "缺少 $ENVFILE"; exit 1; }
  set -a
  # shellcheck disable=SC1090
  . "$ENVFILE"
  set +a
  : "${SERVER_PORT:=8080}"
  : "${JAVA_OPTS:=-Xms256m -Xmx512m -Dfile.encoding=UTF-8 -Duser.timezone=Asia/Shanghai}"
}

wait_mysql() {
  local tries=30
  command -v mysqladmin >/dev/null || return 0
  while [ $tries -gt 0 ]; do
    if mysqladmin --silent -h"${DB_HOST:-127.0.0.1}" -P"${DB_PORT:-3306}" \
         -u"${DB_USER:-pm}" -p"${DB_PASSWORD:-}" ping >/dev/null 2>&1; then
      return 0
    fi
    tries=$((tries-1)); sleep 2
  done
  log "MySQL 60 秒内未就绪，仍然尝试启动后端"
}

start_nginx() {
  if pgrep -x nginx >/dev/null 2>&1; then
    nginx -s reload 2>/dev/null || true
  else
    mkdir -p /var/log/nginx
    nginx 2>>"$OUT" || log "nginx 启动失败"
  fi
}

start_app() {
  if [ -f "$PIDFILE" ] && kill -0 "$(cat "$PIDFILE" 2>/dev/null)" 2>/dev/null; then
    log "后端已在运行，PID $(cat "$PIDFILE")"
    return 0
  fi
  [ -f "$JAR" ] || { log "缺少 $JAR，未发布"; return 1; }

  mkdir -p "$LOG_DIR"
  chown -R "$RUN_USER:$RUN_USER" "$LOG_DIR" 2>/dev/null

  # shellcheck disable=SC2086
  runuser -u "$RUN_USER" -- "$JAVA_BIN" $JAVA_OPTS \
      -jar "$JAR" --spring.profiles.active=prod --server.port="$SERVER_PORT" \
      >>"$OUT" 2>&1 &
  echo $! > "$PIDFILE"
  log "后端启动中，PID $(cat "$PIDFILE")，端口 $SERVER_PORT"
}

stop_app() {
  if [ -f "$PIDFILE" ]; then
    local p; p="$(cat "$PIDFILE" 2>/dev/null)"
    if [ -n "${p:-}" ] && kill -0 "$p" 2>/dev/null; then
      kill "$p"; sleep 3
      kill -0 "$p" 2>/dev/null && kill -9 "$p"
      log "后端已停止（PID $p）"
    fi
    rm -f "$PIDFILE"
  else
    pkill -f "pm-server.jar" 2>/dev/null && log "后端已停止（pkill）" || log "后端未运行"
  fi
}

status() {
  if [ -f "$PIDFILE" ] && kill -0 "$(cat "$PIDFILE" 2>/dev/null)" 2>/dev/null; then
    log "后端运行中，PID $(cat "$PIDFILE")"
  else
    log "后端未运行"
  fi
  pgrep -x nginx >/dev/null && log "nginx 运行中" || log "nginx 未运行"
}

case "${1:-start}" in
  start)
    need_env
    start_nginx
    wait_mysql
    start_app
    ;;
  stop)    stop_app ;;
  restart) need_env; stop_app; sleep 1; start_nginx; wait_mysql; start_app ;;
  status)  status ;;
  *) echo "用法：$0 {start|stop|restart|status}"; exit 2 ;;
esac
