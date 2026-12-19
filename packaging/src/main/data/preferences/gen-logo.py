"""
Jarboot wordmark: red apple + ECG pulse. 261x96.

Apple silhouette: near-circular body with a SHALLOW top dip (the previous deep V made it
look like a heart/peach), a stem rising from the dip, and a leaf that is a pointed blade
leaning off the stem rather than a round green blob.

Run: python packaging/src/main/data/preferences/gen-logo.py
"""
import math
import os
import tempfile

from PIL import Image, ImageDraw, ImageFilter, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
W, H = 261, 96
SS = 4
SW, SH = W * SS, H * SS
K = SH / 96.0

RED_HI = (255, 110, 110)
RED = (233, 50, 66)
RED_DK = (160, 20, 44)
LEAF_HI = (110, 231, 183)
LEAF = (34, 190, 138)
STEM_HI = (126, 92, 58)
STEM_DK = (84, 56, 36)
INK_LIGHT = (30, 36, 48)
INK_DARK = (236, 240, 244)

# Apple outline on the 96x96 grid. Shallow dip at y=29 (≈6px above the lobes at y=23),
# full round body, so the silhouette reads as an apple rather than a heart.
APPLE_PTS = [
    (48, 29),
    (57, 23), (66, 21), (74, 26),
    (81, 35), (85, 48), (85, 60),
    (80, 74), (71, 85), (59, 91),
    (48, 93), (37, 91), (25, 85),
    (16, 74), (11, 60), (11, 48),
    (15, 35), (22, 26), (31, 22),
    (40, 24),
]

# Leaf: a pointed blade leaning up-right off the stem.
LEAF_PTS = [
    (53, 13), (59, 8), (68, 5), (76, 8),
    (72, 15), (63, 18), (55, 16),
]


def closed_spline(points, samples=12):
    out = []
    n = len(points)
    for i in range(n):
        p0, p1 = points[(i - 1) % n], points[i]
        p2, p3 = points[(i + 1) % n], points[(i + 2) % n]
        for s in range(samples):
            t = s / samples
            t2, t3 = t * t, t * t * t
            x = 0.5 * (2 * p1[0] + (-p0[0] + p2[0]) * t
                       + (2 * p0[0] - 5 * p1[0] + 4 * p2[0] - p3[0]) * t2
                       + (-p0[0] + 3 * p1[0] - 3 * p2[0] + p3[0]) * t3)
            y = 0.5 * (2 * p1[1] + (-p0[1] + p2[1]) * t
                       + (2 * p0[1] - 5 * p1[1] + 4 * p2[1] - p3[1]) * t2
                       + (-p0[1] + 3 * p1[1] - 3 * p2[1] + p3[1]) * t3)
            out.append((x * K, y * K))
    return out


def poly_mask(points):
    m = Image.new("L", (SH, SH), 0)
    ImageDraw.Draw(m).polygon(closed_spline(points), fill=255)
    return m


def stem_mask():
    m = Image.new("L", (SH, SH), 0)
    d = ImageDraw.Draw(m)
    d.line([(48 * K, 30 * K), (53 * K, 12 * K)], fill=255, width=int(4 * K))
    return m


def pulse_mask():
    m = Image.new("L", (SH, SH), 0)
    d = ImageDraw.Draw(m)
    pts = [(26, 68), (35, 68), (38, 62), (43, 75), (48, 59), (53, 68), (70, 68)]
    d.line([(x * K, y * K) for x, y in pts], fill=255, width=max(1, int(1.7 * K)), joint="curve")
    return m


def vgrad(top, bottom):
    img = Image.new("RGBA", (SH, SH))
    d = ImageDraw.Draw(img)
    for y in range(SH):
        t = y / max(1, SH - 1)
        c = tuple(int(top[i] + (bottom[i] - top[i]) * t) for i in range(3))
        d.line([(0, y), (SH, y)], fill=c + (255,))
    return img


def compose(dark=False):
    body = poly_mask(APPLE_PTS)
    leaf = poly_mask(LEAF_PTS)
    stem, pulse = stem_mask(), pulse_mask()
    out = Image.new("RGBA", (SH, SH), (0, 0, 0, 0))

    sh = body.filter(ImageFilter.GaussianBlur(3 * SS)).point(lambda v: int(v * 0.22))
    s = Image.new("RGBA", (SH, SH), (70, 8, 22, 255)); s.putalpha(sh)
    out.alpha_composite(s, (0, 2 * SS))

    g = vgrad(RED_HI, RED_DK); g.putalpha(body)
    out.alpha_composite(g)

    gloss = Image.new("RGBA", (SH, SH), (0, 0, 0, 0))
    ImageDraw.Draw(gloss).ellipse([20 * K, 32 * K, 40 * K, 52 * K], fill=(255, 255, 255, 90))
    gloss = gloss.filter(ImageFilter.GaussianBlur(5 * SS))
    gloss.putalpha(Image.composite(gloss.getchannel("A"), Image.new("L", (SH, SH), 0), body))
    out.alpha_composite(gloss)

    rim = Image.new("RGBA", (SH, SH), (0, 0, 0, 0))
    ImageDraw.Draw(rim).ellipse([11 * K, 21 * K, 85 * K, 93 * K], outline=(255, 185, 185, 140), width=int(1.5 * K))
    rim.putalpha(Image.composite(rim.getchannel("A"), Image.new("L", (SH, SH), 0), body))
    out.alpha_composite(rim)

    st = vgrad(STEM_HI, STEM_DK); st.putalpha(stem); out.alpha_composite(st)
    lf = vgrad(LEAF_HI, LEAF); lf.putalpha(leaf); out.alpha_composite(lf)

    p = Image.new("RGBA", (SH, SH), (255, 255, 255, 235)); p.putalpha(pulse)
    out.alpha_composite(p)

    icon = out.resize((H, H), Image.LANCZOS)
    canvas = Image.new("RGBA", (SW, SH), (0, 0, 0, 0))
    canvas.alpha_composite(icon.resize((H * SS, H * SS), Image.LANCZOS), (0, 0))
    font = None
    for fp in [r"C:\Windows\Fonts\seguisb.ttf", r"C:\Windows\Fonts\arialbd.ttf", r"C:\Windows\Fonts\msyhbd.ttc"]:
        if os.path.exists(fp):
            font = ImageFont.truetype(fp, 59 * SS); break
    if font is None:
        font = ImageFont.load_default()
    d = ImageDraw.Draw(canvas)
    bb = d.textbbox((0, 0), "Jarboot", font=font)
    tw, th = bb[2] - bb[0], bb[3] - bb[1]
    gap = 9 * SS
    avail = SW - H * SS - gap
    if tw > avail:
        font = ImageFont.truetype(font.path, max(12, int(font.size * avail / tw)))
        bb = d.textbbox((0, 0), "Jarboot", font=font)
        tw, th = bb[2] - bb[0], bb[3] - bb[1]
    d.text((H * SS + gap - bb[0], (SH - th) // 2 - bb[1]), "Jarboot", font=font,
           fill=(INK_DARK if dark else INK_LIGHT) + (255,))
    return canvas.resize((W, H), Image.LANCZOS)


def main():
    light, dark = compose(False), compose(True)
    # 用 mkdtemp 建仅本用户可访问的私有目录，而不是在公共临时目录下按固定名字建目录
    out = tempfile.mkdtemp(prefix="jarboot-logo-")
    # PREVIEW ONLY - do not overwrite the committed logo until the user approves
    light.save(os.path.join(out, "logo-v4.png"), optimize=True)
    dark.save(os.path.join(out, "logo-v4-dark.png"), optimize=True)
    sheet = Image.new("RGBA", (W * 2 + 40, 230), (240, 242, 245, 255))
    sheet.alpha_composite(light, (10, 10))
    sheet.alpha_composite(dark, (10, 122))
    apple = light.crop((0, 0, H, H))
    x = W + 20
    for s in (96, 48, 34):
        sheet.alpha_composite(apple.resize((s, s), Image.LANCZOS), (x, 60))
        x += s + 16
    sheet.convert("RGB").save(os.path.join(out, "apple-v4.png"))
    # big apple crop for detail review
    apple.resize((576, 576), Image.NEAREST).save(os.path.join(out, "apple-v4-big.png"))
    print("preview ->", os.path.join(out, "apple-v4.png"))


if __name__ == "__main__":
    main()
