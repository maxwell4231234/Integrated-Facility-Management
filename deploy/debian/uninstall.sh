#!/usr/bin/env bash
# =====================================================================
# IFM 综合设施管理 · 卸载
#
#   用法：
#     sudo ./uninstall.sh              停服务、删程序文件；保留 conf/data/logs/backups
#     sudo ./uninstall.sh --purge      连数据、配置、日志、备份、用户一起删
#     sudo ./uninstall.sh --purge --drop-db   额外删掉 MariaDB 里的 pm_portal 库
#     sudo ./uninstall.sh --yes        跳过交互确认（脚本/远程执行用）
#
#   默认行为是「安全卸载」：/opt/ifm/{conf,data,logs,backups} 都留着，
#   重装后数据还在。--purge 才会真正删数据，删前会先把这几项打包到
#   /root/ifm-databak-<时间>.tar.gz，并再确认一次。
# =====================================================================
set -euo pipefail

RUN_USER="pm"
APP_DIR="/opt/ifm"
ETC_DIR="$APP_DIR/conf"
LOG_DIR="$APP_DIR/logs"
DATA_DIR="$APP_DIR/data"
BAK_DIR="$APP_DIR/backups"

PURGE="no"
DROP_DB="no"
ASSUME_YES="no"

for a in "$@"; do
  case "$a" in
    --purge)   PURGE="yes" ;;
    --drop-db) DROP_DB="yes" ;;
    --yes|-y)  ASSUME_YES="yes" ;;
    -h|--help) sed -n '2,13p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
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
echo "  删除程序文件（jar / web / sql / deploy / VERSION / README）"
if [ "$PURGE" = "yes" ]; then
  echo "  ${RED}删除数据目录 $DATA_DIR（归档/附件/数据库，不可恢复）${RST}"
  echo "  ${RED}删除配置 $ETC_DIR、日志 $LOG_DIR、备份 $BAK_DIR、系统用户 $RUN_USER${RST}"
  echo "  （删除前会先打包到 /root/ifm-databak-<时间>.tar.gz）"
else
  echo "  保留 $ETC_DIR、$DATA_DIR（含 db/archive/attachments）、$LOG_DIR、$BAK_DIR"
fi
[ "$DROP_DB" = "yes" ] && echo "  ${RED}DROP DATABASE pm_portal（不可恢复）${RST}"
echo

if [ "$ASSUME_YES" != "yes" ]; then
  read -r -p "确认继续？输入 yes 回车：" ans
  [ "${ans:-}" = "yes" ] || { echo "已取消"; exit 0; }
fi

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
for f in /etc/nginx/sites-enabled/ifm.conf /etc/nginx/sites-available/ifm.conf; do
  [ -e "$f" ] && rm -f "$f" && ok "已删除 $f"
done
if command -v nginx >/dev/null 2>&1 && nginx -t >/dev/null 2>&1; then
  systemctl reload nginx 2>/dev/null || true
fi

# 程序文件（默认只删这些，conf/data/logs/backups 保留）
if [ -d "$APP_DIR" ]; then
  for f in pm-server.jar pm-server.jar.new web web.new sql deploy VERSION README-安装说明.md; do
    rm -rf "${APP_DIR:?}/$f"
  done
  ok "已删除程序文件（$APP_DIR 下 conf/data/logs/backups 保留）"
fi

if [ "$PURGE" = "yes" ]; then
  TS="$(date +%Y%m%d%H%M%S)"
  # 删数据前先把配置/数据/日志/备份整体打包，防手抖
  if [ -d "$APP_DIR" ]; then
    BAK="/root/ifm-databak-$TS.tar.gz"
    _items=()
    for d in conf data logs backups; do [ -d "$APP_DIR/$d" ] && _items+=("$d"); done
    if [ ${#_items[@]} -gt 0 ]; then
      tar -czf "$BAK" -C "$APP_DIR" "${_items[@]}" 2>/dev/null \
        && ok "已备份到 $BAK（确认不再需要后自行删除）" || warn "备份失败，仍继续删除"
    fi
  fi
  if [ "$DROP_DB" = "yes" ] && command -v mariadb >/dev/null 2>&1; then
    mariadb -e "DROP DATABASE IF EXISTS pm_portal;" \
      && ok "已删除数据库 pm_portal" || warn "删除数据库失败，请手工执行 DROP DATABASE"
  fi
  rm -rf "${APP_DIR:?}"
  ok "已删除 $APP_DIR（含 conf/data/logs/backups）"
  if id -u "$RUN_USER" >/dev/null 2>&1; then
    userdel "$RUN_USER" 2>/dev/null || warn "userdel 失败（可能有进程占用），可稍后手工删除"
    ok "已删除用户 $RUN_USER"
  fi
else
  # 清理 LibreOffice 残留的用户配置（位于数据目录 HOME 下，删了会自动重建）
  rm -rf "$DATA_DIR/.config/libreoffice" 2>/dev/null || true
  warn "保留 $ETC_DIR/pm.env、$DATA_DIR（含 db/archive/attachments）、$LOG_DIR、$BAK_DIR"
  warn "确认不再需要后执行：sudo ./uninstall.sh --purge"
fi

echo
ok "卸载完成"
