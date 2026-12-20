#!/usr/bin/env bash
# =====================================================================
# IFM 综合设施管理 · 回滚到指定备份
#
#   用法：
#     ls -lt /opt/ifm/backups/                     # 看有哪些备份
#     sudo ./rollback.sh /opt/ifm/backups/20261130120000
#     sudo ./rollback.sh <备份目录> --no-db              # 只回程序，不动数据库
#
#   回滚前会把「当前」再存一份到 <备份根>/pre-rollback-<时间>，
#   万一是回滚错了还能再回来。
#
#   环境变量覆盖：APP_DIR ETC_DIR DATA_DIR RUN_USER RUN_GROUP SERVICE SYSTEMD=auto|no
# =====================================================================
set -euo pipefail

APP_DIR="${APP_DIR:-/opt/ifm}"
ETC_DIR="${ETC_DIR:-$APP_DIR/conf}"
DATA_DIR="${DATA_DIR:-$APP_DIR/data}"
RUN_USER="${RUN_USER:-pm}"
RUN_GROUP="${RUN_GROUP:-pm}"
SERVICE="${SERVICE:-pm-server}"
SYSTEMD="${SYSTEMD:-auto}"
HEALTH_TIMEOUT="${HEALTH_TIMEOUT:-90}"

BAK=""
WITH_DB="yes"
for a in "$@"; do
  case "$a" in
    --no-db)   WITH_DB="no" ;;
    -h|--help) sed -n '2,13p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
    -*)        echo "未知参数：$a" >&2; exit 1 ;;
    *)         BAK="$a" ;;
  esac
done

RED=$'\033[31m'; GRN=$'\033[32m'; YEL=$'\033[33m'; RST=$'\033[0m'
ok()   { echo "  ${GRN}[ OK ]${RST} $*"; }
warn() { echo "  ${YEL}[ !! ]${RST} $*"; }
die()  { echo "${RED}[FAIL]${RST} $*" >&2; exit 1; }
env_of() { sed -n "s/^$1=//p" "$ETC_DIR/pm.env" 2>/dev/null | head -1; }

[ -n "$BAK" ] || die "用法：sudo ./rollback.sh <备份目录>"
[ -d "$BAK" ] || die "备份目录不存在：$BAK"
[ -f "$BAK/pm-server.jar" ] || die "$BAK 下没有 pm-server.jar，这不是一个完整备份"

if [ "$SYSTEMD" = "auto" ]; then
  [ -d /run/systemd/system ] && SYSTEMD="yes" || SYSTEMD="no"
fi
if [ "$SYSTEMD" = "yes" ] && [ "$(id -u)" -ne 0 ]; then die "请用 sudo 执行"; fi

TS="$(date +%Y%m%d%H%M%S)"
BAK_ROOT="$(dirname "$BAK")"
echo "  回滚目标：$BAK（版本 $(cat "$BAK/VERSION" 2>/dev/null || echo unknown)）"
echo "  当前版本：$(cat "$APP_DIR/VERSION" 2>/dev/null || echo unknown)"
echo "  数据库  ：$( [ "$WITH_DB" = "yes" ] && echo "一并回退" || echo "保持不动" )"

if [ "$SYSTEMD" = "yes" ]; then
  read -r -p "  确认？输入 yes 回车：" ans
  [ "${ans:-}" = "yes" ] || { echo "已取消"; exit 0; }
fi

# 先把当前状态另存，回滚错了还能回来
SAFE="$BAK_ROOT/pre-rollback-$TS"
mkdir -p "$SAFE"
cp -R "$APP_DIR/pm-server.jar" "$SAFE/" 2>/dev/null || true
cp -R "$APP_DIR/web" "$SAFE/web" 2>/dev/null || true
echo "$(cat "$APP_DIR/VERSION" 2>/dev/null || echo unknown)" > "$SAFE/VERSION"
[ -d "$DATA_DIR/db" ] && { cp -R "$DATA_DIR/db" "$SAFE/db" 2>/dev/null || true; }
ok "回滚前的状态已另存：$SAFE"

[ "$SYSTEMD" = "yes" ] && { systemctl stop "$SERVICE" || warn "停服务失败"; }

# ---------------------------------------------------------------------
# 数据库
# ---------------------------------------------------------------------
if [ "$WITH_DB" = "yes" ]; then
  if [ -d "$BAK/db" ]; then
    if [ -d "$DATA_DIR/db" ]; then
      rm -rf "$DATA_DIR/db.rolled-back-$TS"
      mv "$DATA_DIR/db" "$DATA_DIR/db.rolled-back-$TS" 2>/dev/null || true
    fi
    cp -R "$BAK/db" "$DATA_DIR/db"
    id -u "$RUN_USER" >/dev/null 2>&1 && chown -R "$RUN_USER:$RUN_GROUP" "$DATA_DIR/db" || true
    ok "H2 数据库已回退（回滚前的库留在 $DATA_DIR/db.rolled-back-$TS）"
  elif [ -f "$BAK/db.sql.gz" ]; then
    gunzip -c "$BAK/db.sql.gz" > "/tmp/pm-rollback-$TS.sql"
    mariadb pm_portal < "/tmp/pm-rollback-$TS.sql" && ok "MySQL/MariaDB 数据已回退" || die "数据库回退失败"
    rm -f "/tmp/pm-rollback-$TS.sql"
  elif [ -f "$BAK/db.sql" ]; then
    mariadb pm_portal < "$BAK/db.sql" && ok "MySQL/MariaDB 数据已回退" || die "数据库回退失败"
  else
    warn "备份里没有数据库，只回程序文件"
  fi
else
  warn "按参数不回退数据库（程序版本与库结构可能不匹配，确认清楚）"
fi

# ---------------------------------------------------------------------
# 程序
# ---------------------------------------------------------------------
cp -R "$BAK/pm-server.jar" "$APP_DIR/pm-server.jar"
if [ -d "$BAK/web" ]; then
  rm -rf "$APP_DIR/web"
  cp -R "$BAK/web" "$APP_DIR/web"
  chmod -R a+rX "$APP_DIR/web"
fi
[ -f "$BAK/VERSION" ] && cp -R "$BAK/VERSION" "$APP_DIR/VERSION"
# 让 /api/health 报的版本也跟着回退（不动 pm.env 其余内容）
RB_VER="$(cat "$BAK/VERSION" 2>/dev/null || true)"
if [ -n "$RB_VER" ] && grep -q '^PM_VERSION=' "$ETC_DIR/pm.env" 2>/dev/null; then
  sed -i "s/^PM_VERSION=.*/PM_VERSION=$RB_VER/" "$ETC_DIR/pm.env"
fi
[ -f "$BAK/pm.env" ] && warn "备份里带了 pm.env，但不会自动覆盖 $ETC_DIR/pm.env（避免丢失后来改过的端口与密钥）"
# 只修程序文件属主，不碰 conf/data/logs/backups
if id -u "$RUN_USER" >/dev/null 2>&1; then
  chown "$RUN_USER:$RUN_GROUP" "$APP_DIR/pm-server.jar" "$APP_DIR/VERSION" 2>/dev/null || true
  [ -d "$APP_DIR/web" ] && chown -R "$RUN_USER:$RUN_GROUP" "$APP_DIR/web" 2>/dev/null || true
fi
ok "程序已回退到 $(cat "$APP_DIR/VERSION" 2>/dev/null || echo unknown)"

# ---------------------------------------------------------------------
# 启动与自检
# ---------------------------------------------------------------------
PORT="$(env_of SERVER_PORT)"; PORT="${PORT:-8080}"

if [ "$SYSTEMD" = "no" ]; then
  warn "SYSTEMD=no，未启动服务；请自行用 $APP_DIR/deploy/debian/run.sh 验证"
  exit 0
fi

systemctl start "$SERVICE" || die "启动失败，看 journalctl -u $SERVICE -n 80 --no-pager"
WAITED=0
while [ "$WAITED" -lt "$HEALTH_TIMEOUT" ]; do
  if curl -fsS --max-time 2 "http://127.0.0.1:$PORT/api/health" >/dev/null 2>&1; then
    ok "回滚完成，服务已就绪：$(curl -fsS "http://127.0.0.1:$PORT/api/health")"
    exit 0
  fi
  sleep 2; WAITED=$((WAITED + 2))
done
die "回滚后 ${HEALTH_TIMEOUT} 秒未就绪，请查 journalctl -u $SERVICE -n 100 --no-pager"
