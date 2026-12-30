#!/usr/bin/env python3
"""Draws the starting looks. All of them were made for this app. usage: python3 tools/templates.py"""
import json
import pathlib
import re

OUT = pathlib.Path(__file__).resolve().parent.parent / 'app/assets'
INK, CREAM, CORAL, TEAL, SUN = '14263A', 'FFF8EF', 'FF5A3C', '1F9E9A', 'FFC145'


def c(h):
    return int(h, 16) | 0xFF000000 if h else 0


class Page:
    def __init__(self, w, h, color, color2='', angle=180):
        self.w, self.h, self.n, self.layers = w, h, 0, []
        self.look = dict(color=c(color), color2=c(color2), angle=angle)

    def add(self, kind, x, y, w, h, **more):
        self.n += 1
        self.layers.append(dict(id=self.n, kind=kind, x=x * self.w, y=y * self.h, w=w * self.w, h=h * (self.w if kind != 'band' else self.h), **more))
        return self

    def text(self, words, x, y, size, font, fill=INK, w=.84, **more):
        if 'effect_color' in more: more['effect_color'] = c(more['effect_color'])
        return self.add('text', x, y, w, size * 1.2, text=words, size=size * self.w, font=font, fill=c(fill), **more)

    def shape(self, name, x, y, w, h, fill, fill2='', **more):
        if 'stroke' in more: more['stroke'] = c(more['stroke'])
        if 'stroke_w' in more: more['stroke_w'] *= self.w
        return self.add('shape', x, y, w, h, shape=name, fill=c(fill), fill2=c(fill2), **more)

    def line(self, x, y, w, fill=INK, thick=.004, name='plain', **more):
        return self.add('line', x, y, w, .03, shape=name, fill=c(fill), stroke_w=thick * self.w, **more)

    def sticker(self, name, x, y, w, **more):
        return self.add('sticker', x, y, w, w, shape=name, **more)

    def stay(self, seconds, turn=''):
        self.look['seconds'] = seconds
        if turn: self.look['turn'] = turn
        return self

    def path(self, *stops):
        """The layer that was added last goes along these stops: when, x, y, how much bigger, turn."""
        l = self.layers[-1]
        l['keys'] = [dict(at=t, x=x * self.w, y=y * self.h, w=l['w'] * k, rot=r, opacity=1) for t, x, y, k, r in stops]
        return self

    def doodle(self, name, x, y, w, color, thick=5, starts=0, **more):
        return self.add('draw', x, y, w, w, path=DOODLES[name], pen='pen', stroke=c(color), stroke_w=thick, box_w=200, box_h=200, enter='draw', sway='boil', starts=starts, **more)

    def frame(self, x, y, w, h, shape='', **more):
        return self.add('image', x, y, w, h, shape=shape, **more)


DOODLES = dict(re.findall(r'\("([a-z ]+)", "(M[^"]+)"\)', (OUT.parent / 'src/doodles.blood').read_text()))
looks, tunes = [], {}


def look(id, name, group, *pages):
    looks.append((id, name, group, pages))


SQ, ST, PO, SL, A = (1080, 1080), (1080, 1920), (1080, 1350), (1920, 1080), (1800, 2400)

look('sunday', 'Slow Sunday', 'Social', Page(*SQ, 'FFE3DC')
     .shape('blob3', .78, .2, .62, .58, 'FFB4A2').shape('circle', .5, .57, .62, .62, SUN)
     .sticker('cup', .5, .57, .44)
     .text('slow sunday', .5, .13, .125, 'shrikhand', CORAL, w=.96)
     .text('nowhere to be, nothing to do', .5, .925, .038, 'poppins', INK, bold=True))

look('sale', 'Big weekend', 'Social', Page(*PO, CORAL)
     .shape('burst', .8, .16, .42, .42, SUN, rot=12).text('up to\n50%', .8, .16, .085, 'anton', INK, w=.34, rot=12, leading=1.0)
     .text('BIG\nWEEKEND\nSALE', .49, .55, .215, 'anton', CREAM, w=.9, align='left', leading=.98)
     .line(.5, .855, .9, CREAM, .005).text('Friday to Sunday', .3, .91, .04, 'space-grotesk', CREAM, w=.5, align='left', bold=True)
     .text('yourshop.com', .74, .91, .04, 'space-grotesk', CREAM, w=.42, align='right'))

look('quote', 'Quiet words', 'Social', Page(*SQ, '123F3D')
     .shape('arch', .5, .57, .74, .92, '1A5450').sticker('moon', .5, .24, .13)
     .text('Rest is part\nof the work', .5, .5, .11, 'cormorant-garamond', 'F4E8D0', italic=True, leading=1.05)
     .line(.5, .67, .12, 'F4E8D0', .003).text('A NOTE TO YOURSELF', .5, .75, .026, 'manrope', '9FDCCB', bold=True, spacing=.22))

look('collage', 'Little trip', 'Social', Page(*PO, 'F4F1EA')
     .frame(.33, .26, .52, .56, 'soft', radius=.12).frame(.8, .2, .3, .34, 'circle').frame(.71, .53, .48, .5, 'arch').frame(.25, .62, .36, .36, 'flower')
     .text('little trip,\nbig feelings', .5, .85, .1, 'bricolage-grotesque', INK, bold=True, leading=1.0)
     .sticker('sparkles', .86, .345, .13).text('summer, somewhere', .5, .945, .034, 'caveat', CORAL, bold=True))

look('recipe', 'Lemon day', 'Social', Page(*PO, 'FFF3CF')
     .shape('wave', .5, .985, 1.1, .3, SUN).sticker('lemon', .17, .17, .27, rot=-14).sticker('lemon', .84, .73, .26, rot=20)
     .text('Lemon\nyogurt cake', .65, .18, .092, 'dm-serif-display', '4F2A06', w=.62, leading=1.0, align='left')
     .text('3 eggs\n2 lemons\n200 g yogurt\n220 g flour\n150 g sugar\n1 pinch of love', .36, .55, .047, 'poppins', '4F2A06', w=.54, align='left', list='bullets', leading=1.55)
     .text('35 minutes at 180°', .5, .945, .042, 'fredoka', '4F2A06', bold=True))

look('hiring', 'Come work here', 'Social', Page(*SQ, '3F51D1')
     .shape('ring', .88, .12, .5, .5, '6F7FEA').shape('quarter', .1, .9, .42, .42, SUN)
     .text('We need\nyou here', .5, .36, .125, 'syne', 'FFFFFF', w=.88, bold=True, align='left', leading=.98)
     .shape('pill', .28, .67, .4, .1, CORAL).text('Open jobs', .28, .67, .045, 'syne', 'FFFFFF', w=.4, bold=True)
     .text('hello@yourteam.com', .69, .925, .035, 'space-mono', 'FFFFFF', w=.56, align='right'))

look('neon', 'Open late', 'Story', Page(*ST, '14122B', '3B1450', 200)
     .shape('soft', .5, .47, .82, .82, '', stroke='FF4D8D', stroke_w=.006, radius=.16)
     .text('open\nlate', .5, .455, .24, 'pacifico', 'FFFFFF', effect='neon', effect_color='FF4D8D', leading=1.1)
     .text('TONIGHT UNTIL 2', .5, .62, .05, 'righteous', '8FE3D9', spacing=.12, effect='neon', effect_color='1FD6C8').sticker('star', .82, .2, .13, rot=15))

look('newpost', 'New post', 'Story', Page(*ST, 'E3E6FB', 'FFE3DC', 160)
     .shape('blob5', .15, .14, .7, .7, 'FFFFFF', opacity=.5).text('new post', .5, .14, .15, 'permanent-marker', INK, rot=-5)
     .frame(.5, .47, .78, .95, 'soft', radius=.1, shadow=True, shadow_alpha=.22).line(.62, .82, .3, CORAL, .012, 'wavy-arrow', rot=-60)
     .text('tap to see it', .36, .855, .075, 'caveat', CORAL, w=.6, bold=True))

look('morning', 'Good morning', 'Story', Page(*ST, 'FF7E5F', 'FFC145', 180)
     .shape('circle', .5, .62, .9, .9, 'FFF3CF', opacity=.9).shape('blob2', .5, 1.0, 1.5, .8, '0F736F').shape('blob4', .1, 1.0, 1.0, .55, TEAL)
     .text('good\nmorning', .5, .2, .2, 'fredoka', CREAM, bold=True, leading=.98).sticker('calf', .5, .74, .36))

look('gig', 'Night swim', 'Poster', Page(*A, '0F2B5B')
     .shape('circle', .5, .4, .74, .74, SUN).shape('wave', .5, .53, 1.3, .3, '1F9E9A').shape('wave', .42, .59, 1.4, .3, '147F7B').shape('wave', .55, .65, 1.4, .3, '0F5E6B').shape('square', .5, .87, 1.0, .4, '0F5E6B')
     .text('NIGHT SWIM', .5, .13, .175, 'bebas-neue', CREAM, w=.92, spacing=.03).sticker('whale', .52, .47, .3, rot=-8)
     .text('The Low Tides\nPaper Moon\nGrandfather Whale', .5, .815, .058, 'space-grotesk', CREAM, bold=True, leading=1.3)
     .text('Sat 14 June, doors at eight. The old boathouse.', .5, .935, .029, 'space-grotesk', '8FE3D9'))

look('market', 'Plant market', 'Poster', Page(*A, 'DDEBCB')
     .shape('dome', .5, .83, 1.2, .9, '2F7D4B').sticker('cactus', .28, .56, .32).sticker('tulip', .72, .55, .32).sticker('daisy', .5, .6, .26)
     .text('Plant\nmarket', .5, .2, .23, 'abril-fatface', '123F3D', leading=.92)
     .text('Every first Saturday', .5, .8, .06, 'dm-serif-display', 'FFF8EF').text('Come early. Bring a bag.\nMill Street, nine to two', .5, .89, .034, 'manrope', 'DDEBCB', bold=True, leading=1.5))

look('birthday', 'Birthday', 'Cards', Page(1500, 2100, 'FFF3CF')
     .sticker('balloon', .2, .2, .28, rot=-10).sticker('balloon', .81, .16, .24, rot=9).sticker('cake', .5, .4, .46)
     .text('happy birthday', .5, .665, .13, 'lobster', CORAL, curve=-.22).text("Stay for cake.\nThere's a lot of cake.", .5, .815, .05, 'poppins', INK, leading=1.45)
     .line(.5, .92, .3, SUN, .012, 'wavy'))

look('wedding', 'Save the date', 'Cards', Page(1500, 2100, 'FAF6EF')
     .shape('arch', .5, .5, .84, 1.22, 'E9EFE6').shape('leaf', .16, .13, .22, .22, '9DB59A', rot=-20).shape('leaf', .27, .09, .15, .15, 'C2D1BD', rot=30).shape('leaf', .84, .9, .24, .24, '9DB59A', rot=160).shape('leaf', .73, .945, .15, .15, 'C2D1BD', rot=210)
     .text('SAVE THE DATE', .5, .24, .03, 'manrope', '4A6650', bold=True, spacing=.3).text('Noor\n& Sam', .5, .44, .17, 'dancing-script', '2F4636', leading=1.0)
     .line(.5, .6, .16, '4A6650', .0025).text('The twelfth of September', .5, .665, .052, 'cormorant-garamond', '2F4636', italic=True).text('Orchard House', .5, .72, .038, 'cormorant-garamond', '2F4636'))

look('thanks', 'Thank you', 'Cards', Page(1500, 1050, TEAL)
     .shape('daisy', .1, .14, .3, .3, '3BBDB6').shape('daisy', .92, .86, .38, .38, '3BBDB6').shape('daisy', .1, .14, .09, .09, SUN).shape('daisy', .92, .86, .11, .11, SUN)
     .text('thank you!', .5, .45, .17, 'pacifico', CREAM).text('for the soup, the lift home and everything else', .5, .72, .031, 'manrope', 'DDF3EC', bold=True))

look('pitch', 'Pitch slides', 'Slides',
     Page(*SL, INK).shape('circle', .86, .5, .62, .62, CORAL).shape('circle', .7, .82, .22, .22, SUN)
     .text('One good\nidea', .33, .45, .105, 'bricolage-grotesque', CREAM, w=.54, bold=True, align='left', leading=1.0).text('A short talk by you', .33, .78, .028, 'manrope', '9FDCCB', w=.54, align='left', bold=True),
     Page(*SL, 'FAF8F4').text('Three things\nto remember', .25, .22, .046, 'bricolage-grotesque', INK, w=.4, bold=True, align='left', leading=1.05)
     .shape('soft', .2, .66, .27, .26, 'FFE3DC', radius=.14).shape('soft', .5, .66, .27, .26, 'DDF3EC', radius=.14).shape('soft', .8, .66, .27, .26, 'FFF3CF', radius=.14)
     .text('Start small', .2, .66, .026, 'manrope', INK, w=.24, bold=True).text('Share early', .5, .66, .026, 'manrope', INK, w=.24, bold=True).text('Keep going', .8, .66, .026, 'manrope', INK, w=.24, bold=True),
     Page(*SL, CORAL).text('Questions?', .5, .46, .13, 'bricolage-grotesque', CREAM, bold=True).text('you@example.com', .5, .7, .024, 'space-mono', CREAM))

look('lesson', 'Whale lesson', 'Slides', Page(*SL, 'CFEAE7')
     .shape('wave', .5, .97, 1.2, .3, TEAL).sticker('whale', .76, .52, .34).text('Why whales\nsing', .31, .33, .068, 'unbounded', INK, w=.54, bold=True, align='left', leading=1.05)
     .text('And how far a song can travel', .31, .66, .026, 'manrope', INK, w=.5, align='left', bold=True))

look('badge', 'Bakery badge', 'Logos', Page(1000, 1000, 'FFF8EF')
     .shape('seal', .5, .5, .86, .86, 'D93A1F').shape('circle', .5, .5, .66, .66, '', stroke='FFF8EF', stroke_w=.006)
     .text('Morning Loaf', .5, .325, .073, 'righteous', 'FFF8EF', w=.6, curve=.42).sticker('cup', .5, .53, .27).text('SINCE TODAY', .5, .72, .036, 'righteous', 'FFF8EF', w=.5, spacing=.12))

look('mono', 'Studio mark', 'Logos', Page(1000, 1000, INK)
     .shape('petal', .39, .35, .24, .24, CORAL).shape('petal', .61, .35, .24, .24, SUN, rot=90).shape('petal', .39, .56, .24, .24, TEAL, rot=270).shape('petal', .61, .56, .24, .24, 'FFB4A2', rot=180)
     .text('field studio', .5, .81, .092, 'syne', CREAM, bold=True))

look('profile', 'Sunny frame', 'Social', Page(*SQ, SUN)
     .shape('star8', .5, .5, 1.12, 1.12, 'FFE08A').shape('circle', .5, .5, .74, .74, CREAM).frame(.5, .5, .68, .68, 'circle').sticker('bow', .78, .8, .24, rot=-12))

# What moves. The music is one of the app's own tunes, and the pages change with it.
def film(id, name, tune, long, *pages):
    look(id, name, 'Video', *pages)
    tunes[id] = [dict(id=1, kind='music', src='tune:' + tune, name=tune.title(), at=0, to=long, volume=.7, fade_out=1)]


film('reel', 'Weekend reel', 'bounce', 10,
     Page(*ST, INK).stay(2).frame(.5, .5, 1, 1.78).path((0, .5, .5, 1.15, 0), (2, .5, .5, 1, 0))
     .text('our\nweekend', .5, .5, .165, 'shrikhand', CREAM, leading=.98, enter='pop', sway='beat', effect='outline', effect_color=INK, amount=.35).doodle('underline', .5, .66, .5, SUN, 6, .5),
     Page(*ST, 'FFE3DC').stay(2, 'push').frame(.5, .42, .78, .98, border='polaroid', rot=-3, enter='rise').text('first stop', .5, .8, .13, 'caveat', INK, bold=True, enter='type', starts=.4),
     Page(*ST, SUN).stay(2, 'push').frame(.5, .28, .72, .7, border='print', rot=3, enter='drop').frame(.5, .72, .72, .7, border='print', rot=-3, enter='rise', starts=.3),
     Page(*ST, TEAL).stay(2, 'circle').frame(.5, .52, .8, 1.06, border='tape', rot=2, enter='zoom').doodle('sparkle', .84, .14, .26, CREAM, 6, .5),
     Page(*ST, CORAL).stay(2, 'flash').text('see you\nnext time', .5, .46, .17, 'shrikhand', CREAM, leading=1, enter='rise').doodle('heart', .5, .68, .28, CREAM, 6, .4))

film('launch', 'Something new', 'strut', 9,
     Page(*ST, INK).stay(1.5).text('3', .5, .5, .8, 'anton', CREAM, enter='zoom', sway='beat'),
     Page(*ST, CORAL).stay(1.5, 'flash').text('2', .5, .5, .8, 'anton', CREAM, enter='zoom', sway='beat'),
     Page(*ST, SUN).stay(1.5, 'flash').text('1', .5, .5, .8, 'anton', INK, enter='zoom', sway='beat'),
     Page(*ST, 'FFF3CF').stay(4.5, 'circle').shape('star8', .5, .42, 1.02, 1.02, SUN, sway='turn').frame(.5, .42, .7, .7, 'circle', enter='pop', starts=.2)
     .text('IT IS HERE', .5, .76, .15, 'anton', INK, enter='rise', starts=.5).text('tell a friend, or all of them', .5, .84, .046, 'poppins', INK, bold=True, enter='fade', starts=.9))

film('words', 'Words that type', 'cozy', 8,
     Page(*SQ, 'DDF3EC').stay(4).shape('blob4', .82, .18, .5, .5, '9FDCCB', sway='float').text('Go slowly.', .5, .5, .12, 'playfair-display', INK, w=.8, align='left', enter='type', starts=.3),
     Page(*SQ, '9FDCCB').stay(4, 'wipe').shape('blob4', .18, .82, .5, .5, 'DDF3EC', sway='float').text('The good parts\nare in no hurry.', .5, .48, .092, 'playfair-display', INK, w=.8, align='left', enter='type', starts=.3).doodle('underline', .4, .7, .42, CORAL, 5, 2.4))

film('party', 'You are invited', 'sunny', 8,
     Page(*PO, 'E05A9B').stay(4).sticker('balloon', .2, .3, .3, sway='float').sticker('balloon', .8, .24, .34, sway='float', starts=.2).sticker('cake', .5, .74, .4, enter='drop', starts=.4)
     .text('PARTY\nTIME', .5, .44, .25, 'bangers', CREAM, leading=.95, enter='pop', sway='beat-jump'),
     Page(*PO, SUN).stay(4, 'rise').doodle('rays', .5, .14, .4, 'E05A9B', 7).text('Saturday, eight o\'clock', .5, .4, .088, 'fredoka', INK, bold=True, enter='rise').text('Our place. Bring someone nice', .5, .56, .05, 'fredoka', INK, enter='rise', starts=.3)
     .sticker('gift', .3, .8, .3, sway='wiggle').sticker('hearts', .72, .8, .3, sway='pulse'))

film('steps', 'How to, in three', 'sunny', 12,
     Page(*ST, '3F51D1').stay(3).text('How to make\nanything', .5, .42, .135, 'gabarito', CREAM, bold=True, leading=1.05, enter='rise').text('in three small steps', .5, .56, .055, 'figtree', 'B3BDF5', enter='fade', starts=.5).doodle('arrow', .7, .72, .34, SUN, 6, .8, rot=80),
     *[Page(*ST, color).stay(3, 'slide').shape('circle', .17, .11, .2, .2, INK, enter='pop').text(n, .17, .11, .11, 'gabarito', CREAM, bold=True, w=.2, enter='pop').frame(.5, .46, .86, .98, 'soft', enter='zoom').text(words, .5, .84, .08, 'gabarito', INK, bold=True, enter='type', starts=.4)
       for n, color, words in (('1', SUN, 'Get everything ready'), ('2', 'FFB4A2', 'Do the fun part'), ('3', '9FDCCB', 'Show it to someone'))])

(OUT / 'templates').mkdir(parents=True, exist_ok=True)
for old in (OUT / 'templates').glob('*.json'): old.unlink()
index = []
for id, name, group, pages in looks:
    w, h = pages[0].w, pages[0].h
    tidy = lambda v: round(v, 3) if isinstance(v, float) else [{k: round(x, 3) for k, x in q.items()} for q in v] if isinstance(v, list) else v
    doc = dict(name=name, width=w, height=h, pages=[dict(id=i + 1, **p.look, layers=[{k: tidy(v) for k, v in l.items() if v != ''} for l in p.layers]) for i, p in enumerate(pages)])
    if id in tunes: doc['sounds'] = tunes[id]
    (OUT / f'templates/{id}.json').write_text(json.dumps(doc, ensure_ascii=False, separators=(',', ':')))
    index.append(dict(id=id, name=name, group=group, width=w, height=h))
(OUT / 'templates.json').write_text(json.dumps(index, ensure_ascii=False, separators=(',', ':')))
print(len(index), 'looks')
