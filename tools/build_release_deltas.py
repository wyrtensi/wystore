#!/usr/bin/env python3
"""Generate ZSTD delta patches for Wy Store self-updates attached to a GitHub Release.

Uses the exact same APK normalization and ZSTD prefix-dictionary format as Wy Store's
Android `NormalizedApkInputStream` + `RuStoreDeltaPatcher`:
- Strips the APK Signing Block v2/v3 immediately preceding the ZIP Central Directory
  and adjusts the 4-byte LE EOCD central directory offset.
- Compresses the normalized target APK with `zstd --patch-from=<old_norm>` using an
  adaptive `--long=<k>` window (`k` in `[20, 28]`).
- Emits one shared target signing block (`sigblock-<16-hex>.bin`), up to `--window`
  previous-release patch files (`delta-<from>-to-<to>-<12-hex>.zst`), and a
  `wystore-deltas.json` manifest referencing asset filenames + SHA-256 digests + sizes.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import re
import shutil
import struct
import subprocess
import sys
import tempfile
import urllib.error
import urllib.request
from pathlib import Path

EOCD_SIGNATURE = b"PK\x05\x06"
CENTRAL_DIR_SIGNATURE = b"PK\x01\x02"
APK_SIG_BLOCK_MAGIC = b"APK Sig Block 42"
EOCD_MIN_SIZE = 22
EOCD_CD_OFFSET_FIELD = 16
MAX_EOCD_SEARCH_WINDOW = 65536 + EOCD_MIN_SIZE
MIN_SIG_BLOCK_TOTAL_SIZE = 32
ZSTD_FRAME_MAGIC = 0xFD2FB528
ZSTD_SKIPPABLE_MAGIC_MASK = 0xFFFFFFF0
ZSTD_SKIPPABLE_MAGIC_VALUE = 0x184D2A50
MAX_ZSTD_SKIPPABLE_FRAMES = 8

SCHEMA_VERSION = 1
MANIFEST_FILENAME = "wystore-deltas.json"
DEFAULT_WINDOW = 3
DEFAULT_MIN_WINDOW_LOG = 20
DEFAULT_MAX_WINDOW_LOG = 28
DEFAULT_COMPRESSION_LEVEL = 12
DEFAULT_MAX_DELTA_RATIO = 0.70
DEFAULT_MIN_TARGET_BYTES = 2 * 1024 * 1024
DEFAULT_MAX_SOURCE_BYTES = 256 * 1024 * 1024
_CHUNK_SIZE = 256 * 1024
_SAFE_TAG_RE = re.compile(r"[^A-Za-z0-9._-]+")
_VERSIONED_APK_RE = re.compile(r"^wystore-.+\.apk$", re.IGNORECASE)


def choose_window_log(
    old_norm_size: int,
    new_norm_size: int,
    min_log: int = DEFAULT_MIN_WINDOW_LOG,
    max_log: int = DEFAULT_MAX_WINDOW_LOG,
) -> int:
    """Choose the smallest ZSTD window_log k in [min_log, max_log] with (1 << k) >= old + new."""
    if min_log > max_log:
        raise ValueError("min_log must not exceed max_log")
    total = max(0, int(old_norm_size)) + max(0, int(new_norm_size))
    k = min_log
    while k < max_log and (1 << k) < total:
        k += 1
    return k


def _load_zstandard():
    try:
        import zstandard  # type: ignore

        return zstandard
    except ImportError:
        return None


def zstd_available() -> bool:
    return shutil.which("zstd") is not None or _load_zstandard() is not None


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with Path(path).open("rb") as stream:
        for chunk in iter(lambda: stream.read(_CHUNK_SIZE), b""):
            digest.update(chunk)
    return digest.hexdigest()


def sanitize_tag(tag: str) -> str:
    cleaned = _SAFE_TAG_RE.sub("-", tag.strip()).strip(".-")
    return cleaned or "prev"


def find_eocd(stream, file_length: int):
    if file_length < EOCD_MIN_SIZE:
        return None
    search_start = max(0, file_length - MAX_EOCD_SEARCH_WINDOW)
    window_size = file_length - search_start
    stream.seek(search_start)
    tail = stream.read(window_size)
    if len(tail) != window_size:
        return None

    pos = window_size - EOCD_MIN_SIZE
    while pos >= 0:
        if tail[pos : pos + 4] == EOCD_SIGNATURE:
            eocd_offset = search_start + pos
            comment_length = struct.unpack_from("<H", tail, pos + 20)[0]
            if eocd_offset + EOCD_MIN_SIZE + comment_length == file_length:
                cd_offset = struct.unpack_from("<I", tail, pos + EOCD_CD_OFFSET_FIELD)[0]
                return eocd_offset, cd_offset
        pos -= 1
    return None


def find_signing_block(stream, cd_offset: int):
    if cd_offset < MIN_SIG_BLOCK_TOTAL_SIZE:
        return None
    magic_offset = cd_offset - 16
    stream.seek(magic_offset)
    if stream.read(16) != APK_SIG_BLOCK_MAGIC:
        return None
    stream.seek(magic_offset - 8)
    size_raw = stream.read(8)
    if len(size_raw) != 8:
        return None
    block_size = struct.unpack("<Q", size_raw)[0]
    if block_size < 24 or block_size > cd_offset - 8:
        return None
    total_size = block_size + 8
    if total_size < MIN_SIG_BLOCK_TOTAL_SIZE:
        return None
    start_offset = cd_offset - total_size
    if start_offset < 0 or start_offset >= cd_offset:
        return None
    stream.seek(start_offset)
    leading_size_raw = stream.read(8)
    if len(leading_size_raw) != 8:
        return None
    leading_block_size = struct.unpack("<Q", leading_size_raw)[0]
    if leading_block_size != block_size:
        return None
    return start_offset, total_size


def normalize_apk(apk_path: Path, normalized_out: Path):
    """Strip the APK Signing Block and adjust EOCD central directory offset."""
    apk_path = Path(apk_path)
    normalized_out = Path(normalized_out)
    file_length = apk_path.stat().st_size
    with apk_path.open("rb") as stream:
        eocd = find_eocd(stream, file_length)
        if eocd is None:
            return None
        eocd_offset, cd_offset = eocd
        if cd_offset < 0 or cd_offset >= file_length:
            return None
        sig_block = find_signing_block(stream, cd_offset)
        if sig_block is None:
            return None
        skip_start, sig_total_size = sig_block
        if skip_start + sig_total_size != cd_offset:
            return None

        stream.seek(cd_offset)
        if stream.read(4) != CENTRAL_DIR_SIGNATURE:
            return None

        stream.seek(skip_start)
        sig_bytes = stream.read(sig_total_size)
        if len(sig_bytes) != sig_total_size:
            return None

        norm_digest = hashlib.sha256()
        norm_size = 0
        eocd_cd_field_pos = eocd_offset + EOCD_CD_OFFSET_FIELD
        patched_cd_offset_bytes = struct.pack("<I", skip_start)

        normalized_out.parent.mkdir(parents=True, exist_ok=True)
        with normalized_out.open("wb") as out:
            stream.seek(0)
            remaining = skip_start
            while remaining > 0:
                chunk = stream.read(min(_CHUNK_SIZE, remaining))
                if not chunk:
                    raise ValueError("Unexpected EOF while normalizing APK prefix")
                out.write(chunk)
                norm_digest.update(chunk)
                norm_size += len(chunk)
                remaining -= len(chunk)

            stream.seek(cd_offset)
            tail = bytearray(stream.read(file_length - cd_offset))
            field_in_tail = eocd_cd_field_pos - cd_offset
            if field_in_tail < 0 or field_in_tail + 4 > len(tail):
                raise ValueError("EOCD central directory offset field out of tail bounds")
            tail[field_in_tail : field_in_tail + 4] = patched_cd_offset_bytes
            tail_bytes = bytes(tail)
            out.write(tail_bytes)
            norm_digest.update(tail_bytes)
            norm_size += len(tail_bytes)

    return {
        "norm_sha256": norm_digest.hexdigest(),
        "norm_size": norm_size,
        "signing_block": sig_bytes,
        "signing_block_sha256": sha256_bytes(sig_bytes),
        "final_sha256": sha256_file(apk_path),
        "final_size": file_length,
    }


def parse_zstd_frame_header(data: bytes):
    """Parse an RFC 8878 ZSTD frame header, mirroring Android's ZstdFrameHeader."""
    view = memoryview(data)
    length = len(view)
    pos = 0
    skipped = 0
    while True:
        if pos + 4 > length:
            return None
        magic = struct.unpack_from("<I", view, pos)[0]
        pos += 4
        if magic == ZSTD_FRAME_MAGIC:
            break
        if (
            (magic & ZSTD_SKIPPABLE_MAGIC_MASK) == ZSTD_SKIPPABLE_MAGIC_VALUE
            and skipped < MAX_ZSTD_SKIPPABLE_FRAMES
        ):
            if pos + 4 > length:
                return None
            frame_size = struct.unpack_from("<I", view, pos)[0]
            pos += 4 + frame_size
            if pos > length:
                return None
            skipped += 1
            continue
        return None

    if pos >= length:
        return None
    fhd = view[pos]
    pos += 1
    fcs_flag = (fhd >> 6) & 0x03
    single_segment = bool((fhd >> 5) & 0x01)
    dict_id_flag = fhd & 0x03

    window_size = None
    if not single_segment:
        if pos >= length:
            return None
        window_desc = view[pos]
        pos += 1
        exponent = (window_desc >> 3) & 0x1F
        mantissa = window_desc & 0x07
        window_base = 1 << (10 + exponent)
        window_size = window_base + (window_base >> 3) * mantissa

    dict_id_len = (0, 1, 2, 4)[dict_id_flag]
    pos += dict_id_len
    if pos > length:
        return None

    if fcs_flag == 0:
        fcs_len = 1 if single_segment else 0
    elif fcs_flag == 1:
        fcs_len = 2
    elif fcs_flag == 2:
        fcs_len = 4
    else:
        fcs_len = 8

    if pos + fcs_len > length:
        return None
    frame_content_size = None
    if fcs_len == 1:
        frame_content_size = view[pos]
    elif fcs_len == 2:
        frame_content_size = struct.unpack_from("<H", view, pos)[0] + 256
    elif fcs_len == 4:
        frame_content_size = struct.unpack_from("<I", view, pos)[0]
    elif fcs_len == 8:
        frame_content_size = struct.unpack_from("<Q", view, pos)[0]

    if single_segment:
        window_size = frame_content_size

    return {
        "single_segment": single_segment,
        "window_size": window_size,
        "frame_content_size": frame_content_size,
        "dict_id_flag": dict_id_flag,
    }


def read_zstd_frame_header(path: Path):
    path = Path(path)
    if not path.is_file():
        return None
    file_size = path.stat().st_size
    with path.open("rb") as stream:
        skipped = 0
        while True:
            magic_raw = stream.read(4)
            if len(magic_raw) != 4:
                return None
            magic = struct.unpack("<I", magic_raw)[0]
            if magic == ZSTD_FRAME_MAGIC:
                rest = stream.read(14)
                return parse_zstd_frame_header(magic_raw + rest)
            if (
                (magic & ZSTD_SKIPPABLE_MAGIC_MASK) == ZSTD_SKIPPABLE_MAGIC_VALUE
                and skipped < MAX_ZSTD_SKIPPABLE_FRAMES
            ):
                size_raw = stream.read(4)
                if len(size_raw) != 4:
                    return None
                frame_size = struct.unpack("<I", size_raw)[0]
                next_pos = stream.tell() + frame_size
                if next_pos > file_size:
                    return None
                stream.seek(next_pos)
                skipped += 1
                continue
            return None


def generate_zstd_patch(
    old_norm_path: Path,
    new_norm_path: Path,
    patch_out_path: Path,
    *,
    level: int = DEFAULT_COMPRESSION_LEVEL,
    window_log: int = DEFAULT_MAX_WINDOW_LOG,
) -> None:
    """Compress new_norm_path using old_norm_path as a raw ZSTD prefix dictionary."""
    old_norm_path = Path(old_norm_path)
    new_norm_path = Path(new_norm_path)
    patch_out_path = Path(patch_out_path)
    patch_out_path.parent.mkdir(parents=True, exist_ok=True)

    cli = shutil.which("zstd")
    if cli is not None:
        run_kwargs: dict = {
            "capture_output": True,
            "text": True,
            "check": False,
        }
        if hasattr(subprocess, "CREATE_NO_WINDOW"):
            run_kwargs["creationflags"] = subprocess.CREATE_NO_WINDOW
        cmd = [
            cli,
            f"--patch-from={old_norm_path}",
            f"--long={window_log}",
        ]
        if window_log > 27:
            cmd.append(f"--memory={1 << (window_log - 20)}MB")
        cmd.extend(
            [
                f"-{level}",
                "-T0",
                "--force",
                "--quiet",
                "-o",
                str(patch_out_path),
                str(new_norm_path),
            ]
        )
        result = subprocess.run(cmd, **run_kwargs)
        if result.returncode != 0 or not patch_out_path.is_file():
            raise RuntimeError(f"zstd delta compression failed: {result.stderr.strip()}")
        return

    zstd = _load_zstandard()
    if zstd is not None:
        new_size = new_norm_path.stat().st_size
        dict_data = zstd.ZstdCompressionDict(
            old_norm_path.read_bytes(),
            dict_type=zstd.DICT_TYPE_RAWCONTENT,
        )
        params = zstd.ZstdCompressionParameters.from_level(
            level,
            window_log=window_log,
            enable_ldm=1,
            threads=-1,
        )
        compressor = zstd.ZstdCompressor(dict_data=dict_data, compression_params=params)
        with new_norm_path.open("rb") as src, patch_out_path.open("wb") as dst:
            compressor.copy_stream(src, dst, size=new_size)
        return

    raise RuntimeError("Neither zstd CLI nor python-zstandard is available")


def select_previous_release_apks(
    releases: list[dict],
    current_tag: str,
    window: int = DEFAULT_WINDOW,
) -> list[tuple[str, str, str]]:
    """Select up to `window` previous stable releases carrying a Wy Store APK asset.

    Returns list of `(tag_name, asset_name, browser_download_url)` tuples in newest-first order.
    """
    selected: list[tuple[str, str, str]] = []
    seen_tags: set[str] = {current_tag.strip()}
    for release in releases:
        if len(selected) >= window:
            break
        if release.get("draft") or release.get("prerelease"):
            continue
        tag = str(release.get("tag_name") or "").strip()
        if not tag or tag in seen_tags:
            continue
        assets = release.get("assets") or []
        apk_asset = None
        for asset in assets:
            name = str(asset.get("name") or "")
            url = str(asset.get("browser_download_url") or "")
            if _VERSIONED_APK_RE.match(name) and url.startswith("https://"):
                apk_asset = (tag, name, url)
                break
        if apk_asset is None:
            for asset in assets:
                name = str(asset.get("name") or "")
                url = str(asset.get("browser_download_url") or "")
                if name.lower() == "wystore.apk" and url.startswith("https://"):
                    apk_asset = (tag, name, url)
                    break
        if apk_asset is not None:
            seen_tags.add(tag)
            selected.append(apk_asset)
    return selected


def fetch_previous_releases(repo: str, token: str | None = None) -> list[dict]:
    url = f"https://api.github.com/repos/{repo}/releases?per_page=20"
    headers = {
        "Accept": "application/vnd.github+json",
        "X-GitHub-Api-Version": "2022-11-28",
        "User-Agent": "WyStore-Release-Delta-Builder",
    }
    if token:
        headers["Authorization"] = f"Bearer {token}"
    req = urllib.request.Request(url, headers=headers)
    with urllib.request.urlopen(req, timeout=30) as resp:
        return json.loads(resp.read().decode("utf-8"))


def download_file(url: str, dest: Path, token: str | None = None) -> Path:
    headers = {"User-Agent": "WyStore-Release-Delta-Builder"}
    if token and url.startswith("https://api.github.com/"):
        headers["Authorization"] = f"Bearer {token}"
    req = urllib.request.Request(url, headers=headers)
    dest.parent.mkdir(parents=True, exist_ok=True)
    with urllib.request.urlopen(req, timeout=120) as resp, dest.open("wb") as out:
        shutil.copyfileobj(resp, out, length=_CHUNK_SIZE)
    return dest


def build_release_deltas(
    target_apk: Path,
    target_tag: str,
    previous_apks: list[tuple[str, Path]],
    output_dir: Path,
    *,
    max_ratio: float = DEFAULT_MAX_DELTA_RATIO,
    min_target_bytes: int = DEFAULT_MIN_TARGET_BYTES,
    max_source_bytes: int = DEFAULT_MAX_SOURCE_BYTES,
    level: int = DEFAULT_COMPRESSION_LEVEL,
    compressor=None,
) -> dict:
    """Build ZSTD deltas from each `(from_tag, apk_path)` to `target_apk` and write the manifest."""
    target_apk = Path(target_apk)
    output_dir = Path(output_dir)
    output_dir.mkdir(parents=True, exist_ok=True)
    if not target_apk.is_file():
        raise FileNotFoundError(f"Target APK not found: {target_apk}")

    target_size = target_apk.stat().st_size
    target_sha = sha256_file(target_apk)
    safe_target = sanitize_tag(target_tag)

    manifest: dict = {
        "schema_version": SCHEMA_VERSION,
        "algorithm": "ZSTD",
        "target_tag": target_tag,
        "target_apk": target_apk.name,
        "target_sha256": target_sha,
        "target_size": target_size,
        "signature_block": None,
        "deltas": [],
    }

    if target_size < min_target_bytes or target_size > max_source_bytes or not previous_apks:
        (output_dir / MANIFEST_FILENAME).write_text(
            json.dumps(manifest, indent=2, sort_keys=False) + "\n", encoding="utf-8"
        )
        return manifest

    with tempfile.TemporaryDirectory(prefix="wystore-delta-") as work:
        work_dir = Path(work)
        new_norm = work_dir / "target.norm.apk"
        new_info = normalize_apk(target_apk, new_norm)
        if new_info is None:
            (output_dir / MANIFEST_FILENAME).write_text(
                json.dumps(manifest, indent=2) + "\n", encoding="utf-8"
            )
            return manifest

        sig_bytes = new_info["signing_block"]
        sig_sha = new_info["signing_block_sha256"]
        sig_size = len(sig_bytes)
        sig_name = f"sigblock-{sig_sha[:16]}.bin"

        seen_norm_hashes: set[str] = set()
        deltas: list[dict] = []

        for idx, (from_tag, old_apk) in enumerate(previous_apks):
            old_apk = Path(old_apk)
            if not old_apk.is_file():
                continue
            old_size = old_apk.stat().st_size
            if old_size <= 0 or old_size > max_source_bytes:
                continue

            try:
                old_norm = work_dir / f"old-{idx}.norm.apk"
                old_info = normalize_apk(old_apk, old_norm)
                if old_info is None:
                    continue
                if old_info["final_sha256"] == target_sha:
                    continue
                if old_info["norm_sha256"] in seen_norm_hashes:
                    continue

                effective_window_log = choose_window_log(old_info["norm_size"], new_info["norm_size"])
                patch_tmp = work_dir / f"patch-{idx}.zst"
                compress_fn = compressor or (
                    lambda src_old, src_new, dst, wl=effective_window_log: generate_zstd_patch(
                        src_old, src_new, dst, level=level, window_log=wl
                    )
                )
                compress_fn(old_norm, new_norm, patch_tmp)
                if not patch_tmp.is_file():
                    continue

                patch_size = patch_tmp.stat().st_size
                if patch_size <= 0 or sig_size <= 0:
                    continue

                header = read_zstd_frame_header(patch_tmp)
                if header is None:
                    raise ValueError("Generated delta patch is not a valid ZSTD frame")
                if header["frame_content_size"] != new_info["norm_size"]:
                    raise ValueError(
                        f"Generated ZSTD delta Frame_Content_Size ({header['frame_content_size']}) "
                        f"does not match normalized APK size ({new_info['norm_size']})"
                    )
                max_window_bytes = 1 << effective_window_log
                if header["window_size"] is None or header["window_size"] > max_window_bytes:
                    raise ValueError(
                        f"Generated ZSTD delta window_size ({header['window_size']}) "
                        f"exceeds window_log={effective_window_log} ({max_window_bytes} bytes)"
                    )

                if patch_size + sig_size >= int(target_size * max_ratio):
                    print(
                        f"Skipping delta {from_tag} -> {target_tag}: "
                        f"{patch_size + sig_size} >= {int(target_size * max_ratio)} bytes",
                        file=sys.stderr,
                    )
                    continue

                patch_sha = sha256_file(patch_tmp)
                safe_from = sanitize_tag(from_tag)
                patch_name = f"delta-{safe_from}-to-{safe_target}-{patch_sha[:12]}.zst"
                shutil.move(str(patch_tmp), str(output_dir / patch_name))

                seen_norm_hashes.add(old_info["norm_sha256"])
                deltas.append(
                    {
                        "from_tag": from_tag,
                        "from_norm_sha256": old_info["norm_sha256"],
                        "window_log": effective_window_log,
                        "patch": {
                            "name": patch_name,
                            "sha256": patch_sha,
                            "size": patch_size,
                        },
                    }
                )
                saved_pct = (1.0 - (patch_size + sig_size) / target_size) * 100.0
                print(
                    f"Built delta {from_tag} -> {target_tag}: "
                    f"{patch_size + sig_size:,} / {target_size:,} bytes ({saved_pct:.1f}% saved, "
                    f"window_log={effective_window_log})"
                )
            except (RuntimeError, ValueError, OSError) as exc:
                print(
                    f"Warning: skipping delta {from_tag} -> {target_tag} due to error: {exc}",
                    file=sys.stderr,
                )
                continue

        if deltas:
            (output_dir / sig_name).write_bytes(sig_bytes)
            manifest["signature_block"] = {
                "name": sig_name,
                "sha256": sig_sha,
                "size": sig_size,
            }
            manifest["deltas"] = deltas

    (output_dir / MANIFEST_FILENAME).write_text(
        json.dumps(manifest, indent=2, sort_keys=False) + "\n", encoding="utf-8"
    )
    return manifest


def parse_args(argv: list[str] | None = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Build Wy Store self-update ZSTD delta assets.")
    parser.add_argument("--apk", required=True, type=Path, help="Path to the newly built signed release APK.")
    parser.add_argument("--version", required=True, help="Release tag name (e.g. v0.8.2).")
    parser.add_argument("--output-dir", required=True, type=Path, help="Directory for delta assets and manifest.")
    parser.add_argument("--repo", default="", help="GitHub owner/repo to fetch previous releases from.")
    parser.add_argument("--window", type=int, default=DEFAULT_WINDOW, help="How many previous releases to patch from.")
    parser.add_argument(
        "--previous-apks",
        nargs="*",
        default=[],
        help="Optional local previous APK entries as TAG=PATH (skips GitHub fetch when provided).",
    )
    parser.add_argument("--max-ratio", type=float, default=DEFAULT_MAX_DELTA_RATIO)
    parser.add_argument("--min-target-bytes", type=int, default=DEFAULT_MIN_TARGET_BYTES)
    parser.add_argument("--level", type=int, default=DEFAULT_COMPRESSION_LEVEL)
    return parser.parse_args(argv)


def main(argv: list[str] | None = None) -> int:
    args = parse_args(argv)
    if not zstd_available():
        print("Warning: zstd CLI / python-zstandard unavailable; writing empty delta manifest.", file=sys.stderr)
        build_release_deltas(args.apk, args.version, [], args.output_dir)
        return 0

    if args.previous_apks:
        local_prev: list[tuple[str, Path]] = []
        for item in args.previous_apks:
            if "=" in item:
                tag, raw_path = item.split("=", 1)
                local_prev.append((tag, Path(raw_path)))
            else:
                path = Path(item)
                local_prev.append((path.stem, path))
        build_release_deltas(
            args.apk,
            args.version,
            local_prev[: max(0, args.window)],
            args.output_dir,
            max_ratio=args.max_ratio,
            min_target_bytes=args.min_target_bytes,
            level=args.level,
        )
        return 0

    if not args.repo or args.window <= 0:
        build_release_deltas(args.apk, args.version, [], args.output_dir)
        return 0

    token = os.environ.get("GITHUB_TOKEN") or None
    try:
        releases = fetch_previous_releases(args.repo, token=token)
    except (urllib.error.URLError, OSError, ValueError) as exc:
        print(f"Warning: could not list previous releases from {args.repo}: {exc}", file=sys.stderr)
        build_release_deltas(args.apk, args.version, [], args.output_dir)
        return 0

    selected = select_previous_release_apks(releases, args.version, window=args.window)
    with tempfile.TemporaryDirectory(prefix="wystore-prev-apks-") as dl_tmp:
        dl_dir = Path(dl_tmp)
        fetched: list[tuple[str, Path]] = []
        for idx, (tag, asset_name, url) in enumerate(selected):
            dest = dl_dir / f"{idx}-{asset_name}"
            try:
                download_file(url, dest, token=token)
                fetched.append((tag, dest))
            except (urllib.error.URLError, OSError) as exc:
                print(f"Warning: failed to download {tag} ({asset_name}): {exc}", file=sys.stderr)

        build_release_deltas(
            args.apk,
            args.version,
            fetched,
            args.output_dir,
            max_ratio=args.max_ratio,
            min_target_bytes=args.min_target_bytes,
            level=args.level,
        )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
