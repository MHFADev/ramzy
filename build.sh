#!/bin/bash
# Ramzy — build APK tanpa Gradle (aapt2 -> aidl -> javac -> d8 -> zipalign).
#
# Kebutuhan: JDK 17+, Android SDK (platform android-35, build-tools 35.0.0),
# python3, curl. AAR Shizuku 13.1.5 diunduh dari Maven Central bila belum ada.
#
# Env yang dihormati:
#   ANDROID_HOME / ANDROID_SDK_ROOT   lokasi Android SDK
#   JAVA_HOME                         lokasi JDK (opsional)
#   VERSION_CODE / VERSION_NAME       default 50 / 4.15.5
#   KEYSTORE_PATH / KEYSTORE_PASS / KEY_ALIAS / KEY_PASS
#                                     bila KEYSTORE_PATH diisi, APK ditandatangani;
#                                     bila tidak, hasil APK unsigned
#                                     (mis. untuk F-Droid yang sign sendiri).
#   SHIZUKU_DIR                       folder cache AAR Shizuku (default: .deps/shizuku)
set -euo pipefail
cd "$(dirname "$0")"

VERSION_CODE="${VERSION_CODE:-50}"
VERSION_NAME="${VERSION_NAME:-4.15.5}"
SHIZUKU_VERSION="13.1.5"
OUT="build"

# --- JDK ---
if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/javac" ]; then
  export PATH="$JAVA_HOME/bin:$PATH"
elif [ -x "$HOME/workspace/tools/android/jdk/bin/javac" ]; then
  export JAVA_HOME="$HOME/workspace/tools/android/jdk"
  export PATH="$JAVA_HOME/bin:$PATH"
fi
command -v javac >/dev/null || { echo "ERROR: javac tidak ditemukan (pasang JDK 17+ / set JAVA_HOME)"; exit 1; }

# --- Android SDK ---
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK" ] || [ ! -d "$SDK" ]; then
  if [ -d "$HOME/workspace/tools/android/sdk" ]; then
    SDK="$HOME/workspace/tools/android/sdk"
  elif [ -d "$HOME/Android/Sdk" ]; then
    SDK="$HOME/Android/Sdk"
  else
    echo "ERROR: Android SDK tidak ditemukan (set ANDROID_HOME)"; exit 1
  fi
fi
BT="$SDK/build-tools/35.0.0"
ANDROID_JAR="$SDK/platforms/android-35/android.jar"
[ -x "$BT/aapt2" ] || { echo "ERROR: build-tools 35.0.0 tidak ada di $SDK"; exit 1; }
[ -f "$ANDROID_JAR" ] || { echo "ERROR: platform android-35 tidak ada di $SDK"; exit 1; }

# --- Dependensi Shizuku (Maven Central, MIT) ---
SHIZUKU_DIR="${SHIZUKU_DIR:-.deps/shizuku}"
# Fallback cache lokal bila tersedia (tidak wajib).
if [ ! -f "$SHIZUKU_DIR/api.aar" ] && [ -f "$HOME/workspace/tools/android/shizuku/api.aar" ]; then
  SHIZUKU_DIR="$HOME/workspace/tools/android/shizuku"
fi
mkdir -p "$SHIZUKU_DIR"
for a in api provider shared aidl; do
  if [ ! -f "$SHIZUKU_DIR/$a.aar" ]; then
    url="https://repo1.maven.org/maven2/dev/rikka/shizuku/$a/$SHIZUKU_VERSION/$a-$SHIZUKU_VERSION.aar"
    echo "== unduh Shizuku $a $SHIZUKU_VERSION dari Maven Central =="
    curl -fsSL "$url" -o "$SHIZUKU_DIR/$a.aar"
  fi
done

rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex"

echo "== ekstrak classes.jar Shizuku =="
SHIZUKU_DIR="$(cd "$SHIZUKU_DIR" && pwd)"
for a in api provider shared aidl; do
  mkdir -p "$OUT/shizuku-$a"
  (cd "$OUT/shizuku-$a" && python3 -c "import zipfile,sys; zipfile.ZipFile(sys.argv[1]).extractall('.')" "$SHIZUKU_DIR/$a.aar")
done
SHIZUKU_JARS=$(ls "$OUT"/shizuku-*/classes.jar | paste -sd: -)
echo "  jars: $SHIZUKU_JARS"

echo "== aapt2 compile + link =="
"$BT/aapt2" compile --dir app/src/main/res -o "$OUT/res.zip"
"$BT/aapt2" link \
  -o "$OUT/ramzy-unsigned.apk" \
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
# shellcheck disable=SC2046,SC2086
"$BT/d8" --release --min-api 26 --lib "$ANDROID_JAR" \
  --output "$OUT/dex" \
  $(find "$OUT/classes" -name '*.class') \
  $(echo "$SHIZUKU_JARS" | tr ':' ' ')

echo "== kemas + zipalign =="
cp "$OUT/ramzy-unsigned.apk" "$OUT/ramzy-packed.apk"
(cd "$OUT/dex" && python3 -c "
import zipfile
with zipfile.ZipFile('../ramzy-packed.apk', 'a', zipfile.ZIP_DEFLATED) as z:
    z.write('classes.dex', 'classes.dex')
")
mkdir -p dist
if [ -n "${KEYSTORE_PATH:-}" ]; then
  "$BT/zipalign" -f 4 "$OUT/ramzy-packed.apk" "$OUT/ramzy-aligned.apk"
  APK="dist/Ramzy-v$VERSION_NAME.apk"
  "$BT/apksigner" sign --ks "$KEYSTORE_PATH" \
    --ks-pass "pass:${KEYSTORE_PASS:-}" \
    --ks-key-alias "${KEY_ALIAS:-}" \
    --key-pass "pass:${KEY_PASS:-${KEYSTORE_PASS:-}}" \
    --out "$APK" "$OUT/ramzy-aligned.apk"
  echo "== verifikasi tanda tangan =="
  "$BT/apksigner" verify --verbose "$APK" | head -6
else
  APK="dist/Ramzy-v$VERSION_NAME-unsigned.apk"
  "$BT/zipalign" -f 4 "$OUT/ramzy-packed.apk" "$APK"
  echo "== APK unsigned (tanpa KEYSTORE_PATH) =="
fi

"$BT/aapt2" dump badging "$APK" | head -8
ls -la "$APK"
echo "BUILD_OK $APK"
