#!/bin/bash
# DK moa APK 빌드 (Gradle 없이 aapt2 / javac / d8 / zipalign / apksigner 직접 사용)
set -e
cd "$(dirname "$0")"

export JAVA_HOME=${JAVA_HOME:-/workspace/build-env/amazon-corretto-17.0.21.1.2-linux-x64}
export PATH="$JAVA_HOME/bin:$PATH"
SDK=${ANDROID_HOME:-/workspace/build-env/sdk}
BT="$SDK/build-tools/34.0.0"
ANDROID_JAR="$SDK/platforms/android-34/android.jar"
OUT=build
APK="DK-Moa-v1.0.0.apk"

rm -rf "$OUT"
mkdir -p "$OUT/res" "$OUT/gen" "$OUT/classes" "$OUT/dex" "$OUT/apk"

echo "[1/8] 리소스 컴파일"
"$BT/aapt2" compile --dir res -o "$OUT/res/res.zip"

echo "[2/8] 리소스 링크"
"$BT/aapt2" link \
  -o "$OUT/apk/base.apk" \
  -I "$ANDROID_JAR" \
  --manifest AndroidManifest.xml \
  --java "$OUT/gen" \
  --min-sdk-version 28 \
  --target-sdk-version 34 \
  --version-code 1 \
  --version-name 1.0.0 \
  "$OUT/res/res.zip"

echo "[3/8] javac"
find src "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
javac -source 1.8 -target 1.8 -nowarn -encoding UTF-8 \
  -bootclasspath "$ANDROID_JAR" -classpath "$ANDROID_JAR" \
  -d "$OUT/classes" @"$OUT/sources.txt"

echo "[4/8] d8 (dex)"
find "$OUT/classes" -name '*.class' > "$OUT/classes.txt"
"$BT/d8" --release --min-api 28 --lib "$ANDROID_JAR" \
  --output "$OUT/dex" @"$OUT/classes.txt"

echo "[5/8] 패키징 (resources.arsc / classes.dex 비압축)"
python3 tools/pack_apk.py "$OUT/apk/base.apk" "$OUT/dex/classes.dex" "$OUT/apk/unaligned.apk"

echo "[6/8] zipalign (-p -f 4)"
"$BT/zipalign" -p -f 4 "$OUT/apk/unaligned.apk" "$OUT/apk/aligned.apk"

echo "[7/8] apksigner 서명"
# 서명 키는 저장소 밖에 둔다. 비밀번호는 환경변수(KS_PASS) 또는 저장소 밖 *.pass 파일을 사용한다.
KS=${KS:-$HOME/.dk-moa-signing/dkmoa.jks}
KS_ALIAS=${KS_ALIAS:-dkmoa}
KS_PASS_FILE="${KS%.jks}.pass"
if [ -f signing.env ]; then . ./signing.env; fi
if [ -z "$KS_PASS" ] && [ -f "$KS_PASS_FILE" ]; then KS_PASS=$(cat "$KS_PASS_FILE"); fi
if [ ! -f "$KS" ]; then
  mkdir -p "$(dirname "$KS")"
  if [ -z "$KS_PASS" ]; then
    KS_PASS=$(head -c 18 /dev/urandom | base64 | tr -d '/+=' )
    (umask 077; printf '%s' "$KS_PASS" > "$KS_PASS_FILE")
  fi
  keytool -genkeypair -keystore "$KS" -alias "$KS_ALIAS" -keyalg RSA -keysize 2048 \
    -validity 10950 -storepass "$KS_PASS" -keypass "$KS_PASS" \
    -dname "CN=DK moa, OU=DK, O=DK, C=KR" >/dev/null 2>&1
  echo "   새 서명키 생성: $KS (저장소 밖)"
fi
if [ -z "$KS_PASS" ]; then
  echo "KS_PASS 를 환경변수로 설정하거나 ${KS%.jks}.pass 파일을 준비하세요" >&2
  exit 1
fi
"$BT/apksigner" sign \
  --ks "$KS" --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
  --ks-key-alias "$KS_ALIAS" \
  --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
  --min-sdk-version 21 \
  --out "$OUT/$APK" "$OUT/apk/aligned.apk"

mkdir -p /workspace/downloads
cp "$OUT/$APK" "/workspace/downloads/$APK"

echo "[8/8] 완료"
ls -lh "/workspace/downloads/$APK"
