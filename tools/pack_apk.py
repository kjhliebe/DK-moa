#!/usr/bin/env python3
"""aapt2 가 만든 base.apk 에 classes.dex 를 넣어 unaligned apk 를 만든다.

resources.arsc 는 반드시 ZIP_STORED(비압축) 로 유지해야 Android 11+ 에서
"앱이 설치되지 않음" 이 나지 않는다. classes.dex 도 비압축으로 넣는다.
(정렬은 뒤이어 zipalign -p -f 4 가 맞춘다.)
"""
import sys
import zipfile

src, dex, dst = sys.argv[1], sys.argv[2], sys.argv[3]


def store(name):
    return name in ("resources.arsc", "classes.dex")


zin = zipfile.ZipFile(src, "r")
zout = zipfile.ZipFile(dst, "w")
for item in zin.infolist():
    if item.filename == "classes.dex":
        continue
    zi = zipfile.ZipInfo(item.filename, date_time=(2026, 12, 10, 0, 0, 0))
    zi.compress_type = zipfile.ZIP_STORED if store(item.filename) else zipfile.ZIP_DEFLATED
    zi.external_attr = item.external_attr
    zi.create_system = 0
    zout.writestr(zi, zin.read(item.filename))

with open(dex, "rb") as f:
    data = f.read()
zi = zipfile.ZipInfo("classes.dex", date_time=(2026, 12, 10, 0, 0, 0))
zi.compress_type = zipfile.ZIP_STORED
zi.create_system = 0
zout.writestr(zi, data)

zout.close()
zin.close()
print("   packaged", dst)
