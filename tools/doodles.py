#!/usr/bin/env python3
"""Draws the doodles that draw themselves. usage: python3 tools/doodles.py"""
import pathlib
from math import sin, cos, pi, hypot

OUT = pathlib.Path(__file__).resolve().parent.parent / 'app/src/doodles.blood'
T = lambda n: [i / n for i in range(n + 1)]
arc = lambda x, y, r, a, b, n=28, ry=None: [(x + r * cos((a + (b - a) * t) * pi / 180), y + (ry or r) * sin((a + (b - a) * t) * pi / 180)) for t in T(n)]


def fit(strokes, room=176):
    """Every doodle fills the same box of 200 by 200."""
    xs = [p[0] for s in strokes for p in s]; ys = [p[1] for s in strokes for p in s]
    k = room / max(max(xs) - min(xs), max(ys) - min(ys)); cx, cy = (max(xs) + min(xs)) / 2, (max(ys) + min(ys)) / 2
    return [[(100 + (x - cx) * k, 100 + (y - cy) * k) for x, y in s] for s in strokes]


def path(strokes):
    n = lambda v: f'{v:.1f}'.rstrip('0').rstrip('.')
    out = ''
    for s in fit(strokes):
        out += f'M{n(s[0][0])} {n(s[0][1])}'
        if len(s) == 2: out += f'L{n(s[1][0])} {n(s[1][1])}'; continue
        for a, b in zip(s, s[1:]): out += f'Q{n(a[0])} {n(a[1])} {n((a[0] + b[0]) / 2)} {n((a[1] + b[1]) / 2)}'
        out += f'L{n(s[-1][0])} {n(s[-1][1])}'
    return out


def edges(*pts, n=8):
    """Straight lines, as a hand would draw them: with a little bow, and soft corners."""
    out = []
    for i, (a, b) in enumerate(zip(pts, pts[1:])):
        bow = hypot(b[0] - a[0], b[1] - a[1]) * .03 * (-1) ** i; dx, dy = b[0] - a[0], b[1] - a[1]; k = hypot(dx, dy) or 1
        out += [(a[0] + dx * t - dy / k * bow * sin(pi * t), a[1] + dy * t + dx / k * bow * sin(pi * t)) for t in T(n)][0 if i == 0 else 1:]
    return out


heart = [(16 * sin(a) ** 3 + .3 * t, -(13 * cos(a) - 5 * cos(2 * a) - 2 * cos(3 * a) - cos(4 * a))) for t in T(48) for a in [2 * pi * t * 1.03]]
star = [(50 * sin(4 * pi * i / 5 + .05), -50 * cos(4 * pi * i / 5 + .05)) for i in range(6)]
petals = [((22 + 26 * abs(sin(2.5 * a))) * cos(a), (22 + 26 * abs(sin(2.5 * a))) * sin(a)) for t in T(80) for a in [2 * pi * t]]
DOODLES = [
    ('circled', [[((52 - 5 * t) * cos(a) * 1.5, (34 + 5 * t) * sin(a) + 6 * t) for t in T(64) for a in [-2.2 + 4.25 * pi * t]]]),
    ('underline', [[(-60 + 120 * t, 3 * sin(t * 5)) for t in T(16)] + [(60 - 104 * t, 10 + 5 * t + 2 * sin(t * 4)) for t in T(16)] + [(-44 + 78 * t, 22 + 2 * sin(t * 4)) for t in T(12)]]),
    ('arrow', [[(-55 + 100 * t, 30 - 74 * sin(t * 2.2) * .75 + 22 * t) for t in T(26)], edges((22, 4), (46, -8), (50, 20))]),
    ('loop arrow', [[(-60 + 40 * t, 14 * sin(t * 2)) for t in T(8)] + arc(-6, -4, 20, 140, -210, 30) + [(-23 + 80 * t, 6 + 12 * sin(t * 3)) for t in T(14)], edges((40, -8), (59, 8), (42, 24))]),
    ('heart', [heart]), ('two hearts', [heart, [(x * .55 + 25, y * .55 - 14) for x, y in heart]]),
    ('star', [edges(*star, n=6)]),
    ('sparkle', [edges((0, -50), (0, 50)), edges((-36, 0), (36, 0)), edges((-15, -17), (15, 17)), edges((15, -17), (-15, 17))]),
    ('sun', [arc(0, 0, 22, -90, 285)] + [[(31 * cos(a), 31 * sin(a)), ((46 + 6 * (i % 2)) * cos(a), (46 + 6 * (i % 2)) * sin(a))] for i in range(10) for a in [i * pi / 5]]),
    ('rays', [[(30 * cos(a), 30 * sin(a)), (62 * cos(a), 62 * sin(a))] for i in range(5) for a in [(-150 + 30 * i) * pi / 180]]),
    ('spiral', [[((4 + 44 * t) * cos(t * 7.4 * pi), (4 + 44 * t) * sin(t * 7.4 * pi)) for t in T(110)]]),
    ('spring', [[(-56 + 100 * t + 13 * cos(a), 18 * sin(a)) for t in T(110) for a in [t * 12 * pi]]]),
    ('waves', [[(-60 + 120 * t, y + 7 * sin(t * 6 * pi)) for t in T(48)] for y in (-20, 0, 20)]),
    ('zigzag', [edges(*[(-60 + 15 * i, 14 * (-1) ** i) for i in range(9)], n=4)]),
    ('crown', [edges((-48, 28), (-54, -22), (-24, 4), (0, -36), (24, 4), (54, -22), (48, 28), (-48, 28)), edges((-46, 40), (47, 40))]),
    ('bolt', [edges((12, -56), (-26, 8), (2, 6), (-14, 56), (28, -12), (0, -10), (12, -56))]),
    ('tick', [edges((-44, 4), (-14, 36), (50, -42))]), ('cross out', [edges((-42, -40), (42, 42)), edges((44, -42), (-40, 40))]),
    ('smile', [arc(0, 0, 50, -100, 275, 50), arc(-17, -14, 4, 0, 360, 10), arc(17, -14, 4, 0, 360, 10), arc(0, 4, 28, 20, 160, 18)]),
    ('flower', [petals, arc(0, 0, 11, 0, 370, 20)]),
    ('cloud', [arc(-30, 12, 18, 90, 270, 14) + arc(-10, -10, 22, 200, 310, 14) + arc(20, -6, 18, 250, 360, 12) + arc(36, 14, 16, 290, 450, 14) + [(36 - 66 * t, 30) for t in T(8)]]),
    ('box', [edges((-56, -34), (58, -37), (56, 35), (-58, 33), (-55, -40))]),
    ('question', [arc(0, -24, 22, 180, 400, 26) + [(17 - 17 * t, -10 + 26 * t) for t in T(8)], arc(0, 34, 2.5, 0, 360, 8)]),
    ('scribble', [[(-56 + 112 * t + 10 * sin(t * 40), 30 * sin(t * 13 * pi) * (.6 + .4 * sin(t * 5))) for t in T(130)]]),
]
with OUT.open('w') as f:
    f.write('namespace app\n\n// Made by tools/doodles.py. Every one sits in a box of 200 by 200.\n\n')
    f.write(f'pub const DOODLES: [(str, str); {len(DOODLES)}] = [\n' + ''.join(f'    ("{n}", "{path(s)}")\n' for n, s in DOODLES) + ']\n')
print(len(DOODLES), 'doodles', OUT.stat().st_size)
