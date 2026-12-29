"""Draws the app's own shapes and stickers. Every one is made here from maths."""
import json, math, random
from pathlib import Path

def n(v): return ('%.2f' % v).rstrip('0').rstrip('.')
def pt(r, a, cx=50, cy=50): return cx + r * math.cos(a), cy + r * math.sin(a)
def poly(ps): return 'M' + 'L'.join(f'{n(x)} {n(y)}' for x, y in ps) + 'Z'
def fit(ps):
    xs, ys = [p[0] for p in ps], [p[1] for p in ps]
    w, h = max(xs) - min(xs), max(ys) - min(ys)
    return [((x - min(xs)) / w * 100, (y - min(ys)) / h * 100) for x, y in ps]
def ngon(k, turn=-math.pi / 2): return poly(fit([pt(50, turn + i * 2 * math.pi / k) for i in range(k)]))
def star(k, inner): return poly(fit([pt(50 if i % 2 == 0 else 50 * inner, -math.pi / 2 + i * math.pi / k) for i in range(2 * k)]))
def smooth(ps):
    d = f'M{n(ps[0][0])} {n(ps[0][1])}'
    k = len(ps)
    for i in range(k):
        a, b, c, e = ps[i - 1], ps[i], ps[(i + 1) % k], ps[(i + 2) % k]
        d += 'C' + ' '.join(n(v) for v in (b[0] + (c[0] - a[0]) / 6, b[1] + (c[1] - a[1]) / 6, c[0] - (e[0] - b[0]) / 6, c[1] - (e[1] - b[1]) / 6, c[0], c[1]))
    return d + 'Z'
def polar(f, k=48): return smooth(fit([pt(50 * f(i * 2 * math.pi / k), i * 2 * math.pi / k - math.pi / 2) for i in range(k)]))
def blob(seed):
    r = random.Random(seed)
    waves = [(r.uniform(.05, .16), j, r.uniform(0, 6.3)) for j in (2, 3, 4)]
    return polar(lambda a: 1 + sum(w * math.sin(j * a + p) for w, j, p in waves), 20)
def circle(cx, cy, r): return ellipse(cx, cy, r, r)
def ellipse(cx, cy, rx, ry):
    k = .5523
    return (f'M{n(cx-rx)} {n(cy)}C{n(cx-rx)} {n(cy-ry*k)} {n(cx-rx*k)} {n(cy-ry)} {n(cx)} {n(cy-ry)}'
            f'C{n(cx+rx*k)} {n(cy-ry)} {n(cx+rx)} {n(cy-ry*k)} {n(cx+rx)} {n(cy)}C{n(cx+rx)} {n(cy+ry*k)} {n(cx+rx*k)} {n(cy+ry)} {n(cx)} {n(cy+ry)}'
            f'C{n(cx-rx*k)} {n(cy+ry)} {n(cx-rx)} {n(cy+ry*k)} {n(cx-rx)} {n(cy)}Z')
def rrect(x, y, w, h, r):
    k = r * .4477
    return (f'M{n(x+r)} {n(y)}L{n(x+w-r)} {n(y)}C{n(x+w-k)} {n(y)} {n(x+w)} {n(y+k)} {n(x+w)} {n(y+r)}L{n(x+w)} {n(y+h-r)}C{n(x+w)} {n(y+h-k)} {n(x+w-k)} {n(y+h)} {n(x+w-r)} {n(y+h)}'
            f'L{n(x+r)} {n(y+h)}C{n(x+k)} {n(y+h)} {n(x)} {n(y+h-k)} {n(x)} {n(y+h-r)}L{n(x)} {n(y+r)}C{n(x)} {n(y+k)} {n(x+k)} {n(y)} {n(x+r)} {n(y)}Z')
HEART = 'M50 96C18 72 0 52 0 29C0 12 12 2 26 2C37 2 46 8 50 18C54 8 63 2 74 2C88 2 100 12 100 29C100 52 82 72 50 96Z'

SHAPES = {
    'square': 'M0 0L100 0L100 100L0 100Z', 'soft': rrect(0, 0, 100, 100, 18), 'squircle': polar(lambda a: 1 / (abs(math.cos(a)) ** 4 + abs(math.sin(a)) ** 4) ** .25),
    'circle': circle(50, 50, 50), 'pill': rrect(0, 25, 100, 50, 25), 'triangle': 'M50 0L100 100L0 100Z', 'corner': 'M0 0L100 100L0 100Z',
    'diamond': 'M50 0L100 50L50 100L0 50Z', 'pentagon': ngon(5), 'hexagon': ngon(6, 0), 'octagon': ngon(8, math.pi / 8),
    'slant': 'M25 0L100 0L75 100L0 100Z', 'trapezoid': 'M20 0L80 0L100 100L0 100Z',
    'star4': star(4, .38), 'star5': star(5, .45), 'star6': star(6, .58), 'star8': star(8, .7), 'burst': star(16, .8), 'seal': star(24, .9),
    'sparkle': 'M50 0C53 34 66 47 100 50C66 53 53 66 50 100C47 66 34 53 0 50C34 47 47 34 50 0Z',
    'heart': HEART, 'drop': 'M50 0C70 30 88 48 88 66C88 86 71 100 50 100C29 100 12 86 12 66C12 48 30 30 50 0Z',
    'leaf': 'M0 100C0 40 40 0 100 0C100 60 60 100 0 100Z', 'petal': 'M0 0C60 0 100 40 100 100C40 100 0 60 0 0Z',
    'arch': 'M0 100L0 50C0 22 22 0 50 0C78 0 100 22 100 50L100 100Z', 'dome': 'M0 100C0 45 22 0 50 0C78 0 100 45 100 100Z',
    'quarter': 'M0 0C55 0 100 45 100 100L0 100Z', 'ring': circle(50, 50, 50) + circle(50, 50, 30), 'plus': 'M34 0L66 0L66 34L100 34L100 66L66 66L66 100L34 100L34 66L0 66L0 34L34 34Z',
    'cross': 'M20 0L50 30L80 0L100 20L70 50L100 80L80 100L50 70L20 100L0 80L30 50L0 20Z',
    'arrow': 'M0 32L58 32L58 6L100 50L58 94L58 68L0 68Z', 'chevron': 'M0 0L62 0L100 50L62 100L0 100L38 50Z', 'tag': 'M0 0L70 0L100 50L70 100L0 100Z',
    'moon': 'M64 0C28 4 0 28 0 56C0 82 22 100 50 100C74 100 92 88 100 68C68 80 36 56 64 0Z', 'bolt': 'M58 0L8 56L42 56L32 100L92 40L56 40Z',
    'shield': 'M50 0L100 16L100 48C100 74 80 92 50 100C20 92 0 74 0 48L0 16Z', 'flower': polar(lambda a: .8 + .2 * math.cos(5 * a)), 'daisy': polar(lambda a: .84 + .16 * math.cos(9 * a), 90),
    'clover': polar(lambda a: .74 + .26 * math.cos(4 * a)), 'cookie': polar(lambda a: .95 + .05 * math.cos(12 * a), 96),
    'talk': 'M16 0L84 0C93 0 100 7 100 16L100 62C100 71 93 78 84 78L46 78L22 100L24 78L16 78C7 78 0 71 0 62L0 16C0 7 7 0 16 0Z',
    'cloud': 'M24 100C10 100 0 88 0 74C0 60 10 50 22 49C22 22 36 0 57 0C74 0 86 14 88 36C96 42 100 54 100 66C100 86 90 100 76 100Z',
    'wave': 'M0 40C17 0 33 0 50 30C67 60 83 60 100 20L100 100L0 100Z', 'ribbon': 'M0 0L100 0L86 50L100 100L0 100L14 50Z',
    'ticket': 'M0 0L100 0L100 34C90 34 84 41 84 50C84 59 90 66 100 66L100 100L0 100L0 66C10 66 16 59 16 50C16 41 10 34 0 34Z',
    'hourglass': 'M0 0L100 0C100 30 62 40 62 50C62 60 100 70 100 100L0 100C0 70 38 60 38 50C38 40 0 30 0 0Z',
    'torn': poly([(0, 0), (100, 0)] + [(100 - i * 5, 100 if i % 2 == 0 else 92 + (i * 7 % 5)) for i in range(21)]),
    'steps': 'M0 100L0 66L33 66L33 33L66 33L66 0L100 0L100 100Z',
}
for i, seed in enumerate((3, 11, 19, 42, 58, 77)): SHAPES[f'blob{i+1}'] = blob(seed)

INK, CORAL, SUN, SEA, SKY, PINK, LEAF, CREAM, WHITE = '#14263A', '#FF6A4D', '#FFC145', '#1F9E9A', '#8FD3E8', '#FFA9B8', '#4FA36B', '#FFF3DC', '#FFFFFF'
def eyes(x, y, gap=14, r=2.6): return [(circle(x - gap / 2, y, r), INK), (circle(x + gap / 2, y, r), INK)]
def smile(x, y, w=8): return (f'M{n(x-w)} {n(y)}C{n(x-w*.6)} {n(y+w)} {n(x+w*.6)} {n(y+w)} {n(x+w)} {n(y)}C{n(x+w*.5)} {n(y+w*.55)} {n(x-w*.5)} {n(y+w*.55)} {n(x-w)} {n(y)}Z', INK)
def bar(x1, y1, x2, y2, w):
    a = math.atan2(y2 - y1, x2 - x1); dx, dy = -math.sin(a) * w / 2, math.cos(a) * w / 2
    return poly([(x1 + dx, y1 + dy), (x2 + dx, y2 + dy), (x2 - dx, y2 - dy), (x1 - dx, y1 - dy)])
def move(d, sx, sy, dx, dy):
    import re
    out, i = '', 0
    for tok in re.findall(r'[A-Z]|-?[0-9.]+', d):
        if tok.isalpha(): out += tok; i = 0
        else:
            out += n(float(tok) * (sx if i % 2 == 0 else sy) + (dx if i % 2 == 0 else dy)) + ' '; i += 1
    return out
def at(name, x, y, w, h=None): return move(SHAPES[name], w / 100, (h or w) / 100, x, y)
def rays(k, r1, r2, w): return ''.join(bar(*pt(r1, i * 2 * math.pi / k), *pt(r2, i * 2 * math.pi / k), w) for i in range(k))

STICKERS = {
    'sun': [(rays(12, 34, 49, 6), SUN), (circle(50, 50, 28), SUN), (circle(38, 55, 4), CORAL), (circle(62, 55, 4), CORAL)] + eyes(50, 48) + [smile(50, 54, 6)],
    'moon': [(at('moon', 8, 4, 84, 92), SUN), (circle(30, 60, 5), '#F2A72E'), (circle(48, 80, 4), '#F2A72E'), (at('sparkle', 66, 14, 24), CREAM)],
    'cloud': [(at('cloud', 4, 22, 92, 58), SKY), (circle(34, 64, 4), PINK), (circle(66, 64, 4), PINK)] + eyes(50, 57) + [smile(50, 63, 5)],
    'rainbow': [(at('dome', 2, 14, 96, 76), CORAL), (at('dome', 14, 27, 72, 63), SUN), (at('dome', 26, 40, 48, 50), SEA), (at('dome', 38, 54, 24, 36), CREAM), (at('cloud', 0, 72, 30, 22), WHITE), (at('cloud', 70, 72, 30, 22), WHITE)],
    'daisy': [(at('flower', 6, 6, 88), WHITE), (circle(50, 51, 17), SUN)] + eyes(50, 49, 10, 2) + [smile(50, 53, 4)],
    'tulip': [(bar(50, 44, 50, 98, 5), LEAF), (at('leaf', 50, 58, 30, 36), LEAF), (at('petal', 20, 62, 30, 32), LEAF), ('M22 8L36 22L50 4L64 22L78 8L78 34C78 50 66 58 50 58C34 58 22 50 22 34Z', CORAL)],
    'cactus': [(rrect(38, 10, 24, 66, 12), LEAF), (rrect(14, 30, 12, 28, 6), LEAF), (rrect(14, 48, 30, 10, 5), LEAF), (rrect(74, 24, 12, 26, 6), LEAF), (rrect(56, 40, 30, 10, 5), LEAF), ('M28 72L72 72L66 98L34 98Z', CORAL), (at('flower', 42, 2, 16), PINK)] + eyes(50, 34, 10, 2),
    'cup': [('M68 40C96 34 96 74 66 70L68 62C82 64 82 46 68 50Z', SEA), ('M14 34L74 34L70 80C69 90 62 94 54 94L34 94C26 94 19 90 18 80Z', SEA), (ellipse(44, 34, 30, 7), CREAM), (ellipse(44, 35, 25, 4.5), '#8A5A3C'), ('M34 22C28 14 40 12 34 4L38 4C46 12 34 14 40 22Z', SKY), ('M50 22C44 14 56 12 50 4L54 4C62 12 50 14 56 22Z', SKY)] + eyes(44, 60) + [smile(44, 66, 6)],
    'lemon': [('M6 50C12 24 32 12 54 14C72 14 84 26 88 40L98 48L90 58C84 78 66 88 48 86C28 86 12 74 6 50Z', SUN), ('M52 14C54 2 70 0 82 4C78 16 64 20 52 14Z', LEAF)] + eyes(46, 48) + [smile(46, 55, 6)],
    'cherry': [('M34 60C36 36 50 18 74 6L77 10C56 24 42 40 39 62Z', LEAF), ('M66 62C70 40 72 22 74 6L78 8C78 26 76 44 71 64Z', LEAF), ('M74 6C84 0 96 6 98 18C86 20 76 16 74 6Z', LEAF), (circle(30, 74, 21), CORAL), (circle(70, 78, 19), CORAL), (circle(23, 67, 4), PINK), (circle(64, 72, 4), PINK)],
    'fish': [('M66 50L96 24C100 40 100 60 96 76Z', CORAL), (ellipse(42, 50, 38, 26), CORAL), ('M40 24C48 10 62 12 66 20L56 32Z', SUN), (circle(24, 44, 6), WHITE), (circle(23, 44, 3), INK), ('M44 34C52 42 52 58 44 66C48 56 48 44 44 34Z', SUN), ('M56 34C64 42 64 58 56 66C60 56 60 44 56 34Z', SUN)],
    'shell': [('M50 92C20 80 2 52 8 28C16 8 34 6 50 6C66 6 84 8 92 28C98 52 80 80 50 92Z', PINK), (bar(50, 90, 50, 14, 3), CORAL), (bar(48, 90, 28, 18, 3), CORAL), (bar(52, 90, 72, 18, 3), CORAL), (bar(46, 88, 14, 34, 3), CORAL), (bar(54, 88, 86, 34, 3), CORAL), (rrect(36, 84, 28, 12, 6), CORAL)],
    'whale': [('M4 58C4 32 28 22 50 26C68 30 78 44 82 40C72 32 74 20 78 16C84 18 88 22 89 28C92 22 96 18 100 18C100 32 96 40 90 44C90 72 72 88 46 88C22 88 4 78 4 58Z', SEA), ('M8 66C20 78 48 78 62 66C62 82 44 88 34 87C20 86 10 78 8 66Z', CREAM), (circle(24, 54, 3), INK), ('M34 20C26 8 40 6 36 0L42 2C46 8 34 12 40 20Z', SKY)],
    'waves': [('M0 34C12 14 24 14 34 30C44 46 54 46 66 30C76 14 88 14 100 34L100 50C88 32 76 32 66 48C54 64 44 64 34 48C24 32 12 32 0 50Z', SEA), ('M0 64C12 44 24 44 34 60C44 76 54 76 66 60C76 44 88 44 100 64L100 80C88 62 76 62 66 78C54 94 44 94 34 78C24 62 12 62 0 80Z', SKY)],
    'heart': [(at('heart', 4, 6, 92, 90), CORAL), (ellipse(27, 28, 8, 6), PINK)],
    'hearts': [(at('heart', 0, 20, 60, 58), CORAL), (at('heart', 48, 2, 40, 38), PINK), (at('heart', 62, 54, 36, 34), SUN)],
    'sparkles': [(at('sparkle', 4, 20, 62), SUN), (at('sparkle', 58, 2, 34), CORAL), (at('sparkle', 60, 62, 30), SEA)],
    'star': [(at('star5', 2, 4, 96, 92), SUN), (circle(37, 60, 4), CORAL), (circle(63, 60, 4), CORAL)] + eyes(50, 51) + [smile(50, 58, 6)],
    'bow': [('M50 50C34 20 8 14 6 30C4 50 4 62 8 74C16 84 36 74 50 50Z', PINK), ('M50 50C66 20 92 14 94 30C96 50 96 62 92 74C84 84 64 74 50 50Z', PINK), (rrect(41, 38, 18, 24, 7), CORAL)],
    'balloon': [('M49 74C44 84 56 88 50 100L47 100C52 88 41 84 46 74Z', INK), ('M50 2C72 2 84 18 84 36C84 56 66 70 54 73L58 80L42 80L46 73C34 70 16 56 16 36C16 18 28 2 50 2Z', CORAL), (ellipse(35, 24, 6, 10), PINK)],
    'cake': [(rrect(10, 52, 80, 40, 8), PINK), ('M10 58C10 48 16 44 24 44L76 44C84 44 90 48 90 58C84 72 78 72 72 60C66 72 58 72 52 60C46 72 38 72 32 60C24 72 14 70 10 58Z', CREAM), (rrect(46, 20, 8, 26, 2), SEA), ('M50 2C58 10 56 18 50 18C44 18 42 10 50 2Z', SUN)],
    'gift': [(rrect(10, 40, 80, 54, 6), SEA), (rrect(4, 28, 92, 18, 5), '#26B5B0'), (rrect(43, 28, 14, 66, 0.1), SUN), ('M50 28C36 28 20 22 24 10C30 0 46 10 50 28Z', SUN), ('M50 28C64 28 80 22 76 10C70 0 54 10 50 28Z', SUN)],
    'mushroom': [('M36 50L64 50C62 66 70 82 66 92C62 98 38 98 34 92C30 82 38 66 36 50Z', CREAM), ('M4 50C4 22 26 4 50 4C74 4 96 22 96 50C96 58 4 58 4 50Z', CORAL), (circle(32, 28, 8), WHITE), (circle(62, 20, 6), WHITE), (circle(74, 40, 7), WHITE)] + eyes(50, 70, 10, 2),
    'paw': [(ellipse(50, 68, 26, 22), INK), (ellipse(16, 42, 10, 13), INK), (ellipse(38, 22, 10, 14), INK), (ellipse(62, 22, 10, 14), INK), (ellipse(84, 42, 10, 13), INK)],
    'calf': [('M22 26C8 18 2 26 4 34C8 44 20 44 26 38Z', '#C98E6B'), ('M78 26C92 18 98 26 96 34C92 44 80 44 74 38Z', '#C98E6B'), ('M50 10C74 10 82 28 80 50C78 78 66 94 50 94C34 94 22 78 20 50C18 28 26 10 50 10Z', WHITE), ('M50 10C74 10 82 28 80 50C66 52 54 40 50 10Z', INK), (ellipse(50, 76, 23, 17), PINK), (circle(42, 74, 3), INK), (circle(58, 74, 3), INK), (circle(36, 46, 4), INK), (circle(65, 46, 4), WHITE)],
    'planet': [(circle(50, 50, 30), CORAL), ('M30 34C44 40 60 36 72 30C76 34 78 40 79 44C62 50 40 50 22 44Z', SUN), ('M8 68C0 58 14 52 24 48L25 54C14 60 14 66 30 64C56 60 84 46 88 36C90 30 82 30 74 32L71 27C84 22 98 22 97 34C94 52 22 86 8 68Z', INK)],
    'camera': [(rrect(4, 24, 92, 64, 12), INK), (rrect(32, 12, 36, 20, 6), INK), (circle(50, 56, 23), SKY), (circle(50, 56, 14), SEA), (circle(44, 50, 4), WHITE), (circle(82, 38, 4), CORAL)],
    'pencil': [('M8 92L14 68L72 10C78 4 96 22 90 28L32 86Z', SUN), ('M8 92L14 68L32 86Z', CREAM), ('M8 92L11 80L20 89Z', INK), ('M72 10C78 4 96 22 90 28L82 36L64 18Z', PINK)],
    'eye': [('M2 50C18 24 34 16 50 16C66 16 82 24 98 50C82 76 66 84 50 84C34 84 18 76 2 50Z', WHITE), (circle(50, 50, 22), SEA), (circle(50, 50, 11), INK), (circle(57, 43, 5), WHITE)],
    'check': [(circle(50, 50, 48), LEAF), ('M26 52L36 42L46 54L68 30L77 39L46 72Z', WHITE)],
    'stamp': [(at('seal', 2, 2, 96), CORAL), (circle(50, 50, 35), CREAM), (at('heart', 32, 34, 36, 34), CORAL)],
    'scribble': [('M2 60C10 20 22 20 24 50C26 78 34 78 38 48C42 18 52 18 54 48C56 78 64 78 68 48C72 20 84 22 98 48L93 52C84 34 78 34 74 52C68 90 52 90 48 52C46 36 46 36 44 52C38 90 22 88 18 52C16 36 14 40 8 62Z', INK)],
    'under': [('M2 46C34 30 66 30 98 40L96 46C70 42 50 44 34 52C54 50 72 52 86 60L84 66C60 58 36 60 14 68L12 62C20 56 30 50 40 46C28 46 16 49 4 54Z', CORAL)],
    'loop': [('M2 82C30 78 56 58 58 38C60 20 42 18 40 34C38 56 66 62 84 40L76 36L98 22L98 48L90 44C66 74 30 62 34 32C38 8 68 10 65 40C62 66 34 86 4 88Z', INK)],
}

def write(out: Path):
    (out / 'shapes.json').write_text(json.dumps(SHAPES, separators=(',', ':')))
    (out / 'stickers.json').write_text(json.dumps({k: [[d, c] for d, c in v] for k, v in STICKERS.items()}, separators=(',', ':')))
    return len(SHAPES), len(STICKERS)
