"""
Jarboot wordmark: a RED APPLE with a thin ECG pulse. 261x96 (original logo size).

The apple is one continuous, closed outline (Catmull-Rom smoothed) so the V-shaped
notch at the top is part of the silhouette - never a transparent "hole" carved into it.
Stem rises from the notch; a small leaf leans off the stem; a thin white pulse sits in
the lower half so the fruit stays readable at the 34px header size.

Run: python packaging/src/main/data/preferences/gen-logo.py
"""
import math
import os

from PIL import Image, ImageDraw, ImageFilter, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
W, H = 261, 96
SS = 4
SW, SH = W * SS, H * SS
K = SH / 96.0

RED_HI = (255, 108, 108)
RED = (233, 48, 65)
RED_DK = (162, 20, 44)
LEAF_HI = (110, 231, 183)
LEAF = (34, 190, 138)
STEM_HI = (126, 92, 58)
STEM_DK = (84, 56, 36)
INK_LIGHT = (30, 36, 48)
INK_DARK = (236, 240, 244)

# Apple outline control points on the 96x96 grid, clockwise from the top notch.
# The V notch between the two lobes is part of the contour itself.
APPLE_PTS = [
    (48, 34),   # valley between the lobes
    (54, 24), (62, 19), (72, 21),   # right lobe
    (80, 29), (85, 42), (86, 56),   # right side
    (82, 71), (74, 83), (62, 90),   # bottom right
    (48, 93), (34, 90), (22, 83),   # bottom
    (14, 71), (10, 56), (11, 42),   # left side
    (16, 29), (24, 21), (34, 19),   # left lobe
    (42, 24),                        # back toward the valley
]


def catmull_rom(points, samples=14):
    """Closed Catmull-Rom spline -> a dense, smooth outline."""
    out = []
    n = len(points)
    for i in range(n):
        p0 = points[(i - 1) % n]
        p1 = points[i]
        p2 = points[(i + 1) % n]
        p3 = points[(i + 2) % n]
        for s in range(samples):
            t = s / samples
            t2, t3 = t * t, t * t * t
            x = 0.5 * ((2 * p1[0]) + (-p0[0] + p2[0]) * t
                       + (2 * p0[0] - 5 * p1[0] + 4 * p2[0] - p3[0]) * t2
                       + (-p0[0] + 3 * p1[0] - 3 * p2[0] + p3[0]) * t3)
            y = 0.5 * ((2 * p1[1]) + (-p0[1] + p2[1]) * t
                       + (2 * p0[1] - 5 * p1[1] + 4 * p2[1] - p3[1]) * t2
                       + (-p0[1] + 3 * p1[1] - 3 * p2[1] + p3[1]) * t3)
            out.append((x * K, y * K))
    return out


def apple_mask():
    m = Image.new("L", (SH, SH), 0)
    ImageDraw.Draw(m).polygon(catmull_rom(APPLE_PTS), fill=255)
    return m


def ellipse_mask(box):
    m = Image.new("L", (SH, SH), 0)
    ImageDraw.Draw(m).ellipse([v * K for v in box], fill=255)
    return m


def stem_mask():
    m = Image.new("L", (SH, SH), 0)
    d = ImageDraw.Draw(m)
    d.line([(47 * K, 32 * K), (52 * K, 12 * K)], fill=255, width=int(4 * K))
    d.ellipse([(45 * K, 10 * K), (55 * K, 20 * K)], fill=255)
    return m


def pulse_mask():
    m = Image.new("L", (SH, SH), 0)
    d = ImageDraw.Draw(m)
    pts = [(24, 68), (34, 68), (37, 62), (42, 75), (47, 59), (52, 68), (72, 68)]
    pts = [(x * K, y * K) for x, y in pts]
    w = max(1, int(1.7 * K))
    d.line(pts, fill=255, width=w, joint="curve")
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
    body, stem, leaf, pulse = apple_mask(), stem_mask(), ellipse_mask((53, 6, 74, 20)), pulse_mask()
    out = Image.new("RGBA", (SH, SH), (0, 0, 0, 0))

    sh = body.filter(ImageFilter.GaussianBlur(3 * SS)).point(lambda v: int(v * 0.22))
    s = Image.new("RGBA", (SH, SH), (70, 8, 22, 255)); s.putalpha(sh)
    out.alpha_composite(s, (0, 2 * SS))

    g = vgrad(RED_HI, RED_DK); g.putalpha(body)
    out.alpha_composite(g)

    # soft gloss upper-left
    gloss = Image.new("RGBA", (SH, SH), (0, 0, 0, 0))
    ImageDraw.Draw(gloss).ellipse([20 * K, 32 * K, 40 * K, 52 * K], fill=(255, 255, 255, 90))
    gloss = gloss.filter(ImageFilter.GaussianBlur(5 * SS))
    gloss.putalpha(Image.composite(gloss.getchannel("A"), Image.new("L", (SH, SH), 0), body))
    out.alpha_composite(gloss)

    # rim light
    rim = Image.new("RGBA", (SH, SH), (0, 0, 0, 0))
    ImageDraw.Draw(rim).ellipse([10 * K, 19 * K, 86 * K, 94 * K], outline=(255, 185, 185, 150), width=int(1.5 * K))
    rim.putalpha(Image.composite(rim.getchannel("A"), Image.new("L", (SH, SH), 0), body))
    out.alpha_composite(rim)

    st = vgrad(STEM_HI, STEM_DK); st.putalpha(stem)
    out.alpha_composite(st)
    lf = vgrad(LEAF_HI, LEAF); lf.putalpha(leaf)
    out.alpha_composite(lf)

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
    light.save(os.path.join(HERE, "logo.png"), optimize=True)
    dark.save(os.path.join(HERE, "logo-dark.png"), optimize=True)

    out = os.path.join(os.environ.get("TEMP", "/tmp"), "opencode", "logo-art")
    os.makedirs(out, exist_ok=True)
    sheet = Image.new("RGBA", (W * 2 + 40, 230), (240, 242, 245, 255))
    sheet.alpha_composite(light, (10, 10))
    sheet.alpha_composite(dark, (10, 122))
    apple = light.crop((0, 0, H, H))
    x, y = W + 20, 55
    for s in (96, 48, 34):
        sheet.alpha_composite(apple.resize((s, s), Image.LANCZOS), (x, y))
        x += s + 16
    sheet.convert("RGB").save(os.path.join(out, "apple-v3.png"))
    print("done")


if __name__ == "__main__":
    main()
