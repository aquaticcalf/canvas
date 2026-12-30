"""Builds app/assets from npm packages and models that were downloaded first.
usage: assets.py <folder with unpacked npm packages> <folder with onnx models>"""
import json, sys, shutil
from pathlib import Path
from fontTools.ttLib import TTFont
sys.path.insert(0, str(Path(__file__).parent))
import art
npm, models = Path(sys.argv[1]), Path(sys.argv[2])
out = Path(__file__).resolve().parent.parent / 'app/assets'
(out / 'fonts').mkdir(parents=True, exist_ok=True); (out / 'models').mkdir(exist_ok=True)
# Gabarito and Figtree are the app's own voice. The rest are for designs.
FONTS = {'gabarito': (600, 700, 800), 'figtree': (400, 500, 600, 700), 'inter': (400, 500, 600, 700), 'bricolage-grotesque': (400, 700, 800), 'poppins': (400, 700), 'manrope': (400, 800), 'space-grotesk': (400, 700), 'syne': (400, 800), 'unbounded': (400, 800), 'fredoka': (400, 700),
  'oswald': (400, 700), 'anton': (400,), 'bebas-neue': (400,), 'archivo-black': (400,), 'dm-serif-display': (400,), 'playfair-display': (400, 700), 'abril-fatface': (400,), 'lora': (400, 700), 'cormorant-garamond': (400, 700),
  'pacifico': (400,), 'lobster': (400,), 'caveat': (400, 700), 'dancing-script': (400, 700), 'permanent-marker': (400,), 'righteous': (400,), 'shrikhand': (400,), 'bangers': (400,), 'monoton': (400,), 'space-mono': (400, 700), 'press-start-2p': (400,)}
notice = []
for name, weights in FONTS.items():
    package = next(npm.glob(f'fontsource-{name}-[0-9]*')) / 'package'
    for w in weights:
        font = TTFont(package / f'files/{name}-latin-{w}-normal.woff2'); font.flavor = None
        font.save(out / f'fonts/{name}-{w}.ttf')
    notice.append(f'== {name}\n' + (package / 'LICENSE').read_text())
(out / 'FONT-LICENSES.txt').write_text('\n\n'.join(notice))
ICONS = '''play pause film video mic circle-stop audio-lines volume-2 volume-x gauge timer sticker swatch-book folder-plus folder-input upload clapperboard scissors-line-dashed activity list-music message-circle image-play split
arrow-left arrow-right undo-2 redo-2 layers share-2 share plus search house layout-template type image shapes pencil palette scaling copy trash lock lock-open eye eye-off crop sliders-horizontal wand-sparkles sparkles
eraser scissors blend droplet contrast sun thermometer chevron-up chevron-down chevron-right chevron-left x check ellipsis ellipsis-vertical folder folder-open download file-text
text-align-start text-align-center text-align-end align-start-vertical align-center-vertical align-end-vertical align-start-horizontal align-center-horizontal align-end-horizontal align-horizontal-space-around align-vertical-space-around
italic underline case-upper a-large-small move group ungroup square circle spline face-slightly-smiling frame grid-2x2 camera pipette brush highlighter pen-tool minus replace bring-to-front send-to-back arrow-up arrow-down
rotate-ccw rotate-cw radius square-dashed-mouse-pointer mouse-pointer-click hard-drive shield-check qr-code list clipboard-paste paintbrush maximize files zap heart star smartphone square-user-round presentation mail badge ticket
circle-plus circle-minus rows-3 move-horizontal pencil-line image-plus text-cursor grip-vertical moon coffee leaf file-image refresh-cw focus aperture box wallpaper settings
snowflake route diamond drum mic-vocal captions ear tag lightbulb notebook-pen scroll-text rotate-3d wand paint-bucket audio-waveform bookmark switch-camera images scan-face user-round circle-dot bot baby megaphone phone church repeat-2 between-vertical-start layers-2 scan crosshair orbit hourglass timer-off flashlight zoom-in chart-spline gallery-horizontal-end arrow-down-to-line signature cloud cloud-rain cloud-fog wind sunset cloud-sun flame flower-2 magnet hand shell rainbow move-3d pin footprints ghost columns-3 stamp gem dices disc-3 speech keyboard-music shirt users scan-text file-stack shield image-up spray-can hand-grab lamp move-diagonal blinds repeat infinity crown snail rabbit waves-horizontal building waves-ladder scan-eye copy-plus ticket-check list-checks text-cursor-input piano shuffle pencil-ruler badge-check sheet'''.split()
nodes = json.loads((next(npm.glob('lucide-static-*')) / 'package/icon-nodes.json').read_text())
def path(tag, a):
    g = lambda k, d=0: float(a.get(k, d))
    if tag == 'path': return a['d']
    if tag == 'circle': return art.circle(g('cx'), g('cy'), g('r'))
    if tag == 'ellipse': return art.ellipse(g('cx'), g('cy'), g('rx'), g('ry'))
    if tag == 'line': return f"M{a['x1']} {a['y1']}L{a['x2']} {a['y2']}"
    if tag == 'rect': return art.rrect(g('x'), g('y'), g('width'), g('height'), g('rx', a.get('ry', 0.01)))
    if tag in ('polyline', 'polygon'): return 'M' + a['points'] + ('Z' if tag == 'polygon' else '')
    raise ValueError(tag)
icons, missing = {}, []
for name in ICONS:
    if name in nodes: icons[name] = [path(t, a) for t, a, *_ in nodes[name]]
    else: missing.append(name)
icons |= {'ban': [art.circle(12, 12, 9), 'M5.6 5.6L18.4 18.4'], 'music': ['M9 18L9 5L21 3L21 16', art.circle(6, 18, 3), art.circle(18, 16, 3)], 'flip-x': ['M12 3L12 5', 'M12 9L12 11', 'M12 14L12 16', 'M12 19L12 21', 'M8 6L8 18L2 18Z', 'M16 6L16 18L22 18Z'], 'flip-y': ['M3 12L5 12', 'M9 12L11 12', 'M14 12L16 12', 'M19 12L21 12', 'M6 8L18 8L18 2Z', 'M6 16L18 16L18 22Z'], 'bold': ['M7 4L13 4A4 4 0 0 1 13 12L7 12Z', 'M7 12L14 12A4 4 0 0 1 14 20L7 20Z'], 'half': [art.circle(12, 12, 9), 'M12 3L12 21', 'M12 8L19 8', 'M12 12L20 12', 'M12 16L19 16']}
(out / 'icons.json').write_text(json.dumps(icons, separators=(',', ':')))
shutil.copy(next(npm.glob('lucide-static-*')) / 'package/LICENSE', out / 'ICON-LICENSE.txt')
for src, dst in (('enc.q.onnx', 'sam-encoder.onnx'), ('dec.q.onnx', 'sam-decoder.onnx'), ('u2netp.onnx', 'cutout.onnx')): shutil.copy(models / src, out / 'models' / dst)
print('shapes, stickers', art.write(out), 'icons', len(icons), 'missing', missing)
