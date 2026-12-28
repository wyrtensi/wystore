#!/usr/bin/env python3
"""Install a list of apps through Wy Store over adb, without root.

Wy Store fetches each target from any enabled source (RuStore, Wy Store Library, F-Droid, GitHub,
or automatic source resolution) and verifies it, as it does for its own queue. This script then
installs the verified files silently through a pm session, which names Wy Store as the installer.
Afterwards the apps are Wy Store's managed apps and get their updates from it.

    python tools/wystore_adb_install.py ru.package.one ru.package.two
    python tools/wystore_adb_install.py --source wystore com.example.app
    python tools/wystore_adb_install.py wystore:com.example.app fdroid:org.fdroid.fdroid github:owner/repo
    python tools/wystore_adb_install.py -s <serial> --timeout 1800 ru.package.one

Exit code 0 means every target was installed and confirmed by Wy Store. Design:
docs/plans/2026-10-09-adb-agent-install.md.
"""
import argparse
import json
import shlex
import subprocess
import sys
import time

AUTHORITY = "content://app.wystore.agent"
ACTIVITY = "app.wystore/dev.wystore.MainActivity"
FAILED_STATES = {"FAILED", "CANCELED", "SKIPPED"}
SOURCE_CHOICES = ["auto", "rustore", "wystore", "library", "fdroid", "github"]


def _subprocess_kwargs():
    if sys.platform == "win32":
        return {"creationflags": getattr(subprocess, "CREATE_NO_WINDOW", 0x08000000)}
    return {}


def format_source(item, label=None):
    source = item.get("source")
    repo = item.get("githubRepository")
    if source and repo and repo != label:
        return f"{source} ({repo})"
    return source or ""


class Adb:
    def __init__(self, serial):
        self.base = ["adb"] + (["-s", serial] if serial else [])

    def shell(self, command):
        # The status carries app names in Russian, as UTF-8. Decoded with the Windows code page they
        # failed, stdout came back empty and the run died halfway through the queue.
        result = subprocess.run(
            self.base + ["shell", command],
            capture_output=True, text=True, encoding="utf-8", errors="replace",
            **_subprocess_kwargs(),
        )
        return (result.stdout + result.stderr).strip()

    def call(self, method, arg=None, extras=None):
        command = f"content call --uri {AUTHORITY} --method {method}"
        if arg:
            command += f" --arg {shlex.quote(arg)}"
        if extras:
            for key, value in extras.items():
                if value is not None:
                    command += f" --extra {shlex.quote(f'{key}:s:{value}')}"
        out = self.shell(command)
        # Result: Bundle[{json={...}}]
        if "json=" not in out:
            raise RuntimeError(f"Wy Store did not answer {method}: {out}")
        return json.loads(out[out.index("json=") + 5: out.rindex("}]")])


def install_row(adb, row):
    artifacts = row["artifacts"]
    total = sum(a["size"] for a in artifacts)
    created = adb.shell(f"pm install-create -r -i app.wystore -S {total}")
    if "[" not in created:
        return False, created
    session = created[created.index("[") + 1: created.index("]")]
    for index, artifact in enumerate(artifacts):
        written = adb.shell(
            f"content read --uri {artifact['uri']} | pm install-write -S {artifact['size']} {session} {index}.apk -"
        )
        if "Success" not in written:
            adb.shell(f"pm install-abandon {session}")
            return False, written
    committed = adb.shell(f"pm install-commit {session}")
    if "Success" not in committed:
        return False, committed
    return True, committed


def hint(message):
    if "INSTALL_FAILED_USER_RESTRICTED" in message:
        return (" - on Xiaomi turn on Developer options > 'USB debugging (Security settings)'"
                " and allow 'Install via USB'")
    return ""


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument(
        "packages",
        nargs="+",
        help="package names or <source>:<target> specs (e.g. wystore:pkg, fdroid:pkg, github:owner/repo)",
    )
    parser.add_argument("-s", "--serial", help="adb device serial")
    parser.add_argument(
        "--source",
        choices=SOURCE_CHOICES,
        default="auto",
        help="default source for arguments without a <source>: prefix (default: auto)",
    )
    parser.add_argument("--timeout", type=int, default=1800, help="seconds to wait for downloads")
    args = parser.parse_args()
    # Progress and errors go to two streams; keep them in the order they happened.
    sys.stdout.reconfigure(line_buffering=True)
    adb = Adb(args.serial)

    # A user-initiated transfer may only be scheduled by an app that is on screen.
    adb.shell(f"am start -n {ACTIVITY}")
    time.sleep(2)

    answer = adb.call("install", ",".join(args.packages), extras={"source": args.source})
    pending = {}
    failed = []
    if answer.get("invalidSource"):
        print(f"invalid default source: {answer['invalidSource']}", file=sys.stderr)
        failed.append(f"--source={answer['invalidSource']}")
    for name in answer.get("invalid", []):
        print(f"{name}: invalid target or source specification", file=sys.stderr)
        failed.append(name)
    for name in answer.get("overLimit", []):
        print(f"{name}: over the per-call limit, not queued", file=sys.stderr)
        failed.append(name)
    for item in answer.get("queued", []):
        label = item.get("githubRepository") or item["package"]
        src = format_source(item, label=label)
        src_part = f" [{src}]" if src else ""
        if "id" in item:
            pending[item["id"]] = label
            print(f"{label}{src_part}: queued ({item['id']})")
        else:
            failed.append(label)
            print(f"{label}{src_part}: {item.get('error', 'not queued')}", file=sys.stderr)

    done = []
    deadline = time.time() + args.timeout
    while pending and time.time() < deadline:
        status = adb.call("status", ",".join(pending))
        for row in status["rows"]:
            name, state = row["package"], row["state"]
            src = format_source(row, label=name)
            src_part = f" [{src}]" if src else ""
            if state == "READY_TO_INSTALL" and row["artifacts"]:
                ok, message = install_row(adb, row)
                if not ok:
                    print(f"{name}{src_part}: install failed: {message}{hint(message)}", file=sys.stderr)
                    failed.append(name)
                else:
                    confirmed = adb.call("installed", row["id"])
                    if confirmed.get("confirmed"):
                        print(f"{name}{src_part}: installed {row['versionName']}, Wy Store is its installer")
                        done.append(name)
                    else:
                        print(f"{name}{src_part}: installed, but Wy Store refused it: {confirmed.get('reason')}", file=sys.stderr)
                        failed.append(name)
                pending.pop(row["id"], None)
            elif state == "INSTALLED":
                print(f"{name}{src_part}: already installed by Wy Store")
                done.append(name)
                pending.pop(row["id"], None)
            elif state in FAILED_STATES:
                print(f"{name}{src_part}: {state} {row.get('error', '')} {row.get('detail', '')}".rstrip(), file=sys.stderr)
                failed.append(name)
                pending.pop(row["id"], None)
        missing = set(pending) - {row["id"] for row in status["rows"]}
        for queue_id in missing:
            print(f"{pending.pop(queue_id)}: removed from the queue in the app", file=sys.stderr)
        if pending:
            time.sleep(3)

    for name in pending.values():
        print(f"{name}: timed out waiting for the download", file=sys.stderr)
        failed.append(name)
    print(f"installed {len(done)}, failed {len(failed)}")
    return 0 if not failed else 1


if __name__ == "__main__":
    sys.exit(main())
