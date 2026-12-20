#!/usr/bin/env bash
# =====================================================================
# IFM 综合设施管理 · 升级（在服务器上执行）
#
#   用法：
#     sudo ./upgrade.sh /root/IFM-1.0.1              # 新版安装包解压目录
#     sudo ./upgrade.sh /root/IFM-1.0.1 --no-backup  # 不做备份（不推荐）
#     sudo ./upgrade.sh /root/IFM-1.0.1 --dry-run    # 只打印要做什么
#
#   做的事：
#     1. 检查（安装包完整、版本不同、磁盘够、包内 jar 可读）
#     2. 备份当前 jar / web / VERSION（服务运行中即可）
#     3. 停服务 → 快照数据库（此刻才一致）→ 执行 sql/02,07,08,09,10,11,12,13 增量
#     4. 替换 jar 与 web，同步 sql/ 与 deploy/，保留 pm.env（仅同步 PM_VERSION 与字符编码兜底）
#     5. 启动并轮询 /api/health；90 秒不通自动回滚（连数据库一起回）
#
#   环境变量覆盖（用于无 systemd 环境或演练）：
#     APP_DIR ETC_DIR DATA_DIR LOG_DIR BAK_ROOT RUN_USER RUN_GROUP SERVICE SYSTEMD=auto|no
# =====================================================================
set -euo pipefail

APP_DIR="${APP_DIR:-/opt/ifm}"
ETC_DIR="${ETC_DIR:-$APP_DIR/conf}"
DATA_DIR="${DATA_DIR:-$APP_DIR/data}"
LOG_DIR="${LOG_DIR:-$APP_DIR/logs}"
BAK_ROOT="${BAK_ROOT:-$APP_DIR/backups}"
RUN_USER="${RUN_USER:-pm}"
RUN_GROUP="${RUN_GROUP:-pm}"
SERVICE="${SERVICE:-pm-server}"
SYSTEMD="${SYSTEMD:-auto}"        # auto = 有 systemd 就用，no = 不碰服务（容器/演练）
HEALTH_TIMEOUT="${HEALTH_TIMEOUT:-90}"
KEEP_BACKUPS="${KEEP_BACKUPS:-5}"

SRC=""
DO_BACKUP="yes"
DRY="no"
for a in "$@"; do
  case "$a" in
    --no-backup) DO_BACKUP="no" ;;
    --dry-run)   DRY="yes" ;;
    -h|--help)   sed -n '2,19p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
    -*)          echo "未知参数：$a" >&2; exit 1 ;;
    *)           SRC="$a" ;;
  esac
done

RED=$'\033[31m'; GRN=$'\033[32m'; YEL=$'\033[33m'; RST=$'\033[0m'
ok()   { echo "  ${GRN}[ OK ]${RST} $*"; }
warn() { echo "  ${YEL}[ !! ]${RST} $*"; }
err()  { echo "  ${RED}$*${RST}" >&2; }
die()  { echo "${RED}[FAIL]${RST} $*" >&2; exit 1; }

# ---------------------------------------------------------------------
# 自我保护：本脚本第 4 步会把包里的 deploy/ 覆盖到 APP_DIR，如果正在跑的就是
# APP_DIR 里那份（文档里的标准用法就是 `sudo /opt/ifm/deploy/debian/upgrade.sh`），
# bash 会按字节偏移继续读脚本，而文件已经被换成另一个长度 —— 于是从某个字符中间
# 接着解析，报 `$'\232...': command not found` 然后中断，服务停在「已停未起」。
# 1.2.0 升级在 63 上就这么断过一次。
# 办法：先把自己复制到 /tmp 再 re-exec，后续怎么覆盖都不影响正在跑的这份。
# ---------------------------------------------------------------------
if [ "${PM_UPGRADE_SELFCOPY:-0}" != "1" ]; then
  _self_copy="$(mktemp /tmp/pm-upgrade-XXXXXX.sh)"
  cp "$0" "$_self_copy"
  chmod 700 "$_self_copy"
  PM_UPGRADE_SELFCOPY=1 PM_UPGRADE_SELF="$_self_copy" exec bash "$_self_copy" "$@"
fi
[ -n "${PM_UPGRADE_SELF:-}" ] && trap 'rm -f "$PM_UPGRADE_SELF"' EXIT


# 迁移脚本失败：服务此刻是停着的，jar 还是旧的。必须把「怎么恢复」说清楚，
# 否则运维看到一句「失败」就走了，生产会一直停着。
migration_failed() {
  local script="$1"
  echo
  err "迁移脚本 $script 执行失败"
  err "  当前状态：服务已停止，jar 与 web 仍是旧版本，数据库可能已部分迁移"
  err "  已备份  ：$BAK_DIR（含 db.sql.gz 与旧 jar/web）"
  err "  下一步  ："
  err "    1) 看上面 mariadb 的报错。若是 1060/1050（列/表已存在），说明该脚本不幂等，"
  err "       把裸 ALTER 改成 information_schema 判断后重跑；sql/02-migrate-schedule-demand.sql 已按此修过"
  err "    2) 只想先恢复服务：sudo systemctl start $SERVICE（旧版本可正常跑）"
  err "    3) 要整体回退：sudo $APP_DIR/deploy/debian/rollback.sh"
  die "升级中止"
}
step() { echo; echo "== $* =="; }
run()  { if [ "$DRY" = "yes" ]; then echo "    ${YEL}(dry)${RST} $*"; else "$@"; fi; }
env_of() { sed -n "s/^$1=//p" "$ETC_DIR/pm.env" 2>/dev/null | head -1; }
# 补齐 pm.env 缺失的键（只在缺失时追加，不覆盖用户已有配置）
ensure_env() {
  local key="$1" val="$2" note="$3"
  grep -q "^${key}=" "$ETC_DIR/pm.env" 2>/dev/null && return 0
  if [ "$DRY" = "yes" ]; then
    echo "    ${YEL}(dry)${RST} $ETC_DIR/pm.env 追加 $key=$val"
  else
    printf '\n# %s\n%s=%s\n' "$note" "$key" "$val" >> "$ETC_DIR/pm.env"
  fi
}

# ---------------------------------------------------------------------
# 1. 前置检查
# ---------------------------------------------------------------------
step "1/5 检查"

# 目录布局检查：1.3.17 起 conf/data/logs/backups 统一收到 $APP_DIR 下。
# 旧布局（/etc/ifm 等）直接升级会改错配置/备份错位置，必须先用 migrate-home.sh 收拢。
if [ -z "${PM_SKIP_LAYOUT_CHECK:-}" ] && [ -f /etc/ifm/pm.env ] && [ ! -f "$ETC_DIR/pm.env" ] && [ "$ETC_DIR" = "$APP_DIR/conf" ]; then
  die "检测到旧目录布局（/etc/ifm/pm.env 存在、$APP_DIR/conf/pm.env 不存在）
       1.3.17 起配置/数据/日志/备份统一到 $APP_DIR/{conf,data,logs,backups}
       请先迁移（会先停服并全量备份，失败自动回退）：
         sudo $APP_DIR/deploy/debian/migrate-home.sh
       迁移完成后再重新执行本升级脚本"
fi

[ -n "$SRC" ] || die "用法：sudo ./upgrade.sh <新版安装包目录>"
[ -f "$SRC/pm-server.jar" ] || die "$SRC 下没有 pm-server.jar"
[ -d "$SRC/web" ] || die "$SRC 下没有 web/ 目录"
[ -f "$APP_DIR/pm-server.jar" ] || die "当前未安装（$APP_DIR/pm-server.jar 不存在），请用 install.sh 全新安装"
[ -f "$ETC_DIR/pm.env" ] || die "找不到 $ETC_DIR/pm.env，配置缺失，先确认安装是否完整"

if [ "$SYSTEMD" = "auto" ]; then
  [ -d /run/systemd/system ] && SYSTEMD="yes" || SYSTEMD="no"
fi
if [ "$SYSTEMD" = "yes" ] && [ "$(id -u)" -ne 0 ]; then
  die "请用 sudo 执行"
fi

OLD_VER="$(cat "$APP_DIR/VERSION" 2>/dev/null || echo unknown)"
NEW_VER="$(cat "$SRC/VERSION" 2>/dev/null || echo unknown)"

echo "  当前版本：$OLD_VER"
echo "  目标版本：$NEW_VER"
echo "  安装包  ：$SRC"
echo "  运行形态：$(env_of SPRING_PROFILE | sed 's/^$/<未配置>/')"
if [ -n "$(env_of DB_NAME)" ]; then echo "  数据库  ：MySQL/MariaDB $(env_of DB_NAME)"; else echo "  数据库  ：内置 H2（$(env_of PM_DB_DIR)）"; fi
echo "  服务管理：systemd=$SYSTEMD"

if [ "$OLD_VER" = "$NEW_VER" ]; then
  warn "版本号相同（$OLD_VER），这可能是一次「同版本重装」"
  warn "如果是想重装同一版本，建议直接用 install.sh；继续执行请回车，否则 Ctrl+C"
  [ "$DRY" = "yes" ] || read -r -p "  继续？输入 yes 回车：" ans
  if [ "${ans:-}" != "yes" ] && [ "$DRY" = "no" ]; then echo "已取消"; exit 0; fi
fi

# 新包里的 jar 至少要像个 jar（zip 头 PK + 合理体积），拦截上传中断的半截文件
if [ "$DRY" = "no" ]; then
  java -version >/dev/null 2>&1 || die "PATH 里没有 java，请确认运行时正常（或显式加到 PATH）"
  JAR_SIZE=$(stat -c%s "$SRC/pm-server.jar" 2>/dev/null || echo 0)
  JAR_MAGIC=$(head -c 2 "$SRC/pm-server.jar" 2>/dev/null | od -An -tx1 | tr -d ' \n')
  [ "$JAR_MAGIC" = "504b" ] || die "$SRC/pm-server.jar 头部不是 zip（PK），文件已损坏，请重新上传"
  [ "$JAR_SIZE" -ge 20971520 ] || die "$SRC/pm-server.jar 只有 $((JAR_SIZE/1024)) KB，明显偏小（完整包约 59 MB），上传可能中断"
  ok "安装包 jar 正常（$((JAR_SIZE/1024/1024)) MB）"
fi

# 磁盘：备份需要 ≈ jar + web + db 的空间
NEED_KB=$(( ( $(du -sk "$APP_DIR/pm-server.jar" 2>/dev/null | cut -f1) \
            + $(du -sk "$APP_DIR/web" 2>/dev/null | cut -f1) \
            + $(du -sk "$DATA_DIR/db" 2>/dev/null | cut -f1) ) * 3 / 2 ))
FREE_KB=$(df -Pk "$(dirname "$BAK_ROOT")" 2>/dev/null | awk 'NR==2{print $4}')
if [ -n "$FREE_KB" ] && [ "$FREE_KB" -lt "$NEED_KB" ]; then
  die "备份目录所在分区空间不足：需要约 $((NEED_KB/1024)) MB，可用 $((FREE_KB/1024)) MB
       清理 $BAK_ROOT 下的旧备份，或换 BAK_ROOT 到其他分区"
fi
[ -n "$FREE_KB" ] && ok "备份空间充足（需约 $((NEED_KB/1024)) MB，可用 $((FREE_KB/1024)) MB）"

TS="$(date +%Y%m%d%H%M%S)"
BAK_DIR="$BAK_ROOT/$TS"

# ---------------------------------------------------------------------
# 2. 备份程序文件（服务运行中就能做）
# ---------------------------------------------------------------------
step "2/5 备份程序文件"

if [ "$DO_BACKUP" = "yes" ]; then
  run mkdir -p "$BAK_DIR"
  run cp -R "$APP_DIR/pm-server.jar" "$BAK_DIR/pm-server.jar"
  run cp -R "$APP_DIR/web" "$BAK_DIR/web"
  if [ "$DRY" = "no" ]; then
    echo "$OLD_VER" > "$BAK_DIR/VERSION"
    cp -R "$ETC_DIR/pm.env" "$BAK_DIR/pm.env" 2>/dev/null || true
  fi
  [ "$DRY" = "yes" ] || ok "jar / web / VERSION / pm.env → $BAK_DIR"
  echo "  数据库快照留到停服务后做（H2 运行中拷贝会不一致）"
else
  warn "按参数跳过备份：一旦新版起不来，只能人工处理"
fi

# ---------------------------------------------------------------------
# 3. 停服务 + 数据库快照 + 结构增量
# ---------------------------------------------------------------------
step "3/5 停服务与数据库"

PROFILE="$(env_of SPRING_PROFILE)"; PROFILE="${PROFILE:-prod-h2}"

if [ "$SYSTEMD" = "yes" ]; then
  if ! run systemctl stop "$SERVICE"; then
    die "停服务失败。此时继续替换 jar 会导致新旧版本混跑，已中止。
       排查：systemctl status $SERVICE；确认没有其他进程占用后重试"
  fi
  ok "服务已停止"
else
  warn "SYSTEMD=no：不停服务。若服务正在运行，请自行先停止再执行本脚本"
fi

if [ "$DO_BACKUP" = "yes" ]; then
  if [ "$PROFILE" = "prod-h2" ]; then
    if [ -d "$DATA_DIR/db" ]; then
      run cp -R "$DATA_DIR/db" "$BAK_DIR/db"
      [ "$DRY" = "yes" ] || ok "数据库快照：$BAK_DIR/db"
    else
      warn "找不到 $DATA_DIR/db，跳过数据库快照"
    fi
  else
    if command -v mariadb-dump >/dev/null 2>&1; then
      DB_NAME="$(env_of DB_NAME)"; DB_NAME="${DB_NAME:-pm_portal}"
      DB_USER="$(env_of DB_USER)"; DB_USER="${DB_USER:-pm}"
      DB_PASS="$(env_of DB_PASSWORD)"
      if [ "$DRY" = "yes" ]; then
        echo "    ${YEL}(dry)${RST} mariadb-dump $DB_NAME > $BAK_DIR/db.sql"
      else
        if MYSQL_PWD="$DB_PASS" mariadb-dump -u"$DB_USER" --single-transaction \
             --routines --events "$DB_NAME" > "$BAK_DIR/db.sql"; then
          gzip -f "$BAK_DIR/db.sql"
          ok "数据库已导出 $BAK_DIR/db.sql.gz"
        else
          die "数据库导出失败。备份不完整，已中止升级（服务仍处于停止状态，请先手工启动：systemctl start $SERVICE）"
        fi
      fi
    else
      die "没有 mariadb-dump，无法备份数据库。装 mariadb-client 后重试，或加 --no-backup 自担风险"
    fi
  fi
fi

# 结构增量：H2 由程序启动时对齐，MySQL/MariaDB 才需要执行
shopt -s nullglob
PERM_MIGRATIONS=("$SRC"/sql/06-*.sql)
shopt -u nullglob

# 跑哪些增量脚本，以 sql/migrations.conf 为唯一来源（与 install.sh 共用同一份清单）。
# 以前这份清单在两个脚本里各写一遍，结果升级漏 11/12、装库漏 08 —— 现在只有一份。
MIGRATIONS=()
MIG_LIST="$SRC/sql/migrations.conf"
if [ -f "$MIG_LIST" ]; then
  while IFS= read -r _m <&3; do
    _m="${_m%%#*}"
    _m="$(printf '%s' "$_m" | tr -d ' \t\r')"
    [ -n "$_m" ] || continue
    if [ -f "$SRC/sql/$_m" ]; then
      MIGRATIONS+=("$SRC/sql/$_m")
    else
      warn "migrations.conf 里登记了 $_m，但包内没有这个文件（请检查打包是否漏拷）"
    fi
  done 3< "$MIG_LIST"
else
  warn "包内缺 sql/migrations.conf，退回按编号扫 11 起的模块增量脚本"
  shopt -s nullglob
  MIGRATIONS=("$SRC"/sql/1[1-9]-*.sql)
  shopt -u nullglob
fi

if [ ${#MIGRATIONS[@]} -eq 0 ]; then
  ok "无结构增量脚本（migrations.conf 为空或未随包携带），跳过建表"
elif [ "$PROFILE" = "prod-h2" ]; then
  warn "H2 库结构由程序启动时自动对齐，跳过 ${#MIGRATIONS[@]} 个结构增量脚本"
  warn "若升级说明要求手工执行，请按说明操作"
else
  for f in "${MIGRATIONS[@]}"; do
    say_name="$(basename "$f")"
    if [ "$DRY" = "yes" ]; then
      echo "    ${YEL}(dry)${RST} mariadb pm_portal < $say_name"
    else
      if ! mariadb pm_portal < "$f"; then
        migration_failed "$say_name"
      fi
      ok "已执行 $say_name"
    fi
  done
fi

# 数据增量（权限口径迁移）：06-*.sql 与方言无关且可重复执行，两种形态都要跑
if [ ${#PERM_MIGRATIONS[@]} -gt 0 ]; then
  if [ "$PROFILE" = "prod-h2" ]; then
    warn "H2 形态无法直接执行 ${#PERM_MIGRATIONS[@]} 个 sql/06-*.sql（缺 H2 命令行）"
    warn "若本机是老库升级，请先停服后用 H2 Shell 执行一次，否则日常操作档仍带删除权："
    warn "  java -cp \$HOME/.m2/repository/com/h2database/h2/*/h2-*.jar org.h2.tools.RunScript \\"
    warn "    -url 'jdbc:h2:file:$DATA_DIR/db/pmdb;MODE=MySQL' -user sa -password '' \\"
    warn "    -script $APP_DIR/sql/06-permission-3tier.sql"
  else
    for f in "${PERM_MIGRATIONS[@]}"; do
      say_name="$(basename "$f")"
      if [ "$DRY" = "yes" ]; then
        echo "    ${YEL}(dry)${RST} mariadb pm_portal < $say_name"
      else
        if ! mariadb pm_portal < "$f"; then
          migration_failed "$say_name"
        fi
        ok "已执行 $say_name"
      fi
    done
  fi
fi

# ---------------------------------------------------------------------
# 4. 替换文件
# ---------------------------------------------------------------------
step "4/5 替换文件"

# jar：先写 .new 再原子 mv，避免中途断电留下半截文件
run cp -R "$SRC/pm-server.jar" "$APP_DIR/pm-server.jar.new"
run mv -f "$APP_DIR/pm-server.jar.new" "$APP_DIR/pm-server.jar"
# web：整目录替换，清掉旧 hash 文件
run rm -rf "$APP_DIR/web.new"
run cp -R "$SRC/web" "$APP_DIR/web.new"
run rm -rf "$APP_DIR/web"
run mv "$APP_DIR/web.new" "$APP_DIR/web"
# sql / deploy 同步（新增的脚本与脚本修复要能带过去）
if [ -d "$SRC/sql" ]; then run mkdir -p "$APP_DIR/sql"; run cp -R "$SRC/sql/." "$APP_DIR/sql/"; fi
if [ -d "$SRC/deploy" ]; then run mkdir -p "$APP_DIR/deploy"; run cp -R "$SRC/deploy/." "$APP_DIR/deploy/"; fi
if [ "$DRY" = "no" ]; then
  echo "$NEW_VER" > "$APP_DIR/VERSION"
  # 让 /api/health 报的版本跟上（pm.env 里其余内容一个字不动）
  if grep -q '^PM_VERSION=' "$ETC_DIR/pm.env" 2>/dev/null; then
    sed -i "s/^PM_VERSION=.*/PM_VERSION=$NEW_VER/" "$ETC_DIR/pm.env"
  else
    printf '\n# 部署版本，/api/health 会回显\nPM_VERSION=%s\n' "$NEW_VER" >> "$ETC_DIR/pm.env"
  fi
  chmod +x "$APP_DIR"/deploy/debian/*.sh 2>/dev/null || true
  chmod -R a+rX "$APP_DIR/web"
  # 只修程序文件属主；conf/data/logs/backups 的权限由 install.sh / migrate-home.sh 负责
  if id -u "$RUN_USER" >/dev/null 2>&1; then
    chown "$RUN_USER:$RUN_GROUP" "$APP_DIR/pm-server.jar" "$APP_DIR/VERSION" 2>/dev/null || true
    [ -f "$APP_DIR/README-安装说明.md" ] && chown "$RUN_USER:$RUN_GROUP" "$APP_DIR/README-安装说明.md" 2>/dev/null || true
    chown -R "$RUN_USER:$RUN_GROUP" "$APP_DIR/web" "$APP_DIR/sql" "$APP_DIR/deploy" 2>/dev/null || true
  fi
fi
# 字符编码兜底：JVM 的 sun.jnu.encoding 由进程 locale 推导，主机若缺某个 LC_*
# （如 LC_TIME=en_DK.UTF-8 未生成）会让 setlocale 失败、退化成 ASCII，中文归档目录
# 直接抛 InvalidPathException；LC_ALL 优先级最高，固定 C.UTF-8（Debian 内置）。
ensure_env LANG C.UTF-8 "运行进程字符编码（中文归档目录/文件名依赖 UTF-8 locale）"
ensure_env LC_ALL C.UTF-8 "进程字符编码兜底：优先级最高，压过主机里失效的 LC_TIME 等"
[ "$DRY" = "yes" ] || ok "jar / web / sql / deploy 已更新（$ETC_DIR/pm.env 仅同步版本号与字符编码兜底）"

# ---------------------------------------------------------------------
# 5. 启动、自检、必要时回滚
# ---------------------------------------------------------------------
step "5/5 启动与自检"

PORT="$(env_of SERVER_PORT)"; PORT="${PORT:-8080}"

rollback() {
  warn "开始回滚到 $OLD_VER"
  [ "$SYSTEMD" = "yes" ] && systemctl stop "$SERVICE" 2>/dev/null || true
  if [ "$DO_BACKUP" != "yes" ]; then
    warn "本次未备份，无法回滚；请人工处理"
    return 1
  fi
  cp -R "$BAK_DIR/pm-server.jar" "$APP_DIR/pm-server.jar"
  rm -rf "$APP_DIR/web"; cp -R "$BAK_DIR/web" "$APP_DIR/web"
  echo "$OLD_VER" > "$APP_DIR/VERSION"
  chmod -R a+rX "$APP_DIR/web"
  if id -u "$RUN_USER" >/dev/null 2>&1; then
    chown "$RUN_USER:$RUN_GROUP" "$APP_DIR/pm-server.jar" "$APP_DIR/VERSION" 2>/dev/null || true
    chown -R "$RUN_USER:$RUN_GROUP" "$APP_DIR/web" 2>/dev/null || true
  fi
  # 数据库一起回退：新版可能已经改过表结构，只回程序会对不上
  if [ -d "$BAK_DIR/db" ]; then
    rm -rf "$DATA_DIR/db.failed-$TS"
    mv "$DATA_DIR/db" "$DATA_DIR/db.failed-$TS" 2>/dev/null || true
    cp -R "$BAK_DIR/db" "$DATA_DIR/db"
    chown -R "$RUN_USER:$RUN_GROUP" "$DATA_DIR/db" 2>/dev/null || true
    ok "数据库已回退（失败版本的数据留在 $DATA_DIR/db.failed-$TS）"
  elif [ -f "$BAK_DIR/db.sql.gz" ]; then
    gunzip -c "$BAK_DIR/db.sql.gz" > /tmp/pm-rollback.sql
    mariadb pm_portal < /tmp/pm-rollback.sql && ok "数据库已回退" || warn "数据库回退失败，手工导入 $BAK_DIR/db.sql.gz"
    rm -f /tmp/pm-rollback.sql
  fi
  [ "$SYSTEMD" = "yes" ] && { systemctl start "$SERVICE" && ok "服务已用 $OLD_VER 重新启动" || warn "回滚后仍启动失败，请人工介入"; }
  return 0
}

if [ "$DRY" = "yes" ]; then
  echo "    ${YEL}(dry)${RST} systemctl start $SERVICE; 轮询 http://127.0.0.1:$PORT/api/health"
  echo
  ok "演练结束（未改动任何文件）"
  exit 0
fi

if [ "$SYSTEMD" = "yes" ]; then
  if ! systemctl start "$SERVICE"; then
    warn "systemctl start 失败"
    rollback; exit 1
  fi
  READY="no"
  WAITED=0
  while [ "$WAITED" -lt "$HEALTH_TIMEOUT" ]; do
    if curl -fsS --max-time 2 "http://127.0.0.1:$PORT/api/health" >/dev/null 2>&1; then READY="yes"; break; fi
    sleep 2; WAITED=$((WAITED + 2))
  done
  if [ "$READY" != "yes" ]; then
    warn "新版 ${HEALTH_TIMEOUT} 秒内未就绪"
    rollback; exit 1
  fi
  ok "升级成功：$OLD_VER → $NEW_VER"
  echo "  $(curl -fsS "http://127.0.0.1:$PORT/api/health")"
else
  ok "文件已替换为 $NEW_VER（SYSTEMD=no，未做启动与健康检查）"
  echo "  请自行启动并验证：$APP_DIR/deploy/debian/run.sh"
fi

# ---------------------------------------------------------------------
# 备份轮转
# ---------------------------------------------------------------------
if [ "$DO_BACKUP" = "yes" ] && [ -d "$BAK_ROOT" ]; then
  REMOVED=0
  # 按修改时间倒序，跳过最新的 KEEP_BACKUPS 个（不排除 pre-rollback-* 目录，它们也算一份）
  while IFS= read -r d; do
    [ -n "$d" ] || continue
    rm -rf "$d"
    REMOVED=$((REMOVED + 1))
  done <<EOF
$(ls -1dt "$BAK_ROOT"/*/ 2>/dev/null | tail -n +$((KEEP_BACKUPS + 1)) || true)
EOF
  [ "$REMOVED" -gt 0 ] && ok "清理 $REMOVED 个旧备份（保留最近 $KEEP_BACKUPS 份）"
fi

echo
echo "  下一版回滚命令：sudo $APP_DIR/deploy/debian/rollback.sh $BAK_DIR"
