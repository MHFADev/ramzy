#!/bin/bash
# Build APK Fokusi langsung di VM — tanpa Gradle, tanpa GitHub Actions.
# Pipeline: aapt2 (res+manifest) -> javac -> d8 (dex) -> zipalign -> apksigner.
set -euo pipefail
cd "$(dirname "$0")"

TOOLS="$HOME/workspace/tools/android"
export JAVA_HOME="$TOOLS/jdk"
export PATH="$JAVA_HOME/bin:$PATH"
SDK="$TOOLS/sdk"
BT="$SDK/build-tools/35.0.0"
ANDROID_JAR="$SDK/platforms/android-35/android.jar"
SHIZUKU="$TOOLS/shizuku"
OUT="build"
APP_ID="id.vyrja.fokusi"
VERSION_CODE="${VERSION_CODE:-64}"
VERSION_NAME="${VERSION_NAME:-4.19.4}"

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

echo "== ekstrak classes.jar Shizuku =="
for a in api provider shared aidl; do
  if [ -f "$SHIZUKU/$a.aar" ]; then
    mkdir -p "$OUT/shizuku-$a"
    (cd "$OUT/shizuku-$a" && python3 -c "import zipfile,sys; zipfile.ZipFile(sys.argv[1]).extractall('.')" "$SHIZUKU/$a.aar")
    echo "  $a: $(ls -la "$OUT/shizuku-$a/classes.jar" | awk '{print $5}') bytes"
  fi
done
SHIZUKU_JARS=$(ls "$OUT"/shizuku-*/classes.jar 2>/dev/null | paste -sd: -)
echo "  jars: $SHIZUKU_JARS"

echo "== aapt2 compile + link =="
"$BT/aapt2" compile --dir app/src/main/res -o "$OUT/res.zip"
"$BT/aapt2" link \
  -o "$OUT/fokusi-unsigned.apk" \
  -I "$ANDROID_JAR" \
  --manifest app/src/main/AndroidManifest.xml \
  --java "$OUT/gen" \
  --min-sdk-version 26 \
  --target-sdk-version 35 \
  --version-code "$VERSION_CODE" \
  --version-name "$VERSION_NAME" \
  "$OUT/res.zip"

echo "== aidl (UserService Shizuku) =="
"$BT/aidl" --lang=java -I app/src/main/aidl -o "$OUT/gen" \
  app/src/main/aidl/id/vyrja/fokusi/IPrivService.aidl

echo "== javac =="
find app/src/main/java "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
javac --release 11 -encoding UTF-8 \
  -cp "$ANDROID_JAR:$SHIZUKU_JARS" \
  -d "$OUT/classes" \
  @"$OUT/sources.txt"

echo "== d8 dex =="
# shellcheck disable=SC2086
"$BT/d8" --release --min-api 26 --lib "$ANDROID_JAR" \
  --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class') \
  $(echo "$SHIZUKU_JARS" | tr ':' ' ')

echo "== kemas + zipalign + sign =="
cp "$OUT/fokusi-unsigned.apk" "$OUT/fokusi-packed.apk"
(cd "$OUT/dex" && python3 -c "
import zipfile
with zipfile.ZipFile('../fokusi-packed.apk', 'a', zipfile.ZIP_DEFLATED) as z:
    z.write('classes.dex', 'classes.dex')
")
"$BT/zipalign" -f 4 "$OUT/fokusi-packed.apk" "$OUT/fokusi-aligned.apk"

# Password signing HANYA dari env, tidak pernah ditulis di repo/zip.
KEYSTORE_PASS="${KEYSTORE_PASS:?Set KEYSTORE_PASS env untuk signing}"
KEYSTORE="$HOME/workspace/tools/android/fokusi-release.keystore"
if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -keystore "$KEYSTORE" -alias fokusi \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass "$KEYSTORE_PASS" -keypass "$KEYSTORE_PASS" \
    -dname "CN=Fokusi, O=Vyrja, C=ID" >/dev/null 2>&1
  echo "  keystore rilis dibuat: $KEYSTORE"
fi
mkdir -p dist
APK="dist/Ramzy-v$VERSION_NAME.apk"
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-pass "pass:$KEYSTORE_PASS" \
  --key-pass "pass:$KEYSTORE_PASS" --out "$APK" "$OUT/fokusi-aligned.apk"

echo "== verifikasi =="
"$BT/apksigner" verify --verbose "$APK" | head -6
"$BT/aapt2" dump badging "$APK" | head -8
ls -la "$APK"
echo "BUILD_OK $APK"
