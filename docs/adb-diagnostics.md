# Diagnostics over adb

Connect an Android device with USB debugging enabled and select its serial
explicitly. No root or interactive Wy Store screen is required.

```powershell
python tools/wystore_adb_diagnostics.py -s emulator-5554 -o outputs/diagnostics/wystore.txt
```

The helper saves the same UTF-8 report as the in-app diagnostics export. It
includes queue errors, recent failure events, update workers, permissions and
store settings. It does not export Google credentials, account data, private
application files or an unrestricted device logcat.

The underlying read-only endpoint is:

```text
adb -s emulator-5554 exec-out content read --uri content://app.wystore.agent/diagnostics
```

Only adb shell and root UIDs may read this endpoint. Other application UIDs
are rejected. The Python helper preserves the output bytes on Windows; shell
redirection may use a different text encoding.

The installed Wy Store build must contain this endpoint. Older releases
report that the URI is unavailable; use their in-app diagnostics export.

## Installing apps over adb

The same `content://app.wystore.agent` provider (restricted to adb shell and
root UIDs) can download, verify, and hand off apps from any enabled Wy Store
source: RuStore, Wy Store Library, F-Droid, GitHub, or automatic source
resolution (`auto`).

### Helper script (`tools/wystore_adb_install.py`)

```powershell
# Automatic source resolution (RuStore -> Wy Store Library -> F-Droid -> GitHub catalog -> RuStore fallback)
python tools/wystore_adb_install.py -s emulator-5554 ru.ozon.app.android org.telegram.messenger

# Explicit default source via --source (auto, rustore, wystore, library, fdroid, github)
python tools/wystore_adb_install.py -s emulator-5554 --source wystore org.telegram.messenger
python tools/wystore_adb_install.py -s emulator-5554 --source fdroid org.fdroid.fdroid
python tools/wystore_adb_install.py -s emulator-5554 --source github amnezia-vpn/amnezia-client

# Per-item <source>:<target> prefixes in a single mixed batch
python tools/wystore_adb_install.py -s emulator-5554 `
  rustore:ru.ozon.app.android `
  wystore:org.telegram.messenger `
  fdroid:org.fdroid.fdroid `
  github:amnezia-vpn/amnezia-client `
  github:org.amnezia.vpn `
  auto:ru.beru.android
```

`library:<pkg>` is accepted as an alias for `wystore:<pkg>`. For `github`, the
target may be `owner/repo`, a `https://github.com/owner/repo` URL, or a package
name mapped in Wy Store's curated GitHub catalog.

### Direct `content call` interface

```text
adb -s emulator-5554 shell content call --uri content://app.wystore.agent --method install --arg "org.telegram.messenger" --extra source:s:wystore
adb -s emulator-5554 shell content call --uri content://app.wystore.agent --method install --arg "wystore:org.telegram.messenger,fdroid:org.fdroid.fdroid,github:amnezia-vpn/amnezia-client"
adb -s emulator-5554 shell content call --uri content://app.wystore.agent --method status
```

Each queued item in `install` and each row in `status` includes `"source"`
(`RUSTORE`, `WY_STORE`, `FDROID`, or `GITHUB`), and GitHub rows also include
`"githubRepository"`.
