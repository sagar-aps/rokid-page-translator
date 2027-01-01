# rokid-page-translator

Standalone Android app for Rokid Glasses: frame a book page, tap, scroll its translation.
Motivation, use, install, build, debugging: `README.md`. Tracker: GitHub issues
(sagar-aps/rokid-page-translator).

- Runs only on the glasses (Android 12, API 32, 480x640, green on black, black = transparent). No
  Rokid SDK: it needs only the camera and key events.
- The library `app/libs/foxlet-v0.5.0.aar` is the published release file (sha256 `5dbb3849…79ec0e`). It is
  arm64 only: the emulator always falls back to ML Kit.
- The APK for the glasses is the **release** build (R8, compressed libraries, signed with the key in
  `~/.config/rokid-page-translator/`: never commit it, and never publish a build signed with another key). Test that build too:
  temporarily add `isDebuggable = true` to it so that `files/test-page.jpg` works.
- Assume no Google Play services: use ML Kit's bundled artifacts, never the `play-services-*` ones.
- One swipe arrives as two arrow keys. All key handling goes through `SwipeDetector`.
- `PageText` stays free of Android types so it is tested on the JVM.
- Never pass a rotation to ML Kit: it returns the lines in the wrong order. Rotate the bitmap first
  (`PageTranslator.recognize`; `PageTranslatorTest` covers all four orientations).
- On an x86_64 machine without KVM access the emulator needs `ANDROID_I_WANT_MY_TCG=yes` and
  `-accel off`; it is very slow. If `.tools/env.sh` exists, source it for the JDK and SDK.
- Photos of book pages are copyrighted and personal: never commit them.
- The reader leaves out the facing page by putting one frame edge on the fold (left edge for a
  right-hand page, right edge for a left-hand page). Automatic page detection must keep that rule:
  the fold is the side with the least contrast, so it is the one to infer.
- Measured on the glasses: no Google services, 4 cores, 1.8 GB RAM, gyroscope present, 12 MP photos at
  f/2.25 with 1/30 to 1/20 s exposure indoors (blur risk). `adb install` is refused by the firmware.
- Accuracy is scored against real pages in `pages/` (ignored): `truth.txt` holds what they say.
- Hand over only files from `dist/` (ignored by git), named with the version: an emulator build was once
  handed over
  from `build/`. `page_exit_*` and `page_crash_*` records say why the app stopped.
- Memory is the tightest limit: the system killed the app in the foreground several times (exit reason 3)
  while whole 12 MP photos were unpacked. Unpack only the framed part, never keep a photo during translation.
- The camera has fixed focus (nearest focus 0.0) and allows manual exposure (63 µs to 0.3 s, ISO 50 to 12680).
- Voice start: `VoiceStart.kt` listens on 127.0.0.1:38471 in its own process; `aiui/` is the AIUI app that calls it.
  Port and header must match. Keep its name different from "Page Translator", which the assistant refuses. Check and
  preview it with `.tools/aix/node_modules/.bin/aix check|preview aiui`.
- Voice start is an accessibility service on purpose: "display over other apps" is refused on the glasses ("feature
  has been turned off because it slows down your phone", a low-memory device).
- Testing: `uiautomator dump` fails while the camera preview moves, and then an old dump is read. Use screenshots.
- Build type `bench` = release + "Speed test" row for PaddleOCR (issue #3). Its two models go in
  `app/src/bench/assets/` (ignored): `det.onnx` and `rec.onnx`, from the Python package rapidocr. Line finding at
  736 px reads as well as at 2400 (96 % of words) and needs 177 MB instead of 837.
