#!/usr/bin/env bash
# =====================================================================
# IFM 综合设施管理 · 目录布局收拢（旧布局 → /opt/ifm/{conf,data,logs,backups}）
#
#   背景：1.3.17 起把散落在系统各处的配置/数据/日志/备份统一收到程序目录
#         /opt/ifm/conf、/opt/ifm/data、/opt/ifm/logs、/opt/ifm/backups 下。
#         本脚本负责把已安装的旧布局（/etc/ifm、/var/lib/ifm、/var/log/ifm、
#         /var/backups/ifm）一次性搬过去并改好配置与 systemd 单元。
#
#   用法：
#     sudo ./migrate-home.sh                迁移到新布局（先备份，失败自动回退）
#     sudo ./migrate-home.sh --dry-run      只检查并打印将要做什么
#     sudo ./migrate-home.sh --rollback     把新布局原样搬回旧布局
#     sudo ./migrate-home.sh --yes          不交互确认（脚本/远程执行用）
#
#   流程（迁移）：
#     1) 检查旧布局存在、目标目录为空、磁盘空间够
#     2) 全量备份旧目录 + systemd 单元 → /root/ifm-pre-migrate-<时间>.tar.gz
#     3) 停服务 → 改写 pm.env 与 unit 路径 → 搬目录（同盘 mv，跨盘 cp -a+校验）
#        → usermod -d /opt/ifm/data pm → 修正权限 → daemon-reload → 启动
#        → 轮询 /api/health（90 秒）；任一步失败自动反向搬回旧布局
#
#   环境变量覆盖（批量演练用）：
#     APP_DIR OLD_ETC_DIR OLD_DATA_DIR OLD_LOG_DIR OLD_BAK_DIR UNIT_FILE
#     RUN_USER RUN_GROUP SERVICE SYSTEMD=auto|yes|no BACKUP_DIR HEALTH_TIMEOUT
# =====================================================================
set -Eeuo pipefail

MODE="migrate"
DRY="no"
ASSUME="no"

RED=$'\033[31m'; GRN=$'\033[32m'; YEL=$'\033[33m'; CYA=$'\033[36m'; RST=$'\033[0m'
ok()   { echo "  ${GRN}[ OK ]${RST} $*"; }
warn() { echo "  ${YEL}[ !! ]${RST} $*"; }
err()  { echo "  ${RED}$*${RST}" >&2; }
die()  { echo "${RED}[FAIL]${RST} $*" >&2; exit 1; }
step() { echo; echo "${CYA}== $* ==${RST}"; }
is_tty() { [ -t 0 ] && [ -t 1 ]; }

usage() { sed -n '2,26p' "$0" | sed 's/^# \{0,1\}//'; exit 0; }

while [ $# -gt 0 ]; do
  case "$1" in
    --rollback) MODE="rollback" ;;
    --dry-run)  DRY="yes" ;;
    --yes|-y)   ASSUME="yes" ;;
    -h|--help)  usage ;;
    *) die "未知参数：$1（用 --help 查看用法）" ;;
  esac
  shift
done

APP_DIR="${APP_DIR:-/opt/ifm}"
RUN_USER="${RUN_USER:-pm}"
RUN_GROUP="${RUN_GROUP:-pm}"
SERVICE="${SERVICE:-pm-server}"
SYSTEMD="${SYSTEMD:-auto}"
HEALTH_TIMEOUT="${HEALTH_TIMEOUT:-90}"

# 旧布局位置
OLD_ETC="${OLD_ETC_DIR:-/etc/ifm}"
OLD_DATA="${OLD_DATA_DIR:-/var/lib/ifm}"
OLD_LOG="${OLD_LOG_DIR:-/var/log/ifm}"
OLD_BAK="${OLD_BAK_DIR:-/var/backups/ifm}"
UNIT_FILE="${UNIT_FILE:-/etc/systemd/system/pm-server.service}"
BACKUP_DIR="${BACKUP_DIR:-/root}"

# 新布局位置
NEW_CONF="$APP_DIR/conf"
NEW_DATA="$APP_DIR/data"
NEW_LOG="$APP_DIR/logs"
NEW_BAK="$APP_DIR/backups"
ENV_OLD="$OLD_ETC/pm.env"
ENV_NEW="$NEW_CONF/pm.env"

if [ "$SYSTEMD" = "auto" ]; then
  if [ -d /run/systemd/system ]; then SYSTEMD="yes"; else SYSTEMD="no"; fi
fi

if [ "$DRY" = "no" ] && [ "$SYSTEMD" = "yes" ] && [ "$(id -u)" -ne 0 ]; then
  die "请用 sudo 执行（加 --dry-run 可先看计划）"
fi

PORT="8080"
CAN_CHOWN="no"
if [ "$(id -u)" -eq 0 ] && id -u "$RUN_USER" >/dev/null 2>&1 && getent group "$RUN_GROUP" >/dev/null 2>&1; then
  CAN_CHOWN="yes"
fi

# ---------------------------------------------------------------------
# 通用小工具
# ---------------------------------------------------------------------
read_port() {
  local f="$1" p=""
  [ -f "$f" ] && p="$(sed -n 's/^SERVER_PORT=//p' "$f" 2>/dev/null | head -1)"
  echo "${p:-8080}"
}

health_url() { echo "http://127.0.0.1:$PORT/api/health"; }

health_body() { curl -fsS --max-time 3 "$(health_url)" 2>/dev/null || true; }

wait_health() {
  local t=0
  while [ "$t" -lt "$HEALTH_TIMEOUT" ]; do
    if curl -fsS --max-time 2 "$(health_url)" >/dev/null 2>&1; then return 0; fi
    sleep 2; t=$((t + 2))
  done
  return 1
}

# 改写文件中的旧/新布局路径（$1=文件 $2=forward|back）
rewrite_paths() {
  local f="$1" dir="$2"
  [ -f "$f" ] || return 0
  if [ "$DRY" = "yes" ]; then
    echo "    ${YEL}(dry)${RST} 改写路径（$dir）：$f"
    return 0
  fi
  if [ "$dir" = "forward" ]; then
    sed -i \
      -e "s#${OLD_ETC}#${NEW_CONF}#g" \
      -e "s#${OLD_DATA}#${NEW_DATA}#g" \
      -e "s#${OLD_LOG}#${NEW_LOG}#g" \
      -e "s#${OLD_BAK}#${NEW_BAK}#g" "$f" || { err "改写失败：$f"; return 1; }
  else
    sed -i \
      -e "s#${NEW_CONF}#${OLD_ETC}#g" \
      -e "s#${NEW_DATA}#${OLD_DATA}#g" \
      -e "s#${NEW_LOG}#${OLD_LOG}#g" \
      -e "s#${NEW_BAK}#${OLD_BAK}#g" "$f" || { err "改写失败：$f"; return 1; }
  fi
  ok "已改写路径（$dir）：$f"
  return 0
}

# 目录内容清单（相对路径 + 类型 + 文件大小/链接目标）一致即视为拷贝完整
tree_manifest() {
  local dir="$1" out="$2"
  (
    cd "$dir" || exit 1
    find . \( -type f -printf 'f\t%P\t%s\n' \) -o \
           \( -type l -printf 'l\t%P\t%l\n' \) -o \
           \( -type d -printf 'd\t%P\n' \) | sort
  ) > "$out"
}
same_tree() {
  local a b rc=0
  a="$(mktemp)" || return 1
  b="$(mktemp)" || return 1
  if ! tree_manifest "$1" "$a" || ! tree_manifest "$2" "$b"; then
    rm -f "$a" "$b"
    return 1
  fi
  diff -q "$a" "$b" >/dev/null || rc=1
  rm -f "$a" "$b"
  return "$rc"
}

# 搬目录：同文件系统 mv；跨文件系统先拷到临时目录 + 校验后才原子改名，最后删源
# 第 4 个参数 dedup：回退时若目标旧目录与源内容完全一致，直接移除新副本（防中断残留）
move_tree() {
  local src="$1" dst="$2" label="$3" mode="${4:-}"
  if [ "$DRY" = "yes" ]; then
    if [ -e "$src" ]; then
      echo "    ${YEL}(dry)${RST} $label：$src → $dst"
    else
      echo "    ${YEL}(dry)${RST} $label：$src 不存在（将建空目录 $dst）"
    fi
    return 0
  fi
  if [ ! -e "$src" ]; then
    if [ ! -e "$dst" ]; then
      mkdir -p "$dst" || { err "$label：创建空目录失败 $dst"; return 1; }
      warn "$label：源 $src 不存在，已建空目录 $dst"
    fi
    return 0
  fi
  if [ -e "$dst" ]; then
    if [ -d "$dst" ] && [ -z "$(ls -A "$dst" 2>/dev/null)" ]; then
      rmdir "$dst" || { err "$label：空目标目录无法移除：$dst"; return 1; }
    elif [ "$mode" = "dedup" ] && [ -d "$src" ] && [ -d "$dst" ] && same_tree "$src" "$dst"; then
      rm -rf "$src" || { err "$label：移除重复副本失败：$src"; return 1; }
      ok "$label：旧目录 $dst 已保留（内容一致，移除新副本 $src）"
      return 0
    else
      err "$label：目标 $dst 已存在且非空，无法迁移"
      return 1
    fi
  fi
  mkdir -p "$(dirname "$dst")" || return 1
  local dsrc ddst
  dsrc="$(stat -c %d "$src")" || return 1
  ddst="$(stat -c %d "$(dirname "$dst")")" || return 1
  if [ "$dsrc" = "$ddst" ] && [ "${MIGRATE_FORCE_COPY:-no}" != "yes" ]; then
    mv "$src" "$dst" || { err "$label：mv 失败 $src → $dst"; return 1; }
  else
    local tmp="${dst}.migrating-$$"
    rm -rf "$tmp"
    mkdir -p "$tmp" || { err "$label：创建临时目录失败 $tmp"; return 1; }
    if ! cp -a "$src/." "$tmp/" 2>/dev/null; then
      # 个别文件系统（NAS/CIFS 或受限环境）不允许保留时间戳/属主，退回只保内容再校验
      rm -rf "$tmp"; mkdir -p "$tmp" || return 1
      if ! cp -R "$src/." "$tmp/"; then
        rm -rf "$tmp"
        err "$label：cp 失败 $src → $dst（源未动，目标未落位）"
        return 1
      fi
      warn "$label：cp -a 保留元数据失败，已按内容拷贝（属主/权限由后续步骤统一修正）"
    fi
    sync
    if ! same_tree "$src" "$tmp"; then
      rm -rf "$tmp"
      err "$label：拷贝校验不一致（源 $src 保留，临时副本已清）"
      return 1
    fi
    if ! mv "$tmp" "$dst"; then
      rm -rf "$tmp"
      err "$label：临时目录改名失败 $tmp → $dst（源未动）"
      return 1
    fi
    rm -rf "$src" || { err "$label：删除源失败：$src（目标 $dst 已就绪）"; return 1; }
  fi
  ok "$label：$src → $dst"
  return 0
}

fix_perms_forward() {
  local fail=0 f d
  # 程序文件归 pm:pm（只递归 web/sql/deploy；禁止对 APP_DIR 整体递归）
  if [ "$CAN_CHOWN" = "yes" ]; then
    chown "$RUN_USER:$RUN_GROUP" "$APP_DIR" || fail=1
    for f in "$APP_DIR/pm-server.jar" "$APP_DIR/VERSION" "$APP_DIR/README-安装说明.md"; do
      [ -e "$f" ] && { chown "$RUN_USER:$RUN_GROUP" "$f" || fail=1; }
    done
    for d in "$APP_DIR/web" "$APP_DIR/sql" "$APP_DIR/deploy"; do
      [ -d "$d" ] && { chown -R "$RUN_USER:$RUN_GROUP" "$d" || fail=1; }
    done
  fi
  chmod 750 "$APP_DIR" 2>/dev/null || fail=1
  # 配置目录 root:pm 750；pm.env pm:pm 600
  if [ -d "$NEW_CONF" ]; then
    if [ "$CAN_CHOWN" = "yes" ]; then chown root:"$RUN_GROUP" "$NEW_CONF" || fail=1; fi
    chmod 750 "$NEW_CONF" || fail=1
  fi
  if [ -f "$ENV_NEW" ]; then
    if [ "$CAN_CHOWN" = "yes" ]; then chown "$RUN_USER:$RUN_GROUP" "$ENV_NEW" || fail=1; fi
    chmod 600 "$ENV_NEW" || fail=1
  fi
  # 数据与日志 pm:pm 750；备份 root:root 750
  for d in "$NEW_DATA" "$NEW_LOG"; do
    [ -d "$d" ] || continue
    if [ "$CAN_CHOWN" = "yes" ]; then chown -R "$RUN_USER:$RUN_GROUP" "$d" || fail=1; fi
    chmod 750 "$d" || fail=1
  done
  if [ -d "$NEW_BAK" ]; then
    if [ "$CAN_CHOWN" = "yes" ]; then chown root:root "$NEW_BAK" || fail=1; fi
    chmod 750 "$NEW_BAK" || fail=1
  fi
  return "$fail"
}

fix_perms_old() {
  local fail=0 d
  if [ -d "$OLD_ETC" ]; then
    if [ "$CAN_CHOWN" = "yes" ]; then chown root:root "$OLD_ETC" || fail=1; fi
    chmod 750 "$OLD_ETC" || fail=1
  fi
  if [ -f "$ENV_OLD" ]; then
    if [ "$CAN_CHOWN" = "yes" ]; then chown "$RUN_USER:$RUN_GROUP" "$ENV_OLD" || fail=1; fi
    chmod 600 "$ENV_OLD" || fail=1
  fi
  for d in "$OLD_DATA" "$OLD_LOG"; do
    [ -d "$d" ] || continue
    if [ "$CAN_CHOWN" = "yes" ]; then chown -R "$RUN_USER:$RUN_GROUP" "$d" || fail=1; fi
    chmod 750 "$d" || fail=1
  done
  if [ -d "$OLD_BAK" ]; then
    if [ "$CAN_CHOWN" = "yes" ]; then chown root:root "$OLD_BAK" || fail=1; fi
    chmod 750 "$OLD_BAK" || fail=1
  fi
  return "$fail"
}

# 按方向改写配置/单元并搬目录（forward：旧→新；back：新→旧）
apply_layout() {
  local dir="$1" f
  [ -f "$UNIT_FILE" ] && { rewrite_paths "$UNIT_FILE" "$dir" || return 1; }
  for f in "$ENV_OLD" "$ENV_NEW"; do
    if [ -f "$f" ]; then rewrite_paths "$f" "$dir" || return 1; fi
  done
  if [ "$dir" = "forward" ]; then
    move_tree "$OLD_BAK" "$NEW_BAK" "备份目录" || return 1
    move_tree "$OLD_LOG" "$NEW_LOG" "日志目录" || return 1
    move_tree "$OLD_DATA" "$NEW_DATA" "数据目录" || return 1
    move_tree "$OLD_ETC" "$NEW_CONF" "配置目录" || return 1
    if id -u "$RUN_USER" >/dev/null 2>&1; then
      usermod -d "$NEW_DATA" "$RUN_USER" || warn "usermod -d $NEW_DATA $RUN_USER 失败（服务仍由单元 HOME 控制，可稍后手工改）"
    fi
    fix_perms_forward || return 1
  else
    move_tree "$NEW_BAK" "$OLD_BAK" "备份目录" dedup || return 1
    move_tree "$NEW_LOG" "$OLD_LOG" "日志目录" dedup || return 1
    move_tree "$NEW_DATA" "$OLD_DATA" "数据目录" dedup || return 1
    move_tree "$NEW_CONF" "$OLD_ETC" "配置目录" dedup || return 1
    if id -u "$RUN_USER" >/dev/null 2>&1; then
      usermod -d "$OLD_DATA" "$RUN_USER" || warn "usermod -d $OLD_DATA $RUN_USER 失败（可稍后手工改）"
    fi
    fix_perms_old || return 1
  fi
  return 0
}

# 停服务（SYSTEMD=no 或 --dry-run 跳过）
stop_service() {
  if [ "$SYSTEMD" != "yes" ]; then warn "SYSTEMD=$SYSTEMD，跳过停服务"; return 0; fi
  if [ "$DRY" = "yes" ]; then echo "    ${YEL}(dry)${RST} systemctl stop $SERVICE"; return 0; fi
  systemctl stop "$SERVICE" || { err "停服务失败：systemctl stop $SERVICE"; return 1; }
  ok "服务已停止"
  return 0
}

# 启动服务并等健康检查
start_and_health() {
  if [ "$SYSTEMD" != "yes" ]; then
    warn "SYSTEMD=$SYSTEMD，跳过启动与健康检查"
    return 0
  fi
  systemctl daemon-reload || warn "systemctl daemon-reload 返回非 0"
  if ! systemctl start "$SERVICE"; then
    err "启动服务失败：systemctl start $SERVICE"
    return 1
  fi
  if ! wait_health; then
    err "启动后 ${HEALTH_TIMEOUT} 秒内 $(health_url) 未就绪"
    return 1
  fi
  ok "服务已就绪：$(health_body)"
  return 0
}

# ---------------------------------------------------------------------
# 备份
# ---------------------------------------------------------------------
create_backup() {
  local ts="$1"
  local bk="$BACKUP_DIR/ifm-pre-migrate-$ts.tar.gz"
  local items=() p sz need_kb=0 free_kb
  for p in "$OLD_ETC" "$OLD_DATA" "$OLD_LOG" "$OLD_BAK"; do
    if [ -e "$p" ]; then
      items+=("${p#/}")
      sz="$(du -sk "$p" 2>/dev/null | cut -f1 || echo 0)"
      need_kb=$((need_kb + ${sz:-0}))
    fi
  done
  if [ -f "$UNIT_FILE" ]; then items+=("${UNIT_FILE#/}"); fi
  if [ ${#items[@]} -eq 0 ]; then
    err "没有可备份的旧布局目录"
    return 1
  fi
  mkdir -p "$BACKUP_DIR" || { err "无法创建备份目录：$BACKUP_DIR"; return 1; }
  free_kb="$(df -Pk "$BACKUP_DIR" | awk 'NR==2{print $4}')"
  if [ "${free_kb:-0}" -lt "$((need_kb + 10240))" ]; then
    err "备份空间不足：需要约 $((need_kb / 1024 + 10)) MB，$BACKUP_DIR 所在分区可用 $(( ${free_kb:-0} / 1024 )) MB"
    return 1
  fi
  if [ "$DRY" = "yes" ]; then
    echo "    ${YEL}(dry)${RST} tar -czf $bk -C / ${items[*]}"
    return 0
  fi
  tar -czf "$bk" -C / "${items[@]}" || { err "打包旧布局备份失败"; return 1; }
  chmod 600 "$bk" || true
  BK="$bk"
  ok "已全量备份旧目录与单元 → $bk（$(du -h "$bk" | cut -f1)）"
  return 0
}

# ---------------------------------------------------------------------
# 迁移主流程
# ---------------------------------------------------------------------
BK=""

rollback_after_failure() {
  local rc="${1:-$?}"
  trap - ERR
  set +e
  echo
  err "迁移失败（退出码 $rc），开始自动回退到旧布局..."
  if apply_layout back && start_and_health; then
    warn "已自动回退到旧布局（配置/数据/日志/备份均已搬回原位，服务已恢复）"
    warn "备份包保留在：$BK"
    err "本次迁移未完成；排除故障后重新执行 migrate-home.sh"
  else
    err "自动回退未完全成功！完整备份包：$BK"
    err "可手工恢复（不影响其它文件）："
    err "  1) systemctl stop $SERVICE"
    err "  2) tar -xzf $BK -C /"
    err "  3) chown -R $RUN_USER:$RUN_GROUP $OLD_DATA $OLD_LOG; chown root:root $OLD_ETC; chown $RUN_USER:$RUN_GROUP $OLD_ETC/pm.env; chmod 600 $OLD_ETC/pm.env"
    err "  4) usermod -d $OLD_DATA $RUN_USER; systemctl daemon-reload; systemctl start $SERVICE"
  fi
  exit 1
}

main_migrate() {
  step "1/5 检查旧布局"
  [ -f "$ENV_OLD" ] || die "旧配置不存在：$ENV_OLD（可能已经迁移过，或不是旧布局安装）"
  [ ! -e "$ENV_NEW" ] || die "新配置已存在：$ENV_NEW（看起来已迁移过，无需重复执行）"
  [ -f "$APP_DIR/pm-server.jar" ] || die "程序不存在：$APP_DIR/pm-server.jar（不是已安装的旧布局）"
  [ -f "$UNIT_FILE" ] || warn "找不到 systemd 单元 $UNIT_FILE，将跳过其路径改写"
  local dst
  for dst in "$NEW_CONF" "$NEW_DATA" "$NEW_LOG" "$NEW_BAK"; do
    if [ -d "$dst" ] && [ -n "$(ls -A "$dst" 2>/dev/null)" ]; then
      die "目标目录已存在且非空：$dst（请先人工确认是否是残留）"
    fi
  done
  PORT="$(read_port "$ENV_OLD")"
  ok "旧布局确认：$OLD_ETC  $OLD_DATA  $OLD_LOG  $OLD_BAK"
  say_plan_migrate() {
    echo "  迁移方案："
    echo "    配置  $OLD_ETC → $NEW_CONF     (root:pm 750，pm.env pm:pm 600)"
    echo "    数据  $OLD_DATA → $NEW_DATA     (pm:pm 750)"
    echo "    日志  $OLD_LOG → $NEW_LOG     (pm:pm 750)"
    echo "    备份  $OLD_BAK → $NEW_BAK     (root:root 750)"
    echo "    同时改写 $ENV_NEW 与 $UNIT_FILE 中的路径，并 usermod -d $NEW_DATA $RUN_USER"
    echo "    先全量备份到 $BACKUP_DIR/ifm-pre-migrate-<时间>.tar.gz；失败自动反向搬回"
    echo "    端口 $PORT；服务 $SERVICE（SYSTEMD=$SYSTEMD）"
  }
  say_plan_migrate

  if [ "$DRY" = "yes" ]; then
    step "2/5 演练（dry-run）"
    create_backup "演练" || true
    step "3/5 演练：搬目录与改写路径"
    rewrite_paths "$UNIT_FILE" forward || true
    [ -f "$ENV_OLD" ] && rewrite_paths "$ENV_OLD" forward || true
    move_tree "$OLD_BAK" "$NEW_BAK" "备份目录" || true
    move_tree "$OLD_LOG" "$NEW_LOG" "日志目录" || true
    move_tree "$OLD_DATA" "$NEW_DATA" "数据目录" || true
    move_tree "$OLD_ETC" "$NEW_CONF" "配置目录" || true
    echo "    ${YEL}(dry)${RST} usermod -d $NEW_DATA $RUN_USER"
    echo "    ${YEL}(dry)${RST} 修正权限：$APP_DIR / $NEW_CONF / $NEW_DATA / $NEW_LOG / $NEW_BAK"
    echo "    ${YEL}(dry)${RST} systemctl daemon-reload && systemctl start $SERVICE"
    echo "    ${YEL}(dry)${RST} 轮询 $(health_url)（最多 ${HEALTH_TIMEOUT}s）"
    echo
    ok "演练结束（未改动任何文件）"
    exit 0
  fi

  if [ "$ASSUME" != "yes" ]; then
    is_tty || die "非交互模式执行请加 --yes"
    read -r -p "  确认开始迁移？输入 yes 回车：" ans
    [ "${ans:-}" = "yes" ] || { echo "已取消"; exit 0; }
  fi

  step "2/5 全量备份旧布局"
  local ts; ts="$(date +%Y%m%d-%H%M%S)"
  create_backup "$ts" || die "备份失败，已中止（未改动任何目录）"
  # 记录旧 home 供参考（回退用固定 $OLD_DATA）
  local old_home=""
  old_home="$(getent passwd "$RUN_USER" 2>/dev/null | cut -d: -f6 || true)"
  [ -n "$old_home" ] && echo "  运行用户 home：$old_home"

  step "3/5 停服务并迁移目录"
  stop_service || die "停服务失败，未改动任何目录"
  trap 'rollback_after_failure $?' ERR

  apply_layout forward || rollback_after_failure 1
  ok "目录与权限迁移完成"

  step "4/5 启动与健康检查"
  start_and_health || rollback_after_failure 1
  trap - ERR

  step "5/5 结果"
  echo "  程序目录 : $APP_DIR"
  echo "  配置     : $ENV_NEW（root:$RUN_GROUP 750，pm.env $RUN_USER:$RUN_GROUP 600）"
  echo "  数据目录 : $NEW_DATA（pm:pm 750）"
  echo "  日志     : $NEW_LOG（pm:pm 750）"
  echo "  备份     : $NEW_BAK（root:root 750）"
  echo "  备份包   : $BK"
  echo "  用户 home: $(getent passwd "$RUN_USER" 2>/dev/null | cut -d: -f6)"
  ok "迁移完成"
  echo
  echo "  下一步：用新包内脚本升级到 1.3.17（$APP_DIR 里的旧脚本默认路径还是旧的，别用它）"
  echo "    sudo <IFM-1.3.17 解压目录>/deploy/debian/upgrade.sh <IFM-1.3.17 解压目录>"
  echo "  回退到旧布局（一般不需要）：sudo $0 --rollback"
}

# ---------------------------------------------------------------------
# 回滚主流程（新布局 → 旧布局）
# ---------------------------------------------------------------------
main_rollback() {
  step "1/4 检查新布局"
  [ -f "$ENV_NEW" ] || die "找不到新布局配置：$ENV_NEW（当前不是统一目录布局，无需回滚）"
  [ ! -e "$ENV_OLD" ] || die "旧配置已存在：$ENV_OLD（新旧布局并存，请先人工确认）"
  [ -f "$APP_DIR/pm-server.jar" ] || die "程序不存在：$APP_DIR/pm-server.jar"
  [ -f "$UNIT_FILE" ] || warn "找不到 systemd 单元 $UNIT_FILE，将跳过其路径改写"
  PORT="$(read_port "$ENV_NEW")"
  echo "  回滚方案："
  echo "    配置  $NEW_CONF → $OLD_ETC"
  echo "    数据  $NEW_DATA → $OLD_DATA"
  echo "    日志  $NEW_LOG → $OLD_LOG"
  echo "    备份  $NEW_BAK → $OLD_BAK"
  echo "    同时把 $UNIT_FILE 与 pm.env 路径改回旧布局，usermod -d $OLD_DATA $RUN_USER，并重启服务"
  echo "    端口 $PORT；服务 $SERVICE（SYSTEMD=$SYSTEMD）"

  if [ "$DRY" = "yes" ]; then
    step "2/4 演练（dry-run）"
    rewrite_paths "$UNIT_FILE" back || true
    rewrite_paths "$ENV_NEW" back || true
    move_tree "$NEW_BAK" "$OLD_BAK" "备份目录" || true
    move_tree "$NEW_LOG" "$OLD_LOG" "日志目录" || true
    move_tree "$NEW_DATA" "$OLD_DATA" "数据目录" || true
    move_tree "$NEW_CONF" "$OLD_ETC" "配置目录" || true
    echo "    ${YEL}(dry)${RST} usermod -d $OLD_DATA $RUN_USER"
    echo "    ${YEL}(dry)${RST} systemctl daemon-reload && systemctl start $SERVICE"
    echo
    ok "演练结束（未改动任何文件）"
    exit 0
  fi

  if [ "$ASSUME" != "yes" ]; then
    is_tty || die "非交互模式执行请加 --yes"
    read -r -p "  确认回滚到旧布局？输入 yes 回车：" ans
    [ "${ans:-}" = "yes" ] || { echo "已取消"; exit 0; }
  fi

  step "2/4 停服务并回迁"
  stop_service || die "停服务失败，未改动任何目录"

  if ! apply_layout back; then
    warn "回滚失败，尝试恢复新布局..."
    apply_layout forward && start_and_health && warn "已恢复新布局（服务正常）" \
      || err "恢复新布局也未成功，请检查目录并手工处理"
    exit 1
  fi

  step "3/4 启动与健康检查"
  if ! start_and_health; then
    warn "回滚后服务未就绪，尝试恢复新布局..."
    if apply_layout forward && start_and_health; then
      warn "已恢复新布局（服务正常），仍停留在 1.3.17 布局"
    else
      err "恢复新布局也未成功，请查 journalctl -u $SERVICE -n 100 --no-pager"
    fi
    exit 1
  fi

  step "4/4 结果"
  ok "已回退到旧布局：$OLD_ETC / $OLD_DATA / $OLD_LOG / $OLD_BAK"
}

case "$MODE" in
  migrate)  main_migrate ;;
  rollback) main_rollback ;;
esac
