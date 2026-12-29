# How Calf Canvas looks, and why

## The idea

A calf that swims, with a pencil. *Aquatic calf*, taken at its word. Everything comes from those three things: the black patch, the sea and the pencil's yellow.

| | |
| --- | --- |
| ![mark](brand/mark.svg) | **The mark.** The calf in the sea: one patch, one pink nose, one yellow ear tag. The launcher icon, the start screen and the top of Home. |
| ![calf](brand/calf.svg) | **Afloat.** For a place that is still empty. |
| ![under](brand/under.svg) | **Diving.** For a search that found nothing. |

All of it is drawn by `tools/brand.py`. Change the calf there and the app, the icon and these pictures follow.

**Do** keep the calf on Deep, with water in front. **Don't** recolour the nose, tilt the head, or put the calf on a screen where someone is working. It greets, and then it gets out of the way.

**Voice.** Short and warm, in plain words. Say what happens ("Move to trash"), not what the system does. Jokes stay on the welcome card. An empty place says what is missing and what to do, an error says what failed and what is safe, and nothing promises what the code does not do.

## Colour

| Brand | | Used for |
| --- | --- | --- |
| Deep | `#0B4DDB` | The sea. What you can do, and what is chosen |
| Night | `#0B1720` | The patch. Words |
| Milk | `#FFFFFF` | Surfaces |
| Foam | `#8FD0FF` | Water, words on Deep |
| Nose | `#FF9DB4` | The calf, and accents in artwork |
| Tag | `#FFC91F` | The pencil, and Undo in a message |

Screens never name a colour. They name a **role** from `Look`: `ground`, `surface`, `well`, `desk`, `ink`, `soft`, `faint`, `line`, `act`, `on_act`, `tint`, `danger`, `on_danger`. Each role has a day and a night value. One colour acts (`act`). Red is only for taking something away.

Your design is the colourful thing on the screen, so the app around it stays quiet.

## Words

Gabarito speaks, Figtree explains.

| Role | Size / line | Font |
| --- | --- | --- |
| Display | 32 / 36 | Gabarito 800, only on the welcome card |
| Title | 24 / 30 | Gabarito 700 |
| Heading | 18 / 24 | Gabarito 700 |
| Strong | 15 / 20 | Figtree 600 |
| Body | 15 / 22 | Figtree 400 |
| Label | 13 / 18 | Figtree 600 |
| Note | 12 / 16 | Figtree 500 |

All of them follow the phone's text size, up to 1.3 times.

## Space and shape

- Space: `XS 4` `S 8` `M 12` `L 16` `XL 24` `XXL 32`. Screens have an `L` edge.
- Corners: `R_SMALL 8`, `R_CONTROL 12`, `R_CARD 16`, `R_SHEET 24`.
- Buttons, fields and icon buttons are 48 tall. Chips look 36 tall and answer to 48.
- Bars and cards are parted by a line. Only what floats over the page has a shadow.

## Scrolling

1. A header never scrolls. Nothing slides under the clock.
2. A line appears under the header as soon as something has gone beneath it. The scroll view does this itself.
3. Everything that might not fit scrolls, down to the smallest phone with the largest text.
4. A sideways strip and the page around it never move at the same time. The first direction wins.
5. A page is where you left it when you come back.
6. Every sheet has a grip, and pulling it down puts it away.

## Keeping it so

`tools/system.py` runs before every check. It refuses colours, text styles, corners and spacing that a screen made up for itself, and any pair of roles with less than 4.5 to 1 contrast. `tests/screens` opens every page and panel on three sizes of screen, and on a small phone with large text. It moves every scroll and fails when words are cut off, when something leaves the screen, or when a scroll paints outside of itself.
