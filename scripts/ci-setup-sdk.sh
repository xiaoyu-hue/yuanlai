#!/usr/bin/env bash
# CI 环境 SDK 包安装。经 bash 显式调用，不依赖脚本执行位。
set -euo pipefail

SDKMANAGER="$(command -v sdkmanager || echo "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager")"
yes | "$SDKMANAGER" --licenses >/dev/null || true
"$SDKMANAGER" "platforms;android-37.1" "build-tools;36.0.0" "platform-tools"
