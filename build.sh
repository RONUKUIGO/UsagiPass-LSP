#!/usr/bin/env sh
# sh build.sh [assembleDebug | assembleRelease | :app:testDebugUnitTest :app:lintDebug]
set -eu
cd "$(dirname "$0")/lsp"
if [ "$#" -eq 0 ]; then
    set -- assembleDebug
fi
# 共享存储不保留可执行位，直接通过 sh 调用仓库锁定的 Wrapper。
exec sh ./gradlew "$@"
