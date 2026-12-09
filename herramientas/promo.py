import random, sys
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont, ImageFilter

WEB = Path(sys.argv[1]); PLAY = Path(sys.argv[2])
CAP = WEB / "img" / "capturas"
OUT_W = WEB / "img" / "promo"; OUT_P = PLAY / "promo"
for o in (OUT_W, OUT_P): o.mkdir(parents=True, exist_ok=True)
BG = (0x0B, 0x11, 0x18); BG2 = (0x16, 0x22, 0x30); FG = (0xDF, 0xE7, 0xEE); ACC = (0x8F, 0xC3, 0xE6); MUTED = (0x9A, 0xAB, 0xBB); LINE = (0x2A, 0x3A, 0x4B)
F = Path("C:/Windows/Fonts")
title_f = ImageFont.truetype(str(F / "georgia.ttf"), 76)
sub_f = ImageFont.truetype(str(F / "segoeui.ttf"), 38)

ITEMS = [
    ("1-inicio", "Lluvia para dormir", "Elige un sonido, pon un tiempo y duérmete."),
    ("2-sonidos", "Más de 30 sonidos", "Lluvia, tormentas, mar, fogata y ruidos para dormir."),
    ("3-mezclas", "Tus propias mezclas", "Combina capas, cada una con su volumen."),
    ("4-despertador", "Despierta al final de un ciclo", "La alarma se adelanta para no cortarte el sueño."),
    ("5-calculadora", "Calcula tus ciclos", "A qué hora acostarte o despertarte."),
]
W, H = 1080, 1920

def background(seed):
    im = Image.new("RGB", (W, H), BG); d = ImageDraw.Draw(im)
    for y in range(H):
        t = y / H
        d.line([(0, y), (W, y)], fill=tuple(round(BG2[i] + (BG[i] - BG2[i]) * t) for i in range(3)))
    rain = Image.new("RGBA", (W, H), (0, 0, 0, 0)); rd = ImageDraw.Draw(rain); rnd = random.Random(seed)
    for _ in range(140):
        x = rnd.uniform(-40, W + 40); y = rnd.uniform(-80, H); L = rnd.uniform(22, 60)
        rd.line([(x, y), (x - L * .28, y + L)], fill=ACC + (rnd.randint(14, 46),), width=2)
    im.paste(rain, (0, 0), rain)
    return im

def centered(d, y, text, font, fill):
    w = d.textlength(text, font=font); d.text(((W - w) / 2, y), text, font=font, fill=fill)

for i, (name, title, sub) in enumerate(ITEMS):
    im = background(i + 3); d = ImageDraw.Draw(im)
    centered(d, 120, title, title_f, FG)
    centered(d, 228, sub, sub_f, MUTED)
    shot = Image.open(CAP / f"{name}.png").convert("RGB")
    sw = 820; sh = round(shot.height * sw / shot.width); shot = shot.resize((sw, sh), Image.LANCZOS)
    pad = 18; x0 = (W - sw) // 2; y0 = 360
    fw, fh = sw + 2 * pad, sh + 2 * pad
    # sombra
    sh_img = Image.new("RGBA", (W, H), (0, 0, 0, 0)); sd = ImageDraw.Draw(sh_img)
    sd.rounded_rectangle([x0 - pad + 10, y0 - pad + 26, x0 - pad + fw + 10, y0 - pad + fh + 26], 70, fill=(0, 0, 0, 150))
    sh_img = sh_img.filter(ImageFilter.GaussianBlur(28)); im.paste(sh_img, (0, 0), sh_img)
    d = ImageDraw.Draw(im)
    d.rounded_rectangle([x0 - pad, y0 - pad, x0 - pad + fw, y0 - pad + fh], 64, fill=(0x05, 0x08, 0x0C), outline=LINE, width=3)
    mask = Image.new("L", (sw, sh), 0); ImageDraw.Draw(mask).rounded_rectangle([0, 0, sw, sh], 48, fill=255)
    im.paste(shot, (x0, y0), mask)
    for o in (OUT_W, OUT_P): im.save(o / f"{name}.png", optimize=True)
    print(name, im.size, "pie del teléfono en y =", y0 - pad + fh)
