"""
Jarboot wordmark: red apple + ECG pulse. 261x96, same format as the original logo.

Redesigned so the apple stays readable at the 34px header size:
  - the pulse is thinner and sits in the LOWER half, no longer covering the apple's face
  - the top dip between the two lobes is deeper, with the stem rooted in it
  - the leaf is smaller and leans off the stem instead of covering the body

Run: python packaging/src/main/data/preferences/gen-logo.py
"""
import os

from PIL import Image, ImageDraw, ImageFilter, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
W, H = 261, 96
SS = 4
SW, SH = W * SS, H * SS
K = SH / 96.0

RED_HI = (255, 102, 102)
RED = (234, 48, 65)
RED_DK = (164, 20, 44)
LEAF_HI = (110, 231, 183)
LEAF = (34, 190, 138)
STEM_HI = (122, 88, 56)
STEM_DK = (82, 56, 36)
INK_LIGHT = (30, 36, 48)
INK_DARK = (236, 240, 244)


def mask(kind):
    m = Image.new("L", (SH, SH), 0)
    d = ImageDraw.Draw(m)
    if kind == "body":
        # Two distinct lobes with a DEEP V dip between them; round body, slight waist.
        d.ellipse([10 * K, 26 * K, 84 * K, 92 * K], fill=255)     # main body
        d.ellipse([12 * K, 14 * K, 51 * K, 55 * K], fill=255)     # left lobe
        d.ellipse([45 * K, 14 * K, 84 * K, 55 * K], fill=255)     # right lobe
        # carve a deep V notch at the top centre (background-coloured ellipse cut out)
        d.ellipse([39 * K, 8 * K, 57 * K, 34 * K], fill=0)
        # smooth the notch with a thin pointed stem bed
        d.polygon([(42 * K, 20 * K), (48 * K, 32 * K), (54 * K, 20 * K)], fill=0)
    elif kind == "leaf":
        # small leaf leaning right off the stem, NOT covering the apple body
        d.ellipse([52 * K, 6 * K, 72 * K, 20 * K], fill=255)
        # taper the left tip
        d.polygon([(50 * K, 15 * K), (60 * K, 8 * K), (62 * K, 20 * K)], fill=255)
    elif kind == "stem":
        d.rounded_rectangle([46.5 * K, 2 * K, 50.5 * K, 22 * K], radius=2 * K, fill=255)
    elif kind == "pulse":
        # thin ECG, placed in the LOWER third so the apple's "face" stays clean
        pts = [(26, 68), (36, 68), (39, 63), (43, 74), (47, 60), (51, 68), (70, 68)]
        pts = [(x * K, y * K) for x, y in pts]
        w = max(1, int(1.6 * K))
        d.line(pts, fill=255, width=w, joint="curve")
        for x, y in (pts[2], pts[3], pts[4]):
            r = w / 2
            d.ellipse([x - r, y - r, x + r, y + r], fill=255)
    return m


def vgrad(top, bottom, size=SH):
    img = Image.new("RGBA", (size, size))
    d = ImageDraw.Draw(img)
    for y in range(size):
        t = y / max(1, size - 1)
        c = tuple(int(top[i] + (bottom[i] - top[i]) * t) for i in range(3))
        d.line([(0, y), (size, y)], fill=c + (255,))
    return img


def compose(dark=False):
    body, leaf, stem, pulse = (mask(k) for k in ("body", "leaf", "stem", "pulse"))
    out = Image.new("RGBA", (SH, SH), (0, 0, 0, 0))

    # soft shadow
    sh = body.filter(ImageFilter.GaussianBlur(3 * SS)).point(lambda v: int(v * 0.25))
    s = Image.new("RGBA", (SH, SH), (70, 8, 22, 255)); s.putalpha(sh)
    out.alpha_composite(s, (0, 2 * SS))

    # red body with a highlight on the upper-left lobe
    g = vgrad(RED_HI, RED_DK); g.putalpha(body)
    out.alpha_composite(g)
    gloss = Image.new("RGBA", (SH, SH), (0, 0, 0, 0))
    ImageDraw.Draw(gloss).ellipse([18 * K, 28 * K, 38 * K, 48 * K], fill=(255, 255, 255, 95))
    gloss = gloss.filter(ImageFilter.GaussianBlur(5 * SS))
    gloss.putalpha(Image.composite(gloss.getchannel("A"), Image.new("L", (SH, SH), 0), body))
    out.alpha_composite(gloss)

    # rim light
    rim = Image.new("RGBA", (SH, SH), (0, 0, 0, 0))
    ImageDraw.Draw(rim).arc([10 * K, 26 * K, 84 * K, 92 * K], start=15, end=110,
                            fill=(255, 180, 180, 150), width=int(1.6 * K))
    rim.putalpha(Image.composite(rim.getchannel("A"), Image.new("L", (SH, SH), 0), body))
    out.alpha_composite(rim)

    # stem, then leaf
    st = vgrad(STEM_HI, STEM_DK); st.putalpha(stem)
    out.alpha_composite(st)
    lf = vgrad(LEAF_HI, LEAF); lf.putalpha(leaf)
    out.alpha_composite(lf)

    # subtle pulse (soft white, lower third)
    p = Image.new("RGBA", (SH, SH), (255, 255, 255, 235)); p.putalpha(pulse)
    out.alpha_composite(p)

    icon = out.resize((H, H), Image.LANCZOS)

    # wordmark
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

    # preview: full logo, apple alone at 96/48/34px (34 = actual header size)
    out = os.path.join(os.environ.get("TEMP", "/tmp"), "opencode", "logo-art")
    os.makedirs(out, exist_ok=True)
    sheet = Image.new("RGBA", (W * 2 + 40, 220), (235, 238, 242, 255))
    sheet.alpha_composite(light, (10, 10))
    sheet.alpha_composite(dark, (10, 116))
    apple = light.crop((0, 0, H, H))
    x = W + 20
    for s in (96, 48, 34):
        sheet.alpha_composite(apple.resize((s, s), Image.LANCZOS), (x, 40))
        x += s + 16
    sheet.convert("RGB").save(os.path.join(out, "apple-v2.png"))
    print("done")


if __name__ == "__main__":
    main()
