#!/bin/bash
# Usage: ./build.sh [keystore]   Output: build/GrandCentral.apk
# Install: adb connect <tv-ip>:5555 && adb install -r build/GrandCentral.apk
set -euo pipefail
cd "$(dirname "$0")"
export JAVA_HOME=${JAVA_HOME:-/opt/homebrew/opt/openjdk@17}
export ANDROID_HOME=${ANDROID_HOME:-/opt/homebrew/share/android-commandlinetools}
export PATH=$JAVA_HOME/bin:$PATH
KS=${1:-$HOME/.android-keystores/nyc.keystore}
# Signing password: KS_PASS if set, otherwise the macOS Keychain.
export KS_PASS=${KS_PASS:-$(security find-generic-password -a "$USER" -s android-signing-GrandCentralArrivals -w)}
BT=$ANDROID_HOME/build-tools/34.0.0; AJ=$ANDROID_HOME/platforms/android-34/android.jar
rm -rf build gen classes; mkdir -p build gen classes
"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" link -o build/base.apk --manifest AndroidManifest.xml -I "$AJ" --java gen \
  --proguard build/aapt.pro --min-sdk-version 26 --target-sdk-version 34 build/res.zip
javac -Xlint:deprecation --release 8 -cp "$AJ" -d classes $(find gen java -name '*.java')
java -cp "$BT/lib/d8.jar" com.android.tools.r8.R8 --release --lib "$AJ" --min-api 26 \
  --pg-conf build/aapt.pro --pg-map-output build/mapping.txt --output build $(find classes -name '*.class')
cp build/base.apk build/u.apk; (cd build && zip -9qj u.apk classes.dex)
"$BT/zipalign" -f -p 4 build/u.apk build/a.apk
"$BT/apksigner" sign --ks "$KS" --ks-pass env:KS_PASS --ks-key-alias "${KS_ALIAS:-gct}" \
  --v1-signing-enabled false --out build/GrandCentral.apk build/a.apk
"$BT/apksigner" verify --min-sdk-version 26 build/GrandCentral.apk
ls -l build/GrandCentral.apk
