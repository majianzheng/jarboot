"""
Jarboot brand wordmark - "diagnosis apple". 261x96, same format as the original logo.

A round red apple with a mint leaf; a white ECG pulse crosses its middle. Drawn with
gradients and soft highlights instead of the original cartoon black outline.

Run: python packaging/src/main/data/preferences/gen-logo.py
"""
import os

from PIL import Image, ImageDraw, ImageFilter, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
W, H = 261, 96
SS = 4
SW, SH = W * SS, H * SS
K = SH / 96.0

RED_HI = (255, 105, 105)
RED = (235, 52, 68)
RED_DK = (168, 22, 46)
LEAF_HI = (110, 231, 183)
LEAF = (34, 190, 138)
INK_LIGHT = (30, 36, 48)
INK_DARK = (236, 240, 244)


def shape(kind):
    m = Image.new("L", (SH, SH), 0)
    d = ImageDraw.Draw(m)
    if kind == "body":
        # Full round apple: two upper lobes and a wider round bottom, with a top dip.
        d.ellipse([10 * K, 22 * K, 84 * K, 92 * K], fill=255)      # base body
        d.ellipse([12 * K, 12 * K, 50 * K, 54 * K], fill=255)      # left lobe
        d.ellipse([46 * K, 12 * K, 84 * K, 54 * K], fill=255)      # right lobe
        d.ellipse([34 * K, 28 * K, 62 * K, 60 * K], fill=255)      # fill the dip
    elif kind == "leaf":
        d.ellipse([52 * K, 4 * K, 80 * K, 24 * K], fill=255)
    elif kind == "stem":
        d.rounded_rectangle([46 * K, 2 * K, 51 * K, 20 * K], radius=2 * K, fill=255)
    elif kind == "pulse":
        pts = [(24, 57), (33, 57), (36, 51), (41, 63), (46, 47), (50, 57), (68, 57)]
        pts = [(x * K, y * K) for x, y in pts]
        w = int(2.3 * K)
        d.line(pts, fill=255, width=w, joint="curve")
        for x, y in (pts[2], pts[3], pts[4]):
            r = w / 2
            d.ellipse([x - r, y - r, x + r, y + r], fill=255)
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
    body, leaf, stem, pulse = (shape(k) for k in ("body", "leaf", "stem", "pulse"))
    out = Image.new("RGBA", (SH, SH), (0, 0, 0, 0))

    # soft shadow
    sh = body.filter(ImageFilter.GaussianBlur(3 * SS)).point(lambda v: int(v * 0.28))
    s = Image.new("RGBA", (SH, SH), (70, 8, 22, 255)); s.putalpha(sh)
    out.alpha_composite(s, (0, 2 * SS))

    # red body
    grad = vgrad(RED_HI, RED_DK); grad.putalpha(body)
    out.alpha_composite(grad)

    # gloss: soft white highlight in the upper-left of the apple
    gloss = Image.new("RGBA", (SH, SH), (0, 0, 0, 0))
    ImageDraw.Draw(gloss).ellipse([20 * K, 28 * K, 42 * K, 52 * K], fill=(255, 255, 255, 105))
    gloss = gloss.filter(ImageFilter.GaussianBlur(5 * SS))
    gloss.putalpha(Image.composite(gloss.getchannel("A"), Image.new("L", (SH, SH), 0), body))
    out.alpha_composite(gloss)

    # rim light lower-right
    rim = Image.new("RGBA", (SH, SH), (0, 0, 0, 0))
    ImageDraw.Draw(rim).arc([10 * K, 22 * K, 84 * K, 92 * K], start=15, end=115,
                            fill=(255, 180, 180, 160), width=int(2 * K))
    rim.putalpha(Image.composite(rim.getchannel("A"), Image.new("L", (SH, SH), 0), body))
    out.alpha_composite(rim)

    # stem and leaf
    st = vgrad((120, 84, 52), (84, 56, 36)); st.putalpha(stem)
    out.alpha_composite(st)
    lf = vgrad(LEAF_HI, LEAF); lf.putalpha(leaf)
    out.alpha_composite(lf)

    # pulse
    p = Image.new("RGBA", (SH, SH), (255, 255, 255, 255)); p.putalpha(pulse)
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
    compose(False).save(os.path.join(HERE, "logo.png"), optimize=True)
    compose(True).save(os.path.join(HERE, "logo-dark.png"), optimize=True)
    print("done")


if __name__ == "__main__":
    main()
