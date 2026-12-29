"""Plays the app's own music and sounds into app/assets/tunes. They are made here from nothing, so anyone may use them for anything.
usage: tunes.py   needs numpy and ffmpeg"""
import subprocess, sys
from pathlib import Path
import numpy as np
R = 48000
out = Path(__file__).resolve().parent.parent / 'app/assets/tunes'
rng = np.random.default_rng(7)
hz = lambda n: 440 * 2 ** ((n - 69) / 12)

def env(n, a, d, hold=0.0):
    t = np.arange(n) / R
    return np.minimum(1, t / a) * np.exp(-np.maximum(0, t - hold) / d)
def tone(note, sec, kind='pluck', soft=1.0):
    n = int(sec * R); t = np.arange(n) / R; f = hz(note)
    if kind == 'pluck': w = sum(np.sin(2 * np.pi * f * k * t) * np.exp(-t * (2.5 + 2.2 * k)) / k ** 1.3 for k in range(1, 9)); return w * np.minimum(1, t / .003)
    if kind == 'bell': return sum(a * np.sin(2 * np.pi * f * m * t) * np.exp(-t * d) for m, a, d in ((1, 1, 2), (2.76, .35, 5), (5.4, .15, 9))) * np.minimum(1, t / .002)
    if kind == 'keys': return (np.sin(2 * np.pi * f * t + 1.4 * np.exp(-t * 6) * np.sin(2 * np.pi * f * t)) + .3 * np.sin(4 * np.pi * f * t)) * env(n, .006, .9)
    if kind == 'pad': return sum(np.sin(2 * np.pi * f * d * t + p) + .3 * np.sin(4 * np.pi * f * d * t) for d, p in ((.997, 0), (1, 1), (1.004, 2))) / 3 * np.clip(np.minimum(t / .5, (sec - t) / .5), 0, 1)
    if kind == 'bass': return np.tanh(1.6 * (np.sin(2 * np.pi * f * t) + .4 * np.sin(4 * np.pi * f * t))) * np.clip(np.minimum(t / .008, (sec - t) / .04), 0, 1) * np.exp(-t * 1.5)
    if kind == 'lead': return np.tanh(2 * sum(np.sin(2 * np.pi * f * k * t) / k for k in (1, 3, 5, 7))) * .6 * np.clip(np.minimum(t / .01, (sec - t) / .06), 0, 1)
def kick(): t = np.arange(int(.28 * R)) / R; return np.sin(2 * np.pi * (48 * t + 22 * (1 - np.exp(-t * 32)) / 8)) * np.exp(-t * 11)
def noise(sec, d, low=0): n = int(sec * R); w = rng.standard_normal(n); w = np.diff(w, prepend=0) if not low else np.convolve(w, np.ones(low) / low, 'same') * low ** .5; return w * np.exp(-np.arange(n) / R / d) * .5
hat = lambda: noise(.06, .014); snare = lambda: noise(.2, .05, 3) * .9 + np.pad(tone(50, .1, 'bass') * .4, (0, int(.1 * R))); clap = lambda: noise(.18, .045, 4)
def shake(): return noise(.09, .03) * .6

class Song:
    """A loop: what rings over the end comes back in at the start, so it goes round without a seam."""
    def __init__(s, bpm, bars, swing=0.0): s.step = 60 / bpm / 4; s.n = int(round(bars * 16 * s.step * R)); s.l = np.zeros(s.n); s.r = np.zeros(s.n); s.swing = swing
    def put(s, at, w, v=1.0, pan=0.0):
        i = int((at + (s.swing if int(at) % 2 else 0)) * s.step * R)
        for k in range(0, len(w), s.n):
            p = w[k:k + s.n]; ix = (i + np.arange(len(p))) % s.n
            s.l[ix] += p * v * (1 - max(0, pan)); s.r[ix] += p * v * (1 + min(0, pan))
    def room(s, amount):
        for ms, g in ((89, .5), (137, .4), (211, .3), (307, .2)): d = int(ms * R / 1000); a, b = np.roll(s.r, d), np.roll(s.l, d); s.l, s.r = s.l + a * g * amount, s.r + b * g * amount
    def save(s, name): save(name, np.stack([s.l, s.r], 1))
def save(name, w):
    w = w / np.abs(w).max() * .8
    subprocess.run(['ffmpeg', '-v', 'error', '-y', '-f', 'f32le', '-ar', str(R), '-ac', str(w.shape[1]), '-i', '-', '-c:a', 'libopus', '-b:a', '80k' if w.shape[1] == 2 else '56k', '-fflags', '+bitexact', '-map_metadata', '-1', str(out / f'{name}.ogg')], input=w.astype('<f4').tobytes(), check=True)

def sunny():
    s = Song(112, 8, .12); chords = [(60, 64, 67), (67, 71, 74), (69, 72, 76), (65, 69, 72)] * 2; tune = [76, 0, 79, 76, 0, 74, 72, 0, 74, 0, 76, 0, 74, 72, 71, 0]
    for b, c in enumerate(chords):
        for k in (0, 3, 6, 8, 11, 14):
            for i, n in enumerate(c): s.put(b * 16 + k + i * .12, tone(n, 1.0), .16, .3 * (i - 1))
        for k in (0, 6, 8, 14): s.put(b * 16 + k, tone(c[0] - 24, .3, 'bass'), .4)
        for k in range(16): s.put(b * 16 + k, shake(), .12 if k % 2 else .06, .4)
        for k in (4, 12): s.put(b * 16 + k, clap(), .3)
        for k in (0, 8): s.put(b * 16 + k, kick(), .55)
        if b >= 4 or b % 2: [s.put(b * 16 + k, tone(n, .9, 'bell'), .14, -.3) for k, n in enumerate(tune) if n]
    s.room(.25); s.save('sunny')
def cozy():
    s = Song(78, 8, .3); chords = [(57, 60, 64, 67, 71), (62, 65, 69, 72, 76), (55, 59, 62, 65, 69), (60, 64, 67, 71, 74)] * 2; tune = {0: 76, 3: 74, 6: 72, 10: 69, 12: 71}
    for b, c in enumerate(chords):
        for k in (0, 7, 10): [s.put(b * 16 + k + i * .15, tone(n, 1.8, 'keys'), .12, .2 * (i - 2)) for i, n in enumerate(c)]
        for k in (0, 10): s.put(b * 16 + k, tone(c[0] - 24, .5, 'bass'), .42); s.put(b * 16 + k, kick(), .5)
        for k in (4, 12): s.put(b * 16 + k, snare(), .22)
        for k in range(0, 16, 2): s.put(b * 16 + k, hat(), .09, .3)
        if b % 2: [s.put(b * 16 + k, tone(n, 1.4, 'keys'), .12, -.3) for k, n in tune.items()]
    dust = rng.standard_normal(s.n) * (rng.random(s.n) > .9996); s.l += dust * .05; s.r += np.roll(dust, 999) * .05; s.room(.35); s.save('cozy')
def bounce():
    s = Song(124, 8); roots = [45, 45, 41, 43] * 2
    for b, n in enumerate(roots):
        for k in range(0, 16, 4): s.put(b * 16 + k, kick(), .8); s.put(b * 16 + k + 2, hat(), .22, .2)
        for k in (4, 12): s.put(b * 16 + k, clap(), .35)
        for k in (2, 3, 6, 10, 11, 14): s.put(b * 16 + k, tone(n - 12 + (12 if k in (3, 11) else 0), .16, 'bass'), .5)
        for k in (0, 3, 6, 9, 12, 14): [s.put(b * 16 + k, tone(n + 12 + i, .22, 'lead'), .07, .4 * j) for i, j in ((3 if n == 45 else 4, -1), (7, 0), (12, 1))]
        if b >= 4: [s.put(b * 16 + k, tone(m, .2, 'lead'), .1, -.2) for k, m in ((0, 81), (2, 79), (4, 76), (7, 79), (10, 76), (12, 74), (14, 72))]
    s.room(.18); s.save('bounce')
def dreamy():
    s = Song(66, 6); chords = [(53, 60, 64, 69), (55, 62, 67, 71), (52, 59, 64, 67), (57, 60, 64, 72), (53, 60, 65, 69), (55, 59, 62, 67)]
    for b, c in enumerate(chords):
        for i, n in enumerate(c): s.put(b * 16 - 1, tone(n, 18 * s.step, 'pad'), .16, .3 * (i - 1.5))
        for k in range(0, 16, 2): s.put(b * 16 + k, tone(c[1:][(k // 2 * 2 + b) % 3] + 12 + 12 * (k % 8 == 4), 2.6, 'bell'), .08, .6 * np.sin(k + b))
        s.put(b * 16, tone(c[0] - 12, 2.5, 'bass'), .2)
    s.room(.6); s.save('dreamy')
def strut():
    s = Song(96, 8, .15); riff = [(0, 40), (3, 40), (4, 43), (6, 45), (8, 40), (11, 47), (12, 45), (14, 43)]
    for b in range(8):
        for k, n in riff: s.put(b * 16 + k, tone(n - (5 if b % 4 == 2 else 0), .2, 'bass'), .55)
        for k in (0, 7, 10): s.put(b * 16 + k, kick(), .75)
        for k in (4, 12): s.put(b * 16 + k, snare(), .45)
        for k in range(16): s.put(b * 16 + k, hat(), .16 if k % 4 == 2 else .07, -.3)
        for k in (2, 5, 10, 13): [s.put(b * 16 + k, tone(n - (5 if b % 4 == 2 else 0), .12, 'keys'), .16, .5) for n in (64, 67, 71, 74)]
        if b in (3, 7): [s.put(b * 16 + k, tone(n, .25, 'lead'), .12) for k, n in ((8, 76), (10, 74), (11, 71), (12, 67), (14, 69))]
    s.room(.2); s.save('strut')
def one(name, w): save(name, w[:, None])
def effects():
    t = lambda s: np.arange(int(s * R)) / R
    x = t(.14); one('pop', np.sin(2 * np.pi * (320 * x + 2200 * x ** 2)) * np.exp(-x * 34))
    x = t(.55); w = np.convolve(rng.standard_normal(len(x)), np.ones(9) / 9, 'same'); one('whoosh', w * np.sin(np.pi * x / .55) ** 3 * (1 + np.sin(2 * np.pi * 900 * x ** 2)))
    one('ding', tone(88, 1.4, 'bell'))
    one('tada', np.concatenate([sum(tone(n, .16, 'lead') for n in (67, 71, 74)), sum(tone(n, .9, 'lead') * np.exp(-np.arange(int(.9 * R)) / R * 3) for n in (72, 76, 79, 84))]))
    x = t(.5); one('boing', np.sin(2 * np.pi * (170 * x + 9 * np.sin(2 * np.pi * 13 * x) * np.exp(-x * 5))) * np.exp(-x * 6))
    x = t(.05); one('click', rng.standard_normal(len(x)) * np.exp(-x * 220) + np.sin(2 * np.pi * 1800 * x) * np.exp(-x * 160))
    x = t(1.3); f = 150 + 70 * np.sin(np.pi * np.clip(x / 1.1, 0, 1)) - 25 * x; p = 2 * np.pi * np.cumsum(f) / R
    moo = sum(np.sin(p * k) * a for k, a in ((1, 1), (2, .9), (3, .7), (4, .35), (5, .2), (6, .12))); one('moo', np.tanh(moo * .9) * np.clip(np.minimum(x / .12, (1.3 - x) / .3), 0, 1))
    x = t(1.1); one('drumroll', sum(np.pad(snare(), (int(i * .045 * R), int(1.4 * R) - int(i * .045 * R) - len(snare())))[:int(1.4 * R)] * (.3 + i / 24) for i in range(24)))
out.mkdir(parents=True, exist_ok=True)
for f in (sunny, cozy, bounce, dreamy, strut, effects): f()
print(*(f'{p.name} {p.stat().st_size // 1024}K' for p in sorted(out.glob('*.ogg'))))
