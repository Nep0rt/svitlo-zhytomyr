#!/usr/bin/env bash
set -euo pipefail

export JAVA_HOME="$HOME/.local/share/jdk-21"
export ANDROID_HOME="$HOME/Android/Sdk"
export PATH="$JAVA_HOME/bin:$PATH"

cd "$(dirname "$0")"
./gradlew testDebugUnitTest assembleRelease

echo ""
echo "Готовий підписаний release APK: app/build/outputs/apk/release/app-release.apk"
