"""Genera la versión en inglés del diagrama: python ciclos_en.py ciclos.svg ciclos-en.svg"""
import io, sys
PAIRS = [
    ('Te dormiste a las 00:40; con ciclos de 90 minutos y límite a las 07:00, la alarma suena a las 06:40, al final del cuarto ciclo.', 'You fell asleep at 00:40; with 90-minute cycles and a 07:00 limit, the alarm rings at 06:40, at the end of the fourth cycle.'),
    ('puede adelantarse hasta 45 min', 'can ring up to 45 min earlier'),
    ('Despertar al final de un ciclo', 'Wake up at the end of a cycle'),
    ('Despertador por ciclos', 'Alarm by sleep cycles'),
    ('Dejas el móvil 00:25', 'Phone down 00:25'),
    ('al final del ciclo 4', 'end of cycle 4'),
    ('te dormiste ≈ 00:40', 'asleep ≈ 00:40'),
    ('Suena 06:40', 'Rings 06:40'),
    ('profundo', 'deep'),
    ('ciclo 1', 'cycle 1'),
    ('ciclo 2', 'cycle 2'),
    ('ciclo 3', 'cycle 3'),
    ('ciclo 4', 'cycle 4'),
    ('ligero', 'light'),
    ('límite', 'limit'),
]
s = io.open(sys.argv[1], encoding="utf-8").read()
for es, en in PAIRS:
    s = s.replace(">" + es + "<", ">" + en + "<")
io.open(sys.argv[2], "w", encoding="utf-8", newline=chr(10)).write(s)
