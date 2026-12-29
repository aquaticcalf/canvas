"""Draws the brand: the calf in the sea. One drawing feeds the app, the launcher icon and docs/brand.
usage: brand.py    (writes app/assets/brand.json, android/res and docs/brand)"""
import json, math, re
from pathlib import Path
root = Path(__file__).resolve().parent.parent

INK, MILK, NOSE, NOSTRIL, TAG, DEEP, REEF, SEA, FOAM = '#0B1720', '#FFFFFF', '#FF9DB4', '#E5708D', '#FFC91F', '#0B4DDB', '#0A43C2', '#3F86FF', '#8FD0FF'
n = lambda v: ('%.2f' % v).rstrip('0').rstrip('.')
def oval(x, y, rx, ry): return f'M{n(x+rx)} {n(y)}A{n(rx)} {n(ry)} 0 1 1 {n(x-rx)} {n(y)}A{n(rx)} {n(ry)} 0 1 1 {n(x+rx)} {n(y)}Z'
def bar(x, y, w, h, r): return f'M{n(x+r)} {n(y)}L{n(x+w-r)} {n(y)}A{r} {r} 0 0 1 {n(x+w)} {n(y+r)}L{n(x+w)} {n(y+h-r)}A{r} {r} 0 0 1 {n(x+w-r)} {n(y+h)}L{n(x+r)} {n(y+h)}A{r} {r} 0 0 1 {n(x)} {n(y+h-r)}L{n(x)} {n(y+r)}A{r} {r} 0 0 1 {n(x+r)} {n(y)}Z'
def put(d, k, dx, dy):
    """Scales and moves a path. Arcs keep their flags."""
    out = []
    for c, rest in re.findall(r'([MLCAZ])([^MLCAZ]*)', d):
        a = [float(t) for t in rest.split()]
        if c == 'A':
            a = [a[0] * k, a[1] * k, a[2], a[3], a[4], a[5] * k + dx, a[6] * k + dy]
        else: a = [v * k + (dx if i % 2 == 0 else dy) for i, v in enumerate(a)]
        out.append(c + ' '.join(map(n, a)))
    return ''.join(out)
def placed(pieces, k, dx, dy): return [(put(d, k, dx, dy), c) for d, c in pieces]
def sea(x0, x1, y, high, long, floor):
    """A long, even wave."""
    d, x, up = f'M{n(x0)} {n(y)}', x0, True
    while x < x1:
        e = x + long; to = y - high if up else y
        frm = y if up else y - high
        d += f'C{n(x+long*.5)} {n(frm)} {n(x+long*.5)} {n(to)} {n(e)} {n(to)}'; x, up = e, not up
    return d + f'L{n(x)} {n(floor)}L{n(x0)} {n(floor)}Z'

# The calf's head, in a box of 108. Two ears, one ear tag, one patch, one nose. Nothing else.
CALF = [
    ('M31 44C20 34 9 37 8 44C8 53 22 58 33 54Z', INK),
    ('M77 44C88 34 99 37 100 44C100 53 86 58 75 54Z', MILK),
    ('M86 49L95 47C97 46.6 98.5 48 98.5 50L98.5 62C98.5 64 97 65.5 95 65.5L88 65.5C86 65.5 84.5 64 84.5 62L84.5 51C84.5 50 85 49.2 86 49Z', TAG),
    ('M54 20C72 20 81 31 80 47C79 60 77 72 74 84L34 84C31 72 29 60 28 47C27 31 36 20 54 20Z', MILK),
    ('M50 20.1C34 21 27 31 28 47C28.4 53 29 58 30 62C39 66 49 61 50 50C51 41 56 38 57 31C57.6 26 55 21 50 20.1Z', INK),
    ('M54 60C69 60 79 66 79 76C79 87 68 92 54 92C40 92 29 87 29 76C29 66 39 60 54 60Z', NOSE),
    (oval(43.8, 72, 3.2, 4), NOSTRIL), (oval(64.2, 72, 3.2, 4), NOSTRIL),
    (oval(40.3, 49, 4.2, 4.8), MILK), (oval(67.7, 49, 4.2, 4.8), INK)]
def lean(d, deg, cx, cy):
    """Turns a path made of straight lines."""
    a = math.radians(deg)
    return re.sub(r'(-?[\d.]+) (-?[\d.]+)', lambda m: (lambda x, y: f'{n(cx + x * math.cos(a) - y * math.sin(a))} {n(cy + x * math.sin(a) + y * math.cos(a))}')(float(m[1]) - cx, float(m[2]) - cy), d)
# A pencil, carried like a snorkel. It leans behind the ear.
PENCIL = [(lean(d, -9, 18, 80), c) for d, c in [('M12 6L24 6L24 78L12 78Z', TAG), ('M12 6L16 6L16 78L12 78Z', '#E9AE00'), ('M12 6L18 -10L24 6Z', '#FFE7C7'), ('M15.75 -4L18 -10L20.25 -4Z', INK)]]
PATCHES = ['M8 22C22 2 52 8 58 26C64 44 48 48 42 62C36 76 12 74 6 56C2 44 0 34 8 22Z', 'M10 30C18 8 44 0 62 14C80 28 74 50 56 54C44 57 38 70 22 66C4 62 2 48 10 30Z']

# The launcher icon: the middle 72 always show, so the calf stays inside.
icon = placed(CALF, .8, 54 - 54 * .8, 57 - 56 * .8) + [(sea(-9, 117, 88, 9, 21, 110), SEA)]
one = [(put(d, .8, 54 - 54 * .8, 57 - 56 * .8), c) for d, c in CALF]

SCENES = {
    # Hangs on the right, its sea runs on to the left for as long as it has to.
    'welcome': (360, 200, 'right', [(put(PATCHES[0], 1.5, 128, -46), REEF), (put(PATCHES[1], 1.7, -30, 96), REEF), (put(PATCHES[1], 1.1, 306, 10), REEF), (sea(-1500, 420, 168, 14, 44, 210), SEA)]
        + placed(PENCIL + CALF, 1.3, 206, 62) + [(sea(-1480, 440, 178, 13, 38, 210), FOAM)]),
    'calf': (108, 108, 'middle', [(oval(54, 54, 54, 54), DEEP), (put(PATCHES[0], .5, 66, 4), REEF)] + placed(PENCIL + CALF, .84, 9, 17) + [('M7 81C14 74 22 74 30 80C38 86 46 86 54 80C62 74 70 74 78 80C86 86 94 86 101 81C92 97 75 108 54 108C33 108 16 97 7 81Z', FOAM)]),
    'under': (108, 108, 'middle', [(oval(54, 54, 54, 54), DEEP), (put(PATCHES[1], .5, 10, 4), REEF)] + placed(PENCIL + CALF, .84, 9, 11) + [('M.6 60C8 54 16 54 24 60C34 67 44 67 54 60C64 53 74 53 84 60C92 65 99 65 107.6 60C105 87 82 108 54 108C26 108 3 87 .6 60Z', FOAM)]),
    'mark': (108, 108, 'middle', icon),
}
def main():
    (root / 'app/assets/brand.json').write_text(json.dumps({k: {'w': w, 'h': h, 'at': at, 'of': [[d, c] for d, c in p]} for k, (w, h, at, p) in SCENES.items()}, separators=(',', ':')))

    def vector(pieces, note):
        paths = '\n'.join(f'  <path android:fillColor="{c}" android:pathData="{d}"/>' for d, c in pieces)
        return f'<!-- {note} Made by tools/brand.py. -->\n<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">\n{paths}\n</vector>\n'
    res = root / 'android/res'
    (res / 'drawable/mark.xml').write_text(vector(icon, 'The calf in the sea.'))
    # One colour, for launchers that tint icons: what is see-through is cut out of the head.
    cut = one[3][0] + one[4][0] + one[5][0]
    line = [(one[0][0], '#FFFFFF'), (one[1][0], '#FFFFFF'), (one[3][0] + one[4][0] + one[9][0], '#FFFFFF'), (one[8][0], '#FFFFFF'), (put(sea(-9, 117, 92, 9, 21, 110), 1, 0, 0), '#FFFFFF')]
    text = vector(line, 'The mark in one colour.').replace(line[2][0] + '"/>', line[2][0] + '" android:fillType="evenOdd"/>')
    (res / 'drawable/mark_line.xml').write_text(text)

    def svg(w, h, pieces, back='', r=0):
        clip = f'<clipPath id="c"><rect width="{w}" height="{h}" rx="{r}"/></clipPath><g clip-path="url(#c)">'
        return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {w} {h}">{clip}' + (f'<rect width="{w}" height="{h}" fill="{back}"/>' if back else '') + ''.join(f'<path fill="{c}" d="{d}"/>' for d, c in pieces) + '</g></svg>\n'
    docs = root / 'docs/brand'; docs.mkdir(parents=True, exist_ok=True)
    (docs / 'mark.svg').write_text(svg(108, 108, icon, DEEP, 26))
    for k in ('welcome', 'calf', 'under'):
        w, h, _, p = SCENES[k]; (docs / f'{k}.svg').write_text(svg(w, h, p, DEEP if k == 'welcome' else '', 24 if k == 'welcome' else 0))

if __name__ == '__main__': main()
