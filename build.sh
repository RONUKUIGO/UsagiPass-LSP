#!/usr/bin/env sh
# 通用构建脚本：需要 JDK 17+ 与 Android SDK（compileSdk 37 / build-tools 37.0.0）
#   ./build.sh                 开发版（带设置页：仅日志开关）
#   ./build.sh assembleRelease 发行版（无设置界面、无桌面图标、无开关）
set -e
cd "$(dirname "$0")/lsp"
TASK=${1:-assembleDebug}
if [ -x ./gradlew ]; then
    exec ./gradlew "$TASK"
fi
exec gradle "$TASK"
