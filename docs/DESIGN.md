# How Calf Canvas looks, and why

The app follows Apple's [Human Interface Guidelines](https://developer.apple.com/design/human-interface-guidelines). This page says how, and where Android makes us do something else.

## Three ideas

1. **Your design comes first.** It is the colourful thing on the screen. The app around it is grey, white and one blue.
2. **Bars float.** Tabs, tools and buttons lie on frosted glass above the content, and the content runs to the edges of the screen.
3. **One thing matters most.** Each screen has one filled blue button. Everything else is quiet.

The calf is the app's icon and nothing more. Inside, nothing stands between you and your work.

**Voice.** Short and warm, in plain words. Say what happens ("Move to trash"), not what the system does. An empty place says what is missing and what to do, an error says what failed and what is safe, and nothing promises what the code does not do.

## Colour

Screens never name a colour. They name a **role** from `Look`, and each role has a day and a night value.

| Role | Day | Night | For |
| --- | --- | --- | --- |
| `ground` | `#F2F2F7` | `#000000` | Behind everything |
| `surface` | `#FFFFFF` | `#1C1C1E` | Cards, groups of rows, fields |
| `well` | `#E5E5EA` | `#2C2C2E` | Quiet buttons, empty tracks |
| `desk` | `#E5E5EA` | `#161618` | Around the page in the editor |
| `ink`, `soft`, `faint` | black to grey | white to grey | Words. `faint` only for what can't be used now |
| `act` | `#0A60E8` | `#5CB0FF` | What you can tap, what is chosen |
| `prime` | `#0A60E8` | `#1E6EF4` | The one button that matters most |
| `good` | `#34C759` | `#30D158` | A switch that is on |
| `danger` | `#D70015` | `#FF7A72` | Taking something away |

By night a sheet is lighter than what it covers: `Look.raised()`.

## Words

Inter, because San Francisco is only licensed for Apple's devices. The sizes are Apple's.

| Role | Size / line | Weight |
| --- | --- | --- |
| Large title | 34 | Bold. Shrinks into the bar when the page scrolls (`Edge` in `Glass.java`) |
| Title | 22 / 28 | Bold |
| Heading, Strong | 17 / 22 | Semibold |
| Body | 17 / 22 | Regular |
| Label | 15 / 20 | Medium |
| Note | 13 / 18 | Regular |
| Tiny | 11 / 13 | Medium, only under an icon |

All of them follow the phone's text size, up to 1.3 times. Icons are Lucide, for the same reason that the font is Inter.

## Space and shape

- Space: `XS 4` `S 8` `M 12` `L 16` `XL 24` `XXL 32`. Screens have an `L` edge.
- Corners: `R_SMALL 8`, `R_CONTROL 14`, `R_CARD 18`, `R_GROUP 24`, `R_SHEET 34`. What lies inside something round is less round. Buttons, chips and bars are capsules.
- Everything you tap answers to 48, Android's smallest target. Apple's is 44.

## Parts

- **Tabs** are places: Home, Templates, Designs, and Search on its own at the end. Making something is an action, so + is in the bar at the top.
- **Groups** of rows are white cards with hairlines. An arrow means that a row opens another screen.
- **Sheets** float a little off the edges, and pulling the head down puts them away. A sheet that only closes has a cross on the left. A panel, where changes count right away, has a check on the right, and Undo is always in view.
- **Alerts** stand in the middle, for what can't be undone or needs one word. Cancel is on the left.
- **Segments** are for a few short names, chips for more. `fits` decides, so large text turns segments into chips.
- **Switches, sliders, toggles** come from `system.blood` and `Extra.Slide`, and are the same everywhere.

## Glass

`Glass.java` lies at the bottom of a bar and shows what is behind it, blurred. The graphics chip draws the recorded views behind it once more, so nothing is copied and scrolling stays quick. Before Android 12 there is no such blur, and glass is a plain surface.

Glass is only for what floats: bars, their buttons, and messages. Cards and sheets are solid.

## Scrolling

1. Content slides under the bars and fades out below the clock.
2. Everything that might not fit scrolls, down to the smallest phone with the largest text.
3. A sideways strip and the page around it never move at the same time. The first direction wins.
4. A page is where you left it when you come back.

## The brand

`tools/brand.py` draws the calf: one patch, one pink nose, one yellow ear tag, on Deep `#0B4DDB` with water in front. Change it there and the icon follows.

## Keeping it so

`tools/system.py` runs before every check. It refuses colours, text styles, corners and spacing that a screen made up for itself, and any pair of roles with less than 4.5 to 1 contrast. `tests/screens` opens every page and panel on three sizes of screen, and on a small phone with large text. It moves every scroll and fails when words are cut off, when something leaves the screen, or when a scroll paints outside of itself. It also draws the glass the way a phone does, and checks that something shines through.
