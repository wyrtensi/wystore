---
name: wystore-screenshots
description: Retake, build, and verify all 62 Wy Store screenshots (site WebPs, README, store listings, Telegraph review, and Android TV) from emulator captures using tools/build_screenshots.py. Use whenever UI changes require refreshing screenshots or auditing the screenshot set.
---

# Wy Store screenshots

All 62 published screenshots (site, README, store listings, Telegraph review, and TV) are built
from raw emulator captures by `tools/build_screenshots.py`. Never take published screenshots on the
user's real phone: it holds personal apps and real data (see `wystore-device`). Always capture on
the prepared emulators (`wystore-emulator`).

## Emulator setup

Build and verify the release APK first:

```
python tools/verify.py --release
```

**Phone (`wy_api35`, or `wy_api34` as fallback):**

```
python tools/avd.py start wy_api35 --headless
adb -s <serial> install -r app/build/outputs/apk/release/app-release.apk
adb -s <serial> shell wm size 1220x2712
adb -s <serial> shell wm density 480
```

Configure the app before capturing:
- Dark theme, orange accent, Wy Hub style.
- Capture the full Russian set first, then switch the app language to English and capture the
  English set.
- Install a small set of clean apps through Wy Store (both RuStore and GitHub) so Updates, Apps
  (library), and App page show realistic state.

**TV (`wy_tv_api30` or `wy_gtv_api34`, 1920x1080):**

```
python tools/avd.py start wy_gtv_api34 --headless
adb -s <serial> install -r app/build/outputs/apk/release/app-release.apk
```

Navigate TV screens with D-pad keyevents (`19`/`20`/`21`/`22` for up/down/left/right, `23` select,
`4` back). Use the same dark theme, orange accent, and Wy Hub style, in Russian and then English.

Stop every emulator you started when you finish capturing:

```
python tools/avd.py stop
```

## Content rules

- **Hard gate - ZERO VPN mentions anywhere in any screenshot:** before accepting any capture or
  committing any built image, inspect every single frame across Home, GitHub, Search, Details,
  Updates, Library/Apps, Settings, and TV and verify ALL of the following:
  - No VPN apps installed, listed, or shown in results or recommendations.
  - No VPN icons or logos anywhere in the frame.
  - No partially visible VPN cards peeking in from the left or right edges of horizontal rails
    (especially the "From GitHub" / "Из GitHub" rail on Home and TV rows).
  - No "VPN" category chip, filter tab, tag, or word "VPN" visible anywhere in the frame (on
    GitHub, scroll the category chips or pick Files so the "VPN" chip is completely off-screen).
  - If any capture fails this gate, re-frame and retake it before running `build_screenshots.py`.
- **No apps of questionable legal standing** anywhere in the frame.
- **Home GitHub rail:** scroll the horizontal "From GitHub" / "Из GitHub" row so LocalSend and
  Immich are cleanly framed with zero VPN card edges visible on the left or right.
- **GitHub screen:** select the Files section showing LocalSend, and make sure the "VPN" category
  chip is scrolled off-screen (not visible in the chip bar).
- **App page:** pick a clean RuStore app whose screenshot gallery shows real app UI rather than
  cashback or promo banners.
- **Apps / Updates screens:** show clean RuStore and Wy Store installed apps (no personal accounts
  or private packages).
- **Store set omits reviews intentionally:** store listing rules forbid rating-only screenshots, so
  `docs/screenshots/store/` has 8 shots (no reviews screen) and is side-padded to `1320x2616` with
  `#15161a` (no alpha) to satisfy the 2:1 aspect-ratio ceiling.
- **Telegraph review URLs are fixed:** never rename or move files in `docs/screenshots/review/`.
  The published Telegraph review links directly to `raw.githubusercontent.com/.../docs/screenshots/review/<file>`.
  Only replace the file contents in place.

## Raw capture filenames

Capture screens with `tools/adb_ui.py` (`shot:NAME` writes to `build/adb-shots/NAME.png`) and move
them into four directories. On Windows, never use PowerShell `>` with `adb exec-out screencap -p`
because PowerShell re-encodes binary stdout and corrupts the PNG.

| Directory flag | Expected PNG filenames | Count |
|---|---|---|
| `--phone-ru` | `home.png`, `categories.png`, `search.png`, `app-page.png`, `reviews.png`, `github.png`, `updates.png`, `library.png`, `settings.png` | 9 |
| `--phone-en` | `home.png`, `categories.png`, `search.png`, `app-page.png`, `github.png`, `updates.png`, `library.png`, `settings.png` | 8 |
| `--tv-ru` | `home.png`, `categories.png`, `search.png`, `app-page.png`, `screens-reviews.png`, `github.png`, `my-apps.png`, `settings.png` | 8 |
| `--tv-en` | `home.png`, `categories.png`, `search.png`, `app-page.png`, `screens-reviews.png`, `github.png`, `my-apps.png`, `settings.png` | 8 |

## Build and verify all 62 targets

Run the generator (uses stdlib Python + `ffmpeg`, no Pillow):

```
python tools/build_screenshots.py \
  --phone-ru build/raw-shots/phone-ru \
  --phone-en build/raw-shots/phone-en \
  --tv-ru build/raw-shots/tv-ru \
  --tv-en build/raw-shots/tv-en
```

By default `--status-crop-px` auto-scales ~80px for a 2712px-tall phone capture and trims the
bottom to exact `1220:2616` (`560:1201` on the site), so the site WebPs sit cleanly under the
landing page's HTML status bar with the floating bottom navigation bar fully visible. Pass
`--status-crop-px <N>` or `--bottom-crop-px <N>` only if an emulator build draws a different bar
height.

Target matrix generated (62 files total):
- Site WebP (`560x1201`, WebP q=84): 9 files in `docs/assets/img/shots/`
- README Phone PNG (`1220x2616`, 24-bit RGB): 6 files in `docs/screenshots/` and `docs/screenshots/en/`
- Store Phone PNG (`1320x2616`, `#15161a` side padding, 24-bit RGB): 16 files in `docs/screenshots/store/` and `docs/screenshots/store/en/`
- Review Phone JPG (`900x1930`, JPEG q=3): 9 files in `docs/screenshots/review/`
- TV README PNG (`1920x1080`, 24-bit RGB): 6 files in `docs/screenshots/tv/` and `docs/screenshots/tv/en/`
- TV Store PNG (`1920x1080`, 24-bit RGB): 16 files in `docs/screenshots/tv/store/` and `docs/screenshots/tv/store/en/`

Verify dimensions, formats, and non-alpha RGB PNGs across all 62 files:

```
python tools/build_screenshots.py --verify-only
```

## Visual inspection and site check

1. Open representative outputs across every set (site WebPs, store PNGs, README PNGs, review JPGs,
   and TV PNGs) and check:
   - No doubled status bar on site WebPs and no clipped floating bottom navigation bar.
   - Seamless `#15161a` side padding on store PNGs.
   - **Hard VPN gate passed:** zero VPN apps, zero VPN icons, zero partially clipped VPN cards on
     rail edges, and zero "VPN" category chips or text visible on Home, GitHub, Search, Details,
     Updates, Library/Apps, Settings, or TV.
   - No stray system dialogs or keyboards, correct RU/EN language per folder.
2. Rebuild and check the public site so asset hashes and links are verified:

```
node .github/scripts/site-build.mjs
```
