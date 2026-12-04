#!/usr/bin/env bash
# Gera ../LumiLauncher.apk sem Gradle, só com as ferramentas do Android SDK.
set -euo pipefail
cd "$(dirname "$0")"
SDK="${ANDROID_HOME:-$HOME/Android/Sdk}"
BT="$SDK/build-tools/34.0.0"
JAR="$SDK/platforms/android-34/android.jar"
KS="$HOME/.android/debug.keystore"

rm -rf build && mkdir -p build/classes build/assets
cp ../launcher.html build/assets/index.html && cp ../call.html ../i18n.js build/assets/
cp -r ../fonts ../onboarding build/assets/

"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link -o build/base.apk -I "$JAR" --manifest AndroidManifest.xml -A build/assets build/res.zip \
  --min-sdk-version 26 --target-sdk-version 34
javac -source 8 -target 8 -bootclasspath "$JAR" -Xlint:-options -d build/classes $(find src -name '*.java')
"$BT/d8" --lib "$JAR" --min-api 26 --output build $(find build/classes -name '*.class')
(cd build && zip -q base.apk classes.dex)
"$BT/zipalign" -f 4 build/base.apk build/aligned.apk

# chave de depuração padrão do Android (senha pública "android"): serve pra instalar no seu celular, não pra Play Store
[ -f "$KS" ] || keytool -genkeypair -keystore "$KS" -storepass android -keypass android -alias androiddebugkey \
  -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US" >/dev/null
"$BT/apksigner" sign --ks "$KS" --ks-pass pass:android --out ../LumiLauncher.apk build/aligned.apk
"$BT/apksigner" verify ../LumiLauncher.apk && echo "ok: $(cd .. && pwd)/LumiLauncher.apk"
