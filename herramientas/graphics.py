import math, random, sys
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont, ImageFilter

OUT = Path(sys.argv[1])
BG = (0x0B, 0x11, 0x18); BG2 = (0x12, 0x1B, 0x25)
FG = (0xDF, 0xE7, 0xEE); ACC = (0x8F, 0xC3, 0xE6); MUTED = (0x8A, 0x9B, 0xAB)

def arc_points(x1, y1, rx, ry, large, sweep, x2, y2, n=64):
    # Conversión de arco SVG (endpoint) a puntos; rx == ry, sin rotación.
    r = rx
    dx, dy = (x1 - x2) / 2, (y1 - y2) / 2
    d2 = dx * dx + dy * dy
    if d2 > r * r: r = math.sqrt(d2)
    coef = math.sqrt(max(0.0, (r * r - d2) / d2)) * (-1 if large == sweep else 1)
    cx = coef * dy + (x1 + x2) / 2; cy = -coef * dx + (y1 + y2) / 2
    a1 = math.atan2(y1 - cy, x1 - cx); a2 = math.atan2(y2 - cy, x2 - cx)
    da = a2 - a1
    if sweep and da < 0: da += 2 * math.pi
    if not sweep and da > 0: da -= 2 * math.pi
    return [(cx + r * math.cos(a1 + da * i / n), cy + r * math.sin(a1 + da * i / n)) for i in range(1, n + 1)]

def cloud():
    pts = [(37, 58), (71, 58)]
    pts += arc_points(71, 58, 10, 10, 0, 0, 72.2, 38.1)
    pts += arc_points(72.2, 38.1, 15, 15, 0, 0, 43.4, 36.4)
    pts += arc_points(43.4, 36.4, 11, 11, 0, 0, 37, 58)
    return pts

DROPS = [((44, 65), (41, 73)), ((54, 65), (51, 73)), ((64, 65), (61, 73)), ((49, 76), (47, 81)), ((59, 76), (57, 81))]

def draw_icon(d, ox, oy, s):
    """Dibuja el primer plano del ícono (viewport 108) con escala s y origen (ox, oy)."""
    d.polygon([(ox + x * s, oy + y * s) for x, y in cloud()], fill=FG)
    w = 3.2 * s
    for (a, b) in DROPS:
        p1 = (ox + a[0] * s, oy + a[1] * s); p2 = (ox + b[0] * s, oy + b[1] * s)
        d.line([p1, p2], fill=ACC, width=round(w))
        for p in (p1, p2):
            d.ellipse([p[0] - w / 2, p[1] - w / 2, p[0] + w / 2, p[1] + w / 2], fill=ACC)

SS = 4  # supersampling

# ---- ícono 512 x 512
img = Image.new("RGB", (512 * SS, 512 * SS), BG)
draw_icon(ImageDraw.Draw(img), 0, 0, 512 * SS / 108)
img.resize((512, 512), Image.LANCZOS).save(OUT / "icono-512.png")

# ---- gráfico destacado 1024 x 500
W, H = 1024 * SS, 500 * SS
fg = Image.new("RGB", (W, H), BG)
d = ImageDraw.Draw(fg)
for y in range(H):  # degradado vertical suave
    t = y / H
    d.line([(0, y), (W, y)], fill=tuple(round(BG[i] + (BG2[i] - BG[i]) * t) for i in range(3)))
rnd = random.Random(7)
rain = Image.new("RGBA", (W, H), (0, 0, 0, 0)); rd = ImageDraw.Draw(rain)
for _ in range(170):
    x = rnd.uniform(-50, W); y = rnd.uniform(-100, H); L = rnd.uniform(18, 46) * SS; a = rnd.randint(18, 60)
    rd.line([(x, y), (x - L * 0.28, y + L)], fill=ACC + (a,), width=max(1, round(1.3 * SS)))
fg.paste(rain, (0, 0), rain)
d = ImageDraw.Draw(fg)
# círculo del ícono a la izquierda
cx, cy, r = 250 * SS, 250 * SS, 150 * SS
d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=BG)
d.ellipse([cx - r, cy - r, cx + r, cy + r], outline=(0x2A, 0x3A, 0x4B), width=3 * SS)
s = 2 * r / 108 * 1.0
draw_icon(d, cx - 54 * s, cy - 54 * s + 6 * SS, s)
fonts = Path("C:/Windows/Fonts")
title = ImageFont.truetype(str(fonts / "georgia.ttf"), 70 * SS)
sub = ImageFont.truetype(str(fonts / "segoeui.ttf"), 30 * SS)
d.text((450 * SS, 182 * SS), "Nightfall Rain", font=title, fill=FG)
d.text((454 * SS, 285 * SS), "Lluvia para dormir y un despertador", font=sub, fill=MUTED)
d.text((454 * SS, 328 * SS), "que respeta tus ciclos de sueño", font=sub, fill=MUTED)
fg.resize((1024, 500), Image.LANCZOS).save(OUT / "grafico-destacado-1024x500.png")
print("ok")
