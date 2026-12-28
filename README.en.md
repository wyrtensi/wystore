<div align="center">

<img src="docs/banner-en.png" alt="Wy Store" width="760">

**Russian apps — and even more**

Unified Android app store: RuStore without ads or login, popular international apps (Wy Store Library), 122+ curated GitHub Releases, and F-Droid — zero login, zero ads, zero telemetry, open source (MIT)

[![Download APK](https://img.shields.io/badge/Download%20APK-A85A38?style=for-the-badge&logo=android&logoColor=white)](https://github.com/wyrtensi/wystore/releases/latest/download/wystore.apk)
[![Downloads](https://img.shields.io/endpoint?url=https%3A%2F%2Fstats.wyrtensi.ru%2Fdata%2Fwystore-downloads.json&style=for-the-badge&logo=github&logoColor=white&label=downloads&labelColor=A85A38&color=BC7048)](https://github.com/wyrtensi/wystore/releases)

[![VirusTotal](https://img.shields.io/endpoint?url=https%3A%2F%2Fraw.githubusercontent.com%2Fwyrtensi%2Fwystore%2Frelease-reports%2Fvirustotal-latest.json&style=flat&logo=virustotal&logoColor=white&labelColor=202938&cacheSeconds=300)](https://wystore.ru/virustotal/)

[![Latest release](https://img.shields.io/github/v/release/wyrtensi/wystore?style=flat-square&label=release&color=A85A38)](https://github.com/wyrtensi/wystore/releases/latest)
[![Android 9.0+](https://img.shields.io/badge/Android-9.0%2B-5E8F6E?style=flat-square&logo=android&logoColor=white)](#requirements)
[![Telegram chat](https://img.shields.io/badge/Telegram-chat-4F83A6?style=flat-square&logo=telegram&logoColor=white)](https://t.me/+_YytpJdDHgQ4OTYy)
[![Licence MIT](https://img.shields.io/github/license/wyrtensi/wystore?style=flat-square&color=6B7280&label=licence)](LICENSE)

[Project site](https://wystore.ru/en/) · [Catalog](https://wystore.ru/en/catalog/) · [FAQ](https://wystore.ru/en/faq/) · [Support the project](https://wystore.ru/donate/)

[Русский](README.md) · **English** · [Українська](README.uk.md) · [Беларуская](README.be.md) · [Қазақша](README.kk.md) · [Oʻzbekcha](README.uz.md) · [Latviešu](README.lv.md) · [简体中文](README.zh.md) · [Српски](README.sr.md)

[Releases](https://github.com/wyrtensi/wystore/releases) · [Changelog](CHANGELOG.md) · [Privacy](PRIVACY.md) · [Security](SECURITY.md) · [Project statement](DISCLAIMER.md) · [Licence](LICENSE)

</div>

Wy Store is a unified open-source (MIT) Android app store. It brings together Russian apps from RuStore (banks, public services, marketplaces, delivery, transport) without ads or login, popular international apps unavailable in Russian Google Play and RuStore through the open [Wy Store Library](https://github.com/wyrtensi/wystore-library) index, 122+ curated open-source projects from GitHub Releases, and F-Droid repositories — with zero login, zero ads, and zero telemetry.

The [Wy Store Library](https://github.com/wyrtensi/wystore-library) index is static JSON hosted on GitHub: upstream credentials are not bundled in the client, and users do not need to sign in to Google. The public web catalogue at [wystore.ru/en/catalog/](https://wystore.ru/en/catalog/) is an abridged showcase rather than the full directory: some apps and categories are omitted on the website due to regional regulatory restrictions. The full live index is available inside the Wy Store app and open repositories.

The primary catalogue is aimed at users in Russia, so much of the catalogue content is in Russian; the interface itself ships in all nine languages listed above.

Wy Store uses RuStore's catalogue and servers, but is developed independently of the RuStore team and is not an official RuStore client. See [DISCLAIMER.md](DISCLAIMER.md).

<table>
  <tr>
    <th width="33%" align="center">Home</th>
    <th width="33%" align="center">App page</th>
    <th width="33%" align="center">Apps</th>
  </tr>
  <tr>
    <td width="33%" align="center"><img src="docs/screenshots/en/home.png" alt="Home" width="260"></td>
    <td width="33%" align="center"><img src="docs/screenshots/en/app-page.png" alt="App page" width="260"></td>
    <td width="33%" align="center"><img src="docs/screenshots/en/library.png" alt="Apps" width="260"></td>
  </tr>
</table>

[A walkthrough](https://telegra.ph/Wy-Store-magazin-prilozhenij-kotoryj-ne-prosit-vojti-v-akkaunt-09-09) — the app screen by screen, and what does not always work (in Russian).

## Features

- **Four sources in one catalogue.** RuStore, [Wy Store Library](https://github.com/wyrtensi/wystore-library), GitHub Releases, and F-Droid merge by package name into a single card with source badges and per-app source selection.
- **Wy Store Library.** Open static JSON index of popular international apps unavailable in the Russian region, requiring no Google login. Smart device compatibility matching accounts for Android SDK (`minSdk`/`maxSdk`), ABI (64/32-bit fallback), screen density, and locale splits. Includes an ordinary "Foreign" category (with optional per-app editorial exclusion), plus an app counter, last-updated timestamp, and "Refresh catalogue" button under **Settings → App sources → Wy Store** (with lightweight ETag background refreshes every 30 minutes and during manual update checks). Downloads the complete split-APK set with integrity, package, and signature checks before install.
- **GitHub Releases.** 122+ curated open-source apps across categories plus an instant `+` custom repository dialog accepting either full GitHub URLs or `owner/repo` slugs. Automatically picks stable releases and matching ABI/variant APKs (skipping rolling nightly tags and releases without a usable APK).
- **F-Droid.** Streaming `index-v2` support for the official F-Droid repository, a toggleable **IzzyOnDroid** preset, and custom HTTPS repositories (`https://` or `fdroidrepos://`). Includes a 6-hour TTL disk cache (ETag / `Last-Modified`), ABI/SDK version selection, and SHA-256 verification of downloaded APKs.
- **Three install methods.** Standard Android system installer, **Shizuku / Shizuku Next / Sui** for silent single-APK and split-APK installs and updates without root with automatic fallback to the system installer, or optional **Root** (Magisk, KernelSU, and other managers with hardened `su` probing and session installs).
- **First-Install Setup Wizard.** Guided 4-step onboarding on first launch: app sources, install method and permissions, smart RuStore-first adoption in place (zero uninstall or data loss; other sources stay collapsed and unchecked) with a recommendation to uninstall RuStore afterwards, and a 4th step to pick starter apps grouped by categories (noting that all other apps and games can be found in Search and Catalogue after setup). Skipped automatically on upgrades from older versions and re-runnable anytime from **Settings → Device & data → First-install setup wizard**.
- **Smart Apps tab.** Automatically detects installers and stores present on the device (Wy Store, RuStore, Google Play, AppGallery, Galaxy Store, GetApps, F-Droid, and others) and badges every installed app with its installer. Compact dropdown menus for sorting (by Name / Updated with reverse order), Source, and Status / Auto-update, a one-tap Reset control, and a refined search placeholder ("App or package name"). Bulk adoption summary (friendly to Android below 14 with no repetitive reinstall prompts), plus updates and uninstalls from one list.
- **ZSTD delta patching.** Updates apps by downloading only the changed difference instead of re-downloading the entire APK for RuStore, Wy Store Library, and Wy Store's own self-updates (3-release window), saving bandwidth and time. Supports HTTP Range resume, reuse of already-patched splits, and SHA-256 and signature verification. Toggleable in **Settings → Install & updates**, with transparent automatic fallback to downloading the full APK on any mismatch or error.
- **Collapsible "Updated in the last 24 hours" list.** On the Updates tab, a collapsed-by-default group with a counter reveals accepted and Wy Store-installed apps (including Wy Store self-updates) updated within the last 24 hours, sorted newest-first with version, source, and timestamp.
- **Redesigned Wy Hub UI.** Floating 4+1 bottom navigation bar (Home, Updates, Apps, Settings + floating Search button) with flowing pill animation; adaptive Light and Dark ambient gradient (graphite dark, light, and system themes); Manrope typeface (Kazakh, Uzbek, and Chinese keep the system font for full glyph coverage); and 9 accent colours or Material You wallpaper colours (Android 12+).
- **Unified Scaling & Density Studio.** Smooth UI scale, text size, and layout density controls with presets and a live preview in **Settings → Appearance → Scale and density**.
- **Work Profile / Shelter background check reliability.** Automatically reschedules background update checks on profile unlock and app update, runs overdue catch-up checks, provides dedicated work-profile battery optimization guidance, and includes work-profile status in the diagnostics report.
- **Unified Search and App Details.** Cross-source Search with Source and Category dropdown filters. On the App page: collapsible "What's new" section above Screenshots (collapsed by default, release date always visible), download count under the Install button, collapsible Additional Info (package ID and SHA-256 certificate details), and ratings and reviews for RuStore apps.
- **Animated downloads and resilient queue.** Backed by a database, survives reboots and dropped connections, and resumes with HTTP Range. Displays explicit pause reasons (`USER`, waiting for Wi-Fi, offline network, metered network) and recovers automatically once conditions return. New app downloads and installs take priority ahead of queued updates; in manual update mode, cancelling the first system install prompt cleanly stops the rest of the batch; and update checks do not re-download already-installed or catalog-mismatched versions. Open any app's page or inspect "What's new" straight from the queue and the Updates tab.
- **APK checks before install.** Package name, `versionCode`, completeness of the split-APK set, and the signing certificate are verified before files reach the installer. Compatible signatures update in place; on a real signature conflict or downgrade, removal and reinstallation require explicit consent with a data-loss warning.
- **Silent-by-default update notifications.** Ready-to-install update notifications arrive silently by default, with an opt-in sound toggle in **Settings → Notifications → Update notification sound**.
- **Catalogue sections and plain error messages.** RuStore sections on Home and a dedicated all-sections screen, with an option to switch to Wy Store's curated sections. Offline states show "No connection to the server" with a retry instead of "Nothing found", and apps requiring a newer Android version state it upfront when you tap Install.
- **Backup and traffic control.** Export and import settings, accepted apps, and added repositories as a single JSON file. Wi-Fi-only mode for background downloads, with confirmation before manual downloads over mobile data.
- **Android TV and adb installs.** The same APK runs on Android TV and Google TV with a remote-friendly UI (see [Android TV](#android-tv)), and scripts or agents can install apps without dialogs or root over adb (see [Installing over adb](#installing-over-adb-no-root)).
- **Nine languages.** Русский, English, Українська, Беларуская, Қазақша, Oʻzbekcha, Latviešu, 简体中文, Српски.

## Android TV

<table>
  <tr>
    <th width="33%" align="center">Home</th>
    <th width="33%" align="center">App page</th>
    <th width="33%" align="center">Apps</th>
  </tr>
  <tr>
    <td width="33%" align="center"><img src="docs/screenshots/tv/en/home.png" alt="Home on a TV" width="280"></td>
    <td width="33%" align="center"><img src="docs/screenshots/tv/en/app-page.png" alt="App page on a TV" width="280"></td>
    <td width="33%" align="center"><img src="docs/screenshots/tv/en/my-apps.png" alt="Apps on a TV" width="280"></td>
  </tr>
</table>

There is no separate build: the same APK installs on Android TV and Google TV running Android 9 or
newer and shows up in the TV launcher. The device type is detected automatically; if a set-top box
is detected as a phone, pick the type by hand in **Settings → Appearance → Device type** (Auto,
Phone, TV).

- **Remote control.** A tab menu along the top — Home, Search, Apps, Settings — with a clean
  `Wy Store` wordmark and "TV" badge in the header (no duplicate square icon). On cold start,
  focus reliably lands on Home and top-bar D-pad navigation stays cleanly bounded. Back leads
  outwards: from the content to the menu, from the menu to Home, and from Home out of the app.
  On return, focus sits on the card you opened. The TV Apps tab also supports D-pad sorting by
  Name or Last Updated.
- **Home.** The updates card, section tiles, rows by section and a "From GitHub" row. A TV has no
  notifications, so apps ready to install or update are gathered in a row at the top of Home.
- **App page.** TV screenshots, reviews and "What is new"; apps waiting for a download or an install
  have "What is new" too, on the Apps tab.
- **Look.** The same Wy Hub as on the phone, with the same choice of accent colour: the section
  tiles have glyphs, rows of cards run to the edges of the screen, and card names take up to three
  lines.
- **Search.** By text or by voice. Results come from the TV catalogue — and, if the phone catalogue
  is enabled, from all of RuStore — plus GitHub, Wy Store Library, and F-Droid.
- **Catalogue.** RuStore has a separate catalogue for TVs. The **"Catalogue on the TV"** setting:
  "TV apps" (the default), "Phone apps" or "Both". In "Both" mode phone apps get rows of their own
  and are labelled "For phone": many of them are not made for a remote. Apps installed from either
  catalogue keep updating whatever you choose.
- **Sources.** GitHub, Wy Store Library, and F-Droid are available on both phone and TV and can be
  toggled in **Settings → App sources**.

## Install

1. Download `wystore-<version>.apk` from the
   [latest release](https://github.com/wyrtensi/wystore/releases/latest).
2. Open the file. Android asks once for permission to install from this source.
3. On first launch, walk through the 4-step setup wizard — or skip it and configure things later.
4. After that Wy Store updates itself: it watches the releases in this repository and, when updating from one of the 3 most recent stable releases, downloads only a ZSTD delta patch instead of the full APK.

Every release carries two main APK files, `wystore-<version>.apk` and `wystore.apk`. They are the
same build with the same signature; the second one keeps the permanent
`releases/latest/download/wystore.apk` link working. The additional `wystore-deltas.json`,
`sigblock-*.bin`, and `delta-*.zst` assets are used by Wy Store itself for delta self-updates and do
not need to be downloaded manually.

The APK is signed with a permanent key whose fingerprint CI prints on every publish. To check the
file you downloaded:

```bash
apksigner verify --print-certs wystore-<version>.apk
```

### On a TV

Download the APK on the TV with a file manager, or install it from a computer:

```bash
adb install wystore.apk
```

When you install from the TV itself, Android asks once for permission to install unknown apps.

### Moving to 0.2.0 from an earlier version

Version 0.2.0 changed the application id from `dev.wystore` to `app.wystore`. To Android that is a
different app, so this one update has to be installed by hand:

1. In the old Wy Store: **Settings → Backup and transfer → Export**, save the file.
2. Install the new APK.
3. In the new Wy Store: **Settings → Backup and transfer → Import**, pick that file. Settings,
   accepted apps and added GitHub repositories carry over.
4. Uninstall the old version, or two stores will chase the same updates.
5. Grant the new app the battery optimisation exemption again, and confirm the update handover on
   the first update: both are tied to the application id and do not transfer.

Self-updating works as before from then on.

## How updates work

Finding an update and downloading it always works on its own. Installing it without a single tap
does not work everywhere, and that deserves an exact answer, because there are two confirmations on
the way and they are independent of each other.

### First: Android's own installer

Since Android 12 the system lets whoever installed an app update it without showing its dialog.
There are four conditions, and they hold together or not at all:

- it is an update, not a first install;
- Wy Store is recorded as this app's installer;
- the app being updated targets API 33 (Android 13) or newer;
- no one else owns the app's updates — Google Play, for instance.

When they hold, the system dialog does not appear at all. On Android 9, 10 and 11 no third-party
store can do this, RuStore included. Google Play can, on any version — not through a trick but
because it is a privileged system app holding `INSTALL_PACKAGES`, a permission an ordinary app is
never granted.

### Second: Google Play Protect

On a phone with Google services, Play Protect inspects every APK it has not seen before and raises
**its own** dialog — "send this app to Google for a security scan" — on top of any silent install.
It waits for a tap as long as it takes; until it is answered, nothing installs.

Play Protect remembers the file, not the app: the very same APK goes through silently the second
time. Which means in practice: a fresh build of a little-known app will almost certainly ask
whoever receives it early, while a popular app Google has already seen will not. On phones without
Google services this step does not exist.

This is not reasoning but what the device does. Verified on Android 16: the system dialog never
appeared for an update, and the Play Protect dialog appeared for every new file and for no file it
had already checked.

### The honest summary

- **With Shizuku / Shizuku Next / Sui (no root)** — single and split APKs install and update silently through Shizuku, Shizuku Next, or Sui, skipping the system dialog. If the service is stopped or permission is revoked, Wy Store falls back automatically to the standard system installer.
- **With root** — everything installs with no Android dialogs, first installs included: the install goes through `pm` as root, around the system installer's dialog. Root is off by default.
- **With the standard installer** — it depends. It usually works on Android 12+, but there is no guarantee: on devices with Google services the last word belongs to Play Protect, turning on whether Google has seen that particular file.

The download happens either way and asks nothing. A tap, where one is needed, confirms the install —
it does not start the download again.

### The settings behind the chain

All three are on by default:

| Setting | What it does |
|---|---|
| Download updates as they are found | A found update starts downloading on its own. Background checks respect the Wi-Fi-only mode. |
| Install right after downloading | A downloaded update goes to the installer without another tap. |
| Update without asking | Ask the system to skip its dialog where the system allows it. |

### Shizuku

Shizuku, Shizuku Next, and Sui let Wy Store install and update single and split APKs without system dialogs and without root access. Pick it in the first-install setup wizard or in **Settings → Install & updates**.

- After selecting **Shizuku**, tap "Grant permission" while the Shizuku service is running (started via wireless debugging or adb).
- APKs are streamed into a `pm` session with automatic cleanup of incomplete sessions, recording Wy Store as the installer.
- Every signature, package, and integrity check stays in full force.
- If Shizuku is not running, not installed, or permission is missing, Wy Store gracefully falls back to the standard system installer rather than blocking your install.

### Root

Root is optional and off by default. To turn it on: **Settings → Permission center → "Check
Root"** (or via **Install & updates**). The root manager (Magisk, KernelSU and others) shows its own
prompt — grant access to Wy Store (`app.wystore`). The card then reads "Available", or "Not granted"
if you refuse. `su` is looked for using hardened probing across standard device paths (`PATH`,
`/system/bin`, `/system/xbin`, `/sbin`, `/su/bin`, `/debug_ramdisk`, and dynamic Magisk paths); root
counts as granted only if `id` reports uid 0. KernelSU has a separate guide —
[KERNELSU_ROOT_RU.md](KERNELSU_ROOT_RU.md) (in Russian).

The switches are in settings, in the "Background updates" group, and work only while root is
granted:

| Setting | What it does |
|---|---|
| Silent root install | First installs, background updates, and already-downloaded ("Ready to install") batch updates across all sources (RuStore, Wy Store Library, GitHub, F-Droid) go through `pm` as root with no Android dialog (with stdin streaming fallback for SELinux restrictions, split-session cleanup, and safe fallback to Shizuku or the system dialog). Wy Store is recorded as the app's installer and, on Android 14 and newer, as its update owner too, just as with an install through the dialog. |
| Silent root uninstall | Off by default. The "Uninstall" button removes the app through root at once, with no confirmation, its data included. If root is not granted at that moment, Android's usual uninstall dialog opens. |
| Download updates in background (root) | The scheduled background check downloads updates even when "Download updates as they are found" is off. |

With root, the background check finds an update, downloads it and installs it through root on its
own while Wy Store is closed, without a single tap.

If root is revoked, "Check Root" shows "Not granted", silent install turns off, and installing goes
back to the Android dialog.

When `su` is called — the root manager may ask every time if access was not granted permanently:

- when you press "Check Root";
- at launch, if silent install or silent uninstall is on;
- in the background check — only when "Download updates as they are found" is off and "Download
  updates in background (root)" is on;
- on install and uninstall, if the matching switch is on.

The catalogue, search and app pages never ask for root.

### Installing over adb (no root)

A computer with adb can hand Wy Store a list of apps. The store fetches them from RuStore and
verifies them exactly as it does its own, and the computer installs them — with no dialog on the
phone and no root. Wy Store is recorded as their installer, they appear on the Apps tab, and their
updates come from the store from then on. It is meant for agents and scripts that set a phone up.

```bash
python tools/wystore_adb_install.py ru.ozon.app.android ru.nspk.mirpay
```

[ADB diagnostics](docs/adb-diagnostics.md)

The script brings Wy Store to the front, queues the packages, waits for the downloads, installs each
through a `pm` session (`pm install-create -i app.wystore`) and asks Wy Store to confirm the install.
Confirmation is given only when the version and signature on the phone are the ones verified at
download. Exit code 0 means everything was installed.

Without the script the same is done with `content call` against `content://app.wystore.agent`:

| Method | Argument | Answer |
|---|---|---|
| `install` | `pkg1,pkg2,...` (up to 50) | queue row ids, rejected names |
| `status` | comma-separated ids, or nothing | state, error, version and links to the verified APKs |
| `installed` | id | confirms the install: Wy Store adopts the app as its own |
| `cancel` | id | cancels the download |

Verified APKs are read as `content://app.wystore.agent/artifact/<id>/<n>`, for example
`content read --uri ... | pm install-write -S <size> <session> <n>.apk -`. Only adb's shell (and
root) may use the interface; other apps on the phone cannot call it.

On Xiaomi, installing over adb needs "USB debugging (Security settings)" turned on in Developer
options, otherwise Android answers `INSTALL_FAILED_USER_RESTRICTED`.

### Further limits

- A first install is always confirmed — except in Shizuku mode, root mode, and installs over adb.
- An app another store installed updates with a confirmation. Its updates can be handed to Wy Store
  from the app's own page: it is installed over the top once, with a confirmation, after which
  Wy Store is the installer of record. On Android below 14, bulk adoption enables tracking in place
  without repetitive per-app reinstall dialogs.
- If the catalogue's version is lower than the installed one, or the app is signed with a different
  key, nothing can install over it at all — Android refuses. The app then offers to uninstall and
  install again; the app's data is usually lost in the process.
- Apps installed from Google Play are left alone until explicitly enabled per app; if Google Play
  takes over updates, checks pause until resumed with explicit user consent.

## Security

- Before an install: package name, `versionCode`, exactly one base APK in the set, and the signing
  certificate (plus SHA-256 verification for F-Droid). For an app that is already installed the
  signature is compared against the installed copy and `versionCode` has to increase.
- Downloads are restricted to an allowlist of hosts, and redirects are parsed explicitly.
- Downloaded APKs live in the app's private storage and are removed according to the retention
  period and size limit you set.
- Silent installation (system, Shizuku, or root) weakens none of the checks: an APK with a foreign
  signature is refused in every mode.

Wy Store verifies delivery, not the apps themselves. What an installed program does is its
developer's business, and every page names the source.

Found a vulnerability? [SECURITY.md](SECURITY.md) covers what counts as a vulnerability, where to
send it, and why not to a public issue.

## Privacy

- No account, no registration, no sign-in.
- No analytics, ad SDKs or crash reporters.
- Requests go only to enabled sources: RuStore, GitHub, Wy Store Library, F-Droid repositories, and file hosts. Library upstream credentials are not in the client; Google sign-in is not required.
- The client identifies itself as `WyStore/<version>` and never creates a RuStore `User-Token`.
- Everything the app stores stays on the device. A backup is created on your command and saved
  wherever you point it.

The full text is in [PRIVACY.md](PRIVACY.md).

## Permissions

| Permission | Why |
|---|---|
| `INTERNET`, `ACCESS_NETWORK_STATE` | Fetching catalogues and APKs, checking the network type for Wi-Fi-only mode |
| `REQUEST_INSTALL_PACKAGES` | Installing downloaded APKs |
| `UPDATE_PACKAGES_WITHOUT_USER_ACTION`, `ENFORCE_UPDATE_OWNERSHIP` | Updating what Wy Store installed without a dialog |
| `REQUEST_DELETE_PACKAGES` | Uninstalling from the Apps list |
| `QUERY_ALL_PACKAGES` | Matching catalogues against what is installed: versions, statuses, installers, available updates |
| `POST_NOTIFICATIONS` | Notifications about found updates (silent by default) and download progress |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, `RUN_USER_INITIATED_JOBS` | Downloads the system will not kill halfway |
| `RECEIVE_BOOT_COMPLETED` | Restoring the check schedule after a reboot |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Requested optionally: without the exemption background checks arrive when the system feels like it |

## The data source and its limits

The app reads RuStore's public web endpoints — the same thing the site serves a browser. That is not
a supported client API and it can change without notice. The integration is isolated in
`RuStoreSource`, so a change on the source's side shows up as a format error rather than as corrupt
data in the catalogue.

Free apps are supported. Paid apps, in-app purchases and anything requiring a RuStore sign-in are
not.

The endpoints, the reason behind HTTP 419 and the fallback behaviour are described in
[docs/RUSTORE_API_COMPATIBILITY_RU.md](docs/RUSTORE_API_COMPATIBILITY_RU.md) (Russian).

## Requirements

- **Android 9.0 (API 28)** or newer. That is Wy Store's own minimum; apps in the catalogue often
  need something newer, and each app's page states the version it needs before the download rather
  than after. Pressing "Install" on an app that needs a newer Android says at once which one.
- Permission to install unknown apps: Android asks for it on the first install.
- Shizuku and root are optional. Without them, installing without confirmation is possible for updates
  only, on Android 12 and newer only, and only while Play Protect does not intervene. With Shizuku,
  silent single and split-APK installs work without root. With root, everything installs with no
  Android dialogs, first installs included, and uninstalling can skip confirmation if you choose. See
  "How updates work" for the detail.
- **Android TV and Google TV** on Android 9 and newer — with the same APK. A TV has no notifications,
  so what is ready to install is shown on Home.
- ABI, SDK (`minSdk`/`maxSdk`), screen density, and locales are detected automatically, and the
  matching APK set is chosen.

## Questions

**Is a RuStore or Google account needed?** No. The app neither creates accounts nor requires signing in to RuStore or Google.

**Does Wy Store replace the RuStore client?** For installing and updating free apps, yes. Paid
content and purchases stay with the official client.

**What happens to installed apps if Wy Store is removed?** Nothing: the system installed them and
they stay. Only the automatic updates stop.

**Why does it need the list of installed packages?** To show a real status in the catalogue —
installed, update available, versions match, and which store installed each app. The list is never sent anywhere.

**Can I add my own GitHub or F-Droid repository?** Yes. In the GitHub section, tap `+` and enter a repository URL or `owner/repo` slug (rolling nightly tags and releases without a usable APK are skipped). Under F-Droid source settings, you can toggle IzzyOnDroid and add any custom HTTPS `index-v2` repository.

**How do I request a Google Play app for Wy Store Library?** Use the web form at [wystore.ru/feedback/](https://wystore.ru/feedback/) — no login required, only the app name is needed (Google Play link is optional). You can also reach out in the [Telegram community chat](https://t.me/+_YytpJdDHgQ4OTYy).

## Building

JDK 17 or newer and Android SDK Platform 36.

```bash
./gradlew :app:assembleDebug
```

The APK lands in `app/build/outputs/apk/debug/app-debug.apk`.

Tests:

```bash
./gradlew :app:testDebugUnitTest
```

Instrumented tests, with a device or emulator attached:

```bash
./gradlew :app:connectedDebugAndroidTest
```

### Release signing

The signature check applies to Wy Store itself, so a build you make locally will not be updated by a
published release, and vice versa: to Android they are different apps.

Create a key (`keytool` asks for the password itself — do not put it in the command):

```bash
keytool -genkeypair -v -keystore outputs/wystore-release.jks -alias wystore -keyalg RSA -keysize 4096 -validity 10000
```

Signing data comes from `keystore.properties` in the repository root (gitignored; template in
[keystore.properties.example](keystore.properties.example)) or from the environment variables
`WYSTORE_KEYSTORE`, `WYSTORE_KEYSTORE_PASSWORD`, `WYSTORE_KEY_ALIAS`, `WYSTORE_KEY_PASSWORD`. All
four are required: with any of them missing the release build stays unsigned rather than being
signed with the debug key silently.

### Publishing

The entry in [CHANGELOG.md](CHANGELOG.md) under the new version number comes first, then the tag.
The GitHub release text is taken from that section, and a tag without an entry fails the build.

```bash
git tag v<version> && git push origin v<version>
```

CI builds the release from the tag — [.github/workflows/release.yml](.github/workflows/release.yml).
The repository secrets must hold `WYSTORE_KEYSTORE_BASE64` (the key file in base64),
`WYSTORE_KEYSTORE_PASSWORD`, `WYSTORE_KEY_ALIAS` and `WYSTORE_KEY_PASSWORD`. The workflow verifies
that the APK is signed and fails if it is not.

The signing key in CI secrets is available to anyone who can change a workflow in this repository.
If that is unacceptable, build releases locally and upload the APK by hand.

## Project layout

| Path | What lives there |
|---|---|
| `app/src/main/java/dev/wystore/data` | Sources (RuStore, Library, GitHub, F-Droid), catalogue, models, APK verification |
| `app/src/main/java/dev/wystore/updates` | Download queue, system & Shizuku installation, schedulers |
| `app/src/main/java/dev/wystore/root` | Optional root installer and `su` probing |
| `app/src/main/java/dev/wystore/background` | Workers, notification and battery policy |
| `app/src/main/java/dev/wystore/selfupdate` | Wy Store's own updates |
| `app/src/main/java/dev/wystore/localization` | Turning typed error codes into text |
| `app/src/main/java/dev/wystore/ui` | Compose screens, setup wizard, Wy Hub theme, shared components |
| `app/src/test` | Unit tests, including HTML fixtures captured from the source |
| `app/src/androidTest` | Instrumented tests |

The source tree is still `dev/wystore`: that is the Java package namespace. The Android application
id is set separately and is `app.wystore`.

## Feedback, Bug Reports, Ideas & Google Play App Requests

- **Web form (no login required):** [wystore.ru/feedback/](https://wystore.ru/feedback/) — submit bug reports, feature ideas, and requests to add apps to Wy Store Library (only the app name is required; Google Play link is optional).
- **Community discussion:** [Telegram chat](https://t.me/+_YytpJdDHgQ4OTYy).
- **Issue tracker:** [GitHub Issues](https://github.com/wyrtensi/wystore/issues).
- **Support the project:** [wystore.ru/donate/](https://wystore.ru/donate/).

A bug report is easier to act on with a diagnostics report attached: **Settings → About → Diagnostics
report**. It carries the Android version, the device model, Shizuku, root and permission status, the
queue and the last failures — no accounts, no links, no file paths.

## Licence

MIT, see [LICENSE](LICENSE).
