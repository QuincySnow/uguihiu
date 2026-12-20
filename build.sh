#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Android/Sdk}}"
BT="$SDK/build-tools/36.0.0"
PLATFORM_JAR="$SDK/platforms/android-36/android.jar"
OUT="$ROOT/build/apk"
DIST="$ROOT/dist"
KS="$ROOT/keystore/signing.jks"
KS_PASS="${KS_PASS:-shoushisuo}"
ALIAS="shoushisuo"

for f in "$BT/aapt2" "$BT/d8" "$BT/zipalign" "$BT/apksigner" "$PLATFORM_JAR"; do
  [ -e "$f" ] || { echo "missing SDK component: $f" >&2; exit 1; }
done

rm -rf "$OUT" "$ROOT/build/gen" "$ROOT/build/classes" "$ROOT/build/dex" "$ROOT/build/app.jar"
mkdir -p "$OUT" "$ROOT/build/gen" "$ROOT/build/classes" "$ROOT/build/dex" "$DIST"

echo "[1/6] aapt2 compile"
"$BT/aapt2" compile --dir "$ROOT/app/res" -o "$OUT/res.zip"

echo "[2/6] aapt2 link"
"$BT/aapt2" link \
  -o "$OUT/base.apk" \
  -I "$PLATFORM_JAR" \
  --manifest "$ROOT/app/AndroidManifest.xml" \
  --java "$ROOT/build/gen" \
  --min-sdk-version 26 \
  --target-sdk-version 34 \
  --version-code 1 \
  --version-name 1.0 \
  --auto-add-overlay \
  "$OUT/res.zip"

echo "[3/6] javac"
find "$ROOT/app/src" "$ROOT/build/gen" -name '*.java' -print0 | sort -z | xargs -0 \
  javac -encoding UTF-8 --release 11 -Xlint:-options -cp "$PLATFORM_JAR" -d "$ROOT/build/classes"

echo "[4/6] d8"
jar cf "$ROOT/build/app.jar" -C "$ROOT/build/classes" .
"$BT/d8" --release --min-api 26 --lib "$PLATFORM_JAR" --output "$ROOT/build/dex" "$ROOT/build/app.jar"

echo "[5/6] package + align"
cp "$OUT/base.apk" "$OUT/withdex.apk"
(cd "$ROOT/build/dex" && zip -q -j "$OUT/withdex.apk" classes.dex)
"$BT/zipalign" -f -p 4 "$OUT/withdex.apk" "$OUT/aligned.apk"

echo "[6/6] sign"
if [ ! -f "$KS" ]; then
  mkdir -p "$(dirname "$KS")"
  keytool -genkeypair -keystore "$KS" -storepass "$KS_PASS" -keypass "$KS_PASS" \
    -alias "$ALIAS" -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=ShouShiSuo, O=Personal, C=CN"
fi
"$BT/apksigner" sign --ks "$KS" --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
  --ks-key-alias "$ALIAS" --out "$DIST/ShouShiSuo.apk" "$OUT/aligned.apk"
"$BT/apksigner" verify --verbose --print-certs "$DIST/ShouShiSuo.apk" > "$OUT/verify.txt"
ls -lh "$DIST/ShouShiSuo.apk"
