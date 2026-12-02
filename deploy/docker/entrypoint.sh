#!/usr/bin/env bash
# =====================================================================
# 容器入口：把 pm.env 当「默认值」，容器里已显式设置的变量优先
#
# 为什么不能直接 `set -a; . pm.env`：
#   JAVA_OPTS 的值含空格，bash 会把后面几段当命令执行（command not found），
#   而且赋值会变成临时赋值、不会导出。这里按 systemd 的语义逐行解析：
#   第一个 '=' 左边是键，右边整段（含空格）是值。
#
# 优先级（高 → 低）：
#   1. docker run -e / compose environment
#   2. 镜像内 /etc/pm-portal/pm.env（可用 PM_ENV_FILE 覆盖路径）
#   3. entrypoint 内置兜底
# =====================================================================
set -euo pipefail

ENV_FILE="${PM_ENV_FILE:-/etc/pm-portal/pm.env}"
APP_DIR="${APP_DIR:-/app}"
JAR="$APP_DIR/pm-server.jar"
# 数据根目录。镜像里固定 /data（已声明 VOLUME）；
# 允许覆盖只是为了能在无 root 的机器上自测，正常部署别改。
DATA_ROOT="${PM_DATA_ROOT:-/data}"

log() { echo "[entrypoint] $*"; }
die() { echo "[entrypoint][FAIL] $*" >&2; exit 1; }

# ---------------------------------------------------------------------
# 1. 加载默认值（已设置的变量不覆盖）
# ---------------------------------------------------------------------
if [ -f "$ENV_FILE" ]; then
  while IFS='=' read -r k v; do
    case "$k" in ''|'#'*) continue ;; esac
    v="${v%$'\r'}"                       # 兼容在 Windows 上编辑过的文件
    if [ -n "${!k+set}" ]; then continue; fi   # 容器已显式指定 → 以容器为准
    export "$k=$v"
  done < "$ENV_FILE"
  log "已加载默认配置 $ENV_FILE（容器环境变量优先）"
else
  log "未找到 $ENV_FILE，全部使用容器环境变量与内置兜底"
fi

: "${SPRING_PROFILE:=prod-h2}"
: "${SERVER_PORT:=8080}"
: "${JAVA_OPTS:=-Xms256m -Xmx1536m -XX:+UseG1GC -Duser.timezone=Asia/Shanghai -Dfile.encoding=UTF-8}"
: "${PM_LOG_FILE:=$DATA_ROOT/logs/pm-server.log}"

export SPRING_PROFILE SERVER_PORT JAVA_OPTS PM_LOG_FILE

# ---------------------------------------------------------------------
# 2. 启动前自检
# ---------------------------------------------------------------------
[ -f "$JAR" ] || die "找不到程序 $JAR（镜像构建有问题）"
[ -x "$(command -v java)" ] || die "镜像里没有 java"

# 数据目录（bind mount 上来时可能是空目录或属主不对，尽力修）
for d in db archive backup attachments cache logs; do
  mkdir -p "$DATA_ROOT/$d" 2>/dev/null || true
done
if [ ! -w "$DATA_ROOT" ]; then
  die "$DATA_ROOT 不可写（uid=$(id -u)）。bind mount 时请先 chown -R 10001:10001 <宿主机目录>"
fi

if [ -z "${JWT_SECRET:-}" ] || [ "${JWT_SECRET}" = "please-change-this-to-a-random-64-char-string" ]; then
  log "警告：JWT_SECRET 还是默认值。生产环境请设置：-e JWT_SECRET=\$(openssl rand -hex 32)"
fi

# ---------------------------------------------------------------------
# 3. 启动
# ---------------------------------------------------------------------
if [ "${PM_DRY_RUN:-0}" = "1" ]; then
  log "PM_DRY_RUN=1，只打印配置不启动"
  echo "  SPRING_PROFILE : $SPRING_PROFILE"
  echo "  SERVER_PORT    : $SERVER_PORT"
  echo "  JAVA_OPTS      : $JAVA_OPTS"
  echo "  PM_DB_DIR      : ${PM_DB_DIR:-<profile 默认>}"
  echo "  PM_WEB_ROOT    : ${PM_WEB_ROOT:-<profile 默认>}"
  echo "  PM_LOG_FILE    : $PM_LOG_FILE"
  echo "  HOME           : $HOME"
  JWT_STATE="已设置"
  if [ -z "${JWT_SECRET:-}" ]; then JWT_STATE="未设置"
  elif [ "${JWT_SECRET}" = "please-change-this-to-a-random-64-char-string" ]; then JWT_STATE="仍是默认值（务必替换）"
  fi
  echo "  JWT_SECRET     : $JWT_STATE"
  echo "  java           : $(java -version 2>&1 | head -1)"
  echo "  soffice        : $(command -v soffice >/dev/null 2>&1 && soffice --version 2>/dev/null | head -1 || echo '未安装（Office 预览不可用）')"
  exit 0
fi

log "启动 pm-server：profile=$SPRING_PROFILE port=$SERVER_PORT"
# shellcheck disable=SC2086  # JAVA_OPTS 需要按空格分词
exec java $JAVA_OPTS -jar "$JAR" \
  --spring.profiles.active="$SPRING_PROFILE" \
  --server.port="$SERVER_PORT"
