#!/usr/bin/env bash
# =====================================================================
# IFM 综合设施管理 · 前台运行（systemd 不可用时用这个）
#
#   用法：
#     sudo ./run.sh                 # 读 /etc/pm-portal/pm.env，前台跑
#     sudo ./run.sh --check         # 只检查配置与依赖，不启动
#
#   用途：
#     * 容器 / LXC / 没有 systemd 的环境
#     * 排障时手工跑，日志直接打屏
#
#   为什么不用 `set -a; . pm.env`：pm.env 里 JAVA_OPTS 的值含空格，
#   直接 source 会被 bash 拆成「命令 + 参数」执行并报 command not found，
#   而且赋值会变成临时赋值、不会导出。这里按 systemd 的语义逐行解析：
#   第一个 '=' 左边是键，右边整段（含空格）是值。
# =====================================================================
set -euo pipefail

APP_DIR="${APP_DIR:-/opt/pm-portal}"
ENV_FILE="${PM_ENV_FILE:-/etc/pm-portal/pm.env}"
JAR="$APP_DIR/pm-server.jar"
CHECK_ONLY="no"
[ "${1:-}" = "--check" ] && CHECK_ONLY="yes"

RED=$'\033[31m'; GRN=$'\033[32m'; YEL=$'\033[33m'; RST=$'\033[0m'
ok()   { echo "  ${GRN}[ OK ]${RST} $*"; }
warn() { echo "  ${YEL}[ !! ]${RST} $*"; }
die()  { echo "${RED}[FAIL]${RST} $*" >&2; exit 1; }

[ -f "$ENV_FILE" ] || die "找不到配置文件 $ENV_FILE"
[ -f "$JAR" ] || die "找不到程序 $JAR"

while IFS='=' read -r k v; do
  case "$k" in ''|'#'*) continue ;; esac
  # 去掉可能存在的行尾 \r（Windows 上编辑过 pm.env 时会有）
  v="${v%$'\r'}"
  export "$k=$v"
done < "$ENV_FILE"

: "${SPRING_PROFILE:=prod-h2}"
: "${SERVER_PORT:=8080}"
: "${JAVA_OPTS:=-Xms256m -Xmx1536m}"

# 字符编码兜底：中文归档目录/文件名依赖 JVM sun.jnu.encoding=UTF-8；
# 宿主若缺某个 LC_* 会让 setlocale 失败并退化成 ASCII，LC_ALL 固定 C.UTF-8 最稳。
: "${LANG:=C.UTF-8}"; export LANG
: "${LC_ALL:=C.UTF-8}"; export LC_ALL

# LibreOffice 无头转换要写用户配置目录，HOME 必须可写
if [ -z "${HOME:-}" ] || [ ! -w "${HOME:-/nonexistent}" ]; then
  export HOME="${PM_ARCHIVE_ROOT:-/var/lib/pm-portal}"
  warn "HOME 不可写，改用 $HOME"
fi

[ -x "$(command -v java)" ] || die "PATH 里没有 java"

echo "配置文件 : $ENV_FILE"
echo "运行形态 : $SPRING_PROFILE"
echo "监听端口 : $SERVER_PORT"
echo "数据目录 : ${PM_DB_DIR:-<profile 默认>}"
echo "日志文件 : ${PM_LOG_FILE:-<控制台>}"
echo "HOME     : $HOME"

if [ -d /var/lib/pm-portal ] && [ ! -w "${PM_DB_DIR:-/var/lib/pm-portal}" ]; then
  warn "当前用户对数据目录没有写权限，正式运行请用 pm 用户：sudo -u pm ./run.sh"
fi

command -v soffice >/dev/null 2>&1 \
  && ok "LibreOffice：$(soffice --version 2>/dev/null | head -1)" \
  || warn "未找到 soffice：Office 附件将无法在线预览"

[ "$CHECK_ONLY" = "yes" ] && { ok "配置检查通过（未启动）"; exit 0; }

echo
echo "启动中...（Ctrl+C 停止）"
exec java $JAVA_OPTS -jar "$JAR" \
  --spring.profiles.active="$SPRING_PROFILE" \
  --server.port="$SERVER_PORT" \
  ${SERVER_ADDRESS:+--server.address="$SERVER_ADDRESS"}
