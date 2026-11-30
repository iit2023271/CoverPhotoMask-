#!/bin/sh
# CoverPhoto Mask framework-only build (adapted from the proven AlarmBoss build).
# No Gradle. aapt2 + javac + d8 + zipalign + apksigner (v2 only).
# Signing: needs COVERPHOTO_STORE_PASSWORD / COVERPHOTO_KEY_PASSWORD in the
# environment (or a KEYSTORE_NOTE.txt next to this script with
# COVERPHOTO_STORE_PASSWORD= / COVERPHOTO_KEY_PASSWORD= / COVERPHOTO_KEY_ALIAS=).
# Without them it still produces an unsigned, zipaligned APK for inspection.
set -e
export PATH="$HOME/jdk17/bin:$PATH"
export JAVA_HOME="$HOME/jdk17"
cd "$(dirname "$0")"
SDK="$HOME/android-sdk"
BT="$SDK/build-tools/34.0.0"
PLAT="$SDK/platforms/android-34/android.jar"
JAVAC="$HOME/jdk17/bin/javac"
AAPT2="$BT/aapt2"
D8="$BT/d8"
ZIPALIGN="$BT/zipalign"
APKSIGNER="$BT/apksigner"
KS="${COVERPHOTO_KEYSTORE:-$HOME/workspace/android-app/cover-photo-mask-v2.3.keystore}"
MANIFEST="app/src/main/AndroidManifest.xml"
RES="app/src/main/res"

if [ -f KEYSTORE_NOTE.txt ]; then
    # shellcheck disable=SC1091
    set -a; . ./KEYSTORE_NOTE.txt; set +a
fi
KS_PASS="${COVERPHOTO_STORE_PASSWORD:-}"
KEY_PASS="${COVERPHOTO_KEY_PASSWORD:-}"
KEY_ALIAS="${COVERPHOTO_KEY_ALIAS:-coverphoto}"

rm -rf build/compiled.zip build/gen build/obj build/dex build/unsigned.apk build/aligned.apk build/CoverPhotoMask-v2.8.apk
mkdir -p build/gen build/obj build/dex

"$AAPT2" compile --dir "$RES" -o build/compiled.zip
"$AAPT2" link -o build/unsigned.apk --manifest "$MANIFEST" -I "$PLAT" build/compiled.zip --java build/gen --auto-add-overlay

find app/src/main/java build/gen -name '*.java' > build/sources.txt
cat build/sources.txt
"$JAVAC" -encoding UTF-8 -source 8 -target 8 -cp "$PLAT" -d build/obj @build/sources.txt

"$D8" --lib "$PLAT" --min-api 26 --output build/dex $(find build/obj -name '*.class')

cd build/dex && zip -q ../unsigned.apk classes.dex && cd ../..
"$ZIPALIGN" -f 4 build/unsigned.apk build/aligned.apk

if [ -n "$KS_PASS" ] && [ -n "$KEY_PASS" ] && [ -f "$KS" ]; then
    "$APKSIGNER" sign --v1-signing-enabled false --v2-signing-enabled true --ks "$KS" --ks-key-alias "$KEY_ALIAS" --ks-pass "pass:$KS_PASS" --key-pass "pass:$KEY_PASS" --out build/CoverPhotoMask-v2.8.apk build/aligned.apk
    "$APKSIGNER" verify --verbose build/CoverPhotoMask-v2.8.apk
    "$AAPT2" dump badging build/CoverPhotoMask-v2.8.apk | head -20
    ls -lh build/CoverPhotoMask-v2.8.apk
else
    echo "NOTE: keystore passwords not set (COVERPHOTO_STORE_PASSWORD / COVERPHOTO_KEY_PASSWORD) - produced UNSIGNED aligned APK only: build/aligned.apk"
    ls -lh build/aligned.apk
fi
