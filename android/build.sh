#!/usr/bin/env bash
# Gera ../LumiLauncher.apk. O Gradle baixa sozinho o GeckoView (motor do Firefox, usado pelo navegador) e o que faltar do SDK.
set -euo pipefail
cd "$(dirname "$0")"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"

# o launcher (páginas, fontes, vídeos da introdução) vai dentro do APK como assets
rm -rf assets-gen && mkdir -p assets-gen
cp ../launcher.html assets-gen/index.html && cp ../call.html ../browser.html ../i18n.js assets-gen/
cp -r ../fonts ../onboarding assets-gen/

./gradlew -q assembleRelease
cp build/outputs/apk/release/app-release.apk ../LumiLauncher.apk 2>/dev/null || cp build/outputs/apk/release/*-release.apk ../LumiLauncher.apk
echo "ok: $(cd .. && pwd)/LumiLauncher.apk ($(du -h ../LumiLauncher.apk | cut -f1))"
