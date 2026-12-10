import math, sys
W, H = 960, 380
L, R = 60, 920            # márgenes del eje
T0, T1 = 23*60+45, 31*60+15  # 23:45 .. 07:15 (minutos desde la medianoche anterior)
def x(m): return L + (m - T0) * (R - L) / (T1 - T0)
TOP, BOT = 120, 270       # sueño ligero arriba, profundo abajo
down, asleep, limit = 24*60+25, 24*60+40, 31*60
cyc = 90; ends = [asleep + k*cyc for k in range(1, 5)]
alarm = ends[-1]; window = 45
def hhmm(m): m %= 1440; return f"{m//60:02d}:{m%60:02d}"
# curva tipo hipnograma: cada ciclo baja a sueño profundo y vuelve a sueño ligero (más superficial cada ciclo)
pts = []
for k in range(4):
    depth = [1.0, .85, .6, .45][k]
    for i in range(0, 61):
        t = i / 60; m = asleep + k*cyc + t*cyc
        y = TOP + (BOT - TOP) * depth * math.sin(math.pi * t) ** 1.6
        pts.append((x(m), y))
pts.append((x(limit), TOP))
path = "M" + " L".join(f"{a:.1f},{b:.1f}" for a, b in [(x(down), TOP)] + pts)
o = []
o.append(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {W} {H}" width="{W}" height="{H}" role="img" aria-labelledby="t d">')
o.append('<title id="t">Despertador por ciclos</title><desc id="d">Te dormiste a las 00:40; con ciclos de 90 minutos y límite a las 07:00, la alarma suena a las 06:40, al final del cuarto ciclo.</desc>')
o.append('<style>text{font-family:-apple-system,"Segoe UI",Roboto,Helvetica,Arial,sans-serif;fill:#DFE7EE}.m{fill:#9AABBB;font-size:15px}.s{font-size:14px}.b{font-weight:700}</style>')
o.append(f'<rect width="{W}" height="{H}" rx="22" fill="#0B1118"/>')
o.append(f'<rect x="{x(limit - window):.1f}" y="70" width="{x(limit) - x(limit - window):.1f}" height="{BOT - 70 + 30}" fill="#8FC3E6" opacity=".12"/>')
o.append(f'<text x="{x(limit):.1f}" y="62" class="m s" text-anchor="end">puede adelantarse hasta {window} min</text>')
o.append(f'<text x="{L}" y="42" class="b" font-size="20">Despertar al final de un ciclo</text>')
# guías de nivel
o.append(f'<text x="68" y="{TOP + 5}" class="m s" text-anchor="end" style="font-size:12px">ligero</text>')
o.append(f'<text x="68" y="{BOT + 5}" class="m s" text-anchor="end" style="font-size:12px">profundo</text>')
for e in ends:
    o.append(f'<line x1="{x(e):.1f}" y1="{TOP - 14}" x2="{x(e):.1f}" y2="{BOT + 30}" stroke="#2A3A4B" stroke-width="1.5"/>')
for k in range(4):
    mid = asleep + k*cyc + cyc/2
    o.append(f'<text x="{x(mid):.1f}" y="{BOT + 26}" class="m s" text-anchor="middle">ciclo {k+1}</text>')
o.append(f'<path d="{path}" fill="none" stroke="#8FC3E6" stroke-width="3.5" stroke-linejoin="round" stroke-linecap="round"/>')
# eventos
o.append(f'<circle cx="{x(down):.1f}" cy="{TOP}" r="6" fill="#9AABBB"/>')
o.append(f'<line x1="{x(limit):.1f}" y1="70" x2="{x(limit):.1f}" y2="{BOT + 30}" stroke="#E8C07A" stroke-width="2" stroke-dasharray="6 6"/>')
o.append(f'<circle cx="{x(alarm):.1f}" cy="{TOP}" r="10" fill="#8FC3E6"/>')
o.append(f'<circle cx="{x(alarm):.1f}" cy="{TOP}" r="17" fill="none" stroke="#8FC3E6" stroke-width="2" opacity=".5"/>')
# eje de horas
o.append(f'<line x1="{L}" y1="{BOT + 48}" x2="{R}" y2="{BOT + 48}" stroke="#2A3A4B" stroke-width="2"/>')
for h in range(24*60, 31*60+1, 60):
    o.append(f'<text x="{x(h):.1f}" y="{BOT + 72}" class="m s" text-anchor="middle">{hhmm(h)}</text>')
# etiquetas
o.append(f'<text x="{x(down) - 6:.1f}" y="{TOP - 28}" class="s">Dejas el móvil {hhmm(down)}</text>')
o.append(f'<text x="{x(down) - 6:.1f}" y="{TOP - 10}" class="m s">te dormiste ≈ {hhmm(asleep)}</text>')
o.append(f'<text x="{x(alarm) - 12:.1f}" y="{TOP - 28}" class="s b" text-anchor="end">Suena {hhmm(alarm)}</text>')
o.append(f'<text x="{x(alarm) - 12:.1f}" y="{TOP - 10}" class="m s" text-anchor="end">al final del ciclo 4</text>')
o.append(f'<text x="{x(limit) + 6:.1f}" y="{BOT + 8}" class="s" fill="#E8C07A" style="fill:#E8C07A">{hhmm(limit)}</text>')
o.append(f'<text x="{x(limit) + 6:.1f}" y="{BOT + 24}" class="m s">límite</text>')
o.append('</svg>')
svg = "\n".join(o)
for p in sys.argv[1:]: open(p, "w", encoding="utf-8").write(svg)
print("ok")
