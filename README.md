<img src="docs/brand/welcome.svg" width="480" alt="A calf in the sea with a pencil">

# Calf Canvas

A design editor for Android. Photos, layers, text, stickers, templates, and machine learning that runs on the phone. It never goes online: the app doesn't even ask for the internet permission.

Written in [Blood](https://blood-lang.org) with [Blood Native](https://github.com/erkamyaman/blood-native) in Plasma mode.

## What it does

- **Lift**: tap anything in a photo and it becomes its own layer. The hole behind it is filled in.
- **Cut out**: removes the background, and keeps the photo so you can bring parts back.
- **Magic eraser**: tap something and it's gone. What was behind it is filled in. There is a brush too.
- **Videos and GIFs** as layers: trim, speed, volume. Layers can arrive, keep moving, and come and go when you say.
- **A timeline** with music, sounds and voice-over. The app has five tunes and eight sounds of its own, all made by `tools/tunes.py`.
- **Cutting**: split and freeze, transitions, speed curves, paths, green screen, voice effects, cutting out the pauses, and pages that change on the beat.
- **Captions** written from what is said, word by word, in English.
- **Follow** someone through a video: cut them out, hide a face, blur or grey out the rest, or give them a name tag.
- **Depth**: blur the background or make a photo move in 3D. Words can go behind who is in front.
- **Sharpen** small photos, clean up a voice, turn one photo into a sticker pack, or make a photo explode into layers.
- **Magic**: drag lamps through a photo, change the sky, let water flow, let it rain behind people, steal the look of another photo, pull and stretch it, print words onto folds, make things shine and turn in 3D, and find and hide faces and numbers.
- **Magic for videos**: ghost trails, time slices, one color that stays, copies of whoever is in it, slow motion with new frames, words pinned to things, loops, match cuts, wide to tall, cutting by tapping words, and a reel that cuts itself to the beat.
- **Magic for sounds**: eight voices that read your words aloud, songs taken apart into vocals, drums, bass and the rest, a hummed tune played on a real instrument, and sounds for everything that moves.
- **Magic for the whole page**: one design in every size, remixing by shaking the phone, fixing contrast, margins and alignment, words in a photo made editable, backgrounds that move, mockups, rough sketches made neat, your handwriting as a font, a page for every name on a list, and a film of how it was made.
- **Ideas and a camera**: write down scenes, start the video from them, and film with a timer and words that roll by.
- **Doodles that draw themselves**, photo frames and text styles of your own.
- **Uploads, folders and a brand kit** with your colours, fonts and logos.
- **A color picker for the whole screen**. On Android 17 and newer it takes colors from other apps too.
- Crop, 12 adjustments, filters, two tone colours, blur, shadows, outlines, borders, frames.
- Text with 30 fonts, curves, neon, outlines and more. Shapes, lines, stickers, QR codes, drawing.
- Layers, groups, snapping, pages, resizing, undo.
- PNG, JPG, WebP, PDF, MP4 and GIF.
- **WhatsApp sticker packs**, still or moving, and with sound for WhatsApp 2.26.48.10 and newer.

## Your files

Every design is a plain folder:

```
~/.aquaticcalf/canvas/<slug>/
  design.json     the whole design, readable and editable by hand
  assets/         your photos, videos, sounds and cut-outs
  thumb.webp      the preview
```

Folders in the app are folders on the disk. What designs share is in `~/.aquaticcalf/canvas/.library`: `uploads`, `brand`, `stickers` and `ideas`. An idea is a Markdown file with its scenes in a list, so any notes app can open it.

`~` is the phone's shared storage (`/sdcard`). Android only allows that after you turn on file access, which the app offers once, after your first design, and keeps in Settings. Until then designs stay inside the app, and they move over by themselves afterwards. Designs you delete stay in `.trash` for 30 days. Restore them, or delete them forever, from Designs > Trash.

## Building

You need Blood, JDK 17 or newer, and the Android SDK (platform and build tools 36, NDK) with `JAVA_HOME`, `ANDROID_HOME`, `ANDROID_NDK_HOME` set, and Rust with rustup.

```
tools/build.sh check      check the types
tools/build.sh test       run the app's own tests
tools/build.sh apk        make .build/Canvas.apk
tools/build.sh install    and put it on a phone
tests/screens/run.sh      use the real app on this computer and save pictures of it
tests/device/run.sh       try videos, sounds, exports and stickers on a real Android
```

The bigger models (160 MB) aren't in Git. `tools/models.sh` fetches them once and checks them, and every build runs it by itself. The app has them inside and never downloads anything.

The APK is signed with a test key made on your computer. Use your own key before you publish it.

## Where things are

| Folder | What |
| --- | --- |
| `app/src` | The app in Blood: the design, undo, every screen |
| `android/src` | The page itself in Java: drawing, touch, files, video, sound, machine learning |
| `android/pixels.blood` | The heavy photo loops in Blood: filters, blur, erasing, video frames |
| `app/assets` | Fonts, icons, shapes, stickers, templates, tunes, models |
| `docs/DESIGN.md` | The brand and the design system |
| `tools` | The build, and the scripts that draw the artwork and templates |

Licences are in `android/licenses`.
