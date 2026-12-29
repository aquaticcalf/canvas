"""Checks a sticker pack against WhatsApp's rules (github.com/WhatsApp/stickers).
usage: pack.py <folder>    needs Pillow and ffmpeg"""
import struct, subprocess, sys
from pathlib import Path
from PIL import Image
at, wrong = Path(sys.argv[1]), []
def need(ok, what): ok or wrong.append(what)
for f in sorted(at.glob('*.webp')):
    im = Image.open(f); n = getattr(im, 'n_frames', 1); size = f.stat().st_size; waits = []
    need(im.size == (512, 512), f'{f.name} is {im.size}'); need(size <= (500 if n > 1 else 100) * 1024, f'{f.name} has {size} bytes')
    for i in range(n): im.seek(i); im.load(); waits.append(im.info.get('duration', 0))
    if n > 1: need(min(waits) >= 8, f'{f.name} has a frame of {min(waits)} ms'); need(sum(waits) <= 10000, f'{f.name} takes {sum(waits)} ms')
    print(f.name, n, 'frames', sum(waits), 'ms', size // 1024, 'KB', im.mode)
for f in sorted(at.glob('*.opus')):
    b, pages, i = f.read_bytes(), [], 0
    while i < len(b):
        need(b[i:i + 4] == b'OggS', f'{f.name}: no page at {i}'); granule, serial, seq = struct.unpack_from('<qII', b, i + 6); n = b[i + 26]; pages.append((granule, seq, b[i + 5])); i += 27 + n + sum(b[i + 27:i + 27 + n])
    need([p[1] for p in pages] == list(range(len(pages))), f'{f.name}: pages are missing'); need(pages[-1][2] & 4, f'{f.name}: no end'); need(all(a[0] <= c[0] for a, c in zip(pages, pages[1:])), f'{f.name}: time runs backwards')
    head = b[b.index(b'OpusHead'):]; need(head[9] == 1, f'{f.name} is not mono')
    out = subprocess.run(['ffmpeg', '-v', 'warning', '-i', str(f), '-f', 's16le', '-ar', '48000', '-'], capture_output=True); need(not out.stderr, f'{f.name}: {out.stderr.decode()[:200]}')
    long = len(out.stdout) / 96000; need(len(b) <= 256 * 1024 and long <= 10.05, f'{f.name}: {len(b)} bytes, {long} s'); print(f.name, round(long, 3), 's', len(b) // 1024, 'KB')
tray = at / 'tray.png'; need(Image.open(tray).size == (96, 96) and tray.stat().st_size <= 50 * 1024, 'tray.png')
print('\n'.join(wrong) or 'ok: WhatsApp takes this'); sys.exit(bool(wrong))
