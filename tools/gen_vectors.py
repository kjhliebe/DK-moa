#!/usr/bin/env python3
"""단색 선(Line) VectorDrawable 아이콘을 생성한다. (컬러 이모티콘 사용 금지)"""
import os

OUT = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "res", "drawable")
os.makedirs(OUT, exist_ok=True)

HEADER = '''<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="{size}dp"
    android:height="{size}dp"
    android:viewportWidth="{vw}"
    android:viewportHeight="{vh}">
{body}</vector>
'''

def stroke_path(d, w=1.8, color="#FF000000", fill="#00000000"):
    return ('    <path\n'
            '        android:pathData="%s"\n'
            '        android:strokeColor="%s"\n'
            '        android:strokeWidth="%s"\n'
            '        android:strokeLineCap="round"\n'
            '        android:strokeLineJoin="round"\n'
            '        android:fillColor="%s" />\n' % (d, color, w, fill))

def fill_path(d, color="#FF000000"):
    return ('    <path\n'
            '        android:pathData="%s"\n'
            '        android:fillColor="%s" />\n' % (d, color))

def write(name, body, size=24, vw=24, vh=24):
    with open(os.path.join(OUT, name + ".xml"), "w", encoding="utf-8") as f:
        f.write(HEADER.format(size=size, vw=vw, vh=vh, body=body))

# ---- 일반 단색 선 아이콘 (24x24) ----
ICONS = {
    "ic_search": "M17,11 A6,6 0 1 1 5,11 A6,6 0 1 1 17,11 Z M15.5,15.5 L20.5,20.5",
    "ic_close": "M6,6 L18,18 M18,6 L6,18",
    "ic_more": None,  # filled dots below
    "ic_layers": "M12,3 L21,8 L12,13 L3,8 Z M3,12 L12,17 L21,12 M3,16 L12,21 L21,16",
    "ic_heart": "M12,20.3 C12,20.3 3.2,14.6 3.2,8.9 C3.2,6 5.5,3.7 8.4,3.7 C10.1,3.7 11.4,4.7 12,5.9 C12.6,4.7 13.9,3.7 15.6,3.7 C18.5,3.7 20.8,6 20.8,8.9 C20.8,14.6 12,20.3 12,20.3 Z",
    "ic_bookmark": "M6.5,4 H17.5 V20 L12,16.2 L6.5,20 Z",
    "ic_edit": "M4,20 L4.9,16.1 L16.6,4.4 L19.6,7.4 L7.9,19.1 Z M14.4,6.6 L17.4,9.6",
    "ic_browser": "M14,4 H20 V10 M20,4 L11,13 M18,14 V18.5 A1.5,1.5 0 0 1 16.5,20 H5.5 A1.5,1.5 0 0 1 4,18.5 V7.5 A1.5,1.5 0 0 1 5.5,6 H10",
    "ic_copy": "M9,9 H19 V20 H9 Z M5,15 H4 V4 H15 V5",
    "ic_link": "M10,14 C11.5,15.5 13.8,15.5 15.3,14 L18.5,10.8 C20,9.3 20,6.9 18.5,5.4 C17,3.9 14.6,3.9 13.1,5.4 L11.5,7 M14,10 C12.5,8.5 10.2,8.5 8.7,10 L5.5,13.2 C4,14.7 4,17.1 5.5,18.6 C7,20.1 9.4,20.1 10.9,18.6 L12.5,17",
    "ic_delete": "M4,7 H20 M9.5,7 V4 H14.5 V7 M6.5,7 L7.5,20 H16.5 L17.5,7 M10,11 V16 M14,11 V16",
    "ic_x": "M5,5 L19,19 M19,5 L5,19",
    "ic_instagram": "M8,3.5 H16 A4.5,4.5 0 0 1 20.5,8 V16 A4.5,4.5 0 0 1 16,20.5 H8 A4.5,4.5 0 0 1 3.5,16 V8 A4.5,4.5 0 0 1 8,3.5 Z M15.5,12 A3.5,3.5 0 1 1 8.5,12 A3.5,3.5 0 1 1 15.5,12 Z",
    "ic_threads": "M16.5,12 A4.5,4.5 0 1 1 7.5,12 A4.5,4.5 0 1 1 16.5,12 Z M16.5,12 C16.5,16.8 15.2,20 18.2,20 C20.6,20 21,17 21,12 A9,9 0 1 0 12,21",
    "ic_facebook": "M15.5,4.5 H13.5 C11.7,4.5 10.5,5.7 10.5,7.5 V10.5 M8.5,10.5 H14.5 M10.5,10.5 V19.5",
    "ic_web": "M20.5,12 A8.5,8.5 0 1 1 3.5,12 A8.5,8.5 0 1 1 20.5,12 Z M3.5,12 H20.5 M12,3.5 C8.5,7.5 8.5,16.5 12,20.5 M12,3.5 C15.5,7.5 15.5,16.5 12,20.5",
    "ic_image": "M7,4.5 H17 A2.5,2.5 0 0 1 19.5,7 V17 A2.5,2.5 0 0 1 17,19.5 H7 A2.5,2.5 0 0 1 4.5,17 V7 A2.5,2.5 0 0 1 7,4.5 Z M4.5,16 L9,11.5 L12.5,15 L15.5,12 L19.5,16 M8,8.5 m-1,0 a1,1 0 1,0 2,0 a1,1 0 1,0 -2,0",
    "ic_filter": "M4,6 H6.5 M11.5,6 H20 M4,12 H12.5 M17.5,12 H20 M4,18 H5.5 M10.5,18 H20 M11.5,6 A2.5,2.5 0 1 1 6.5,6 A2.5,2.5 0 1 1 11.5,6 Z M17.5,12 A2.5,2.5 0 1 1 12.5,12 A2.5,2.5 0 1 1 17.5,12 Z M10.5,18 A2.5,2.5 0 1 1 5.5,18 A2.5,2.5 0 1 1 10.5,18 Z",
    "ic_backup": "M3.5,7 H20.5 V11 H3.5 Z M5.5,11 V19.5 A1,1 0 0 0 6.5,20.5 H17.5 A1,1 0 0 0 18.5,19.5 V11 M12,13 V18 M9.8,15.8 L12,18 L14.2,15.8",
    "ic_tag": "M20.2,13.4 L13.4,20.2 C12.8,20.8 11.9,20.8 11.3,20.2 L4,12.9 V4 H12.9 L20.2,11.3 C20.8,11.9 20.8,12.8 20.2,13.4 Z M8,8.3 m-1,0 a1,1 0 1,0 2,0 a1,1 0 1,0 -2,0",
    "ic_chevron_left": "M15,5 L8,12 L15,19",
    "ic_chevron_right": "M9,5 L16,12 L9,19",
    "ic_arrow_back": "M19,12 H5 M11,6 L5,12 L11,18",
    "ic_plus": "M12,5 V19 M5,12 H19",
    "ic_check": "M5,12.5 L10,17.5 L19.5,7.5",
    "ic_clock": "M12,3.5 A8.5,8.5 0 1 1 3.5,12 A8.5,8.5 0 1 1 12,3.5 Z M12,7 V12 L15.5,14",
    "ic_folder": "M3.5,7 A2,2 0 0 1 5.5,5 H9.5 L11.5,7.5 H18.5 A2,2 0 0 1 20.5,9.5 V17 A2,2 0 0 1 18.5,19 H5.5 A2,2 0 0 1 3.5,17 Z",
    "ic_settings": "M12,9 A3,3 0 1 1 9,12 A3,3 0 1 1 12,9 Z M12,3 V6 M12,18 V21 M3,12 H6 M18,12 H21 M5.6,5.6 L7.8,7.8 M16.2,16.2 L18.4,18.4 M18.4,5.6 L16.2,7.8 M7.8,16.2 L5.6,18.4",
    "ic_upload": "M3.5,7 H20.5 V11 H3.5 Z M5.5,11 V19.5 A1,1 0 0 0 6.5,20.5 H17.5 A1,1 0 0 0 18.5,19.5 V11 M12,18 V13 M9.8,15.2 L12,13 L14.2,15.2",
    "ic_share": "M8,12 A2.5,2.5 0 1 1 3,12 A2.5,2.5 0 1 1 8,12 Z M19,5.5 A2.5,2.5 0 1 1 14,5.5 A2.5,2.5 0 1 1 19,5.5 Z M19,18.5 A2.5,2.5 0 1 1 14,18.5 A2.5,2.5 0 1 1 19,18.5 Z M7.7,10.8 L13.8,6.4 M7.7,13.2 L13.8,17.6",
}

for name, d in ICONS.items():
    if d is None:
        body = (fill_path("M5,12 m-1.5,0 a1.5,1.5 0 1,0 3,0 a1.5,1.5 0 1,0 -3,0") +
                fill_path("M12,12 m-1.5,0 a1.5,1.5 0 1,0 3,0 a1.5,1.5 0 1,0 -3,0") +
                fill_path("M19,12 m-1.5,0 a1.5,1.5 0 1,0 3,0 a1.5,1.5 0 1,0 -3,0"))
    else:
        body = stroke_path(d)
    write(name, body)

# ---- 채워진(단일색) 변형: 좋아요/북마크 ----
write("ic_heart_filled",
      stroke_path("M12,20.3 C12,20.3 3.2,14.6 3.2,8.9 C3.2,6 5.5,3.7 8.4,3.7 C10.1,3.7 11.4,4.7 12,5.9 C12.6,4.7 13.9,3.7 15.6,3.7 C18.5,3.7 20.8,6 20.8,8.9 C20.8,14.6 12,20.3 12,20.3 Z",
                 fill="#FF000000"))
write("ic_bookmark_filled",
      stroke_path("M6.5,4 H17.5 V20 L12,16.2 L6.5,20 Z", fill="#FF000000"))

# 인스타그램 점(작은 원 채움)을 별도 path 로 추가
p = os.path.join(OUT, "ic_instagram.xml")
s = open(p, encoding="utf-8").read()
s = s.replace("</vector>", fill_path("M17.2,6.8 m-0.9,0 a0.9,0.9 0 1,0 1.8,0 a0.9,0.9 0 1,0 -1.8,0") + "</vector>")
open(p, "w", encoding="utf-8").write(s)

# ---- 앱 아이콘 (Adaptive Icon foreground / monochrome, 108x108 viewport) ----
icon_white = "#FFF5F7FA"
icon_bg = "#FF14171A"
leaf = []

# 뒤 카드
leaf.append('    <path\n'
            '        android:pathData="M47,31 H71 A5,5 0 0 1 76,36 V59 A5,5 0 0 1 71,64 H47 A5,5 0 0 1 42,59 V36 A5,5 0 0 1 47,31 Z"\n'
            '        android:strokeColor="%s"\n'
            '        android:strokeWidth="3"\n'
            '        android:strokeLineCap="round"\n'
            '        android:strokeLineJoin="round"\n'
            '        android:fillColor="#00000000" />\n' % icon_white)
# 중간 카드 (배경색으로 아래 카드 가림)
leaf.append('    <path\n'
            '        android:pathData="M42,37 H67 A5,5 0 0 1 72,42 V65 A5,5 0 0 1 67,70 H42 A5,5 0 0 1 37,65 V42 A5,5 0 0 1 42,37 Z"\n'
            '        android:strokeColor="%s"\n'
            '        android:strokeWidth="3"\n'
            '        android:strokeLineCap="round"\n'
            '        android:strokeLineJoin="round"\n'
            '        android:fillColor="%s" />\n' % (icon_white, icon_bg))
# 앞 카드
leaf.append('    <path\n'
            '        android:pathData="M37,43 H62 A6,6 0 0 1 68,49 V70 A6,6 0 0 1 62,76 H37 A6,6 0 0 1 31,70 V49 A6,6 0 0 1 37,43 Z"\n'
            '        android:strokeColor="%s"\n'
            '        android:strokeWidth="3.2"\n'
            '        android:strokeLineCap="round"\n'
            '        android:strokeLineJoin="round"\n'
            '        android:fillColor="%s" />\n' % (icon_white, icon_bg))
# 앞 카드 안 텍스트 라인 2줄
leaf.append(stroke_path("M38,55 H52", w=2.6, color=icon_white))
leaf.append(stroke_path("M38,61 H48", w=2.6, color=icon_white))
# 북마크 라인
leaf.append(stroke_path("M56,52 H64 V67 L60,64 L56,67 Z", w=2.6, color=icon_white))

with open(os.path.join(OUT, "ic_launcher_foreground.xml"), "w", encoding="utf-8") as f:
    f.write(HEADER.format(size=108, vw=108, vh=108, body="".join(leaf)))

# monochrome: 채움 없이 단색 선만 (테마 아이콘용)
mono = []
mono.append(stroke_path("M47,31 H71 A5,5 0 0 1 76,36 V59 A5,5 0 0 1 73.2,63.8", w=3, color="#FFFFFFFF"))
mono.append(stroke_path("M42,37 H67 A5,5 0 0 1 72,42 V65 A5,5 0 0 1 69,69.6", w=3, color="#FFFFFFFF"))
mono.append(stroke_path("M37,43 H62 A6,6 0 0 1 68,49 V70 A6,6 0 0 1 62,76 H37 A6,6 0 0 1 31,70 V49 A6,6 0 0 1 37,43 Z", w=3.2, color="#FFFFFFFF"))
mono.append(stroke_path("M38,55 H52", w=2.6, color="#FFFFFFFF"))
mono.append(stroke_path("M38,61 H48", w=2.6, color="#FFFFFFFF"))
mono.append(stroke_path("M56,52 H64 V67 L60,64 L56,67 Z", w=2.6, color="#FFFFFFFF"))
with open(os.path.join(OUT, "ic_launcher_monochrome.xml"), "w", encoding="utf-8") as f:
    f.write(HEADER.format(size=108, vw=108, vh=108, body="".join(mono)))

print("vectors written:", len(os.listdir(OUT)))
