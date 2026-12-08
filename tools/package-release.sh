#!/usr/bin/env bash
# =====================================================================
# package-release.sh   打交付包
# =====================================================================
# 用法：
#   ./tools/package-release.sh                 # 版本号自动 +0.0.1，全量构建并打包
#   ./tools/package-release.sh --version 1.2.0 # 指定版本（不改根 VERSION 的递增规则）
#   ./tools/package-release.sh --no-bump       # 用当前 VERSION 重打一次（修包用）
#   ./tools/package-release.sh --skip-build    # 复用已有 jar / dist，只重新组装
#   ./tools/package-release.sh --no-tar        # 只组装目录，不压 tar.gz
#
# 产物：
#   release/pm-portal-<版本>/                 安装包目录（可直接 scp 到目标机）
#   release/pm-portal-<版本>.tar.gz           压缩包
#   release/pm-portal-<版本>.tar.gz.sha256    校验和
#
# 约定：**每打一次包，补丁号 +0.0.1**。版本号的唯一来源是仓库根的 VERSION 文件，
#       打包成功后会把新版本写回该文件（并同步 install.sh 的兜底默认值），
#       这样 git 里能直接看到「当前发布到第几版」。
# =====================================================================
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
VERSION_FILE="$REPO_ROOT/VERSION"
RELEASE_ROOT="$REPO_ROOT/release"

JAVA_HOME="${JAVA_HOME:-$HOME/.toolchain/jdk-17.0.21.1+2}"
MVN_BIN="${MVN_BIN:-$HOME/.local/toolchain/maven/bin/mvn}"

BUMP=yes
BUILD=yes
TAR=yes
NEW_VERSION=""

while [ $# -gt 0 ]; do
  case "$1" in
    --version) NEW_VERSION="${2:-}"; [ -n "$NEW_VERSION" ] || { echo "--version 需要版本号" >&2; exit 2; }; shift 2 ;;
    --no-bump) BUMP=no; shift ;;
    --skip-build) BUILD=no; shift ;;
    --no-tar) TAR=no; shift ;;
    -h|--help) sed -n '2,24p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) echo "未知参数：$1" >&2; exit 2 ;;
  esac
done

# --------------------------------------------------------------------- 版本
[ -f "$VERSION_FILE" ] || { echo "缺少 $VERSION_FILE" >&2; exit 1; }
CUR_VERSION="$(tr -d ' \r\n' < "$VERSION_FILE")"
[[ "$CUR_VERSION" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || { echo "VERSION 不是 x.y.z：$CUR_VERSION" >&2; exit 1; }

if [ -n "$NEW_VERSION" ]; then
  [[ "$NEW_VERSION" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || { echo "--version 要是 x.y.z" >&2; exit 1; }
elif [ "$BUMP" = "yes" ]; then
  IFS=. read -r MA MI PA <<< "$CUR_VERSION"
  NEW_VERSION="$MA.$MI.$((PA + 1))"
else
  NEW_VERSION="$CUR_VERSION"
fi

PKG_NAME="pm-portal-$NEW_VERSION"
PKG_DIR="$RELEASE_ROOT/$PKG_NAME"

echo "==============================================="
echo " 打包 IFM 综合设施管理"
echo " 当前版本：$CUR_VERSION"
echo " 本次版本：$NEW_VERSION"
echo " 输出目录：$PKG_DIR"
echo "==============================================="

# --------------------------------------------------------------------- 迁移脚本自检
# 新增 sql/NN-*.sql 时最容易漏的两处：upgrade.sh 的 MIGRATIONS、install.sh 的补跑列表。
# 漏了不会报错，只会让升级后的库少几张表，模块一用就 500 —— 1.2.0 漏过 11/12，
# 供应商模块又漏过 13。这里在打包前统一卡一遍，宁可打不出包，也不发个缺表的包。
echo
echo "==> [0/4] 迁移脚本自检"

# 增量脚本清单只有一份：sql/migrations.conf，upgrade.sh 和 install.sh 都读它。
# 这个自检做双向核对：
#   ① 清单里写的文件名必须真实存在（防改名后漏更新）
#   ② sql/ 下该登记的脚本必须出现在清单里（防新增模块忘了登记 → 升级/装库少表）
# 这一条是拿血换的：1.2.0 漏 11/12、供应商模块漏 13、08 只进了升级链路没进装库链路。
MIG_CONF="$REPO_ROOT/sql/migrations.conf"
missing=0

if [ ! -f "$MIG_CONF" ]; then
  echo "  [!!] 缺少 sql/migrations.conf —— 两个部署脚本都靠它，必须有" >&2
  exit 1
fi

# 不在清单里、也不需要进清单的脚本，附理由
exempt_reason() {
  case "$1" in
    01) echo "建库脚本本体，install.sh 直接导入" ;;
    03|04|05) echo "1.0.x→1.1 一次性补丁，表结构已并入 01-schema" ;;
    06) echo "权限口径数据迁移，upgrade.sh 单独处理（H2 需手工跑）" ;;
    *) echo "" ;;
  esac
}
# 清单里是否有这一行（去掉注释与空白后精确匹配）
conf_has() {
  sed 's/#.*//' "$MIG_CONF" | tr -d ' \t\r' | grep -qxF -- "$1"
}

is_exempt() { [ -n "$(exempt_reason "$1")" ]; }

# ① 清单 → 文件
while IFS= read -r _m <&3; do
  _m="${_m%%#*}"
  _m="$(printf '%s' "$_m" | tr -d ' \t\r')"
  [ -n "$_m" ] || continue
  if [ ! -f "$REPO_ROOT/sql/$_m" ]; then
    echo "  [!!] migrations.conf 登记了 $_m，但 sql/ 下没有这个文件"
    missing=1
  fi
done 3< "$MIG_CONF"

# ② 文件 → 清单
for f in "$REPO_ROOT"/sql/[0-9][0-9]-*.sql; do
  [ -e "$f" ] || continue
  base="$(basename "$f")"
  nn="$(printf '%s' "$base" | cut -c1-2)"
  if [ -n "$(exempt_reason "$nn")" ]; then
    continue
  fi
  if ! conf_has "$base"; then
    echo "  [!!] $base 没登记进 sql/migrations.conf —— 升级和全新安装都会缺表"
    missing=1
  fi
done

if [ "$missing" = "1" ]; then
  echo "  迁移脚本自检失败：先补 sql/migrations.conf 再打包" >&2
  exit 1
fi
echo "  [OK] sql/migrations.conf 与 sql/ 目录一致，共 $(grep -vcE '^\s*(#|$)' "$MIG_CONF") 个增量脚本"

# --------------------------------------------------------------------- 构建
if [ "$BUILD" = "yes" ]; then
  echo
  echo "==> [1/4] 构建后端"
  (
    cd "$REPO_ROOT/pm-server"
    JAVA_HOME="$JAVA_HOME" PATH="$JAVA_HOME/bin:$(dirname "$MVN_BIN"):$PATH" \
      "$MVN_BIN" -o -q -DskipTests package
  )
  JAR="$REPO_ROOT/pm-server/pm-boot/target/pm-server.jar"
  [ -f "$JAR" ] || { echo "后端产物不存在：$JAR" >&2; exit 1; }
  echo "    $(du -h "$JAR" | cut -f1)  $JAR"

  echo
  echo "==> [2/4] 构建前端"
  # vite 的 safe-delete 守卫会拦「一次删 50+ 文件」，先把旧 dist 挪走再 build
  if [ -d "$REPO_ROOT/pm-web/dist" ]; then
    STALE="/tmp/pm-web-dist-stale-$(date +%s)"
    mv "$REPO_ROOT/pm-web/dist" "$STALE"
    echo "    旧 dist 已挪到 $STALE"
  fi
  ( cd "$REPO_ROOT/pm-web" && npm run build >/dev/null )
  [ -f "$REPO_ROOT/pm-web/dist/index.html" ] || { echo "前端产物不完整" >&2; exit 1; }
  echo "    dist $(du -sh "$REPO_ROOT/pm-web/dist" | cut -f1)"
else
  echo
  echo "==> [1-2/4] 跳过构建，复用现有 jar / dist"
  [ -f "$REPO_ROOT/pm-server/pm-boot/target/pm-server.jar" ] || { echo "缺 jar，去掉 --skip-build" >&2; exit 1; }
  [ -f "$REPO_ROOT/pm-web/dist/index.html" ] || { echo "缺 dist，去掉 --skip-build" >&2; exit 1; }
fi

# --------------------------------------------------------------------- 组装
echo
echo "==> [3/4] 组装安装包"
if [ -d "$PKG_DIR" ]; then
  STALE="/tmp/pm-release-stale-$(date +%s)"
  mv "$PKG_DIR" "$STALE"
  echo "    同名旧包已挪到 $STALE"
fi
mkdir -p "$PKG_DIR"

cp "$REPO_ROOT/pm-server/pm-boot/target/pm-server.jar" "$PKG_DIR/pm-server.jar"
cp -r "$REPO_ROOT/pm-web/dist" "$PKG_DIR/web"
cp -r "$REPO_ROOT/sql" "$PKG_DIR/sql"
mkdir -p "$PKG_DIR/deploy"
cp -r "$REPO_ROOT/deploy/debian" "$PKG_DIR/deploy/debian"
cp -r "$REPO_ROOT/deploy/docker" "$PKG_DIR/deploy/docker"
cp "$REPO_ROOT/deploy/debian/README-安装说明.md" "$PKG_DIR/README-安装说明.md"
[ -f "$REPO_ROOT/.dockerignore" ] && cp "$REPO_ROOT/.dockerignore" "$PKG_DIR/.dockerignore"

# 版本号写进包（install.sh / upgrade.sh 都以这个文件为准）
printf '%s\n' "$NEW_VERSION" > "$PKG_DIR/VERSION"

# 包内不该有这些东西
rm -rf "$PKG_DIR"/deploy/debian/*.bak 2>/dev/null || true
find "$PKG_DIR" -name '.DS_Store' -delete 2>/dev/null || true
find "$PKG_DIR" -name '*.log' -delete 2>/dev/null || true

echo "    结构："
( cd "$PKG_DIR" && du -sh . && ls -1 )

# --------------------------------------------------------------------- 压缩
if [ "$TAR" = "yes" ]; then
  echo
  echo "==> [4/4] 压缩"
  OUT="$RELEASE_ROOT/$PKG_NAME.tar.gz"
  tar -C "$RELEASE_ROOT" -czf "$OUT" "$PKG_NAME"
  ( cd "$RELEASE_ROOT" && sha256sum "$PKG_NAME.tar.gz" > "$PKG_NAME.tar.gz.sha256" )
  echo "    $(du -h "$OUT" | cut -f1)  $OUT"
  echo "    $(cat "$OUT.sha256")"
else
  echo
  echo "==> [4/4] 跳过压缩（--no-tar）"
fi

# --------------------------------------------------------------------- 回写版本
if [ "$NEW_VERSION" != "$CUR_VERSION" ]; then
  printf '%s\n' "$NEW_VERSION" > "$VERSION_FILE"
  echo
  echo "==> 版本号已更新：$CUR_VERSION → $NEW_VERSION（$VERSION_FILE）"

  # install.sh 里的兜底默认值同步一下，避免「包内 VERSION 缺失时回落到旧版本号」
  INSTALL_SH="$REPO_ROOT/deploy/debian/install.sh"
  if [ -f "$INSTALL_SH" ] && grep -qE '^VERSION="[0-9]+\.[0-9]+\.[0-9]+"$' "$INSTALL_SH"; then
    sed -i -E "s/^VERSION=\"[0-9]+\.[0-9]+\.[0-9]+\"$/VERSION=\"$NEW_VERSION\"/" "$INSTALL_SH"
    echo "    install.sh 兜底版本已同步为 $NEW_VERSION"
  fi
  # Docker 形态的默认版本
  for f in "$REPO_ROOT/deploy/docker/pm.env.docker"; do
    [ -f "$f" ] && sed -i -E "s/^PM_VERSION=.*/PM_VERSION=$NEW_VERSION/" "$f"
  done
  for f in "$REPO_ROOT/deploy/docker/docker-compose.yml"; do
    [ -f "$f" ] && sed -i -E "s/PM_VERSION: \"[0-9.]+\"/PM_VERSION: \"$NEW_VERSION\"/" "$f"
  done
fi

echo
echo "==============================================="
echo " 完成：$PKG_NAME"
[ "$TAR" = "yes" ] && echo " 交付文件：release/$PKG_NAME.tar.gz"
echo
echo " 部署到目标机（Debian，全新安装）："
echo "   scp release/$PKG_NAME.tar.gz user@host:/tmp/"
echo "   ssh user@host 'tar -xzf /tmp/$PKG_NAME.tar.gz -C /tmp && cd /tmp/$PKG_NAME && sudo ./deploy/debian/install.sh'"
echo
echo " 升级已有部署（先备份，再传包）："
echo "   ssh user@host 'sudo /opt/pm-portal/deploy/debian/pm-deploy.sh backup'"
echo "   scp release/$PKG_NAME.tar.gz user@host:/tmp/"
# 注意：要用**包里的** upgrade.sh，不能用 /opt 上那份。
# 旧脚本的 MIGRATIONS 列表是它出厂时写死的，新版本新增的 sql/11、sql/12 它不认识，
# 跑完会漏建表；1.2.0 升级就是这么漏掉仓库/任务模块 14 张表的。
echo "   ssh user@host 'tar -xzf /tmp/$PKG_NAME.tar.gz -C /tmp && sudo /tmp/$PKG_NAME/deploy/debian/upgrade.sh /tmp/$PKG_NAME'"
echo "==============================================="
