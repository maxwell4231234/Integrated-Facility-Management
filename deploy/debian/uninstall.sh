#!/usr/bin/env bash
# =====================================================================
# IFM 综合设施管理 · 卸载
#
#   用法：
#     sudo ./uninstall.sh              停服务、删程序，保留数据与配置
#     sudo ./uninstall.sh --purge      连数据、日志、用户、数据库一起删
#     sudo ./uninstall.sh --purge --drop-db   额外删掉 MariaDB 里的 pm_portal 库
#
#   默认行为是「安全卸载」：库和 archive/attachments 都留着，
#   重装后数据还在。--purge 才会真正删数据，删前会让你再确认一次。
# =====================================================================
set -euo pipefail

RUN_USER="pm"
APP_DIR="/opt/pm-portal"
ETC_DIR="/etc/pm-portal"
LOG_DIR="/var/log/pm-portal"
DATA_DIR="/var/lib/pm-portal"

PURGE="no"
DROP_DB="no"

for a in "$@"; do
  case "$a" in
    --purge)   PURGE="yes" ;;
    --drop-db) DROP_DB="yes" ;;
    -h|--help) sed -n '2,14p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) echo "未知参数：$a"; exit 1 ;;
  esac
done

RED=$'\033[31m'; GRN=$'\033[32m'; YEL=$'\033[33m'; RST=$'\033[0m'
ok()   { echo "  ${GRN}[ OK ]${RST} $*"; }
warn() { echo "  ${YEL}[ !! ]${RST} $*"; }
die()  { echo "${RED}[FAIL]${RST} $*" >&2; exit 1; }

[ "$(id -u)" -eq 0 ] || die "请用 sudo 执行"

echo
echo "将要执行："
echo "  停止并禁用 systemd 服务 pm-server"
echo "  删除程序目录 $APP_DIR"
if [ "$PURGE" = "yes" ]; then
  echo "  ${RED}删除数据目录 $DATA_DIR（归档/附件/数据库，不可恢复）${RST}"
  echo "  ${RED}删除日志 $LOG_DIR、配置 $ETC_DIR、系统用户 $RUN_USER${RST}"
else
  echo "  保留数据目录 $DATA_DIR、日志 $LOG_DIR、配置 $ETC_DIR"
fi
[ "$DROP_DB" = "yes" ] && echo "  ${RED}DROP DATABASE pm_portal（不可恢复）${RST}"
echo

read -r -p "确认继续？输入 yes 回车：" ans
[ "$ans" = "yes" ] || { echo "已取消"; exit 0; }

# ---------------------------------------------------------------------
if systemctl list-unit-files 2>/dev/null | grep -q '^pm-server.service'; then
  systemctl stop pm-server 2>/dev/null || true
  systemctl disable pm-server 2>/dev/null || true
  ok "服务已停止并禁用"
fi
rm -f /etc/systemd/system/pm-server.service
systemctl daemon-reload 2>/dev/null || true
ok "已删除 systemd 单元"

# nginx 站点
for f in /etc/nginx/sites-enabled/pm-portal.conf /etc/nginx/sites-available/pm-portal.conf; do
  [ -e "$f" ] && rm -f "$f" && ok "已删除 $f"
done
if command -v nginx >/dev/null 2>&1 && nginx -t >/dev/null 2>&1; then
  systemctl reload nginx 2>/dev/null || true
fi

# 程序
if [ -d "$APP_DIR" ]; then
  rm -rf "$APP_DIR"
  ok "已删除 $APP_DIR"
fi

# 日志
if [ "$PURGE" = "yes" ]; then
  if [ "$DROP_DB" = "yes" ] && command -v mariadb >/dev/null 2>&1; then
    cp -R "$DATA_DIR" "${DATA_DIR}.bak-$(date +%Y%m%d%H%M%S)" 2>/dev/null || true
    mariadb -e "DROP DATABASE IF EXISTS pm_portal;" \
      && ok "已删除数据库 pm_portal" || warn "删除数据库失败，请手工执行 DROP DATABASE"
  fi
  # 删数据前再留一份压缩备份，防手抖
  if [ -d "$DATA_DIR" ]; then
    BAK="/root/pm-portal-databak-$(date +%Y%m%d%H%M%S).tar.gz"
    tar -czf "$BAK" -C "$(dirname "$DATA_DIR")" "$(basename "$DATA_DIR")" 2>/dev/null \
      && ok "已备份到 $BAK（确认不再需要后自行删除）" || warn "备份失败，仍继续删除"
    rm -rf "$DATA_DIR"
    ok "已删除 $DATA_DIR"
  fi
  rm -rf "$LOG_DIR" "$ETC_DIR"
  ok "已删除 $LOG_DIR 与 $ETC_DIR"
  if id -u "$RUN_USER" >/dev/null 2>&1; then
    userdel "$RUN_USER" 2>/dev/null || warn "userdel 失败（可能有进程占用），可稍后手工删除"
    ok "已删除用户 $RUN_USER"
  fi
else
  warn "保留 $DATA_DIR（含 db/archive/attachments）与 $ETC_DIR/pm.env"
  warn "确认不再需要后执行：sudo ./uninstall.sh --purge"
fi

# 清理 LibreOffice 残留的用户配置
rm -rf "$DATA_DIR/.config/libreoffice" 2>/dev/null || true

echo
ok "卸载完成"
