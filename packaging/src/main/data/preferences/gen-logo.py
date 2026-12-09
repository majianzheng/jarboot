"""
Jarboot 品牌 Logo 与 Favicon 生成脚本。
设计：罐子(Jar)轮廓 + 内部启动三角，表达「Java 进程的启动与运行」。
主色为品牌绿 #1da57a，深色模式变体用提亮的 #22b884。
运行：python packaging/src/main/data/preferences/gen-logo.py
"""
import os
from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
GREEN = (29, 165, 122, 255)
GREEN_DARK = (34, 184, 132, 255)
TEAL = (14, 165, 165, 255)
TEXT_LIGHT = (30, 36, 48, 255)
TEXT_DARK = (232, 234, 240, 255)

# 设计在 256x256 逻辑坐标内完成，再缩放抗锯齿
S = 256


def jar_mark(size, fg, accent=None, with_wordmark=False, text_color=None):
    """绘制图标（可选带字标）。fg 主色，accent 点缀色（用于渐变）。"""
    scale = 8  # 超采样抗锯齿
    W = size * scale
    # 带字标时画布加宽：图标 + 间距 + 文字宽度
    canvas_w = W * 3 if with_wordmark else W
    img = Image.new("RGBA", (canvas_w, W), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    k = W / S

    def P(x, y):
        return (x * k, y * k)

    # 罐身圆角
    radius = 34 * k

    def box(x0, y0, x1, y1):
        return [P(x0, y0), P(x1, y1)]

    # 罐身：圆角矩形主体
    d.rounded_rectangle(box(56, 78, 200, 214), radius=radius, fill=fg)

    # 罐盖：略窄于罐身的扁圆角矩形，上方
    d.rounded_rectangle(box(74, 42, 182, 74), radius=10 * k, fill=accent or fg)

    # 罐颈：连接盖与身的短矩形（同身色）
    d.rectangle(box(70, 66, 186, 84), fill=fg)

    # 罐身高光：左侧一条竖向浅色带，增强质感
    hi = Image.new("RGBA", img.size, (0, 0, 0, 0))
    hd = ImageDraw.Draw(hi)
    hd.rounded_rectangle(box(68, 96, 82, 196), radius=7 * k, fill=(255, 255, 255, 70))
    img = Image.alpha_composite(img, hi)
    d = ImageDraw.Draw(img)

    # 内部启动三角（白色，镂空感）：居中偏下
    d.polygon([P(108, 112), P(108, 180), P(168, 146)], fill=(255, 255, 255, 255))

    if with_wordmark:
        # 字标：与图标等高、紧凑排列，整体水平居中
        text_img = render_wordmark(W, text_color or fg)
        gap = int(W * 0.06)
        # 图标高度与文字 x-height 视觉对齐：图标略微上下居中于画布
        total = W + gap + text_img.width
        out = Image.new("RGBA", (total, W), (0, 0, 0, 0))
        out.paste(img.crop((0, 0, W, W)), (0, 0), img.crop((0, 0, W, W)))
        ty = (W - text_img.height) // 2
        out.paste(text_img, (W + gap, ty), text_img)
        img = out
    else:
        img = img.crop((0, 0, W, W))

    out = img.resize((img.width // scale, img.height // scale), Image.LANCZOS)
    return out


def render_wordmark(W, color):
    """渲染 'Jarboot' 字标为独立透明图，高度与图标画布视觉匹配。"""
    from PIL import ImageFont
    font = None
    for fp in [
        r"C:\Windows\Fonts\seguisb.ttf",
        r"C:\Windows\Fonts\arialbd.ttf",
        r"C:\Windows\Fonts\msyhbd.ttc",
        "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf",
    ]:
        if os.path.exists(fp):
            font = ImageFont.truetype(fp, int(W * 0.46))
            break
    if font is None:
        font = ImageFont.load_default()
    # 先量文字实际尺寸，再按尺寸建画布，避免被裁切
    probe = Image.new("RGBA", (10, 10), (0, 0, 0, 0))
    pd = ImageDraw.Draw(probe)
    bbox = pd.textbbox((0, 0), "Jarboot", font=font)
    tw, th = bbox[2] - bbox[0], bbox[3] - bbox[1]
    pad = int(W * 0.04)
    tmp = Image.new("RGBA", (tw + pad * 2, W), (0, 0, 0, 0))
    d = ImageDraw.Draw(tmp)
    d.text((pad - bbox[0], W // 2), "Jarboot", font=font, fill=color, anchor="lm")
    return tmp


def main():
    # Logo（带字标）：浅色/深色两套
    logo_light = jar_mark(96, GREEN, TEAL, with_wordmark=True, text_color=TEXT_LIGHT)
    logo_light.save(os.path.join(HERE, "logo.png"), optimize=True)
    logo_dark = jar_mark(96, GREEN_DARK, TEAL, with_wordmark=True, text_color=TEXT_DARK)
    logo_dark.save(os.path.join(HERE, "logo-dark.png"), optimize=True)

    # Favicon：多尺寸 ico（PIL 按 sizes 从大图自动降采样，只传一张最大的图）
    base = jar_mark(256, GREEN, TEAL)
    base.save(os.path.join(HERE, "favicon.ico"), format="ICO",
              sizes=[(16, 16), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)])

    # 纯图标（供前端在需要小图标处使用）
    jar_mark(64, GREEN, TEAL).save(os.path.join(HERE, "icon.png"), optimize=True)
    print("done:", sorted(f for f in os.listdir(HERE) if f.endswith((".png", ".ico"))))


if __name__ == "__main__":
    main()
