<p align="center"><img src="docs/logo.svg" width="360" alt="Barq"></p>

# Barq for Android

*Barq* means lightning. The phone version of the [Barq desktop download manager](https://github.com/AhmedAlp/download-manager).
Downloads happen on the phone itself.

## Install

Open the [latest release](https://github.com/AhmedAlp/barq_andriod/releases/tag/latest) on your phone and download
**Barq-arm64.apk** (almost every phone from the last 7 years). Not sure? **Barq-universal.apk** works everywhere.
Allow "install unknown apps" for your browser when Android asks. Every push to `main` builds a new release, and Barq
offers the update by itself.

## Features

**From the desktop app**
- Fast downloads over several connections (default 8) with dynamic splitting, so every connection stays busy to the end.
- Pause and resume, also after the app is closed or the phone restarts. Retries with backoff, checks the file didn't change on the server, and verifies the size before the file gets its real name.
- Video sites: YouTube and ~1800 others through yt-dlp (built in, with Python and ffmpeg), quality picker with sizes, MP3/M4A audio, whole playlists.
- Video seeking fix: videos whose index is at the end (or missing) are remuxed with ffmpeg (`+faststart`, no re-encoding) so skipping ahead never freezes.
- Queue with downloads-at-once, overall speed limit, sorting into Video/Music/Documents… folders under `Download/Barq`.
- History with a warning before downloading the same link twice.
- Auto-follow: YouTube channels and playlists, podcasts and RSS feeds, and **Watch any page** (link filter with words, `-exclusions` or `/regex/`; pages built by scripts are read in a hidden browser).
- List grouped by Today / Yesterday / Earlier (tap a day to select it), details sheet, search, multi-select.
- English, Arabic (right-to-left) and Turkish, the Barq logo, dark and light themes.
- Updates itself and yt-dlp.

**Download button while browsing**
- **Barq browser** (globe button on the main screen, or long-press the app icon): browse any site; when a page plays a video, music or stream, the lightning button shows it and downloads it. Long-press a link or image to download it. Blocks the worst pop-up ad networks. Sign-ins made here also work for downloads and auto-follow.
- **Firefox add-on** (`firefox-addon/`): Chrome on Android has no add-ons, Firefox does. The add-on puts the same lightning button on pages and hands the link to the app through a `barq://download?url=…` link. Firefox only installs add-ons signed by Mozilla: add `AMO_API_KEY` and `AMO_API_SECRET` (from addons.mozilla.org > Developer Hub > Manage API keys) as repository secrets and CI signs it into **Barq-Firefox.xpi**. In Firefox: Settings > About Firefox, tap the logo 5 times, then Settings > Install add-on from file.

**Only on the phone**
- **Share to Barq** from any app (browser, YouTube, Instagram…), and "Open with Barq" for file links.
- **Wi-Fi only** and **only while charging**: downloads wait and continue by themselves.
- Notification with live progress and Pause / Cancel / Pause all buttons; finished notification with Open and Share.
- **Copied link card**: copy a link anywhere, open Barq, one tap downloads it.
- **Quick Settings tile** and **home-screen widget**: download the copied link without opening the app.
- Finished videos, music and pictures appear in the gallery and music apps.

## Build

```
./gradlew :app:assembleRelease        # needs the Android SDK
ENGINE_ONLY=1 ./gradlew :engine:test  # the download engine, no Android SDK needed
```

UI texts live in `tools/strings.py` (English, Arabic, Turkish); run `python3 tools/strings.py` after editing it.
