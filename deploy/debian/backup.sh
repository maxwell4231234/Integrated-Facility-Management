#!/usr/bin/env bash
# =====================================================================
# IFM 综合设施管理 · 备份（可挂 cron 每日执行）
#
#   用法：
#     sudo ./backup.sh                     # 默认备份到 /opt/ifm/backups
#     sudo ./backup.sh /mnt/nas/pm-bak     # 指定输出目录（建议挂 NAS/异地盘）
#     sudo ./backup.sh --keep 30           # 保留最近 30 份（默认 14）
#     sudo ./backup.sh --hot               # 不停服务直接拷（H2 模式下有风险）
#
#   内容：数据库 + archive（归档 PDF）+ attachments（附件）+ 环境变量文件
#   说明：H2 是单进程独占文件库，安全备份必须短暂停服（约 10–30 秒）。
#        MariaDB 模式用 mariadb-dump，全程不停服。
# =====================================================================
set -euo pipefail

KEEP=14
HOT="no"
APP_DIR="${PM_APP_DIR:-${APP_DIR:-/opt/ifm}}"
ETC_DIR="${PM_ETC_DIR:-${ETC_DIR:-$APP_DIR/conf}}"
DATA_DIR="${PM_DATA_DIR:-${DATA_DIR:-$APP_DIR/data}}"
DEST="${PM_BAK_DIR:-${DEST:-$APP_DIR/backups}}"
SERVICE="${SERVICE:-pm-server}"

while [ $# -gt 0 ]; do
  case "$1" in
    --keep) KEEP="${2:-14}"; shift 2 ;;
    --hot)  HOT="yes"; shift ;;
    -h|--help) sed -n '2,13p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
    -*) echo "未知参数：$1"; exit 1 ;;
    *)  DEST="$1"; shift ;;
  esac
done

RED=$'\033[31m'; GRN=$'\033[32m'; YEL=$'\033[33m'; RST=$'\033[0m'
ok()   { echo "  ${GRN}[ OK ]${RST} $*"; }
warn() { echo "  ${YEL}[ !! ]${RST} $*"; }
die()  { echo "${RED}[FAIL]${RST} $*" >&2; exit 1; }

[ "$(id -u)" -eq 0 ] || die "请用 sudo 执行（需要停/起服务）"
[ -f "$ETC_DIR/pm.env" ] || die "找不到 $ETC_DIR/pm.env，系统未安装？"

PROFILE="$(grep -E '^SPRING_PROFILE=' "$ETC_DIR/pm.env" | cut -d= -f2- || echo prod-h2)"
TS="$(date +%Y%m%d-%H%M%S)"
mkdir -p "$DEST"
chmod 750 "$DEST" 2>/dev/null || true
OUT="$DEST/ifm-$TS.tar.gz"

WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

echo "备份开始 $TS（PROFILE=$PROFILE）"

# ---------------------------------------------------------------------
# 1. 数据库
# ---------------------------------------------------------------------
if [ "$PROFILE" = "prod-h2" ]; then
  if [ "$HOT" = "yes" ]; then
    warn "--hot：服务运行中直接拷贝 db 文件，可能得到不一致快照"
    cp -R "$DATA_DIR/db" "$WORK/db"
  else
    echo "  停止服务以获取一致的数据库快照..."
    systemctl stop "$SERVICE" || die "停服务失败"
    cp -R "$DATA_DIR/db" "$WORK/db"
    systemctl start "$SERVICE" || die "重启服务失败！请立即人工执行 systemctl start $SERVICE"
    echo "  服务已恢复"
    ok "数据库快照：$WORK/db（$(du -sh "$WORK/db" | cut -f1)）"
  fi
else
  DB_NAME="$(grep -E '^DB_NAME=' "$ETC_DIR/pm.env" | cut -d= -f2- || echo pm_portal)"
  DB_USER="$(grep -E '^DB_USER=' "$ETC_DIR/pm.env" | cut -d= -f2- || echo pm)"
  DB_PASS="$(grep -E '^DB_PASSWORD=' "$ETC_DIR/pm.env" | cut -d= -f2- || true)"
  DB_HOST="$(grep -E '^DB_HOST=' "$ETC_DIR/pm.env" | cut -d= -f2- || echo 127.0.0.1)"
  MYSQL_PWD="$DB_PASS" mariadb-dump -h"$DB_HOST" -u"$DB_USER" \
      --single-transaction --routines --events "$DB_NAME" > "$WORK/db.sql" \
    || die "数据库导出失败"
  gzip -f "$WORK/db.sql"
  ok "数据库导出：$(du -sh "$WORK/db.sql.gz" | cut -f1)"
fi

# ---------------------------------------------------------------------
# 2. 归档与附件（只读文件，可在线拷）
# ---------------------------------------------------------------------
mkdir -p "$WORK/files"
for d in archive attachments; do
  [ -d "$DATA_DIR/$d" ] && cp -R "$DATA_DIR/$d" "$WORK/files/$d"
done
cp -R "$ETC_DIR/pm.env" "$WORK/pm.env" 2>/dev/null || true
[ -f "$APP_DIR/VERSION" ] && cp -R "$APP_DIR/VERSION" "$WORK/VERSION"
ok "归档与附件：$(du -sh "$WORK/files" | cut -f1)"

# ---------------------------------------------------------------------
# 3. 打包
# ---------------------------------------------------------------------
tar -czf "$OUT" -C "$WORK" . || die "打包失败"
chmod 600 "$OUT"
ok "备份文件：$OUT（$(du -h "$OUT" | cut -f1)）"

# ---------------------------------------------------------------------
# 4. 轮转
# ---------------------------------------------------------------------
mapfile -t OLD < <(ls -1t "$DEST"/ifm-*.tar.gz 2>/dev/null | tail -n +$((KEEP + 1)))
if [ ${#OLD[@]} -gt 0 ]; then
  for f in "${OLD[@]}"; do rm -f "$f"; done
  ok "已清理 ${#OLD[@]} 个过期备份（保留最近 $KEEP 份）"
fi

echo "备份完成：$OUT"
