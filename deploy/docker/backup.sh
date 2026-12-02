#!/usr/bin/env bash
# =====================================================================
# IFM 综合设施管理 · 容器版备份 / 恢复
#
#   备份：sudo ./backup.sh                     # 备份到 ./backups
#         sudo ./backup.sh /mnt/nas/pm-bak     # 指定目录
#         sudo ./backup.sh --keep 30
#
#   恢复：sudo ./backup.sh --restore ./backups/pm-data-20261130-023000.tar.gz
#
#   为什么必须短暂停容器：H2 是单进程独占的文件库，运行中直接拷文件
#   可能拿到不一致的快照（就像直接 cp 一个正在写的 SQLite）。
#   停容器到恢复启动大约 20–40 秒。
#
#   不需要额外拉 alpine 镜像：用 pm-portal 镜像自带的 tar 来打包卷。
# =====================================================================
set -euo pipefail

CONTAINER="${CONTAINER:-pm-portal}"
VOLUME="${VOLUME:-pm-portal-data}"
IMAGE="${IMAGE:-pm-portal:1.0.0}"
DEST="./backups"
KEEP=7
RESTORE_FROM=""

while [ $# -gt 0 ]; do
  case "$1" in
    --keep)    KEEP="${2:-7}"; shift ;;
    --restore) RESTORE_FROM="${2:?--restore 需要文件路径}"; shift ;;
    --volume)  VOLUME="${2:?--volume 需要卷名}"; shift ;;
    --image)   IMAGE="${2:?--image 需要镜像名}"; shift ;;
    -h|--help) sed -n '2,16p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
    -*)        echo "未知参数：$1" >&2; exit 1 ;;
    *)         DEST="$1" ;;
  esac
  shift
done

RED=$'\033[31m'; GRN=$'\033[32m'; YEL=$'\033[33m'; RST=$'\033[0m'
ok()   { echo "  ${GRN}[ OK ]${RST} $*"; }
warn() { echo "  ${YEL}[ !! ]${RST} $*"; }
die()  { echo "${RED}[FAIL]${RST} $*" >&2; exit 1; }

command -v docker >/dev/null || die "没装 docker"
docker volume inspect "$VOLUME" >/dev/null 2>&1 || die "找不到数据卷 $VOLUME。先 docker compose up -d 跑起来"

mkdir -p "$DEST"
DEST="$(cd "$DEST" && pwd)"
TS="$(date +%Y%m%d-%H%M%S)"

# ---------------------------------------------------------------------
# 恢复
# ---------------------------------------------------------------------
if [ -n "$RESTORE_FROM" ]; then
  [ -f "$RESTORE_FROM" ] || die "备份文件不存在：$RESTORE_FROM"
  echo "将从 $RESTORE_FROM 恢复到卷 $VOLUME"
  warn "当前卷里的数据会被覆盖。恢复前会另存一份 pre-restore-$TS"
  read -r -p "确认？输入 yes 回车：" ans
  [ "$ans" = "yes" ] || { echo "已取消"; exit 0; }

  docker run --rm -v "$VOLUME":/data -v "$(dirname "$RESTORE_FROM")":/backup --entrypoint tar \
    "$IMAGE" -czf "/backup/pre-restore-$TS.tar.gz" -C /data . && ok "当前数据已另存：$(dirname "$RESTORE_FROM")/pre-restore-$TS.tar.gz"

  docker stop "$CONTAINER" >/dev/null 2>&1 || true
  docker run --rm -v "$VOLUME":/data -v "$(dirname "$RESTORE_FROM")":/backup --entrypoint tar \
    "$IMAGE" -xzf "/backup/$(basename "$RESTORE_FROM")" -C /data || die "解包失败"
  docker start "$CONTAINER" >/dev/null 2>&1 || warn "容器没起来，手工执行：docker start $CONTAINER"
  ok "恢复完成，容器已启动。验证：docker compose logs -f pm-portal"
  exit 0
fi

# ---------------------------------------------------------------------
# 备份
# ---------------------------------------------------------------------
OUT="$DEST/pm-data-$TS.tar.gz"
echo "备份开始 $TS（卷 $VOLUME）"

echo "  停止容器以保证数据库文件一致..."
docker stop "$CONTAINER" >/dev/null 2>&1 && echo "  容器已停止" || warn "容器本来就没在跑"

set +e
docker run --rm \
  -v "$VOLUME":/data \
  -v "$DEST":/backup \
  --entrypoint tar \
  "$IMAGE" -czf "/backup/$(basename "$OUT")" -C /data .
RC=$?
set -e

echo "  重新启动容器..."
docker start "$CONTAINER" >/dev/null 2>&1 && echo "  容器已启动" || warn "启动失败，请手工执行：docker start $CONTAINER"

[ "$RC" -eq 0 ] || die "打包失败（退出码 $RC）。容器已尝试恢复启动"
[ -f "$OUT" ] || die "没生成 $OUT"
chmod 600 "$OUT"
ok "备份文件：$OUT（$(du -h "$OUT" | cut -f1)）"

# 轮转
REMOVED=0
while IFS= read -r f; do
  [ -n "$f" ] && { rm -f "$f"; REMOVED=$((REMOVED + 1)); }
done <<EOF
$(ls -1t "$DEST"/pm-data-*.tar.gz 2>/dev/null | tail -n +$((KEEP + 1)) || true)
EOF
[ "$REMOVED" -gt 0 ] && ok "清理 $REMOVED 个过期备份（保留最近 $KEEP 份）"

echo
echo "  恢复命令：$0 --restore $OUT"
