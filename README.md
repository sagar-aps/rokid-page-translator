---
type: runbook
title: Rokid Page Translator
description: What the app does, how to install it on the glasses, use it, and build and test it.
status: draft
home: rokid-page-translator
covers: [app/]
audience: personal
tags: [rokid, android]
---

# Rokid Page Translator

A reading aid for paper books on Rokid Glasses (the model with a display). Stuck on a page? Frame it
and tap: the glasses photograph the page and show its translation, which you scroll by swiping.
Everything runs on the glasses: no phone app, account, API key or fee.

### [⬇ Download the APK](https://github.com/sagar-aps/rokid-page-translator/releases/latest) · [How to install](#install)

It is not in Rokid's own app list: download the file `PageTranslator-….apk` on your phone and install it on the
glasses with the Hi Rokid app.

![A French page, its translation, and both side by side](docs/images/overview.png)

<p>
  <img src="docs/images/aim.png" width="240" alt="Framing a page">
  <img src="docs/images/menu.png" width="240" alt="The menu">
</p>

*Taken on an emulator with a public-domain text ("La Belle et la Bête", Leprince de Beaumont). On the lens
black is transparent. The emulator uses the weaker fallback translator, so wording on the glasses differs.*

**Status: early prototype**, tested mostly with French books. Good photos read well; dim light and blur
still give poor translations. Reports of what it gets wrong are welcome in the
[issues](https://github.com/sagar-aps/rokid-page-translator/issues).

**Privacy:** photos, page text and translations are processed on the glasses and are not uploaded. The app does
contain telemetry that is not ours: Google's ML Kit, which reads the text, sends Google
[usage and diagnostic data](https://developers.google.com/ml-kit/android-data-disclosure) when there is a network,
such as the device model, app version, a per-installation identifier, timings, errors and the languages used. Data
collected offline may be sent the next time there is a network. The network is otherwise needed only to download a language. Photos are kept only
if you turn **Save photos** on, and then land in the glasses' gallery.

## Motivation

The idea came while wearing the glasses. Reading a book in a language you only partly know means
stopping at every hard page, picking up a phone, photographing the page and reading the result on
another screen. The glasses already have a camera facing the page and a display in front of your
eyes, so help should be one touch away: turn the page, read, and touch the temple only when you do
not understand. The book stays in your hands.

Nothing we found on 2026-12-25 did this:

- [rokid-page-reader](https://github.com/dingling0818/rokid-page-reader) is the closest. It is
  triggered from the phone, translates English to Chinese only, and needs Gemini and Rokid
  developer keys.
- Rokid's own assistant translates a photo on a voice command. We found no page-by-page reading mode
  with touchpad scrolling.

Hence the design: the touchpad for everything, any book language ML Kit can read, and free
on-device translation that works offline once a language is downloaded.

## Use

| Touchpad | On the menu | Aiming at a page | On a translated page |
| --- | --- | --- | --- |
| Tap | open the row | take the photo | aim at the next page |
| Swipe | move | zoom | scroll |
| Double tap | twice: exit the app | back to the menu | back to the menu |

After the tap the app waits 1 to 3 seconds, until your head is still, because the tap itself shakes
the photo. Only the part inside the green frame is read, and of that only the main column of text, so the facing
page and other things in view are left out. When framing, put the frame's inner edge on the fold: its
**left** edge for a right-hand page, its **right** edge for a left-hand page.

**Hold the book about 20 to 25 cm from the glasses** (estimated from the lens) rather than zooming. Zoom
only magnifies the picture on screen; the detail comes from being close. The app says when to come closer.

The app opens on the capture screen; double tap for the menu. **Show original** puts the original and the
translation side by side, sentence by sentence.

Long press stays with the Rokid assistant. The menu sets **From** (default: auto-detect) and **To**
(default: English).

**Each new language needs Wi-Fi once** (about 40 MB, glasses connected through Hi Rokid). After
that it works offline.

## Install

1. Download the APK from the [latest release](https://github.com/sagar-aps/rokid-page-translator/releases/latest)
   on your phone.
2. Hi Rokid → Home → Toolbox → Glasses App Management → pick the APK. (Labels vary by version.)
   If it refuses: on the phone, Wi-Fi on, hotspot and VPN off, and location for Hi Rokid set to
   **always** and precise.
3. Open **Page Translator** on the glasses, check the version in the menu, and allow the camera.

With the Rokid data cable (the plain one only charges), and the ADB switch on under Hi Rokid →
Settings → Developer: `adb install -r app-debug.apk`.

## Start by voice (experimental)

"Hi Rokid" opens AIUI apps by name, but refuses apps installed from an APK. The small AIUI app in
[`aiui/`](aiui), **Translate This Page**, works around that: you open it by voice and it asks Page
Translator, inside the glasses, to show the capture screen. Tested on an emulator and in Rokid's AIUI preview,
not yet on the glasses.

1. In Page Translator's menu (double tap) open **Voice start** and turn on the accessibility service **Page
   Translator voice start**. Android warns that such a service can read the screen; this one asks for no screen
   content, events or key presses. It is needed because Android lets only such a service open a screen from the
   background on devices with little memory, such as the glasses.
2. Import the folder `aiui` of this repository in [AIUI Studio](https://aiui-global.rokid.com/), package and save
   it, then in Hi Rokid: Settings → Developer Options → AIUI → Update glasses resource.
3. Say "Hi Rokid, open Translate This Page".

Voice start keeps a small service running (about 9 MB on the emulator), reachable only from the glasses
themselves. Android starts it again after a restart.

## Build and test

Needs JDK 17 (`JAVA_HOME`) and Android SDK 36 (`ANDROID_HOME`).

```bash
./gradlew testDebugUnitTest lintDebug assembleRelease   # arm64 APK for the glasses
./gradlew connectedDebugAndroidTest -Pabi=x86_64        # real OCR + translation on an emulator
```

A debug build reads `files/test-page.jpg` in its private storage instead of the camera when that
file exists.

## Debug a bad page

1. On the glasses, turn **Show original** on. Original text already wrong: the photo is the problem.
   Original right but translation wrong: the translator is.
2. Turn **Save photos** on (it is off by default) to keep every page as `DCIM/Camera/page_<time>.jpg` plus a record of
   the lines read, their confidence, the translation and the timings.
   `scripts/pull-pages.sh [ip:port]` copies both into `pages/`, which git ignores.
3. Replay them on the emulator: copy them to `files/replay/` in the app's private storage (with
   `run-as`), run `ReplayTest`, read `adb logcat -s REPLAY`. It logs exposure, confidence, detected
   language, text read and translation.

Measured on 2026-12-25 with an artificially degraded French page: blur causes gibberish, small
print does not (fine down to 19 px per line). Misread words pass through the translator unchanged
or become random English.

### Connect over Wi-Fi

The glasses and the computer must be on the same network. In the app's menu open **Connect to a PC**:

1. First time only: it shows "About". Tap **Build number** seven times, then open the row again.
2. Turn on **Wireless debugging** and open it. Choose **Pair device with pairing code** and keep that
   screen open.
3. On the computer run `scripts/pair-glasses.py <ip of the glasses>` and type the 6-digit code into it.
   It finds the ports, which change every time. Pairing is needed once.

Later sessions: the pairing is remembered; `adb connect <ip:port>` with the address on the Wireless
debugging screen is enough.

What the firmware allows (RG_glasses, Android 12, checked 2026-12-26): shell, logs and reading files
work. `adb pull`, `cmd ...` and `adb install` are refused, so new versions are installed through Hi
Rokid. The settings screens close after 5 seconds by default (`settings put system
screen_off_timeout 60000` helps), and rows can be hidden under the title: swipe past them and back.

Turn wireless debugging off when done: it gives a paired computer full access to the glasses.

Measured on 2026-12-26 on real pages, as the share of words read correctly:

| Photo | Words right |
| --- | --- |
| close, no zoom, evening lamp | 93 to 95 % |
| 3.8x zoom, daylight | 92 to 95 % |
| 2.4x zoom, daylight, further away | 86 to 87 % |
| 3x zoom, low light | 53 % |

Read quality follows the number of camera pixels per printed line: 27 or more reads well, 16 does not.

## Limits

- Translation uses the engine and models of Firefox's offline translation, through
  [foxlet-translate](https://github.com/yinvoke/foxlet-translate). On the same text from real pages it
  was clearly better than ML Kit ("anti-tank missiles" where ML Kit wrote "missiles anti-thread"). ML Kit
  remains the fallback where that engine cannot run, such as the x86 emulator. It runs on
  the glasses (confirmed 2026-12-26) although they have 1.8 GB of memory and the library's authors
  advise 4 GB; the app frees the model before opening the camera. The page record says which engine
  was used.
- One page at a time: of an open book, only the page with more text in the frame is read.
- It reads Latin-script, Chinese, Japanese, Korean, Hindi and Marathi books. It cannot read
  Cyrillic, Arabic, Greek and other scripts from a photo.

## Credits

The touchpad key sequences come from
[Lightmeter-for-Rokidglasses](https://github.com/NNYTKHJ/Lightmeter-for-Rokidglasses); other Rokid
projects are listed in [awesome-rokid](https://github.com/Anezium/awesome-rokid). Not affiliated
with Rokid or Google.

## Licence

[MIT](LICENSE). ML Kit is used under Google's own terms. Translation engine: foxlet-translate (MIT); its
models are Mozilla's (MPL-2.0).
