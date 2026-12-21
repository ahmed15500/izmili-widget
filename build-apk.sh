#!/bin/bash
# Manual APK build (no Gradle): aapt2 + javac + d8 + zipalign + apksigner.
# Same pipeline as IzmiliDive. Pure Java, no native libs: one APK fits all
# ABIs, so the "light" arm64 build is the same file (already tiny).
set -euo pipefail
cd "$(dirname "$0")"
VERSION_CODE="${VERSION_CODE:-4}"
VERSION_NAME="${VERSION_NAME:-1.3}"
OUT="${OUT:-IzmiliWidget-v${VERSION_NAME}.apk}"
KEY_PASS="${IZMILIWIDGET_KEY_PASS:-$(cat signing/keystore.pass 2>/dev/null || echo izmili-widget-ci)}"
JAVA_HOME="${JAVA_HOME:-$HOME/workspace/tools/jdk17}"
ANDROID_HOME="${ANDROID_HOME:-$HOME/workspace/tools/android-sdk}"
BT="$ANDROID_HOME/build-tools/android-14"
AJAR="$ANDROID_HOME/platforms/android-34/android.jar"
export PATH="$JAVA_HOME/bin:$PATH"
chmod +x "$BT"/* 2>/dev/null || true
rm -rf build/apk && mkdir -p build/apk/{compiled,classes,dex,gen}
"$BT/aapt2" compile --dir app/src/main/res -o build/apk/compiled/res.zip
"$BT/aapt2" link -o build/apk/unsigned.apk -I "$AJAR" --manifest app/src/main/AndroidManifest.xml \
  --min-sdk-version 26 --target-sdk-version 34 \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" \
  --java build/apk/gen build/apk/compiled/res.zip
find app/src/main/java build/apk/gen -name '*.java' > build/apk/sources.txt
javac -encoding UTF-8 -source 17 -target 17 -cp "$AJAR" -d build/apk/classes @build/apk/sources.txt
"$BT/d8" --lib "$AJAR" --min-api 26 --output build/apk/dex $(find build/apk/classes -name '*.class')
cd build/apk && zip -q unsigned.apk -j dex/classes.dex && cd ../..
"$BT/zipalign" -f 4 build/apk/unsigned.apk build/apk/aligned.apk
if [ ! -f signing/izmiliwidget.keystore ]; then
  mkdir -p signing
  if [ ! -f signing/keystore.pass ]; then
    head -c 24 /dev/urandom | base64 | tr -d '/+=' > signing/keystore.pass
    KEY_PASS="$(cat signing/keystore.pass)"
  fi
  keytool -genkeypair -keystore signing/izmiliwidget.keystore -alias izmiliwidget \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass "$KEY_PASS" -keypass "$KEY_PASS" \
    -dname "CN=IzmiliWidget, O=Ahmed Bahrawy, C=EG" >/dev/null 2>&1
fi
"$BT/apksigner" sign --ks signing/izmiliwidget.keystore --ks-pass pass:"$KEY_PASS" \
  --key-pass pass:"$KEY_PASS" --out "$OUT" build/apk/aligned.apk
"$BT/apksigner" verify --print-certs "$OUT" | head -3
ls -lh "$OUT"
