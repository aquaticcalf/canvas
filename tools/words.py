#!/usr/bin/env python3
"""Packs CMUdict and the voices of Kitten TTS into small files for the app.

    tools/words.py cmudict.dict voices.npz

Every sound of a word becomes one letter, and a 1 or 2 after it says where the stress is."""
import re, sys, numpy as np
VOWELS = dict(zip('AA AE AH AO AW AY EH ER EY IH IY OW OY UH UW'.split(), 'ABCDEFGHIJKLMNO'))
REST = dict(zip('B CH D DH F G HH JH K L M N NG P R S SH T TH V W Y Z ZH'.split(), 'bcdefghijklmnopqrstuvwxy'))
words = {}
for line in open(sys.argv[1], encoding='utf-8'):
    part = line.split('#')[0].split()
    if not part or not re.fullmatch(r"[a-z']+", part[0]): continue
    code = ''
    for p in part[1:]:
        name, stress = re.fullmatch(r'([A-Z]+)(\d?)', p).groups()
        code += VOWELS[name] + (stress if stress in ('1', '2') else '') if name in VOWELS else REST[name]
    words[part[0]] = code
with open('app/assets/models/words.txt', 'w') as f:
    for w in sorted(words): f.write(f'{w} {words[w]}\n')
v = np.load(sys.argv[2])
with open('app/assets/models/voices.bin', 'wb') as f:
    for n in range(2, 6):
        for k in 'fm': f.write(v[f'expr-voice-{n}-{k}'].astype('<f4').tobytes())
print(len(words), 'words')
