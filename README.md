<img src="docs/brand/welcome.svg" width="480" alt="A calf in the sea with a pencil">

# Calf Canvas

A design editor for Android. Photos, layers, text, stickers, templates, and machine learning that runs on the phone. It never goes online: the app doesn't even ask for the internet permission.

Written in [Blood](https://blood-lang.org) with [Blood Native](https://github.com/erkamyaman/blood-native) in Plasma mode.

## What it does

- **Lift**: tap anything in a photo and it becomes its own layer. The hole behind it is filled in.
- **Cut out**: removes the background, and keeps the photo so you can bring parts back.
- **Erase**: rub over something and it's gone.
- Crop, 12 adjustments, filters, two tone colours, blur, shadows, outlines, borders, frames.
- Text with 30 fonts, curves, neon, outlines and more. Shapes, lines, stickers, QR codes, drawing.
- Layers, groups, snapping, pages, resizing, undo.
- PNG, JPG, WebP and PDF.

## Your files

Every design is a plain folder:

```
~/.aquaticcalf/canvas/<slug>/
  design.json     the whole design, readable and editable by hand
  assets/         your photos and cut-outs
  thumb.webp      the preview
```

`~` is the phone's shared storage (`/sdcard`). Android only allows that after you turn on file access, which the app offers once, after your first design, and keeps in Settings. Until then designs stay inside the app, and they move over by themselves afterwards. Designs you delete stay in `.trash` for 30 days. Restore them, or delete them forever, from Designs > Trash.

## Building

You need Blood, JDK 17 or newer, and the Android SDK (platform and build tools 36, NDK) with `JAVA_HOME`, `ANDROID_HOME`, `ANDROID_NDK_HOME` set.

```
tools/build.sh check      check the types
tools/build.sh test       run the app's own tests
tools/build.sh apk        make .build/Canvas.apk
tools/build.sh install    and put it on a phone
tests/screens/run.sh      use the real app on this computer and save pictures of it
```

The APK is signed with a test key made on your computer. Use your own key before you publish it.

## Where things are

| Folder | What |
| --- | --- |
| `app/src` | The app in Blood: the design, undo, every screen |
| `android/src` | The page itself in Java: drawing, touch, files, machine learning |
| `android/pixels.blood` | The heavy photo loops in Blood: filters, blur, erasing |
| `app/assets` | Fonts, icons, shapes, stickers, templates, models |
| `docs/DESIGN.md` | The brand and the design system |
| `tools` | The build, and the scripts that draw the artwork and templates |

Licences are in `android/licenses`.
