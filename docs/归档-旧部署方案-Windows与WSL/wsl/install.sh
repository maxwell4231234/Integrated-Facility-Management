#!/usr/bin/env bash
# =====================================================================
# 物业工程运维管理系统 · WSL2 依赖安装（Debian / Ubuntu）
# 在 WSL 里执行：sudo ./install.sh
# 幂等，可重复执行
# =====================================================================
set -euo pipefail

APP_DIR=/opt/pm
WEB_DIR=/var/www/pm
LOG_DIR=/var/log/pm
DATA_DIR=/data
RUN_USER=pm

RED=$'\033[31m'; GRN=$'\033[32m'; YEL=$'\033[33m'; RST=$'\033[0m'
ok()   { echo "${GRN}[ OK ]${RST} $*"; }
warn() { echo "${YEL}[ !! ]${RST} $*"; }
die()  { echo "${RED}[FAIL]${RST} $*" >&2; exit 1; }
step() { echo; echo "== $* =="; }

[ "$(id -u)" -eq 0 ] || die "请用 sudo 执行"
command -v apt-get >/dev/null || die "本脚本只支持 Debian/Ubuntu 系"

# ---------------------------------------------------------------------
step "1/7 时区"
ln -sf /usr/share/zoneinfo/Asia/Shanghai /etc/localtime
echo "Asia/Shanghai" > /etc/timezone
ok "时区：$(date +'%Y-%m-%d %H:%M:%S %Z')"

# ---------------------------------------------------------------------
step "2/7 系统依赖"
export DEBIAN_FRONTEND=noninteractive
apt-get update -qq

PKGS="nginx curl unzip tzdata"

# JDK 17
if command -v java >/dev/null; then
  ok "已安装 Java：$(java -version 2>&1 | head -1)"
else
  apt-get install -y -qq openjdk-17-jdk-headless || apt-get install -y -qq default-jdk-headless
  ok "已安装 Java：$(java -version 2>&1 | head -1)"
fi

apt-get install -y -qq $PKGS
ok "已安装 nginx / curl"

# 中文字体：soffice 转 PDF 缺字体会导致预览里中文变方块
apt-get install -y -qq --no-install-recommends fonts-wqy-microhei fonts-wqy-zenhei
ok "已安装中文字体"

# LibreOffice 只装转换需要的三个过滤器，不装整套桌面
if command -v soffice >/dev/null; then
  ok "已安装 LibreOffice：$(soffice --version 2>/dev/null | head -1)"
else
  apt-get install -y -qq --no-install-recommends \
    libreoffice-writer libreoffice-calc libreoffice-impress
  command -v soffice >/dev/null || die "LibreOffice 安装失败"
  ok "已安装 LibreOffice：$(soffice --version 2>/dev/null | head -1)"
fi

# ---------------------------------------------------------------------
step "3/7 数据库检查"
if ! command -v mysql >/dev/null; then
  warn "未安装 MySQL 客户端。生产库必须是 MySQL 8.x，不能用 MariaDB。"
  warn "Debian 官方源的 default-mysql-server 实际是 MariaDB，"
  warn "本系统的建库脚本用了 MySQL 8 专有的 utf8mb4_0900_ai_ci 排序规则，MariaDB 会建表失败。"
  warn "安装方式（三选一，装完再重跑本脚本）："
  warn "  A. 官方 APT 源："
  warn "     wget https://dev.mysql.com/get/mysql-apt-config_0.8.35-1_all.deb"
  warn "     sudo dpkg -i mysql-apt-config_0.8.35-1_all.deb   # 选 MySQL 8.0 + OK"
  warn "     sudo apt-get update && sudo apt-get install -y mysql-server"
  warn "  B. 离线包：MySQL Community Server 8.0 的 deb bundle，dpkg -i 后 apt -f install"
  warn "  C. 已有 Windows 侧或另一台 MySQL 8：把 DB_HOST 指向它即可，无需在 WSL 内安装"
elif mysql --version | grep -qi mariadb; then
  die "检测到 MariaDB：$(mysql --version)。请改装 MySQL 8.x（建库脚本依赖 MySQL 8 排序规则）"
else
  ok "数据库客户端：$(mysql --version)"
fi

# ---------------------------------------------------------------------
step "4/7 运行用户与目录"
if id -u "$RUN_USER" >/dev/null 2>&1; then
  ok "用户 $RUN_USER 已存在"
else
  useradd -r -m -d /home/pm -s /bin/bash "$RUN_USER"
  ok "已创建用户 $RUN_USER"
fi

mkdir -p "$APP_DIR" "$WEB_DIR" "$LOG_DIR" \
         "$DATA_DIR"/{archive,backup,attachments,preview_cache}
chown -R "$RUN_USER:$RUN_USER" "$APP_DIR" "$WEB_DIR" "$LOG_DIR" "$DATA_DIR"
chmod 755 "$APP_DIR" "$WEB_DIR"
ok "目录就绪：$APP_DIR $WEB_DIR $LOG_DIR $DATA_DIR"

# 环境变量文件
if [ -f "$APP_DIR/pm.env" ]; then
  ok "已存在 $APP_DIR/pm.env（不覆盖）"
else
  install -m 600 -o "$RUN_USER" -g "$RUN_USER" \
    "$(dirname "$0")/pm.env.example" "$APP_DIR/pm.env"
  warn "已生成 $APP_DIR/pm.env，请先填写 DB_PASSWORD / JWT_SECRET 再启动"
fi

# ---------------------------------------------------------------------
step "5/7 nginx 站点"
install -m 644 "$(dirname "$0")/nginx-pm.conf" /etc/nginx/sites-available/pm-portal.conf
ln -sf /etc/nginx/sites-available/pm-portal.conf /etc/nginx/sites-enabled/pm-portal.conf
# 移除 Debian 默认站点，避免 default_server 冲突
rm -f /etc/nginx/sites-enabled/default
nginx -t
ok "nginx 配置校验通过"

# ---------------------------------------------------------------------
step "6/7 启动方式"
if [ -d /run/systemd/system ]; then
  install -m 644 "$(dirname "$0")/pm-server.service" /etc/systemd/system/pm-server.service
  systemctl daemon-reload
  systemctl enable nginx >/dev/null 2>&1 || true
  systemctl reload nginx
  if [ -f "$APP_DIR/pm-server.jar" ]; then
    systemctl enable pm-server >/dev/null 2>&1 || true
    systemctl restart pm-server || warn "pm-server 启动失败，看 journalctl -u pm-server -e"
    ok "已启用 systemd 服务 pm-server"
  else
    warn "尚无 $APP_DIR/pm-server.jar，跳过启用 pm-server；发布后再执行 deploy.sh"
  fi
  MODE=systemd
else
  # 没有 systemd（Win10 LTSC 上常见），用 wsl.conf 的 boot command 拉起
  install -m 755 "$(dirname "$0")/bootstrap.sh" "$APP_DIR/bootstrap.sh"
  cat > /etc/wsl.conf <<'EOF'
[boot]
command=/opt/pm/bootstrap.sh start
EOF
  warn "未检测到 systemd，已写入 /etc/wsl.conf 的 [boot] command"
  warn "需要执行 wsl --shutdown 后重新进入 WSL 才生效"
  nginx -s reload 2>/dev/null || nginx
  MODE=wsl.conf
fi

# ---------------------------------------------------------------------
step "7/7 汇总"
echo "启动方式      : $MODE"
echo "运行用户      : $RUN_USER"
echo "后端目录      : $APP_DIR"
echo "前端目录      : $WEB_DIR"
echo "数据目录      : $DATA_DIR（archive/backup/attachments/preview_cache）"
echo "环境变量      : $APP_DIR/pm.env"
echo "nginx 站点    : /etc/nginx/sites-available/pm-portal.conf"
echo
echo "下一步："
echo "  1. 编辑 $APP_DIR/pm.env 填好 DB_PASSWORD、JWT_SECRET（openssl rand -hex 32）"
echo "  2. 建库：mysql -uroot -p < sql/01-schema-mysql.sql"
echo "     并授权：CREATE USER 'pm'@'localhost' IDENTIFIED BY '<密码>';"
echo "             GRANT ALL ON pm_portal.* TO 'pm'@'localhost'; FLUSH PRIVILEGES;"
echo "  3. 发布：sudo ./deploy.sh"
echo "  4. 回到 Windows 侧执行 windows\\start-stack.ps1 设置端口转发"
