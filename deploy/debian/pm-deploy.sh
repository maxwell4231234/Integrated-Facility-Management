#!/usr/bin/env bash
# =====================================================================
# IFM 综合设施管理 · 部署引导程序（pm-deploy）
#
#   用法：sudo ./pm-deploy.sh [命令] [选项]
#         sudo ./pm-deploy.sh              # 不带命令 = 交互菜单
#
#   命令：
#     menu                交互菜单（等同无参数）
#     status              一屏看清当前部署状态
#     doctor              环境与运行状态巡检（只读，给出修复建议）
#     env                 环境完善：补装缺失的 JDK / LibreOffice / MariaDB / 中文字体
#     install             安装部署（默认 profile=prod → MariaDB）
#     paths               查看 / 修改数据目录与端口
#     upgrade <包目录>    升级（快照 → 升级 → 自检，失败自动回滚）
#     backup [目录]       立即备份；加 --cron 安装每日定时备份
#     restore [备份文件]  从备份还原（数据库 + 归档 + 附件）
#     rollback [快照]     回滚到升级前的快照
#     service <动作>      start|stop|restart|status|enable|disable|logs
#     nginx <动作>        setup|https-selfsigned|https-letsencrypt|status
#     diag                生成诊断包（脱敏，可直接发远程支持）
#     dev                 本机 H2 测试环境（前台跑，不装 systemd、不碰生产库）
#     uninstall           卸载
#
#   选项：
#     --profile prod|prod-h2|dev   部署形态，默认 prod（MariaDB）
#     --db mariadb|h2              等价于指定数据库形态
#     --port N                     应用端口
#     --data-dir /path             数据目录（建议独立数据盘）
#     --app-dir /path              程序目录
#     --with-nginx                 同时配置 nginx 反向代理
#     --cron                       配合 backup：安装每日定时备份
#     --yes                        全部默认，不交互
#     --dry-run                    只打印要做什么
#     -h|--help                    帮助
#
#   形态约定：
#     prod      MariaDB + systemd，用于正式部署（发布包默认）
#     prod-h2   内置 H2 + systemd，单机小规模
#     dev       H2 + 前台运行，数据放当前目录，用于本机测试
# =====================================================================
set -uo pipefail

SELF="$(cd "$(dirname "$0")" && pwd)/$(basename "$0")"
SELF_DIR="$(dirname "$SELF")"
BUNDLE_DIR="$(cd "$SELF_DIR/../.." 2>/dev/null && pwd || echo "$SELF_DIR")"

SERVICE="pm-server"

RED=$'\033[31m'; GRN=$'\033[32m'; YEL=$'\033[33m'; CYA=$'\033[36m'; DIM=$'\033[2m'; RST=$'\033[0m'
say()  { echo "$*"; }
ok()   { echo "  ${GRN}[ OK ]${RST} $*"; }
warn() { echo "  ${YEL}[ !! ]${RST} $*"; }
bad()  { echo "  ${RED}[FAIL]${RST} $*"; }
info() { echo "  ${DIM}$*${RST}"; }
step() { echo; echo "${CYA}== $* ==${RST}"; }
die()  { echo "${RED}[FAIL]${RST} $*" >&2; exit 1; }
hr()   { printf '%s\n' "────────────────────────────────────────────────────────────"; }

need_root() {
  [ "$(id -u)" -eq 0 ] && return 0
  # PREFIX 演练模式（整棵目录挪到临时位置）允许非 root，便于先看会做什么
  [ -n "${PREFIX:-}" ] && return 0
  die "该操作需要 root：sudo $SELF $*"
}

# ---------------------------------------------------------------------
# 参数
# ---------------------------------------------------------------------
CMD=""
PROFILE_OPT=""
DB_OPT=""
PORT_OPT=""
DATA_OPT=""
APP_OPT=""
WITH_NGINX_OPT="no"
CRON_OPT="no"
ASSUME_YES="no"
DRY_RUN="no"
ARG1=""

usage() { sed -n '2,41p' "$0" | sed 's/^# \{0,1\}//'; exit 0; }

while [ $# -gt 0 ]; do
  case "$1" in
    --profile)     PROFILE_OPT="${2:-}"; shift 2 ;;
    --profile=*)   PROFILE_OPT="${1#*=}"; shift ;;
    --db)          DB_OPT="${2:-}"; shift 2 ;;
    --db=*)        DB_OPT="${1#*=}"; shift ;;
    --port)        PORT_OPT="${2:-}"; shift 2 ;;
    --port=*)      PORT_OPT="${1#*=}"; shift ;;
    --data-dir)    DATA_OPT="${2:-}"; shift 2 ;;
    --data-dir=*)  DATA_OPT="${1#*=}"; shift ;;
    --app-dir)     APP_OPT="${2:-}"; shift 2 ;;
    --app-dir=*)   APP_OPT="${1#*=}"; shift ;;
    --with-nginx)  WITH_NGINX_OPT="yes"; shift ;;
    --cron)        CRON_OPT="yes"; shift ;;
    --yes|-y)      ASSUME_YES="yes"; shift ;;
    --dry-run)     DRY_RUN="yes"; shift ;;
    -h|--help)     usage ;;
    -*)            die "未知参数：$1（用 --help 查看用法）" ;;
    *)
      if [ -z "$CMD" ]; then CMD="$1"; else ARG1="$1"; fi
      shift ;;
  esac
done

# ---------------------------------------------------------------------
# 交互小工具
# ---------------------------------------------------------------------
is_tty() { [ -t 0 ] && [ -t 1 ]; }

# ask "提示" "默认值" → 回显答案
ask() {
  local prompt="$1" def="${2:-}" ans=""
  if [ "$ASSUME_YES" = "yes" ] || ! is_tty; then echo "$def"; return; fi
  if [ -n "$def" ]; then printf '  %s [%s]: ' "$prompt" "$def"; else printf '  %s: ' "$prompt"; fi
  read -r ans || true
  [ -z "$ans" ] && ans="$def"
  echo "$ans"
}

# ask_yes "提示" default(yes|no) → 0=是 1=否
ask_yes() {
  local prompt="$1" def="${2:-no}" ans=""
  if [ "$ASSUME_YES" = "yes" ] || ! is_tty; then [ "$def" = "yes" ]; return; fi
  printf '  %s (%s): ' "$prompt" "$([ "$def" = yes ] && echo 'Y/n' || echo 'y/N')"
  read -r ans || true
  ans="${ans:-$def}"
  case "$ans" in y|Y|yes|YES) return 0 ;; *) return 1 ;; esac
}

# confirm_phrase "要用户原样输入的词" "警示文字"
confirm_phrase() {
  local word="$1" msg="$2" ans=""
  if [ "$ASSUME_YES" = "yes" ]; then return 0; fi
  is_tty || die "非交互模式下必须加 --yes 才能执行高危操作"
  echo "  ${YEL}${msg}${RST}"
  printf '  请输入 %s 确认：' "$word"
  read -r ans || true
  [ "$ans" = "$word" ] || { echo "  已取消"; return 1; }
}

# ---------------------------------------------------------------------
# 状态解析
# ---------------------------------------------------------------------
APP_DIR="${PM_APP_DIR:-${PREFIX:-}/opt/ifm}"
ETC_DIR="${PM_ETC_DIR:-$APP_DIR/conf}"
DATA_DIR="${PM_DATA_DIR:-$APP_DIR/data}"
LOG_DIR="${PM_LOG_DIR:-$APP_DIR/logs}"
BAK_DIR="${PM_BAK_DIR:-$APP_DIR/backups}"
ENV_FILE="$ETC_DIR/pm.env"
INSTALLED="no"
LEGACY_LAYOUT="no"
SERVER_PORT="8080"
PROFILE=""
DB_KIND=""
APP_VERSION=""
BUNDLE_VERSION="1.0.0"

env_of() { sed -n "s/^$1=//p" "$ENV_FILE" 2>/dev/null | head -1; }

resolve_paths() {
  [ -f "$BUNDLE_DIR/VERSION" ] && BUNDLE_VERSION="$(tr -d ' \r\n' < "$BUNDLE_DIR/VERSION")"
  local pfx="${PREFIX:-}"
  APP_DIR="${PM_APP_DIR:-$pfx/opt/ifm}"
  ETC_DIR="${PM_ETC_DIR:-$APP_DIR/conf}"
  DATA_DIR="${PM_DATA_DIR:-$APP_DIR/data}"
  LOG_DIR="${PM_LOG_DIR:-$APP_DIR/logs}"
  ENV_FILE="$ETC_DIR/pm.env"
  INSTALLED="no"
  LEGACY_LAYOUT="no"
  SERVER_PORT="${PORT_OPT:-8080}"
  PROFILE="${PROFILE_OPT:-}"
  APP_VERSION=""

  # 兼容 1.3.16 及以前的旧布局（/etc/ifm 等），未跑 migrate-home.sh 时仍可查看状态
  if [ -z "$pfx" ] && [ -z "${PM_ETC_DIR:-}" ] && [ ! -f "$ENV_FILE" ] && [ -f /etc/ifm/pm.env ]; then
    LEGACY_LAYOUT="yes"
    ETC_DIR="/etc/ifm"
    ENV_FILE="/etc/ifm/pm.env"
    APP_DIR="${PM_APP_DIR:-/opt/ifm}"
    DATA_DIR="${PM_DATA_DIR:-/var/lib/ifm}"
    LOG_DIR="${PM_LOG_DIR:-/var/log/ifm}"
  fi

  if [ -f "$ENV_FILE" ]; then
    INSTALLED="yes"
    local web arc logf
    web="$(env_of PM_WEB_ROOT)"; arc="$(env_of PM_ARCHIVE_ROOT)"; logf="$(env_of PM_LOG_FILE)"
    [ -z "${PM_APP_DIR:-}" ] && APP_DIR="$(dirname "${web:-$APP_DIR/web}")"
    [ -z "${PM_DATA_DIR:-}" ] && DATA_DIR="$(dirname "${arc:-$DATA_DIR/archive}")"
    [ -z "${PM_LOG_DIR:-}" ] && LOG_DIR="$(dirname "${logf:-$LOG_DIR/pm-server.log}")"
    SERVER_PORT="${PORT_OPT:-$(env_of SERVER_PORT)}"
    SERVER_PORT="${SERVER_PORT:-8080}"
    PROFILE="$(env_of SPRING_PROFILE)"
    APP_VERSION="$(env_of PM_VERSION)"
  fi
  [ -n "$PORT_OPT" ] && SERVER_PORT="$PORT_OPT"
  [ -n "$DATA_OPT" ] && DATA_DIR="$DATA_OPT"
  [ -n "$APP_OPT" ] && APP_DIR="$APP_OPT"
  if [ "$LEGACY_LAYOUT" = "yes" ]; then
    BAK_DIR="${PM_BAK_DIR:-/var/backups/ifm}"
  elif [ -n "${PM_BAK_DIR:-}" ]; then
    BAK_DIR="$PM_BAK_DIR"
  else
    BAK_DIR="$APP_DIR/backups"
  fi

  case "$PROFILE" in
    prod-h2|dev*) DB_KIND="h2" ;;
    prod)         DB_KIND="$(env_of DB_NAME >/dev/null && echo mariadb)"; DB_KIND="${DB_KIND:-mariadb}" ;;
    *)            DB_KIND="" ;;
  esac
}

svc_active()  { systemctl is-active "$SERVICE" >/dev/null 2>&1 && echo active || echo "inactive"; }
svc_enabled() { systemctl is-enabled "$SERVICE" >/dev/null 2>&1 && echo enabled || echo "disabled"; }
health_json() { curl -sf -m 3 "http://127.0.0.1:$SERVER_PORT/api/health" 2>/dev/null; }

port_owner() {
  local p="$1"
  command -v ss >/dev/null 2>&1 || { echo ""; return; }
  ss -lntpH "sport = :$p" 2>/dev/null | awk 'NR==1{print $NF}' | sed 's/users:(("//; s/".*//'
}

port_busy() {
  local p="$1"
  command -v ss >/dev/null 2>&1 || return 1
  [ -n "$(ss -lntH "sport = :$p" 2>/dev/null | head -1)" ]
}

free_port() {
  local p="$1" i=0
  while [ $i -lt 50 ]; do
    port_busy "$p" || { echo "$p"; return; }
    p=$((p + 1)); i=$((i + 1))
  done
  echo "$p"
}

profile_label() {
  case "$PROFILE" in
    prod)    echo "prod · MariaDB + systemd" ;;
    prod-h2) echo "prod-h2 · 内置 H2 + systemd" ;;
    dev)     echo "dev · H2 前台运行" ;;
    "")      echo "未安装" ;;
    *)       echo "$PROFILE" ;;
  esac
}

# ---------------------------------------------------------------------
# status
# ---------------------------------------------------------------------
cmd_status() {
  resolve_paths
  hr
  if [ "$INSTALLED" = "yes" ]; then
    echo " 状态     ${GRN}已安装${RST}  版本 $APP_VERSION（包内 $BUNDLE_VERSION）"
  else
    echo " 状态     ${YEL}未安装${RST}"
  fi
  echo " 形态     $(profile_label)"
  echo " 端口     $SERVER_PORT"
  echo " 程序目录 $APP_DIR"
  echo " 数据目录 $DATA_DIR"
  echo " 日志目录 $LOG_DIR"
  echo " 备份目录 $BAK_DIR"
  echo " 配置文件 $ENV_FILE"
  if [ "$INSTALLED" = "yes" ]; then
    local h
    h="$(health_json)"
    if [ -n "$h" ]; then
      ok "服务 $(svc_active) / 开机自启 $(svc_enabled) · 健康检查通过"
      info "$h"
    else
      warn "服务 $(svc_active) / 开机自启 $(svc_enabled) · 健康检查无响应"
    fi
    local du
    du="$(du -sh "$DATA_DIR" 2>/dev/null | cut -f1)"
    [ -n "$du" ] && info "数据占用 $du"
  else
    warn "尚未安装。执行 $0 install 开始部署"
  fi
  hr
}

# ---------------------------------------------------------------------
# doctor
# ---------------------------------------------------------------------
DOC_OK=0; DOC_WARN=0; DOC_FAIL=0
_dok()  { DOC_OK=$((DOC_OK+1));   ok "$*"; }
_dwarn(){ DOC_WARN=$((DOC_WARN+1)); warn "$*"; }
_dfail(){ DOC_FAIL=$((DOC_FAIL+1)); bad "$*"; }

cmd_doctor() {
  resolve_paths
  DOC_OK=0; DOC_WARN=0; DOC_FAIL=0
  echo "IFM 部署巡检 · $(date '+%Y-%m-%d %H:%M:%S')"
  hr

  step "1. 系统"
  if [ -r /etc/os-release ]; then
    # shellcheck disable=SC1091
    local name; name="$(. /etc/os-release; echo "$PRETTY_NAME")"
    case "$name" in
      *"Debian GNU/Linux 13"*) _dok "系统：$name" ;;
      *) _dwarn "系统：$name（按 Debian 13 编写，其他版本包名可能不同）" ;;
    esac
  else
    _dfail "无法识别发行版（缺 /etc/os-release）"
  fi
  _dok "架构：$(dpkg --print-architecture 2>/dev/null || uname -m)"
  if [ -d /run/systemd/system ]; then _dok "systemd 可用"; else _dwarn "未检测到 systemd，只能用 run.sh 前台运行"; fi
  local tz; tz="$(timedatectl show -p Timezone --value 2>/dev/null || cat /etc/timezone 2>/dev/null)"
  case "$tz" in Asia/Shanghai) _dok "时区：$tz" ;; *) _dwarn "时区：${tz:-未知}（建议 Asia/Shanghai）" ;; esac

  step "2. 运行时依赖"
  local jbin=""
  if command -v java >/dev/null 2>&1; then
    jbin="$(command -v java)"
  elif [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/java" ]; then
    jbin="$JAVA_HOME/bin/java"
  fi
  if [ -n "$jbin" ]; then
    local jv; jv="$("$jbin" -version 2>&1 | head -1)"
    if "$jbin" -version 2>&1 | grep -qE '"(1[7-9]|2[0-9])[\._]'; then
      if [ "$jbin" = "$(command -v java 2>/dev/null)" ]; then
        _dok "Java：$jv"
      else
        _dok "Java：$jv（来自 JAVA_HOME，不在 PATH 里）"
        info "systemd 单元写的是绝对路径，不影响运行；但 install.sh 需要 PATH 里有 java"
      fi
    else
      _dfail "Java 版本过低：$jv（需 17+）"
    fi
  else
    _dfail "未安装 Java（apt install openjdk-21-jre-headless）"
  fi
  if command -v soffice >/dev/null 2>&1; then
    _dok "LibreOffice：$(soffice --version 2>/dev/null | head -1)"
  else
    _dwarn "未安装 LibreOffice：Word/Excel 附件与归档 PDF 预览会失败"
  fi
  local fc; fc="$(fc-list :lang=zh 2>/dev/null | wc -l)"
  if [ "${fc:-0}" -gt 0 ]; then _dok "中文字体：$fc 个"; else _dwarn "缺中文字体，PDF 预览中文会变方块"; fi

  if [ "$INSTALLED" = "yes" ]; then
    step "3. 数据库（$DB_KIND）"
    if [ "$DB_KIND" = "h2" ]; then
      local dbf="$DATA_DIR/db/pmdb.mv.db"
      if [ -f "$dbf" ]; then _dok "H2 库：$dbf（$(du -h "$dbf" | cut -f1)）"; else _dwarn "H2 库文件不存在：$dbf（首次启动会新建）"; fi
      [ -w "$DATA_DIR/db" ] && _dok "库目录可写" || _dfail "库目录不可写：$DATA_DIR/db"
    else
      if systemctl is-active mariadb >/dev/null 2>&1 || systemctl is-active mysql >/dev/null 2>&1; then
        _dok "数据库服务运行中"
      else
        _dfail "数据库服务未运行（systemctl start mariadb）"
      fi
      local dbn dbu dbp dbh
      dbn="$(env_of DB_NAME)"; dbu="$(env_of DB_USER)"; dbp="$(env_of DB_PASSWORD)"; dbh="$(env_of DB_HOST)"
      if command -v mariadb >/dev/null 2>&1; then
        if MYSQL_PWD="$dbp" mariadb -h"${dbh:-127.0.0.1}" -u"${dbu:-pm}" -N -B -e "SELECT 1" "${dbn:-pm_portal}" >/dev/null 2>&1; then
          local rows; rows="$(MYSQL_PWD="$dbp" mariadb -h"${dbh:-127.0.0.1}" -u"${dbu:-pm}" -N -B -e \
            "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='${dbn:-pm_portal}'" 2>/dev/null)"
          _dok "库连接正常：${dbn:-pm_portal}（${rows:-0} 张表）"
        else
          _dfail "库连接失败：${dbu:-pm}@${dbh:-127.0.0.1}/${dbn:-pm_portal}（核对 pm.env 的 DB_PASSWORD）"
        fi
      else
        _dwarn "未安装 mariadb 客户端，无法验证库连接"
      fi
    fi
  else
    step "3. 数据库"
    info "尚未安装，跳过"
  fi

  step "4. 配置与目录"
  if [ -f "$ENV_FILE" ]; then
    _dok "配置文件：$ENV_FILE"
    local perm; perm="$(stat -c '%a' "$ENV_FILE" 2>/dev/null)"
    [ "$perm" = "600" ] && _dok "配置权限：600" || _dwarn "配置权限是 $perm，建议 chmod 600（含 JWT_SECRET 与库口令）"
    local jwt; jwt="$(env_of JWT_SECRET)"
    if [ "${#jwt}" -ge 32 ]; then _dok "JWT_SECRET 长度 ${#jwt}"; else _dfail "JWT_SECRET 过短（${#jwt} 位），用 openssl rand -hex 32 重新生成"; fi
    local pmv; pmv="$(env_of PM_VERSION)"
    [ "$pmv" = "$BUNDLE_VERSION" ] || _dwarn "pm.env 版本 $pmv 与包内 $BUNDLE_VERSION 不一致"
  else
    _dfail "配置文件不存在：$ENV_FILE（尚未安装？）"
  fi
  local d
  for d in "$APP_DIR" "$DATA_DIR" "$LOG_DIR"; do
    if [ -d "$d" ]; then
      local own; own="$(stat -c '%U:%G' "$d" 2>/dev/null)"
      if [ "$own" = "pm:pm" ]; then _dok "目录 $d（$own）"; else _dwarn "目录 $d 属主是 $own，应为 pm:pm"; fi
    else
      _dfail "目录不存在：$d"
    fi
  done
  if [ "$LEGACY_LAYOUT" = "yes" ]; then
    _dwarn "仍是旧目录布局（/etc/ifm、/var/lib/ifm、/var/log/ifm、/var/backups/ifm），请执行 migrate-home.sh 迁到 $APP_DIR/{conf,data,logs,backups}"
  else
    if [ -d "$ETC_DIR" ]; then
      local eown; eown="$(stat -c '%U:%G' "$ETC_DIR" 2>/dev/null)"
      if [ "$eown" = "root:pm" ]; then _dok "配置目录 $ETC_DIR（$eown）"; else _dwarn "配置目录 $ETC_DIR 属主是 $eown，应为 root:pm"; fi
    fi
    if [ -d "$BAK_DIR" ]; then
      local bown; bown="$(stat -c '%U:%G' "$BAK_DIR" 2>/dev/null)"
      if [ "$bown" = "root:root" ]; then _dok "备份目录 $BAK_DIR（$bown）"; else _dwarn "备份目录 $BAK_DIR 属主是 $bown，应为 root:root"; fi
    fi
  fi

  step "5. 服务与端口"
  if [ "$INSTALLED" = "yes" ]; then
    local sa se
    sa="$(svc_active)"; se="$(svc_enabled)"
    [ "$sa" = "active" ] && _dok "服务 $SERVICE：active" || _dfail "服务 $SERVICE：$sa（journalctl -u $SERVICE -n 100）"
    [ "$se" = "enabled" ] && _dok "开机自启：enabled" || _dwarn "开机自启：$se（systemctl enable $SERVICE）"
  fi
  if port_busy "$SERVER_PORT"; then
    local owner; owner="$(port_owner "$SERVER_PORT")"
    if [ "$INSTALLED" = "yes" ] && [ "$(svc_active)" = "active" ]; then
      _dok "端口 $SERVER_PORT 已监听（$owner）"
    else
      _dwarn "端口 $SERVER_PORT 被占用：${owner:-未知进程}"
    fi
  else
    if [ "$INSTALLED" = "yes" ] && [ "$(svc_active)" = "active" ]; then
      _dfail "服务 active 但端口 $SERVER_PORT 没监听"
    else
      _dok "端口 $SERVER_PORT 空闲"
    fi
  fi
  local h; h="$(health_json)"
  if [ -n "$h" ]; then
    _dok "健康检查：$h"
    local hv; hv="$(echo "$h" | sed -n 's/.*"version":"\([^"]*\)".*/\1/p')"
    if [ -n "$hv" ] && [ "$hv" != "$BUNDLE_VERSION" ] && [ "$INSTALLED" = "yes" ]; then
      _dwarn "运行版本 $hv 与包内 $BUNDLE_VERSION 不一致"
    fi
  else
    [ "$INSTALLED" = "yes" ] && _dfail "健康检查无响应：http://127.0.0.1:$SERVER_PORT/api/health"
  fi

  step "6. 磁盘与容量"
  if [ -d "$DATA_DIR" ]; then
    local avail use
    avail="$(df -Pm "$DATA_DIR" 2>/dev/null | awk 'NR==2{print $4}')"
    use="$(df -P "$DATA_DIR" 2>/dev/null | awk 'NR==2{gsub("%","",$5); print $5}')"
    if [ "${avail:-0}" -lt 2048 ]; then _dfail "数据分区可用仅 ${avail}MB（<2GB）"
    elif [ "${use:-0}" -ge 90 ]; then _dwarn "数据分区已用 ${use}%"
    else _dok "数据分区可用 ${avail}MB，已用 ${use}%"; fi
  fi
  local n_arc n_att
  n_arc="$(find "$DATA_DIR/archive" -type f 2>/dev/null | wc -l)"
  n_att="$(find "$DATA_DIR/attachments" -type f 2>/dev/null | wc -l)"
  _dok "归档 $n_arc 个文件 · 附件 $n_att 个文件"

  step "7. 反向代理（可选）"
  if command -v nginx >/dev/null 2>&1; then
    if nginx -t >/dev/null 2>&1; then _dok "nginx 配置语法正确"; else _dfail "nginx 配置有误（nginx -t 看详情）"; fi
    if [ -f /etc/nginx/sites-enabled/ifm.conf ]; then
      _dok "已启用 IFM 站点"
      local crt
      crt="$(grep -E '^\s*ssl_certificate\s' /etc/nginx/sites-enabled/ifm.conf 2>/dev/null | head -1 | sed 's/.*\s\([^;]*\);.*/\1/')"
      if [ -n "$crt" ] && [ -f "$crt" ]; then
        local exp days
        exp="$(openssl x509 -enddate -noout -in "$crt" 2>/dev/null | cut -d= -f2)"
        if [ -n "$exp" ]; then
          days=$(( ( $(date -d "$exp" +%s) - $(date +%s) ) / 86400 ))
          if [ "$days" -lt 0 ]; then _dfail "HTTPS 证书已过期（$exp）"
          elif [ "$days" -lt 15 ]; then _dwarn "HTTPS 证书 $days 天后过期（$exp）"
          else _dok "HTTPS 证书有效，剩余 $days 天"; fi
        fi
      fi
    else
      info "nginx 已安装但未启用 IFM 站点（pm-deploy nginx setup）"
    fi
  else
    info "未安装 nginx（只用应用端口直连，可忽略）"
  fi

  hr
  echo " 结果：${GRN}$DOC_OK 项正常${RST} · ${YEL}$DOC_WARN 项警告${RST} · ${RED}$DOC_FAIL 项失败${RST}"
  if [ "$DOC_FAIL" -gt 0 ]; then
    echo " 建议：先解决 [FAIL] 项；环境类问题可直接跑 $0 env"
    return 1
  fi
  return 0
}

# ---------------------------------------------------------------------
# env：环境完善
# ---------------------------------------------------------------------
cmd_env() {
  need_root env
  step "环境完善"
  say "  只补依赖，不部署程序。要装什么会先列出来。"
  local inst="$BUNDLE_DIR/deploy/debian/install.sh"
  [ -f "$inst" ] || die "找不到 install.sh：$inst"
  local args=(--deps-only --yes --db "${DB_OPT:-mariadb}")
  [ "$DRY_RUN" = "yes" ] && args+=(--dry-run)
  bash "$inst" "${args[@]}"
}

# ---------------------------------------------------------------------
# install：安装向导
# ---------------------------------------------------------------------
cmd_install() {
  need_root install
  resolve_paths
  local inst="$BUNDLE_DIR/deploy/debian/install.sh"
  [ -f "$inst" ] || die "找不到 install.sh：$inst"
  [ -f "$BUNDLE_DIR/pm-server.jar" ] || die "安装包不完整：缺 $BUNDLE_DIR/pm-server.jar"

  if [ "$INSTALLED" = "yes" ] && [ "$ASSUME_YES" = "no" ]; then
    warn "本机已安装（版本 $APP_VERSION，$ENV_FILE）"
    ask_yes "继续会重装程序文件，数据库与数据目录保持不变。继续？" no || { echo "  已取消"; return 0; }
  fi

  local profile port data app with_nginx
  profile="${PROFILE_OPT:-}"
  if [ -z "$profile" ]; then
    if [ "$ASSUME_YES" = "yes" ] || ! is_tty; then
      profile="prod"
    else
      step "1/4 选择形态"
      say "  1) prod      MariaDB + systemd    ← 正式部署（默认）"
      say "  2) prod-h2   内置 H2 + systemd    单机小规模、零依赖"
      say "  3) dev       H2 前台运行          本机测试，不装服务"
      local c; c="$(ask "选择" "1")"
      case "$c" in
        2) profile="prod-h2" ;;
        3) profile="dev" ;;
        *) profile="prod" ;;
      esac
    fi
  fi

  # dev 走独立通道
  if [ "$profile" = "dev" ]; then cmd_dev; return; fi

  local db="$DB_OPT"
  [ -z "$db" ] && { [ "$profile" = "prod-h2" ] && db="h2" || db="mariadb"; }

  step "2/4 端口与路径"
  port="${PORT_OPT:-$SERVER_PORT}"
  if [ -z "$PORT_OPT" ] && is_tty && [ "$ASSUME_YES" = "no" ]; then
    if port_busy "$port"; then
      warn "端口 $port 已被占用（$(port_owner "$port")）"
      port="$(free_port $((port + 1)))"
      info "建议改用空闲端口 $port"
    fi
    port="$(ask "应用端口" "$port")"
    while port_busy "$port"; do
      warn "端口 $port 仍被占用（$(port_owner "$port")）"
      port="$(ask "换一个端口" "$(free_port $((port + 1)))")"
    done
  fi
  case "$port" in ''|*[!0-9]*) die "--port 必须是数字" ;; esac

  data="${DATA_OPT:-$DATA_DIR}"
  app="${APP_OPT:-$APP_DIR}"
  if is_tty && [ "$ASSUME_YES" = "no" ] && [ -z "$DATA_OPT" ]; then
    say "  数据目录放数据库、归档 PDF、附件，会持续增长，建议放独立数据盘"
    data="$(ask "数据目录" "$data")"
    app="$(ask "程序目录" "$app")"
  fi

  with_nginx="$WITH_NGINX_OPT"
  if is_tty && [ "$ASSUME_YES" = "no" ]; then
    step "3/4 接入方式"
    say "  不加 nginx 就直接访问 http://<IP>:$port/"
    if ask_yes "同时配置 nginx 反向代理（80 端口）？" no; then with_nginx="yes"; fi
  fi

  step "4/4 确认"
  echo "  形态      $profile（$db）"
  echo "  端口      $port"
  echo "  程序目录  $app"
  echo "  数据目录  $data"
  echo "  nginx     $with_nginx"
  if [ "$ASSUME_YES" = "no" ] && is_tty; then
    ask_yes "开始安装？" yes || { echo "  已取消"; return 0; }
  fi

  local args=(--db "$db" --port "$port")
  [ "$with_nginx" = "yes" ] && args+=(--with-nginx)
  [ "$ASSUME_YES" = "yes" ] && args+=(--yes)
  [ "$DRY_RUN" = "yes" ] && args+=(--dry-run)

  PM_APP_DIR="$app" PM_DATA_DIR="$data" bash "$inst" "${args[@]}" || die "安装失败，看上面的报错"
  echo
  ok "安装流程结束，做一次巡检确认"
  cmd_doctor || true
}

# ---------------------------------------------------------------------
# paths：查看/修改路径与端口
# ---------------------------------------------------------------------
cmd_paths() {
  resolve_paths
  step "当前路径与端口"
  echo "  程序目录  $APP_DIR"
  echo "  数据目录  $DATA_DIR"
  echo "  日志目录  $LOG_DIR"
  echo "  配置文件  $ENV_FILE"
  echo "  应用端口  $SERVER_PORT"
  [ "$INSTALLED" = "no" ] && { warn "尚未安装，以上为默认值"; return 0; }
  is_tty || return 0
  [ "$ASSUME_YES" = "yes" ] && return 0

  step "要改什么"
  say "  1) 改端口"
  say "  2) 把数据目录挪到别的盘"
  say "  3) 只看不改"
  local c; c="$(ask "选择" "3")"

  case "$c" in
    1)
      need_root paths
      local np; np="$(ask "新端口" "$(free_port 8080)")"
      port_busy "$np" && die "端口 $np 已被占用（$(port_owner "$np")）"
      sed -i "s/^SERVER_PORT=.*/SERVER_PORT=$np/" "$ENV_FILE"
      systemctl restart "$SERVICE"
      ok "端口已改为 $np（配置文件已更新）"
      SERVER_PORT="$np"
      sleep 2
      health_json >/dev/null && ok "健康检查通过" || warn "健康检查无响应，看 journalctl -u $SERVICE -n 50"
      ;;
    2)
      need_root paths
      local nd; nd="$(ask "新数据目录（独立数据盘）" "/data/ifm")"
      [ "$nd" = "$DATA_DIR" ] && { info "未变化"; return 0; }
      echo "  将把 $DATA_DIR 的内容整体移到 $nd，并改写 pm.env。"
      echo "  移动期间服务会停 1–2 分钟。"
      confirm_phrase "MOVE" "这是数据搬迁操作，务必先备份（pm-deploy backup）。" || return 0
      [ -d "$nd" ] && [ -n "$(ls -A "$nd" 2>/dev/null)" ] && die "目标目录非空：$nd"
      systemctl stop "$SERVICE" || die "停服务失败"
      mkdir -p "$nd"
      cp -a "$DATA_DIR/." "$nd/" || { systemctl start "$SERVICE"; die "拷贝失败，已回滚启动"; }
      sed -i "s#^PM_DB_DIR=.*#PM_DB_DIR=$nd/db#;
              s#^PM_ARCHIVE_ROOT=.*#PM_ARCHIVE_ROOT=$nd/archive#;
              s#^PM_BACKUP_ROOT=.*#PM_BACKUP_ROOT=$nd/backup#;
              s#^PM_ATTACHMENT_ROOT=.*#PM_ATTACHMENT_ROOT=$nd/attachments#;
              s#^PM_PREVIEW_CACHE=.*#PM_PREVIEW_CACHE=$nd/cache#" "$ENV_FILE"
      chown -R pm:pm "$nd"
      systemctl start "$SERVICE"
      sleep 3
      if health_json >/dev/null; then
        ok "数据已迁到 $nd，服务正常"
        info "旧目录 $DATA_DIR 保留未删，确认无误后可自行删除"
        DATA_DIR="$nd"
      else
        bad "新目录启动失败，正在回滚 pm.env"
        sed -i "s#^PM_DB_DIR=.*#PM_DB_DIR=$DATA_DIR/db#;
                s#^PM_ARCHIVE_ROOT=.*#PM_ARCHIVE_ROOT=$DATA_DIR/archive#;
                s#^PM_BACKUP_ROOT=.*#PM_BACKUP_ROOT=$DATA_DIR/backup#;
                s#^PM_ATTACHMENT_ROOT=.*#PM_ATTACHMENT_ROOT=$DATA_DIR/attachments#;
                s#^PM_PREVIEW_CACHE=.*#PM_PREVIEW_CACHE=$DATA_DIR/cache#" "$ENV_FILE"
        systemctl restart "$SERVICE"
        die "已回滚到原目录，请查 journalctl -u $SERVICE -n 100"
      fi
      ;;
    *) info "未改动" ;;
  esac
}

# ---------------------------------------------------------------------
# upgrade
# ---------------------------------------------------------------------
cmd_upgrade() {
  need_root upgrade
  resolve_paths
  local up="$BUNDLE_DIR/deploy/debian/upgrade.sh"
  [ -f "$up" ] || up="$APP_DIR/deploy/debian/upgrade.sh"
  [ -f "$up" ] || die "找不到 upgrade.sh"

  local pkg="$ARG1"
  if [ -z "$pkg" ]; then
    if ! is_tty; then die "用法：$0 upgrade <新版安装包解压目录>"; fi
    say "  把新版包解压到某目录后，把那个目录路径填进来。"
    pkg="$(ask "新版包目录" "")"
  fi
  [ -d "$pkg" ] || die "目录不存在：$pkg"
  [ -f "$pkg/pm-server.jar" ] || die "该目录不是安装包：缺 pm-server.jar"

  step "升级前检查"
  say "  当前版本：$APP_VERSION"
  say "  目标版本：$(tr -d ' \r\n' < "$pkg/VERSION" 2>/dev/null || echo '未知')"
  if [ "$ASSUME_YES" = "no" ] && is_tty; then
    ask_yes "升级会停服 30–90 秒。先做一次全量备份？" yes && cmd_backup
    ask_yes "开始升级？" yes || { echo "  已取消"; return 0; }
  fi
  local args=("$pkg")
  [ "$DRY_RUN" = "yes" ] && args+=(--dry-run)
  bash "$up" "${args[@]}"
}

# ---------------------------------------------------------------------
# backup
# ---------------------------------------------------------------------
cmd_backup() {
  resolve_paths
  local bkp="$BUNDLE_DIR/deploy/debian/backup.sh"
  [ -f "$bkp" ] || bkp="$APP_DIR/deploy/debian/backup.sh"
  [ -f "$bkp" ] || die "找不到 backup.sh"

  if [ "$CRON_OPT" = "yes" ]; then
    need_root backup
    local dest="${ARG1:-$BAK_DIR}"
    mkdir -p "$dest"
    cat > /etc/cron.d/ifm-backup <<EOF
# IFM 每日备份（由 pm-deploy 生成于 $(date '+%Y-%m-%d %H:%M')）
SHELL=/bin/bash
PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin
30 2 * * * root $bkp $dest --keep 14 >> $LOG_DIR/backup.log 2>&1
EOF
    chmod 644 /etc/cron.d/ifm-backup
    ok "已安装每日 02:30 定时备份 → $dest（保留 14 份）"
    cat > /etc/logrotate.d/ifm <<EOF
$LOG_DIR/*.log {
    daily
    rotate 30
    compress
    delaycompress
    missingok
    notifempty
    copytruncate
}
EOF
    ok "已安装日志轮转（保留 30 天）"
    return 0
  fi

  need_root backup
  local dest="${ARG1:-$BAK_DIR}"
  say "  备份内容：数据库 + archive + attachments + pm.env"
  say "  输出目录：$dest"
  PM_APP_DIR="$APP_DIR" PM_ETC_DIR="$ETC_DIR" PM_DATA_DIR="$DATA_DIR" PM_BAK_DIR="$BAK_DIR" \
    bash "$bkp" "$dest"
}

# ---------------------------------------------------------------------
# restore
# ---------------------------------------------------------------------
cmd_restore() {
  need_root restore
  resolve_paths
  [ "$INSTALLED" = "yes" ] || die "本机未安装，没有可恢复的对象"
  local bkpdir="${ARG1:-}"
  if [ -z "$bkpdir" ]; then
    bkpdir="$(ls -1t "$BAK_DIR"/ifm-*.tar.gz 2>/dev/null | head -1)"
    if [ -z "$bkpdir" ]; then
      warn "默认目录没有备份文件"
      if ! is_tty; then die "用法：$0 restore <备份文件.tar.gz>"; fi
      bkpdir="$(ask "备份文件路径" "")"
    else
      step "可用备份（最新在前）"
      local i=1 f
      local -a list=()
      while IFS= read -r f; do
        echo "  $i) $(basename "$f")  $(du -h "$f" | cut -f1)  $(stat -c '%y' "$f" | cut -d. -f1)"
        list+=("$f"); i=$((i + 1))
        [ $i -gt 8 ] && break
      done < <(ls -1t "$BAK_DIR"/ifm-*.tar.gz 2>/dev/null)
      if is_tty; then
        local c; c="$(ask "选择序号（或直接填完整路径）" "1")"
        case "$c" in
          ''|*[!0-9]*) bkpdir="$c" ;;
          *) bkpdir="${list[$((c - 1))]:-}" ;;
        esac
      fi
    fi
  fi
  [ -f "$bkpdir" ] || die "备份文件不存在：$bkpdir"

  step "恢复确认"
  say "  备份文件：$bkpdir（$(du -h "$bkpdir" | cut -f1)）"
  say "  将覆盖：数据库 + archive + attachments"
  say "  当前数据会先快照到 $BAK_DIR/pre-restore-<时间>/"
  confirm_phrase "RESTORE" "恢复是不可逆操作，当前数据会被备份内容替换。" || return 0

  local ts; ts="$(date +%Y%m%d-%H%M%S)"
  local safe="$BAK_DIR/pre-restore-$ts"
  mkdir -p "$safe"
  step "1/5 快照当前数据"
  systemctl stop "$SERVICE" || die "停服务失败"
  [ -d "$DATA_DIR/db" ] && cp -a "$DATA_DIR/db" "$safe/db"
  for d in archive attachments; do [ -d "$DATA_DIR/$d" ] && cp -a "$DATA_DIR/$d" "$safe/"; done
  ok "已快照到 $safe"

  step "2/5 解包"
  local work; work="$(mktemp -d)"
  trap 'rm -rf "$work"' RETURN
  tar -xzf "$bkpdir" -C "$work" || die "解包失败（文件损坏？）"
  ok "解包完成"

  step "3/5 还原数据库"
  if [ -d "$work/db" ]; then
    rm -rf "${DATA_DIR:?}/db"
    cp -a "$work/db" "$DATA_DIR/db"
    ok "H2 库已还原"
  elif [ -f "$work/db.sql.gz" ]; then
    local dbn dbu dbp dbh
    dbn="$(env_of DB_NAME)"; dbu="$(env_of DB_USER)"; dbp="$(env_of DB_PASSWORD)"; dbh="$(env_of DB_HOST)"
    gunzip -c "$work/db.sql.gz" | MYSQL_PWD="$dbp" mariadb -h"${dbh:-127.0.0.1}" -u"${dbu:-pm}" "${dbn:-pm_portal}" \
      || { systemctl start "$SERVICE"; die "数据库还原失败，已启动服务；当前库可能不完整，请用 $safe 回退"; }
    ok "MariaDB 库已还原（${dbn:-pm_portal}）"
  else
    warn "备份里没有数据库（db/ 或 db.sql.gz），只还原文件"
  fi

  step "4/5 还原归档与附件"
  for d in archive attachments; do
    if [ -d "$work/files/$d" ]; then
      rm -rf "${DATA_DIR:?}/$d"
      cp -a "$work/files/$d" "$DATA_DIR/$d"
      ok "$d 已还原（$(find "$DATA_DIR/$d" -type f | wc -l) 个文件）"
    fi
  done
  chown -R pm:pm "$DATA_DIR"

  step "5/5 启动与自检"
  systemctl start "$SERVICE" || die "启动失败，看 journalctl -u $SERVICE -n 100"
  local i
  for i in $(seq 1 40); do
    health_json >/dev/null && break
    sleep 2
  done
  if health_json >/dev/null; then
    ok "恢复完成，健康检查通过"
    info "当前数据快照留在 $safe，确认无误后可删"
  else
    bad "恢复后健康检查无响应"
    say "  排查：journalctl -u $SERVICE -n 100"
    say "  回退：pm-deploy restore $safe 无法直接回退，请手工把 $safe/db 拷回 $DATA_DIR/db"
    return 1
  fi
}

# ---------------------------------------------------------------------
# rollback
# ---------------------------------------------------------------------
cmd_rollback() {
  need_root rollback
  resolve_paths
  local rb="$BUNDLE_DIR/deploy/debian/rollback.sh"
  [ -f "$rb" ] || rb="$APP_DIR/deploy/debian/rollback.sh"
  [ -f "$rb" ] || die "找不到 rollback.sh"

  local snap="$ARG1"
  if [ -z "$snap" ]; then
    step "可用快照（最新在前）"
    ls -1t "$BAK_DIR"/20* 2>/dev/null | head -10 | nl -ba -w3 -s') '
    is_tty || die "用法：$0 rollback <快照目录>"
    snap="$(ask "快照目录" "")"
  fi
  [ -d "$snap" ] || die "目录不存在：$snap"
  if [ "$ASSUME_YES" = "no" ] && is_tty; then
    ask_yes "回滚会把程序与数据库退到 $snap。继续？" no || { echo "  已取消"; return 0; }
  fi
  bash "$rb" "$snap"
}

# ---------------------------------------------------------------------
# service
# ---------------------------------------------------------------------
cmd_service() {
  resolve_paths
  local act="${ARG1:-status}"
  case "$act" in
    status)
      cmd_status
      ;;
    start|stop|restart)
      need_root service
      systemctl "$act" "$SERVICE" && ok "已执行 $act"
      [ "$act" != "stop" ] && { sleep 2; health_json >/dev/null && ok "健康检查通过" || warn "健康检查无响应"; }
      ;;
    enable|disable)
      need_root service
      systemctl "$act" "$SERVICE" && ok "已 $act 开机自启"
      ;;
    logs)
      if [ -f "$LOG_DIR/pm-server.log" ]; then
        say "  实时日志：$LOG_DIR/pm-server.log（Ctrl+C 退出）"
        tail -n 200 -f "$LOG_DIR/pm-server.log"
      else
        journalctl -u "$SERVICE" -n 200 -f --no-pager
      fi
      ;;
    *)
      die "未知动作：$act（start|stop|restart|status|enable|disable|logs）"
      ;;
  esac
}

# ---------------------------------------------------------------------
# nginx
# ---------------------------------------------------------------------
cmd_nginx() {
  local act="${ARG1:-status}"
  resolve_paths

  case "$act" in
    status)
      if ! command -v nginx >/dev/null 2>&1; then warn "未安装 nginx"; return 0; fi
      ok "nginx $(nginx -v 2>&1 | sed 's#.*/##')"
      if [ -f /etc/nginx/sites-enabled/ifm.conf ]; then
        ok "IFM 站点已启用"
        grep -E 'listen|server_name|proxy_pass' /etc/nginx/sites-enabled/ifm.conf | sed 's/^/    /'
      else
        warn "IFM 站点未启用"
      fi
      ;;

    setup)
      need_root nginx
      step "配置 nginx 反向代理"
      command -v nginx >/dev/null 2>&1 || { say "  安装 nginx..."; apt-get update -qq && apt-get install -y -qq nginx || die "nginx 安装失败"; }
      local sn; sn="$(ask "域名或 IP（server_name）" "_")"
      local tpl="$BUNDLE_DIR/deploy/debian/nginx-pm.conf.example"
      [ -f "$tpl" ] || tpl="$APP_DIR/deploy/debian/nginx-pm.conf.example"
      [ -f "$tpl" ] || die "找不到 nginx 配置模板"
      local conf=/etc/nginx/sites-available/ifm.conf
      cp "$tpl" "$conf"
      # 模板里端口写在 upstream 块、域名写在 server_name，两处都要改
      sed -i "s#server 127\.0\.0\.1:[0-9]*;#server 127.0.0.1:$SERVER_PORT;#" "$conf"
      sed -i "s#^\([[:space:]]*\)server_name .*#\1server_name $sn;   # pm-deploy 生成#" "$conf"
      ln -sf "$conf" /etc/nginx/sites-enabled/ifm.conf
      rm -f /etc/nginx/sites-enabled/default
      if nginx -t >/dev/null 2>&1; then
        systemctl reload nginx
        ok "已启用：http://${sn/_/$(hostname -I 2>/dev/null | awk '{print $1}')}/"
        info "反代到 127.0.0.1:$SERVER_PORT，client_max_body_size 与超时已在模板里设好"
      else
        nginx -t
        die "nginx 配置有误，未启用"
      fi
      ;;

    https-selfsigned)
      need_root nginx
      step "生成自签证书并启用 HTTPS"
      local sn; sn="$(ask "域名或 IP（写进证书 CN）" "$(hostname -I 2>/dev/null | awk '{print $1}')")"
      local dir=/etc/nginx/ssl
      mkdir -p "$dir"
      openssl req -x509 -nodes -newkey rsa:2048 -days 825 \
        -keyout "$dir/ifm.key" -out "$dir/ifm.crt" \
        -subj "/C=CN/O=IFM/CN=$sn" >/dev/null 2>&1 || die "证书生成失败"
      chmod 600 "$dir/ifm.key"
      local conf=/etc/nginx/sites-available/ifm.conf
      [ -f "$conf" ] || die "先执行 pm-deploy nginx setup"
      if ! grep -q 'listen 443' "$conf"; then
        cat >> "$conf" <<EOF

server {
    listen 443 ssl;
    http2 on;
    server_name $sn;
    ssl_certificate     $dir/ifm.crt;
    ssl_certificate_key $dir/ifm.key;
    client_max_body_size 64m;
    proxy_read_timeout 300s;
    proxy_buffering off;
    location / {
        proxy_pass http://127.0.0.1:$SERVER_PORT;
        proxy_set_header Host \$host;
        proxy_set_header X-Real-IP \$remote_addr;
        proxy_set_header X-Forwarded-For \$proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto https;
    }
}
EOF
      fi
      nginx -t >/dev/null 2>&1 && systemctl reload nginx || die "nginx 配置有误"
      ok "已启用 https://$sn/（自签，浏览器首次访问需手动信任）"
      ;;

    https-letsencrypt)
      need_root nginx
      step "申请 Let's Encrypt 证书"
      local sn; sn="$(ask "已解析到本机的域名" "")"
      [ -n "$sn" ] || die "必须填域名（IP 不能申请 Let's Encrypt）"
      command -v certbot >/dev/null 2>&1 || {
        apt-get update -qq && apt-get install -y -qq certbot python3-certbot-nginx || die "certbot 安装失败"
      }
      certbot --nginx -d "$sn" || die "证书申请失败（80 端口需可从公网访问）"
      systemctl status certbot.timer --no-pager >/dev/null 2>&1 && ok "自动续期已启用（certbot.timer）"
      ;;

    *)
      die "未知动作：$act（setup|https-selfsigned|https-letsencrypt|status）"
      ;;
  esac
}

# ---------------------------------------------------------------------
# diag：诊断包
# ---------------------------------------------------------------------
cmd_diag() {
  resolve_paths
  local ts; ts="$(date +%Y%m%d-%H%M%S)"
  local outdir="${ARG1:-$BAK_DIR}"
  mkdir -p "$outdir" 2>/dev/null || outdir="/tmp"
  local work; work="$(mktemp -d)"
  local out="$outdir/pm-diag-$ts.tar.gz"

  step "收集诊断信息"

  # 1) 系统与依赖
  {
    echo "== date =="; date
    echo; echo "== uname =="; uname -a
    echo; echo "== os-release =="; cat /etc/os-release 2>/dev/null
    echo; echo "== java =="; java -version 2>&1
    echo; echo "== soffice =="; soffice --version 2>&1 | head -2
    echo; echo "== 中文字体数 =="; fc-list :lang=zh 2>/dev/null | wc -l
    echo; echo "== dpkg 相关包 =="
    dpkg -l 2>/dev/null | awk '/openjdk|libreoffice|mariadb|mysql|nginx|fonts-wqy/ {print $1, $2, $3}'
  } > "$work/system.txt" 2>&1

  # 2) 资源
  {
    echo "== df =="; df -h
    echo; echo "== free =="; free -h
    echo; echo "== 端口 =="; ss -lntp 2>/dev/null
    echo; echo "== 数据目录占用 =="; du -sh "$DATA_DIR"/* 2>/dev/null
    echo; echo "== 日志目录占用 =="; du -sh "$LOG_DIR"/* 2>/dev/null
  } > "$work/resource.txt" 2>&1

  # 3) 服务
  {
    echo "== systemctl status =="; systemctl status "$SERVICE" --no-pager -l 2>&1 | head -40
    echo; echo "== journalctl 最近 200 行 =="; journalctl -u "$SERVICE" -n 200 --no-pager 2>&1
  } > "$work/service.txt" 2>&1

  # 4) 应用日志（末 2000 行）
  if [ -f "$LOG_DIR/pm-server.log" ]; then
    tail -n 2000 "$LOG_DIR/pm-server.log" > "$work/app.log" 2>&1
  else
    echo "无 $LOG_DIR/pm-server.log" > "$work/app.log"
  fi

  # 5) 巡检结果
  cmd_doctor > "$work/doctor.txt" 2>&1 || true

  # 6) 配置（脱敏）
  if [ -f "$ENV_FILE" ]; then
    sed -E 's/^(JWT_SECRET=).*/\1***已脱敏***/; s/^(DB_PASSWORD=).*/\1***已脱敏***/' \
      "$ENV_FILE" > "$work/pm.env" 2>/dev/null
  fi

  # 7) 数据库概况（只统计，不导数据）
  if [ "$DB_KIND" = "mariadb" ] && command -v mariadb >/dev/null 2>&1; then
    local dbn dbu dbp dbh
    dbn="$(env_of DB_NAME)"; dbu="$(env_of DB_USER)"; dbp="$(env_of DB_PASSWORD)"; dbh="$(env_of DB_HOST)"
    MYSQL_PWD="$dbp" mariadb -h"${dbh:-127.0.0.1}" -u"${dbu:-pm}" -N -B "${dbn:-pm_portal}" -e \
      "SELECT table_name, table_rows FROM information_schema.tables WHERE table_schema='${dbn:-pm_portal}' ORDER BY table_name;" \
      > "$work/db_tables.txt" 2>&1
  elif [ -f "$DATA_DIR/db/pmdb.mv.db" ]; then
    ls -l "$DATA_DIR/db/" > "$work/db_tables.txt" 2>&1
  fi

  # 8) 文件计数
  {
    echo "archive: $(find "$DATA_DIR/archive" -type f 2>/dev/null | wc -l)"
    echo "attachments: $(find "$DATA_DIR/attachments" -type f 2>/dev/null | wc -l)"
    echo "VERSION 文件: $(cat "$APP_DIR/VERSION" 2>/dev/null)"
  } > "$work/files.txt" 2>&1

  tar -czf "$out" -C "$work" . && rm -rf "$work"
  chmod 600 "$out" 2>/dev/null
  echo
  ok "诊断包：$out（$(du -h "$out" | cut -f1)）"
  info "已脱敏 JWT_SECRET 与 DB_PASSWORD；不含业务数据与附件内容，可直接发远程支持"
}

# ---------------------------------------------------------------------
# dev：本机 H2 测试环境
# ---------------------------------------------------------------------
cmd_dev() {
  local port="${PORT_OPT:-8080}"
  local datadir="${DATA_OPT:-$PWD/pm-dev-data}"
  local jar="$BUNDLE_DIR/pm-server.jar"
  [ -f "$jar" ] || jar="$BUNDLE_DIR/pm-server/target/pm-server.jar"
  if [ ! -f "$jar" ]; then
    jar="$BUNDLE_DIR/pm-server/pm-boot/target/pm-server.jar"
  fi
  [ -f "$jar" ] || die "找不到 pm-server.jar，先在 pm-server 下 mvn package，或用发布包里的 jar"

  step "本机 H2 测试环境"
  say "  形态     dev · H2 · 前台运行（Ctrl+C 退出）"
  say "  端口     $port"
  say "  数据目录 $datadir"
  say "  前端     用仓库的 pm-web/dist（没有则只提供接口）"

  port_busy "$port" && { warn "端口 $port 已被占用（$(port_owner "$port")）"; port="$(free_port $((port + 1)))"; info "改用 $port"; }

  mkdir -p "$datadir"/{db,archive,attachments,backup,cache}
  local webroot=""
  for c in "$BUNDLE_DIR/web" "$BUNDLE_DIR/pm-web/dist"; do
    [ -d "$c" ] && { webroot="$c"; break; }
  done
  [ -z "$webroot" ] && warn "没有前端产物，只能访问接口（pm-web 下 npm run build）"

  say ""
  say "  访问： http://127.0.0.1:$port/     admin / Admin@123"
  say ""
  local jbin="${JAVA_HOME:+$JAVA_HOME/bin/}java"
  local jopts="-Xmx768m -Dfile.encoding=UTF-8 -Duser.timezone=Asia/Shanghai"
  PM_WEB_ROOT="$webroot" PM_VERSION="$BUNDLE_VERSION" \
    "$jbin" $jopts -jar "$jar" \
      --server.port="$port" \
      --spring.profiles.active=prod-h2 \
      "--spring.datasource.url=jdbc:h2:file:$datadir/db/pmdb;MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;NON_KEYWORDS=YEAR,MONTH,DAY,HOUR,MINUTE,SECOND" \
      --app.archive-root="$datadir/archive" \
      --app.attachment-root="$datadir/attachments" \
      --app.backup-root="$datadir/backup" \
      --app.preview-cache="$datadir/cache"
}

# ---------------------------------------------------------------------
# uninstall
# ---------------------------------------------------------------------
cmd_uninstall() {
  need_root uninstall
  resolve_paths
  local un="$BUNDLE_DIR/deploy/debian/uninstall.sh"
  [ -f "$un" ] || un="$APP_DIR/deploy/debian/uninstall.sh"
  [ -f "$un" ] || die "找不到 uninstall.sh"
  # 默认安全卸载（保留 conf/data/logs/backups）；要彻底删除请直接执行 uninstall.sh --purge
  local args=()
  [ "$ASSUME_YES" = "yes" ] && args+=(--yes)
  bash "$un" "${args[@]}"
}

# ---------------------------------------------------------------------
# 菜单
# ---------------------------------------------------------------------
# 中文是双宽字符，printf 按字符数补空格会把边框顶歪，这里按显示宽度算
line_width() {
  local s="$1" chars bytes
  chars=${#s}
  bytes="$(printf '%s' "$s" | LC_ALL=C wc -c)"
  echo $(( chars + (bytes - chars) / 2 ))
}

BOX_W=60
box_line() {
  local s="$1" w pad
  w="$(line_width "$s")"
  pad=$(( BOX_W - w ))
  [ "$pad" -lt 0 ] && pad=0
  printf '│%s%*s│\n' "$s" "$pad" ""
}

menu_header() {
  resolve_paths
  echo
  echo "${CYA}┌$(printf '─%.0s' $(seq 1 $BOX_W))┐${RST}"
  box_line " IFM 综合设施管理 · 部署引导"
  echo "${CYA}├$(printf '─%.0s' $(seq 1 $BOX_W))┤${RST}"
  if [ "$INSTALLED" = "yes" ]; then
    box_line " 状态 已安装 v$APP_VERSION  $(profile_label)"
    box_line " 端口 $SERVER_PORT  服务 $(svc_active)  数据 $(du -sh "$DATA_DIR" 2>/dev/null | cut -f1)"
  else
    box_line " 状态 未安装 · 发布包默认 MariaDB，本机测试用 H2"
  fi
  echo "${CYA}└$(printf '─%.0s' $(seq 1 $BOX_W))┘${RST}"
}

cmd_menu() {
  while true; do
    menu_header
    cat <<'EOF'
   1) 环境检测 doctor       只读体检，指出缺什么、怎么修
   2) 环境完善 env          补装 JDK / LibreOffice / MariaDB / 中文字体
   3) 安装部署 install      向导：形态、端口、路径、nginx
   4) 系统升级 upgrade      快照 → 升级 → 自检，失败自动回滚
   5) 备份 backup           立即备份 / 安装每日定时备份
   6) 恢复与回滚            从备份还原数据 / 回到升级前
   7) 服务管理              启停、状态、日志、开机自启
   8) 巡检与诊断            doctor / 诊断包 / 日志
   9) 接入与证书            nginx 反代 / HTTPS
  10) 路径与端口            改数据目录、改端口
  11) 本机 H2 测试环境      dev 形态，前台跑
  12) 卸载
   0) 退出
EOF
    printf '  选择: '
    local c; read -r c || return 0
    case "$c" in
      1) cmd_doctor || true ;;
      2) cmd_env ;;
      3) cmd_install ;;
      4)
        printf '  新版包目录: '; local p; read -r p; ARG1="$p"; cmd_upgrade ;;
      5)
        say "  1) 立即备份   2) 安装每日定时备份"
        printf '  选择 [1]: '; local b; read -r b
        if [ "${b:-1}" = "2" ]; then CRON_OPT="yes"; cmd_backup; else cmd_backup; fi ;;
      6)
        say "  1) 从备份还原   2) 回滚到升级前快照"
        printf '  选择 [1]: '; local r; read -r r
        if [ "${r:-1}" = "2" ]; then ARG1=""; cmd_rollback; else ARG1=""; cmd_restore; fi ;;
      7)
        say "  1) 状态  2) 启动  3) 停止  4) 重启  5) 日志  6) 开机自启开  7) 开机自启关"
        printf '  选择 [1]: '; local s; read -r s
        case "${s:-1}" in
          1) cmd_service status ;; 2) ARG1=start cmd_service ;;
          3) ARG1=stop cmd_service ;; 4) ARG1=restart cmd_service ;;
          5) ARG1=logs cmd_service ;; 6) ARG1=enable cmd_service ;;
          7) ARG1=disable cmd_service ;;
        esac ;;
      8)
        say "  1) 巡检 doctor   2) 生成诊断包   3) 看日志"
        printf '  选择 [1]: '; local d; read -r d
        case "${d:-1}" in
          1) cmd_doctor || true ;; 2) cmd_diag ;; 3) ARG1=logs cmd_service ;;
        esac ;;
      9)
        say "  1) 状态  2) 配置反代  3) 自签 HTTPS  4) Let's Encrypt"
        printf '  选择 [1]: '; local n; read -r n
        case "${n:-1}" in
          1) ARG1=status cmd_nginx ;; 2) ARG1=setup cmd_nginx ;;
          3) ARG1=https-selfsigned cmd_nginx ;; 4) ARG1=https-letsencrypt cmd_nginx ;;
        esac ;;
      10) cmd_paths ;;
      11) cmd_dev ;;
      12)
        if ask_yes "确认卸载？（默认保留数据）" no; then cmd_uninstall; fi ;;
      0|q|Q) return 0 ;;
      *) warn "无效选择：$c" ;;
    esac
    echo
    printf '  回车继续...'; read -r _ || true
  done
}

# ---------------------------------------------------------------------
# 分发
# ---------------------------------------------------------------------
resolve_paths

case "${CMD:-menu}" in
  menu)        cmd_menu ;;
  status)      cmd_status ;;
  doctor)      cmd_doctor ;;
  env)         cmd_env ;;
  install)     cmd_install ;;
  paths)       cmd_paths ;;
  upgrade)     cmd_upgrade ;;
  backup)      cmd_backup ;;
  restore)     cmd_restore ;;
  rollback)    cmd_rollback ;;
  service)     cmd_service ;;
  nginx)       cmd_nginx ;;
  diag)        cmd_diag ;;
  dev)         cmd_dev ;;
  uninstall)   cmd_uninstall ;;
  help|-h)     usage ;;
  *)           die "未知命令：$CMD（用 --help 查看用法）" ;;
esac
