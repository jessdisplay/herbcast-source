#!/bin/bash
# Builds Herbcast. Without a key it stops at an unsigned app; see README.md for signing.
set -euo pipefail
cd "$(dirname "$0")"
J="${ANDROID_JAR:-/usr/lib/android-sdk/platforms/android-23/android.jar}"
[ -f "$J" ] || { echo "Android 23 platform not found: $J"; exit 2; }
rm -rf out; mkdir -p out/apk/gen out/apk/classes out/stub
aapt package -f -m -J out/apk/gen -M AndroidManifest.xml -S res -A assets -I "$J" -F out/apk/raw.apk
javac --release 8 -Xlint:-options -cp "$J" -d out/stub stub/android/webkit/*.java
javac -Xlint:all -Xlint:-options,-serial --release 8 -cp "$J:out/stub" -d out/apk/classes core/fish/wonder/tvremote/*.java app/fish/wonder/tvremote/*.java out/apk/gen/fish/wonder/tvremote/R.java
dalvik-exchange --dex --min-sdk-version=26 --output=out/apk/classes.dex out/apk/classes
(cd out/apk && aapt add raw.apk classes.dex >/dev/null)
zipalign -f 4 out/apk/raw.apk out/Herbcast-unsigned.apk
if [ -z "${HERBCAST_KEYSTORE:-}" ]; then echo "Built out/Herbcast-unsigned.apk (not signed)"; exit 0; fi
[ -f "$HERBCAST_KEYSTORE" ] || { echo "Key file not found: $HERBCAST_KEYSTORE"; exit 2; }
: "${HERBCAST_KEYSTORE_PASSWORD:?Set HERBCAST_KEYSTORE_PASSWORD}"; export HERBCAST_KEYSTORE_PASSWORD
apksigner sign --ks "$HERBCAST_KEYSTORE" --ks-pass env:HERBCAST_KEYSTORE_PASSWORD --out out/Herbcast.apk out/Herbcast-unsigned.apk
apksigner verify -v --min-sdk-version 26 out/Herbcast.apk | head -5
