#!/usr/bin/env python3
"""DK moa 런처 아이콘(레거시 PNG mdpi~xxxhdpi, 원형)과 1024px 미리보기 생성.
디자인: 딥 차콜(#14171A) 배경 + 화이트(#F5F7FA) 단색 선 — 겹쳐진 피드 카드 + 북마크."""
import os
from PIL import Image, ImageDraw, ImageFilter

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "res")
DOWNLOADS = "/workspace/downloads"

BG = (20, 23, 26, 255)       # #14171A
FG = (245, 247, 250, 255)    # #F5F7FA

SS = 4  # supersampling


def rr(draw, box, radius, fill=None, outline=None, width=1):
    draw.rounded_rectangle(box, radius=radius, fill=fill, outline=outline, width=width)


def render_icon(px, round_mask=False):
    """108x108 좌표계 → px 크기 아이콘 렌더."""
    big = px * SS
    s = big / 108.0
    img = Image.new("RGBA", (big, big), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)

    # 배경 (적응형 아이콘처럼 가장자리 둥근 사각형)
    if round_mask:
        rr(d, [0, 0, big - 1, big - 1], radius=big // 2, fill=BG)
    else:
        rr(d, [0, 0, big - 1, big - 1], radius=int(big * 0.225), fill=BG)

    def B(x0, y0, x1, y1):
        return [x0 * s, y0 * s, x1 * s, y1 * s]

    def w(v):
        return max(1, int(round(v * s)))

    # 뒤 카드
    rr(d, B(42, 31, 76, 64), radius=5 * s, outline=FG, width=w(3.0))
    # 가운데 카드 (배경색으로 뒤 카드 가림)
    rr(d, B(37, 37, 72, 70), radius=5 * s, fill=BG, outline=FG, width=w(3.0))
    # 앞 카드
    rr(d, B(31, 43, 68, 76), radius=6 * s, fill=BG, outline=FG, width=w(3.2))

    # 앞 카드 안 라인 2줄
    for (x0, y0, x1, y1) in ((38, 55, 52, 55), (38, 61, 48, 61)):
        d.line([(x0 * s, y0 * s), (x1 * s, y1 * s)], fill=FG, width=w(2.6))
        r = w(2.6) / 2.0
        d.ellipse([x0 * s - r, y0 * s - r, x0 * s + r, y0 * s + r], fill=FG)
        d.ellipse([x1 * s - r, y1 * s - r, x1 * s + r, y1 * s + r], fill=FG)

    # 북마크
    pts = [(56, 52), (64, 52), (64, 67), (60, 64), (56, 67), (56, 52)]
    pts = [(x * s, y * s) for x, y in pts]
    lw = w(2.6)
    d.line(pts, fill=FG, width=lw, joint="curve")
    r = lw / 2.0
    for (x, y) in (pts[0], pts[-1]):
        d.ellipse([x - r, y - r, x + r, y + r], fill=FG)
    # 꼭짓점 보정
    for (x, y) in pts[1:-1]:
        d.ellipse([x - r, y - r, x + r, y + r], fill=FG)

    img = img.resize((px, px), Image.LANCZOS)
    if round_mask:
        mask = Image.new("L", (big, big), 0)
        md = ImageDraw.Draw(mask)
        md.ellipse([0, 0, big - 1, big - 1], fill=255)
        mask = mask.resize((px, px), Image.LANCZOS)
        img.putalpha(mask)
    return img


def save_legacy():
    sizes = {
        "mdpi": 48,
        "hdpi": 72,
        "xhdpi": 96,
        "xxhdpi": 144,
        "xxxhdpi": 192,
    }
    for q, px in sizes.items():
        d = os.path.join(RES, "mipmap-" + q)
        os.makedirs(d, exist_ok=True)
        render_icon(px, False).save(os.path.join(d, "ic_launcher.png"))
        render_icon(px, True).save(os.path.join(d, "ic_launcher_round.png"))
        print("legacy", q, px)


def save_preview():
    os.makedirs(DOWNLOADS, exist_ok=True)
    size = 1024
    bg = (238, 241, 246, 255)
    canvas = Image.new("RGBA", (size, size), bg)
    icon_px = 720
    icon = render_icon(icon_px, False)

    # 부드러운 그림자
    shadow = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    sm = Image.new("L", (size, size), 0)
    sd = ImageDraw.Draw(sm)
    sx = (size - icon_px) // 2
    sy = (size - icon_px) // 2 + 26
    sd.rounded_rectangle([sx, sy, sx + icon_px, sy + icon_px], radius=int(icon_px * 0.225), fill=120)
    sm = sm.filter(ImageFilter.GaussianBlur(34))
    shadow.putalpha(sm)
    canvas = Image.alpha_composite(canvas, shadow)

    pos = ((size - icon_px) // 2, (size - icon_px) // 2 - 10)
    canvas.alpha_composite(icon, pos)
    out = os.path.join(DOWNLOADS, "dk-moa-icon.png")
    canvas.convert("RGB").save(out)
    print("preview ->", out)


if __name__ == "__main__":
    save_legacy()
    save_preview()
