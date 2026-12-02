#!/usr/bin/env bash
# 停止本地开发进程
set -uo pipefail
if [ -f /tmp/pm-server.pid ]; then
  kill "$(cat /tmp/pm-server.pid)" 2>/dev/null && echo "已停止后端"
  rm -f /tmp/pm-server.pid
else
  pkill -f "pm-server.jar" 2>/dev/null && echo "已停止后端（pkill）"
fi
pkill -f "vite" 2>/dev/null && echo "已停止前端 dev server" || true
