"""Keeps the design system honest. Screens may only use what app/src/system.blood gives them.
usage: system.py    (tools/build.sh runs it before every check)"""
import re, sys
from pathlib import Path
src = Path(__file__).resolve().parent.parent / 'app/src'
SPACE = {0.0, 1.0, 2.0}  # hairlines and rings
RULES = [
    (r'native\.rgb\(|native\.WHITE|native\.BLACK|native\.Color \{', 'a color of its own. Use a role from Look, or a brand color'),
    (r'\b(font_size|line_height|letter_spacing|weight):', 'a text style of its own. Use a Role'),
    (r'native\.Motion \{', 'a motion of its own'),
    (r'v\.font\(', 'a font of its own. Use a Role'),
]
NUMBER = re.compile(r'\b(padding(?:_\w+)?|margin(?:_\w+)?|gap|radius(?:_\w+)?|shadow_\w+): (-?[\d.]+)(?=[ ,}])')
wrong = []
for f in sorted(src.glob('*.blood')):
    if f.name in ('system.blood', 'catalog.blood') or f.name.endswith('_tests.blood'): continue
    for i, line in enumerate(f.read_text().splitlines(), 1):
        code = line.split('//')[0]
        for rule, why in RULES:
            if re.search(rule, code) and not (f.name == 'model.blood' or f.name == 'state.blood'): wrong.append(f'{f.name}:{i}: {why}')
        if f.name in ('model.blood', 'state.blood'): continue
        for name, n in NUMBER.findall(code):
            if float(n) not in SPACE: wrong.append(f'{f.name}:{i}: {name}: {n}. Use XS, S, M, L, XL, XXL or an R_ corner')

# Words have to be readable: 4.5 to 1 for text, by day and by night.
def lum(c):
    v = [((c >> s & 255) / 255) for s in (16, 8, 0)]
    v = [x / 12.92 if x <= .03928 else ((x + .055) / 1.055) ** 2.4 for x in v]
    return .2126 * v[0] + .7152 * v[1] + .0722 * v[2]
def contrast(a, b):
    a, b = sorted((lum(a), lum(b)), reverse=True); return (a + .05) / (b + .05)
text = (src / 'system.blood').read_text()
brand = {k: int(v, 16) for k, v in re.findall(r'const (\w+): native\.Color = native\.rgb\((0x\w+)\)', text)}
for name, block in zip(('night', 'day'), re.findall(r'Look \{\n\s+dark\n(.*?)\n\s+\}', text, re.S)):
    c = {k: brand.get(v) if v in brand else int(re.search(r'0x\w+', v)[0], 16) for k, v in re.findall(r'(\w+): (\S+)', block)}
    for front, backs in {'ink': ('ground', 'surface', 'well', 'tint'), 'soft': ('ground', 'surface', 'well'), 'act': ('ground', 'surface', 'tint'), 'on_act': ('act',), 'on_prime': ('prime',), 'danger': ('ground', 'surface'), 'on_danger': ('danger',)}.items():
        for back in backs:
            k = contrast(c[front], c[back])
            if k < 4.5: wrong.append(f'system.blood: {front} on {back} is {k:.1f} to 1 by {name}. It needs 4.5')
print('\n'.join(wrong) or 'ok: system'); sys.exit(bool(wrong))
