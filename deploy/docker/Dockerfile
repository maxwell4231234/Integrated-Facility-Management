# =====================================================================
# IFM 综合设施管理 (Integrated Facility Management) · 容器镜像
#
#   基础镜像用 Debian 13 (trixie) 而不是 eclipse-temurin：
#   目的是让镜像里的 JDK / LibreOffice / 中文字体版本与裸机 install.sh
#   装出来的完全一致，同一份 Word 两种部署方式转出的 PDF 不会出现差异。
#
#   构建（在发布包目录上构建，jar 与 web 已在包内）：
#     docker build -f deploy/docker/Dockerfile -t pm-portal:1.0.0 release/pm-portal-1.0.0
#   或直接用：deploy/docker/build.sh
#
#   镜像分层说明：
#     system 层（JDK + LibreOffice + 字体）≈ 700 MB，很少变，缓存住
#     app 层（jar + web）≈ 61 MB，每次发版都变
#   所以先装依赖再拷 jar，避免每次升级都重装 LibreOffice。
# =====================================================================
FROM debian:trixie-slim

LABEL org.opencontainers.image.title="IFM" \
      org.opencontainers.image.description="综合设施管理 IFM（Integrated Facility Management，Spring Boot + 内置页面托管）" \
      org.opencontainers.image.version="1.0.0" \
      org.opencontainers.image.base.name="debian:trixie-slim"

# ---------------------------------------------------------------------
# 系统依赖
# ---------------------------------------------------------------------
ENV DEBIAN_FRONTEND=noninteractive \
    LANG=C.UTF-8 \
    LC_ALL=C.UTF-8 \
    TZ=Asia/Shanghai

RUN set -eux; \
    apt-get update; \
    apt-get install -y --no-install-recommends \
        openjdk-21-jre-headless \
        curl tzdata ca-certificates tini; \
    # LibreOffice 只装转换需要的三个过滤器 + 中文字体，不拉整套桌面（省 400 MB）
    apt-get install -y --no-install-recommends \
        libreoffice-writer libreoffice-calc libreoffice-impress \
        fonts-wqy-microhei fonts-wqy-zenhei; \
    ln -snf /usr/share/zoneinfo/$TZ /etc/localtime; \
    echo $TZ > /etc/timezone; \
    apt-get clean; \
    rm -rf /var/lib/apt/lists/*

# ---------------------------------------------------------------------
# 运行用户
# 固定 uid/gid=10001：宿主机 bind mount 时属主可预期，不用每次 chown
# HOME 指向数据目录，LibreOffice 无头转换要写 ~/.config/libreoffice
# ---------------------------------------------------------------------
RUN set -eux; \
    groupadd -g 10001 pm; \
    useradd -u 10001 -g pm -d /data -s /usr/sbin/nologin -M pm; \
    mkdir -p /app /data/db /data/archive /data/backup /data/attachments /data/cache /data/logs /etc/pm-portal; \
    chown -R 10001:10001 /app /data /etc/pm-portal

# ---------------------------------------------------------------------
# 程序
# ---------------------------------------------------------------------
WORKDIR /app
COPY pm-server.jar /app/pm-server.jar
COPY web /app/web
COPY deploy/docker/pm.env.docker /etc/pm-portal/pm.env
COPY deploy/docker/entrypoint.sh /usr/local/bin/entrypoint.sh

RUN set -eux; \
    chmod +x /usr/local/bin/entrypoint.sh; \
    chmod -R a+rX /app/web; \
    chmod 600 /etc/pm-portal/pm.env; \
    chown -R 10001:10001 /app /etc/pm-portal

ENV HOME=/data \
    SPRING_PROFILE=prod-h2 \
    SERVER_PORT=8080 \
    PM_ENV_FILE=/etc/pm-portal/pm.env

VOLUME ["/data"]
EXPOSE 8080

USER 10001:10001

# 启动就绪判定：/api/health 返回 UP
HEALTHCHECK --interval=30s --timeout=5s --start-period=90s --retries=3 \
    CMD curl -fsS --max-time 4 "http://127.0.0.1:${SERVER_PORT}/api/health" || exit 1

# tini 负责转发信号、回收僵尸进程（LibreOffice 会 fork 子进程）
ENTRYPOINT ["/usr/bin/tini", "--", "/usr/local/bin/entrypoint.sh"]

# 给 JVM 留出接收 SIGTERM 后写完归档文件的时间
STOPSIGNAL SIGTERM
