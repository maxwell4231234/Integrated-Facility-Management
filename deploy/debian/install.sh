#!/usr/bin/env bash
# =====================================================================
# IFM 综合设施管理 (Integrated Facility Management) · Debian 13 (trixie) 一键安装
#
#   用法：sudo ./install.sh [选项]
#
#   选项：
#     --db mariadb|h2|mysql   数据库形态，默认 mariadb（发布包标准形态）
#                              本机测试可用 h2（内置文件库，零依赖）
#     --port 8080             应用端口，默认 8080
#     --with-nginx            额外配置 nginx 80 端口反向代理
#     --server-name 名称      nginx server_name，默认 _
#     --no-office             不安装 LibreOffice（Office 附件将无法在线预览）
#     --no-apt                跳过 apt 安装（依赖已手工装好时用）
#     --deps-only             只做环境检查与依赖安装，不部署程序（pm-deploy env 用）
#     --yes                   全部默认，不交互
#     --dry-run               只打印将要做什么
#     -h|--help               帮助
#
#   环境变量（可选）：
#     PM_APP_DIR / PM_ETC_DIR / PM_LOG_DIR / PM_DATA_DIR / PM_BAK_DIR  覆盖默认目录
#     PREFIX=/tmp/xxx                                     整棵目录前缀，用于演练
#     JAVA_BIN=/opt/jdk-21/bin/java                       离线 JDK 时指定
#
#   目录布局（1.3.17 起统一收到 $APP_DIR 下，默认 /opt/ifm）：
#     /opt/ifm/{pm-server.jar,web,sql,deploy,VERSION,README-安装说明.md}  程序（pm:pm）
#     /opt/ifm/conf/pm.env     配置（目录 root:pm 750，文件 pm:pm 600）
#     /opt/ifm/data/           数据（db/archive/backup/attachments/cache，pm:pm）
#     /opt/ifm/logs/           日志（pm:pm）
#     /opt/ifm/backups/        部署备份（root:root 750）
#
#   设计要点：
#     * 幂等：重复执行不会覆盖已有 /opt/ifm/conf/pm.env，不会重建已存在的库
#     * 所有路径支持 PREFIX 环境变量前缀，便于在无 root 的机器上演练
# =====================================================================
set -euo pipefail

# ---------------------------------------------------------------------
# 0. 常量与默认参数
# ---------------------------------------------------------------------
VERSION="1.3.20"
RUN_USER="pm"
RUN_GROUP="pm"

DB_MODE="mariadb"
APP_PORT="8080"
WITH_NGINX="no"
SERVER_NAME="_"
WITH_OFFICE="yes"
SKIP_APT="no"
ASSUME_YES="no"
DRY_RUN="no"
DEPS_ONLY="no"

PREFIX="${PREFIX:-}"

# 统一目录布局：conf/data/logs/backups 默认都在 APP_DIR 下，也可单独覆盖
# （pm-deploy.sh 的「路径设置」用 PM_DATA_DIR 把数据挪到独立数据盘）
APP_DIR="${PM_APP_DIR:-$PREFIX/opt/ifm}"
ETC_DIR="${PM_ETC_DIR:-$APP_DIR/conf}"
DATA_DIR="${PM_DATA_DIR:-$APP_DIR/data}"
LOG_DIR="${PM_LOG_DIR:-$APP_DIR/logs}"
BAK_DIR="${PM_BAK_DIR:-$APP_DIR/backups}"
UNIT_DIR="$PREFIX/etc/systemd/system"
NGINX_AVAIL="$PREFIX/etc/nginx/sites-available"
NGINX_ENABLED="$PREFIX/etc/nginx/sites-enabled"

RED=$'\033[31m'; GRN=$'\033[32m'; YEL=$'\033[33m'; CYA=$'\033[36m'; RST=$'\033[0m'
say()  { echo "$*"; }
ok()   { echo "  ${GRN}[ OK ]${RST} $*"; }
warn() { echo "  ${YEL}[ !! ]${RST} $*"; }
die()  { echo "${RED}[FAIL]${RST} $*" >&2; exit 1; }
step() { echo; echo "${CYA}== $* ==${RST}"; }
run()  {
  if [ "$DRY_RUN" = "yes" ]; then
    echo "    ${YEL}(dry)${RST} $*"
  else
    "$@"
  fi
}

# ---------------------------------------------------------------------
# 1. 参数解析
# ---------------------------------------------------------------------
usage() { sed -n '2,35p' "$0" | sed 's/^# \{0,1\}//'; exit 0; }

while [ $# -gt 0 ]; do
  case "$1" in
    --db)          DB_MODE="${2:-}"; shift 2 ;;
    --db=*)        DB_MODE="${1#*=}"; shift ;;
    --port)        APP_PORT="${2:-}"; shift 2 ;;
    --port=*)      APP_PORT="${1#*=}"; shift ;;
    --with-nginx)  WITH_NGINX="yes"; shift ;;
    --server-name) SERVER_NAME="${2:-_}"; shift 2 ;;
    --no-office)   WITH_OFFICE="no"; shift ;;
    --no-apt)      SKIP_APT="yes"; shift ;;
    --deps-only)   DEPS_ONLY="yes"; shift ;;
    --yes|-y)      ASSUME_YES="yes"; shift ;;
    --dry-run)     DRY_RUN="yes"; shift ;;
    -h|--help)     usage ;;
    *)             die "未知参数：$1（用 --help 查看用法）" ;;
  esac
done

case "$DB_MODE" in
  h2|mariadb|mysql) ;;
  *) die "--db 只能是 h2 / mariadb / mysql" ;;
esac
case "$APP_PORT" in
  ''|*[!0-9]*) die "--port 必须是数字" ;;
esac
[ "$APP_PORT" -ge 1 ] && [ "$APP_PORT" -le 65535 ] || die "--port 超出范围"
if [ "$WITH_NGINX" = "yes" ] && { [ "$APP_PORT" -eq 80 ] || [ "$APP_PORT" -eq 443 ]; }; then
  die "--with-nginx 时应用端口不能是 $APP_PORT（会和 nginx 抢端口），请改用 8080"
fi

# ---------------------------------------------------------------------
# 2. 前置检查
# ---------------------------------------------------------------------
step "1/9 环境检查"

if [ -z "$PREFIX" ] && [ "$(id -u)" -ne 0 ]; then
  die "请用 root 执行：sudo ./install.sh
       （想在普通用户下演练流程，可加 PREFIX=/tmp/pmtest 前缀）"
fi

command -v apt-get >/dev/null || die "未找到 apt-get，本脚本只支持 Debian/Ubuntu 系"

OS_ID=""; OS_VER=""; OS_NAME=""
if [ -r /etc/os-release ]; then
  . /etc/os-release
  OS_ID="${ID:-}"; OS_VER="${VERSION_ID:-}"; OS_NAME="${PRETTY_NAME:-}"
fi
if [ "$OS_ID" = "debian" ]; then
  if [ "$OS_VER" = "13" ]; then
    ok "系统：$OS_NAME（目标环境，已验证）"
  else
    warn "系统：$OS_NAME，本脚本按 Debian 13 编写，${OS_VER:-该版本} 上包名可能有差异"
  fi
elif [ -z "$OS_ID" ]; then
  warn "无法识别发行版（未见 /etc/os-release），按 Debian 13 流程继续"
else
  warn "系统：$OS_NAME，非 Debian，继续尝试（apt 包名可能不同）"
fi

# 架构：只放行 x86_64 / arm64（H2 与 jar 都是纯 Java，两种都行，只是提醒一下）
ARCH="$(dpkg --print-architecture 2>/dev/null || echo unknown)"
ok "架构：$ARCH"

# 安装包来源目录
BUNDLE_DIR="$(cd "$(dirname "$0")/../.." && pwd)"
[ -f "$BUNDLE_DIR/pm-server.jar" ] || die "安装包不完整：找不到 $BUNDLE_DIR/pm-server.jar
       请确认解压后目录结构为：
         IFM-$VERSION/
           ├── pm-server.jar
           ├── web/  sql/  deploy/  README-安装说明.md
           └── deploy/debian/install.sh   ← 当前脚本"
[ -d "$BUNDLE_DIR/web" ] || die "安装包不完整：找不到前端目录 $BUNDLE_DIR/web"
[ -f "$BUNDLE_DIR/sql/01-schema-mysql.sql" ] || die "安装包不完整：找不到 sql/01-schema-mysql.sql"
ok "安装包：$BUNDLE_DIR（$(du -sh "$BUNDLE_DIR" 2>/dev/null | cut -f1)）"

# 版本号以包内 VERSION 文件为准。
# 注意：上面 `. /etc/os-release` 会把 VERSION 覆盖成系统版本（如 "13 (trixie)"），
# 必须在它之后取回来，否则 /api/health 和 upgrade.sh 的版本比较全都会错。
if [ -f "$BUNDLE_DIR/VERSION" ]; then
  VERSION="$(tr -d ' \r\n' < "$BUNDLE_DIR/VERSION")"
fi

if [ "$DRY_RUN" = "no" ] && [ -z "$PREFIX" ] && [ ! -d /run/systemd/system ]; then
  die "未检测到 systemd（/run/systemd/system 不存在）。
       本脚本按 systemd 部署；容器或 WSL 请改用 deploy/wsl/ 下的方案。"
fi

# ---------------------------------------------------------------------
# 3. 依赖安装
# ---------------------------------------------------------------------
step "2/9 系统依赖"

apt_pkgs=()
need_java="yes"

if command -v java >/dev/null 2>&1; then
  JAVA_VER_LINE="$(java -version 2>&1 | head -1)"
  if java -version 2>&1 | grep -qE '"(1[7-9]|2[0-9])[\._]'; then
    need_java="no"
    ok "已装 Java：$JAVA_VER_LINE"
  else
    warn "已装 Java 版本过低：$JAVA_VER_LINE（需要 17+）"
  fi
fi

[ "$need_java" = "yes" ] && apt_pkgs+=("openjdk-21-jre-headless")
apt_pkgs+=("curl" "tzdata" "ca-certificates")

if [ "$WITH_OFFICE" = "yes" ]; then
  if command -v soffice >/dev/null 2>&1; then
    ok "已装 LibreOffice：$(soffice --version 2>/dev/null | head -1)"
  else
    # 只装转换要用的三个过滤器 + 中文字体，不拉整套桌面（省 400MB）
    apt_pkgs+=("libreoffice-writer" "libreoffice-calc" "libreoffice-impress")
    apt_pkgs+=("fonts-wqy-microhei" "fonts-wqy-zenhei")
  fi
else
  warn "按参数跳过 LibreOffice：Word/Excel 附件将无法在线预览（归档 PDF 也会失败）"
fi

if [ "$DB_MODE" = "mariadb" ] && ! command -v mariadbd >/dev/null 2>&1; then
  apt_pkgs+=("mariadb-server" "mariadb-client")
fi
if [ "$WITH_NGINX" = "yes" ] && ! command -v nginx >/dev/null 2>&1; then
  apt_pkgs+=("nginx")
fi

if [ "$SKIP_APT" = "yes" ]; then
  warn "按参数跳过 apt 安装"
elif [ ${#apt_pkgs[@]} -eq 0 ]; then
  ok "依赖已齐全，无需安装"
else
  say "  待安装：${apt_pkgs[*]}"
  export DEBIAN_FRONTEND=noninteractive
  run apt-get update -qq
  # --no-install-recommends：Debian 13 上 LibreOffice 的 recommends 会带进整套 GUI 组件
  run apt-get install -y -qq --no-install-recommends "${apt_pkgs[@]}"
  ok "依赖安装完成"
fi

# Java 路径（写进 systemd 单元，避免 PATH 里没有 /usr/bin/java 的极端情况）
# 允许外部指定（离线 JDK：JAVA_BIN=/opt/jdk-21/bin/java）
JAVA_BIN="${JAVA_BIN:-$(command -v java 2>/dev/null || echo /usr/bin/java)}"
[ "$DRY_RUN" = "yes" ] || [ -x "$JAVA_BIN" ] || die "找不到 java 可执行文件：$JAVA_BIN
       若用离线 JDK，请显式指定：sudo JAVA_BIN=/opt/jdk-21/bin/java ./install.sh ..."
ok "Java 路径：$JAVA_BIN"
if [ "$DRY_RUN" = "no" ]; then
  "$JAVA_BIN" -version 2>&1 | head -1 | sed 's/^/         /'
fi

# --deps-only：只把环境补齐就退出（pm-deploy.sh 的「环境完善」用它，避免装第二遍程序）
if [ "$DEPS_ONLY" = "yes" ]; then
  echo
  ok "环境已就绪（--deps-only：只装依赖，未部署程序）"
  say "         继续安装请执行： sudo ./deploy/debian/pm-deploy.sh install"
  exit 0
fi

# ---------------------------------------------------------------------
# 4. 时区与时钟
# ---------------------------------------------------------------------
step "3/9 时区"
if [ -n "$PREFIX" ]; then
  warn "PREFIX 模式跳过时区设置（正式环境会设为 Asia/Shanghai）"
elif [ -f /usr/share/zoneinfo/Asia/Shanghai ]; then
  run ln -sf /usr/share/zoneinfo/Asia/Shanghai /etc/localtime
  [ "$DRY_RUN" = "yes" ] || echo "Asia/Shanghai" > /etc/timezone
  ok "时区：Asia/Shanghai（$(date +'%Y-%m-%d %H:%M:%S %Z')）"
else
  warn "缺少 tzdata，跳过时区设置"
fi

# ---------------------------------------------------------------------
# 5. 运行用户与目录
# ---------------------------------------------------------------------
step "4/9 运行用户与目录"

if id -u "$RUN_USER" >/dev/null 2>&1; then
  ok "用户 $RUN_USER 已存在"
else
  if [ -n "$PREFIX" ]; then
    warn "PREFIX 模式下跳过建用户（正式环境会创建系统用户 $RUN_USER）"
  else
    # 父目录先建好，否则 useradd --create-home 在 /opt/ifm 不存在时会失败
    run mkdir -p "$(dirname "$DATA_DIR")"
    # 系统用户 + 家目录（LibreOffice 要写 ~/.config，必须有可写 HOME）
    run useradd --system --create-home --home-dir "$DATA_DIR" \
                --shell /usr/sbin/nologin --comment "IFM 综合设施管理" "$RUN_USER"
    ok "已创建系统用户 $RUN_USER（家目录 $DATA_DIR）"
  fi
fi

for d in "$APP_DIR" "$ETC_DIR" "$LOG_DIR" "$BAK_DIR" \
         "$DATA_DIR" "$DATA_DIR/db" "$DATA_DIR/archive" "$DATA_DIR/backup" \
         "$DATA_DIR/attachments" "$DATA_DIR/cache"; do
  run mkdir -p "$d"
done
if [ -z "$PREFIX" ]; then
  # 权限按目录职责分开，禁止对 $APP_DIR 整体递归 chown/chmod
  # （conf/ 归 root 防运行用户自改配置，backups/ 归 root 防误删备份）
  run chown "$RUN_USER:$RUN_GROUP" "$APP_DIR"
  run chmod 750 "$APP_DIR"
  run chown -R "$RUN_USER:$RUN_GROUP" "$DATA_DIR" "$LOG_DIR"
  run chmod 750 "$DATA_DIR" "$LOG_DIR"
  run chmod 750 "$DATA_DIR"/*
  run chown root:"$RUN_GROUP" "$ETC_DIR"
  run chmod 750 "$ETC_DIR"
  run chown root:root "$BAK_DIR"
  run chmod 750 "$BAK_DIR"
else
  warn "PREFIX 模式下跳过 chown/chmod"
fi
ok "目录就绪：$APP_DIR（conf/data/logs/backups 均在程序目录下）"

# ---------------------------------------------------------------------
# 6. 部署程序文件
# ---------------------------------------------------------------------
step "5/9 部署程序文件"

if id -u "$RUN_USER" >/dev/null 2>&1; then
  run install -m 640 -o "$RUN_USER" -g "$RUN_GROUP" "$BUNDLE_DIR/pm-server.jar" "$APP_DIR/pm-server.jar"
else
  run install -m 755 "$BUNDLE_DIR/pm-server.jar" "$APP_DIR/pm-server.jar"
fi
ok "后端：$APP_DIR/pm-server.jar（$(du -h "$BUNDLE_DIR/pm-server.jar" | cut -f1)）"

# 前端：先清旧产物再整目录拷贝，避免旧 hash 文件堆积
if [ "$DRY_RUN" = "no" ]; then
  rm -rf "$APP_DIR/web.new"
  cp -R "$BUNDLE_DIR/web" "$APP_DIR/web.new"
  rm -rf "$APP_DIR/web"
  mv "$APP_DIR/web.new" "$APP_DIR/web"
  chown -R "$RUN_USER:$RUN_GROUP" "$APP_DIR/web" 2>/dev/null || true
  chmod -R a+rX "$APP_DIR/web"
else
  echo "    ${YEL}(dry)${RST} 同步 $BUNDLE_DIR/web → $APP_DIR/web"
fi
ok "前端：$APP_DIR/web（$(ls "$BUNDLE_DIR/web/assets" 2>/dev/null | wc -l) 个资源文件）"

run mkdir -p "$APP_DIR/sql" "$APP_DIR/deploy/debian"
if [ "$DRY_RUN" = "no" ]; then
  cp -R "$BUNDLE_DIR/sql/." "$APP_DIR/sql/"
  cp -R "$BUNDLE_DIR/deploy/debian/." "$APP_DIR/deploy/debian/"
  chmod +x "$APP_DIR"/deploy/debian/*.sh 2>/dev/null || true
  [ -f "$BUNDLE_DIR/README-安装说明.md" ] && cp -R "$BUNDLE_DIR/README-安装说明.md" "$APP_DIR/"
  echo "$VERSION" > "$APP_DIR/VERSION"
  # 只把程序文件交给运行用户，conf/data/logs/backups 的属主保持上面设好的
  chown -R "$RUN_USER:$RUN_GROUP" "$APP_DIR/web" "$APP_DIR/sql" "$APP_DIR/deploy" 2>/dev/null || true
  for f in "$APP_DIR/pm-server.jar" "$APP_DIR/VERSION" "$APP_DIR/README-安装说明.md"; do
    [ -e "$f" ] && chown "$RUN_USER:$RUN_GROUP" "$f" 2>/dev/null || true
  done
fi
ok "附随文件：$APP_DIR/{sql,deploy/debian,README-安装说明.md,VERSION}"

# ---------------------------------------------------------------------
# 7. 环境变量文件
# ---------------------------------------------------------------------
step "6/9 配置文件"

ENV_FILE="$ETC_DIR/pm.env"
JWT_SECRET="$(openssl rand -hex 32 2>/dev/null || head -c 32 /dev/urandom | od -An -tx1 | tr -d ' \n')"
DB_PASS="$(openssl rand -base64 18 2>/dev/null | tr -d '/+=' | head -c 20 || echo "Pm$(date +%s)")"

if [ -f "$ENV_FILE" ]; then
  ok "已存在 $ENV_FILE，保留原配置不覆盖"
  # 只补新版本新增的键，不动用户已改的值
  if ! grep -q '^SPRING_PROFILE=' "$ENV_FILE"; then
    warn "$ENV_FILE 缺少 SPRING_PROFILE，按 --db $DB_MODE 补上"
    [ "$DRY_RUN" = "yes" ] || echo "SPRING_PROFILE=prod$([ "$DB_MODE" = "h2" ] && echo "-h2")" >> "$ENV_FILE"
  fi
  if ! grep -q '^PM_VERSION=' "$ENV_FILE"; then
    [ "$DRY_RUN" = "yes" ] || echo "PM_VERSION=$VERSION" >> "$ENV_FILE"
  fi
else
  if [ "$DB_MODE" = "h2" ]; then
    PROFILE="prod-h2"
  else
    PROFILE="prod"
  fi
  if [ "$DRY_RUN" = "yes" ]; then
    echo "    ${YEL}(dry)${RST} 生成 $ENV_FILE（SPRING_PROFILE=$PROFILE）"
  else
    DB_EXTRA=""
    if [ "$DB_MODE" != "h2" ]; then
      DB_EXTRA="DB_HOST=127.0.0.1
DB_PORT=3306
DB_NAME=pm_portal
DB_USER=pm
DB_PASSWORD=$DB_PASS"
    fi
    cat > "$ENV_FILE" <<EOF
# IFM 综合设施管理 环境变量 · 由 install.sh 于 $(date +'%Y-%m-%d %H:%M:%S') 生成
# 改完执行：sudo systemctl restart pm-server

SPRING_PROFILE=$PROFILE
SERVER_PORT=$APP_PORT
JAVA_OPTS=-Xms256m -Xmx1536m -XX:+UseG1GC -XX:MaxGCPauseMillis=200 -Duser.timezone=Asia/Shanghai -Dfile.encoding=UTF-8
# 进程字符编码：中文归档目录/附件文件名要求 JVM sun.jnu.encoding=UTF-8，LC_ALL 优先级最高
LANG=C.UTF-8
LC_ALL=C.UTF-8
# 部署版本，/api/health 会回显（upgrade.sh 会自动更新这一行）
PM_VERSION=$VERSION

PM_DB_DIR=$DATA_DIR/db
$DB_EXTRA

JWT_SECRET=$JWT_SECRET

PM_WEB_ROOT=$APP_DIR/web
PM_ARCHIVE_ROOT=$DATA_DIR/archive
PM_BACKUP_ROOT=$DATA_DIR/backup
PM_ATTACHMENT_ROOT=$DATA_DIR/attachments
PM_PREVIEW_CACHE=$DATA_DIR/cache
PM_LOG_FILE=$LOG_DIR/pm-server.log
PM_SOFFICE=soffice
EOF
    chmod 600 "$ENV_FILE"
    chown "$RUN_USER:$RUN_GROUP" "$ENV_FILE" 2>/dev/null || true
  fi
  ok "已生成 $ENV_FILE（含随机 JWT_SECRET）"
fi

# ---------------------------------------------------------------------
# 8. 数据库
# ---------------------------------------------------------------------
step "7/9 数据库（$DB_MODE）"

case "$DB_MODE" in
  h2)
    ok "使用内置 H2 文件库：$DATA_DIR/db/pmdb.mv.db"
    say "         首次启动自动建表，无需手工导入 SQL"
    say "         备份 = 停服务后拷走 $DATA_DIR 整个目录"
    ;;
  mariadb)
    if [ "$DRY_RUN" = "no" ]; then
      systemctl enable mariadb >/dev/null 2>&1 || true
      systemctl start mariadb || die "MariaDB 启动失败，看 journalctl -u mariadb -e"
      for i in $(seq 1 30); do
        mariadb-admin ping >/dev/null 2>&1 && break
        sleep 1
      done
      mariadb-admin ping >/dev/null 2>&1 || die "MariaDB 30 秒内未就绪"
      ok "MariaDB 已启动：$(mariadb --version | head -1)"
    fi
    # 幂等：库和用户用 IF NOT EXISTS，表用 CREATE TABLE IF NOT EXISTS
    SQL_FILE="$APP_DIR/sql/01-schema-mariadb.sql"
    [ -f "$SQL_FILE" ] || SQL_FILE="$BUNDLE_DIR/sql/01-schema-mariadb.sql"
    [ -f "$SQL_FILE" ] || die "缺少 01-schema-mariadb.sql"
    if [ "$DRY_RUN" = "yes" ]; then
      echo "    ${YEL}(dry)${RST} mariadb < $SQL_FILE"
      echo "    ${YEL}(dry)${RST} mariadb pm_portal < sql/11-inventory.sql, sql/12-task.sql"
    else
      if mariadb -N -B -e "SHOW DATABASES LIKE 'pm_portal'" | grep -q pm_portal; then
        ok "库 pm_portal 已存在，跳过导入（避免误清数据）"
      else
        mariadb < "$SQL_FILE" || die "建库失败，检查 $SQL_FILE"
        ok "已导入 $SQL_FILE（$(grep -c '^CREATE TABLE' "$SQL_FILE") 张表）"
      fi
      # 01-schema-mariadb.sql 只到维保报告模块为止；仓库管理（11）、工程任务（12）、
      # 供应商管理（13）、文件存储（08）等后加模块都在增量脚本里，必须补跑，
      # 否则新模块启动后查表即报「table doesn't exist」。
      # 跑哪些由 sql/migrations.conf 决定 —— 与 upgrade.sh 共用同一份清单，
      # 以前两边各写一遍，结果装库漏了 08 的 mnt_report_photo、升级漏了 11/12/13。
      # 清单内脚本全部幂等，库已存在时跑也安全。
      SQL_SRC_DIR="$APP_DIR/sql"
      [ -d "$SQL_SRC_DIR" ] || SQL_SRC_DIR="$BUNDLE_DIR/sql"
      MIG_LIST="$SQL_SRC_DIR/migrations.conf"
      if [ -f "$MIG_LIST" ]; then
        while IFS= read -r _m <&3; do
          _m="${_m%%#*}"
          _m="$(printf '%s' "$_m" | tr -d ' \t\r')"
          [ -n "$_m" ] || continue
          if [ ! -f "$SQL_SRC_DIR/$_m" ]; then
            warn "migrations.conf 里登记了 $_m，但包内没有这个文件（打包是否漏拷）"
            continue
          fi
          mariadb pm_portal < "$SQL_SRC_DIR/$_m" || die "增量脚本执行失败：$_m"
          ok "已补跑增量 $_m"
        done 3< "$MIG_LIST"
      else
        warn "包内缺 sql/migrations.conf，按编号兜底补跑 11 起的模块增量脚本"
        shopt -s nullglob
        for f in "$SQL_SRC_DIR"/1[1-9]-*.sql; do
          mariadb pm_portal < "$f" || die "增量脚本执行失败：$(basename "$f")"
          ok "已补跑增量 $(basename "$f")"
        done
        shopt -u nullglob
      fi
      # 装完对账：各模块表前缀必须都在，缺一个就说明增量链断了（这个检查是被漏表坑出来的）
      _all="$(mariadb -N -B pm_portal -e \
        "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='pm_portal'" 2>/dev/null || echo 0)"
      ok "库 pm_portal 共 ${_all} 张表"
      for _p in inv_ tsk_ sup_; do
        _n="$(mariadb -N -B pm_portal -e \
          "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='pm_portal' AND table_name LIKE '${_p}%'" \
          2>/dev/null || echo 0)"
        if [ "${_n:-0}" -eq 0 ]; then
          warn "库内没有 ${_p}* 表 —— 增量脚本没跑全，对应模块打开会报 table doesn't exist"
        fi
      done
      PASS_IN_ENV="$(grep -E '^DB_PASSWORD=' "$ENV_FILE" | cut -d= -f2- || true)"
      if [ -n "${PASS_IN_ENV:-}" ]; then
        mariadb -e "CREATE USER IF NOT EXISTS 'pm'@'localhost' IDENTIFIED BY '$PASS_IN_ENV';
                    GRANT ALL PRIVILEGES ON pm_portal.* TO 'pm'@'localhost';
                    FLUSH PRIVILEGES;" || warn "授权失败，请手工执行 GRANT"
        ok "已创建数据库账号 pm@localhost"
      fi
    fi
    ;;
  mysql)
    warn "MySQL 8 需要外部实例：Debian 13 官方源里没有 MySQL 8（只有 MariaDB）"
    say "         请确认 $ENV_FILE 中 DB_HOST/DB_PORT/DB_NAME/DB_USER/DB_PASSWORD 正确"
    say "         并在该实例上手工导入：mysql -h<host> -u<user> -p < $APP_DIR/sql/01-schema-mysql.sql"
    say "         ⚠️ 01-schema-mysql.sql 不含仓库表（inv_）和部分增量表，必须再按清单补跑："
    say "            cd $APP_DIR/sql && for f in \$(grep -vE '^[[:space:]]*(#|\$)' migrations.conf); do"
    say "              mysql -h<host> -u<user> -p pm_portal < \$f; done"
    say "         导入完再执行：sudo systemctl restart pm-server"
    ;;
esac

# ---------------------------------------------------------------------
# 9. systemd
# ---------------------------------------------------------------------
step "8/9 systemd 服务"

if [ -z "$PREFIX" ] && [ ! -d /run/systemd/system ]; then
  warn "无 systemd，跳过服务注册；用前台脚本启动："
  say "         sudo -u $RUN_USER $APP_DIR/deploy/debian/run.sh"
else
  UNIT_SRC="$BUNDLE_DIR/deploy/debian/pm-server.service"
  [ -f "$UNIT_SRC" ] || UNIT_SRC="$APP_DIR/deploy/debian/pm-server.service"
  [ -f "$UNIT_SRC" ] || die "缺少 systemd 单元文件 pm-server.service"
  if [ "$DRY_RUN" = "yes" ]; then
    echo "    ${YEL}(dry)${RST} 安装 $UNIT_SRC → $UNIT_DIR/pm-server.service"
  else
    mkdir -p "$UNIT_DIR"
    # 单元模板按默认 /opt/ifm 布局写；这里按实际目录改写，支持自定义路径与 PREFIX 演练
    # 先换成占位符再回填，避免 PREFIX 路径本身含 /opt/ifm 时被二次替换
    sed -e "s#^ExecStart=/usr/bin/java#ExecStart=$JAVA_BIN#" \
        -e "s#/opt/ifm/conf#@ETC@#g" \
        -e "s#/opt/ifm/data#@DATA@#g" \
        -e "s#/opt/ifm/logs#@LOGS@#g" \
        -e "s#/opt/ifm#@APP@#g" \
        -e "s#@ETC@#${ETC_DIR}#g" \
        -e "s#@DATA@#${DATA_DIR}#g" \
        -e "s#@LOGS@#${LOG_DIR}#g" \
        -e "s#@APP@#${APP_DIR}#g" "$UNIT_SRC" \
      > "$UNIT_DIR/pm-server.service"
    chmod 644 "$UNIT_DIR/pm-server.service"
    # PREFIX 演练时依样画葫芦，但不真的碰系统
    if [ -z "$PREFIX" ]; then
      systemctl daemon-reload
      systemctl enable pm-server >/dev/null 2>&1 || true
    fi
  fi
  ok "已安装 $UNIT_DIR/pm-server.service（Java：$JAVA_BIN）"
fi

# ---------------------------------------------------------------------
# 10. nginx（可选）
# ---------------------------------------------------------------------
step "9/9 nginx（${WITH_NGINX}）"

if [ "$WITH_NGINX" = "yes" ]; then
  NGX_SRC="$BUNDLE_DIR/deploy/debian/nginx-pm.conf.example"
  if [ -d "$NGINX_AVAIL" ] || [ -n "$PREFIX" ]; then
    if [ "$DRY_RUN" = "yes" ]; then
      echo "    ${YEL}(dry)${RST} 安装 nginx 站点 → $NGINX_AVAIL/ifm.conf"
    else
      mkdir -p "$NGINX_AVAIL" "$NGINX_ENABLED"
      sed -e "s#server 127.0.0.1:8080;#server 127.0.0.1:$APP_PORT;#" \
          -e "s#server_name pm.example.com;#server_name $SERVER_NAME;#" \
          "$NGX_SRC" > "$NGINX_AVAIL/ifm.conf"
      ln -sf "$NGINX_AVAIL/ifm.conf" "$NGINX_ENABLED/ifm.conf"
      if [ -z "$PREFIX" ]; then
        rm -f "$NGINX_ENABLED/default"
        if nginx -t >/dev/null 2>&1; then
          systemctl enable nginx >/dev/null 2>&1 || true
          systemctl reload nginx 2>/dev/null || systemctl restart nginx
          ok "nginx 站点已启用（server_name=$SERVER_NAME → 127.0.0.1:$APP_PORT）"
        else
          warn "nginx -t 未通过，先不要 reload；执行 nginx -t 看具体报错"
        fi
      else
        ok "已生成 $NGINX_AVAIL/ifm.conf（PREFIX 模式不 reload）"
      fi
    fi
  else
    warn "未找到 $NGINX_AVAIL，nginx 可能未安装，跳过"
  fi
else
  warn "未启用 nginx。程序自身已托管页面，直接访问 http://<服务器IP>:$APP_PORT 即可"
fi

# ---------------------------------------------------------------------
# 11. 启动与自检
# ---------------------------------------------------------------------
step "启动服务"

if [ -n "$PREFIX" ] || [ "$DRY_RUN" = "yes" ]; then
  warn "PREFIX / dry-run 模式不启动服务"
  say "         正式环境用 systemd 启动： sudo systemctl start pm-server"
  say "         手工前台启动（排障用）：  sudo -u $RUN_USER $APP_DIR/deploy/debian/run.sh"
  say "         PREFIX 演练时可用：      PM_ENV_FILE=$ENV_FILE APP_DIR=$APP_DIR bash $APP_DIR/deploy/debian/run.sh"
else
  systemctl restart pm-server || die "服务启动失败，看 journalctl -u pm-server -n 80 --no-pager"
  say "  等待应用就绪（最多 90 秒）..."
  READY="no"
  for i in $(seq 1 45); do
    if curl -fsS --max-time 2 "http://127.0.0.1:$APP_PORT/api/health" >/dev/null 2>&1; then
      READY="yes"
      break
    fi
    sleep 2
    [ $((i % 5)) -eq 0 ] && say "    已等 $((i * 2)) 秒..."
  done
  if [ "$READY" = "yes" ]; then
    HEALTH="$(curl -fsS "http://127.0.0.1:$APP_PORT/api/health")"
    ok "服务就绪：$HEALTH"
    # 顺带确认页面资源也在
    HOMECODE="$(curl -s -o /dev/null -w '%{http_code}' "http://127.0.0.1:$APP_PORT/")"
    [ "$HOMECODE" = "200" ] && ok "首页 / 返回 200" || warn "首页 / 返回 $HOMECODE"
  else
    warn "90 秒内 /api/health 未就绪，服务可能还在建表或启动失败"
    say "         排障：sudo journalctl -u pm-server -n 80 --no-pager"
    say "               sudo tail -50 $LOG_DIR/pm-server.log"
    say "               sudo tail -50 $LOG_DIR/stderr.log"
    exit 1
  fi
fi

# ---------------------------------------------------------------------
# 12. 汇总
# ---------------------------------------------------------------------
IP_ADDR="$(hostname -I 2>/dev/null | awk '{print $1}')"
[ -n "$IP_ADDR" ] || IP_ADDR="<服务器IP>"

echo
echo "${GRN}============================================================${RST}"
echo "${GRN} 安装完成 · IFM 综合设施管理 $VERSION${RST}"
echo "${GRN}============================================================${RST}"
cat <<EOF
  访问地址    : http://$IP_ADDR:$APP_PORT/   （启用 nginx 则 http://$SERVER_NAME/）
  健康检查    : http://$IP_ADDR:$APP_PORT/api/health
  默认账号    : admin（初始口令见《README-安装说明》第七章「首次使用配置」）
  管理密码    : 高危操作二次校验用，同上文档说明

  程序目录    : $APP_DIR   （jar / web / sql / deploy）
  配置        : $ENV_FILE
  数据目录    : $DATA_DIR   （db / archive / backup / attachments / cache）
  日志        : $LOG_DIR   （pm-server.log / stdout.log / stderr.log）
  备份目录    : $BAK_DIR   （部署备份与升级快照）

  数据库      : $DB_MODE$([ "$DB_MODE" = "h2" ] && echo "（文件库，无需维护）")
  服务管理    : sudo systemctl {status|restart|stop} pm-server
EOF

if [ "$DB_MODE" = "mariadb" ]; then
  echo "  MariaDB 账号 : pm（口令见 $ENV_FILE 的 DB_PASSWORD 项）"
fi

cat <<EOF

  下一步：
    1. 浏览器打开上面的访问地址，用默认管理员账号登录（口令见交付文档）
    2. 进「系统管理 → 用户管理」改掉默认密码，删除或停用不需要的演示账号
    3. 在「系统设置」里核对单位名称、岗位与人员
    4. 配置每日备份（见 README-安装说明.md 第 8 章）
EOF
echo
