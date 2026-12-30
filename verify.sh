#!/bin/bash
# DK moa APK 검증: 서명 / 정렬 / resources.arsc 비압축 / 매니페스트 / 공유 필터 / 아이콘
set -e
cd "$(dirname "$0")"
export JAVA_HOME=${JAVA_HOME:-/workspace/build-env/amazon-corretto-17.0.21.1.2-linux-x64}
export PATH="$JAVA_HOME/bin:$PATH"
SDK=${ANDROID_HOME:-/workspace/build-env/sdk}
BT="$SDK/build-tools/34.0.0"
APK=${1:-/workspace/downloads/DK-Moa-v1.0.1.apk}

echo "== 파일 =="
ls -lh "$APK"
sha256sum "$APK"

echo
echo "== apksigner verify =="
"$BT/apksigner" verify --min-sdk-version 21 --verbose --print-certs "$APK" | grep -E "Verifies|Verified using|Number of signers|certificate DN" | head -10

echo
echo "== zipalign -c -v 4 =="
"$BT/zipalign" -c -v 4 "$APK" | tail -2

echo
echo "== resources.arsc / classes.dex 압축·정렬 =="
python3 - "$APK" <<'PY'
import sys, zipfile, struct
p = sys.argv[1]
z = zipfile.ZipFile(p)
raw = open(p, "rb").read()
ok = True
for name in ("resources.arsc", "classes.dex", "AndroidManifest.xml"):
    if name not in z.namelist():
        print(f"  {name}: 없음(확인 불가)")
        ok = False
        continue
    i = z.getinfo(name)
    off = i.header_offset
    _, _, _, method, _, _, _, _, _, nl, el = struct.unpack("<IHHHHHIIIHH", raw[off:off + 30])
    dstart = off + 30 + nl + el
    stored = i.compress_type == zipfile.ZIP_STORED
    aligned = dstart % 4 == 0
    print(f"  {name}: {'ZIP_STORED' if stored else 'DEFLATED'} data@{dstart} {'4바이트 정렬 OK' if aligned else '정렬 안 됨'}")
    if name == "resources.arsc":
        ok = ok and stored and aligned
    if name == "classes.dex":
        ok = ok and stored and aligned
print("  => resources.arsc 비압축+4바이트 정렬:", "PASS" if ok else "FAIL")
sys.exit(0 if ok else 1)
PY

echo
echo "== 매니페스트(badging) =="
"$BT/aapt2" dump badging "$APK" | grep -E "^package:|sdkVersion|targetSdkVersion|application-label:|uses-permission|launchable-activity" | head -12

echo
echo "== 공유 시트 인텐트 필터 =="
"$BT/aapt2" dump xmltree --file AndroidManifest.xml "$APK" | grep -E "E: activity|android:exported|intent.action.(MAIN|SEND|SEND_MULTIPLE)|mimeType|usesCleartextTraffic" | sed 's/^ *//' | head -40

echo
echo "== 아이콘 리소스 =="
"$BT/aapt2" dump resources "$APK" | grep -E "resource .* (mipmap/ic_launcher|mipmap/ic_launcher_round|drawable/ic_launcher_(foreground|monochrome))" | head -8
python3 - "$APK" <<'PY'
import sys, zipfile
z = zipfile.ZipFile(sys.argv[1])
icons = sorted(n for n in z.namelist() if n.startswith("res/mipmap-"))
print("  mipmap entries:", len(icons))
for n in icons:
    print("   ", n)
PY
