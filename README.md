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

**Status: early prototype.** It runs on real glasses, but blurry photos still give poor translations.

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
| Double tap | exit the app | back to the menu | back to the menu |

After the tap the app waits 1 to 3 seconds, until your head is still, because the tap itself shakes
the photo. Only the part inside the green frame is read, so keep the facing page out of it. To do that, put the
frame's inner edge on the fold: its **left** edge when reading a right-hand page, its **right** edge
when reading a left-hand page. Then zoom until the page fills the frame. The line above the
translation shows how well the page was read; under 70% it asks for a retake.

Long press stays with the Rokid assistant. The menu sets the book's language (default:
auto-detect) and the language to translate into (default: English).

**Each new language needs Wi-Fi once** (about 30 MB, glasses connected through Hi Rokid). After
that it works offline.

## Install

1. Copy `app/build/outputs/apk/debug/app-debug.apk` to the phone.
2. Hi Rokid → Home → Toolbox → Glasses App Management → pick the APK. (Labels vary by version.)
3. Open **Page Translator** on the glasses and allow the camera.

With the Rokid data cable (the plain one only charges), and the ADB switch on under Hi Rokid →
Settings → Developer: `adb install -r app-debug.apk`.

## Build and test

Needs JDK 17 (`JAVA_HOME`) and Android SDK 35 (`ANDROID_HOME`).

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug     # arm64 APK for the glasses
./gradlew connectedDebugAndroidTest -Pabi=x86_64        # real OCR + translation on an emulator
```

A debug build reads `files/test-page.jpg` in its private storage instead of the camera when that
file exists.

## Debug a bad page

1. On the glasses, turn **Show original** on. Original text already wrong: the photo is the problem.
   Original right but translation wrong: the translator is.
2. **Save photos** (on by default) keeps every page as `DCIM/Camera/page_<time>.jpg` plus a record of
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

## Limits

- ML Kit translation gives the gist, not literary quality.
- It reads Latin-script, Chinese, Japanese, Korean, Hindi and Marathi books. It cannot read
  Cyrillic, Arabic, Greek and other scripts from a photo.

## Credits

The touchpad key sequences come from
[Lightmeter-for-Rokidglasses](https://github.com/NNYTKHJ/Lightmeter-for-Rokidglasses); other Rokid
projects are listed in [awesome-rokid](https://github.com/Anezium/awesome-rokid). Not affiliated
with Rokid or Google.

## Licence

[MIT](LICENSE). ML Kit is used under Google's own terms.
