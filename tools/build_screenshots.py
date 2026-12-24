#!/usr/bin/env python3
"""Build and verify all 62 Wy Store screenshot targets from raw emulator captures.

    python tools/build_screenshots.py --verify-only
    python tools/build_screenshots.py \
        --phone-ru shots/phone-ru --phone-en shots/phone-en \
        --tv-ru shots/tv-ru --tv-en shots/tv-en

Uses only the Python standard library and an ffmpeg subprocess (no Pillow).
Every PNG target is written as 24-bit RGB (color_type == 2, no alpha channel)
because store listings such as APKPure reject RGBA screenshots.
"""

from __future__ import annotations

import argparse
from dataclasses import dataclass
import os
from pathlib import Path
import shutil
import struct
import subprocess
import sys


ROOT = Path(__file__).resolve().parent.parent

PHONE_WIDTH = 1220
PHONE_HEIGHT = 2616
STORE_PHONE_WIDTH = 1320
STORE_PHONE_HEIGHT = 2616
STORE_PAD_COLOR = "#15161a"

SITE_WIDTH = 560
SITE_HEIGHT = 1201
SITE_WEBP_QUALITY = 84

REVIEW_WIDTH = 900
REVIEW_HEIGHT = 1930
REVIEW_CROPPED_HEIGHT = 1531
REVIEW_JPEG_QUALITY = 3

TV_WIDTH = 1920
TV_HEIGHT = 1080

# Standard Android 15 emulator capture at 1220x2712 (480 dpi) carries ~80px of
# status bar at the top; cropping it and trimming the bottom edge to 1220:2616
# fits under the site's HTML status bar while keeping the floating bottom nav
# fully visible.
REFERENCE_CAPTURE_HEIGHT = 2712
DEFAULT_STATUS_CROP_AT_2712 = 80
ASPECT_TOLERANCE = 0.002


@dataclass(frozen=True)
class TargetSpec:
    rel_path: str
    group: str
    source_name: str
    kind: str  # "site_webp", "phone_png", "store_phone_png", "review_jpg", "tv_png"
    fmt: str   # "webp", "png", "jpeg"
    width: int
    height: int
    allowed_sizes: tuple[tuple[int, int], ...] = ()

    @property
    def valid_sizes(self) -> tuple[tuple[int, int], ...]:
        return self.allowed_sizes or ((self.width, self.height),)


@dataclass(frozen=True)
class ImageInfo:
    fmt: str
    width: int
    height: int
    color_type: int | None = None
    bit_depth: int | None = None


def _build_targets() -> tuple[TargetSpec, ...]:
    targets: list[TargetSpec] = []

    # 1. Site WebP (9 files)
    site_shots = (
        ("ru-home.webp", "phone_ru", "home.png"),
        ("ru-search.webp", "phone_ru", "search.png"),
        ("ru-github.webp", "phone_ru", "github.png"),
        ("ru-app.webp", "phone_ru", "app-page.png"),
        ("ru-updates.webp", "phone_ru", "updates.png"),
        ("ru-library.webp", "phone_ru", "library.png"),
        ("en-home.webp", "phone_en", "home.png"),
        ("en-app.webp", "phone_en", "app-page.png"),
        ("en-library.webp", "phone_en", "library.png"),
    )
    for out_name, group, src in site_shots:
        targets.append(
            TargetSpec(
                rel_path=f"docs/assets/img/shots/{out_name}",
                group=group,
                source_name=src,
                kind="site_webp",
                fmt="webp",
                width=SITE_WIDTH,
                height=SITE_HEIGHT,
            )
        )

    # 2. README Phone PNG (6 files)
    for prefix, group in (("docs/screenshots", "phone_ru"), ("docs/screenshots/en", "phone_en")):
        for name in ("home.png", "app-page.png", "library.png"):
            targets.append(
                TargetSpec(
                    rel_path=f"{prefix}/{name}",
                    group=group,
                    source_name=name,
                    kind="phone_png",
                    fmt="png",
                    width=PHONE_WIDTH,
                    height=PHONE_HEIGHT,
                )
            )

    # 3. Store Phone PNG (16 files)
    store_phone_shots = (
        ("01-home.png", "home.png"),
        ("02-categories.png", "categories.png"),
        ("03-search.png", "search.png"),
        ("04-app-page.png", "app-page.png"),
        ("05-github.png", "github.png"),
        ("06-updates.png", "updates.png"),
        ("07-library.png", "library.png"),
        ("08-settings.png", "settings.png"),
    )
    for prefix, group in (("docs/screenshots/store", "phone_ru"), ("docs/screenshots/store/en", "phone_en")):
        for out_name, src in store_phone_shots:
            targets.append(
                TargetSpec(
                    rel_path=f"{prefix}/{out_name}",
                    group=group,
                    source_name=src,
                    kind="store_phone_png",
                    fmt="png",
                    width=STORE_PHONE_WIDTH,
                    height=STORE_PHONE_HEIGHT,
                )
            )

    # 4. Review Phone JPG (9 files, exact names kept for Telegraph article)
    review_shots = (
        ("01-home.jpg", "home.png", ((REVIEW_WIDTH, REVIEW_HEIGHT),)),
        ("02-category.jpg", "categories.png", ((REVIEW_WIDTH, REVIEW_HEIGHT),)),
        ("03-search.jpg", "search.png", ((REVIEW_WIDTH, REVIEW_HEIGHT),)),
        ("04-app-page.jpg", "app-page.png", ((REVIEW_WIDTH, REVIEW_HEIGHT),)),
        (
            "05-reviews.jpg",
            "reviews.png",
            ((REVIEW_WIDTH, REVIEW_HEIGHT), (REVIEW_WIDTH, REVIEW_CROPPED_HEIGHT)),
        ),
        ("06-updates.jpg", "updates.png", ((REVIEW_WIDTH, REVIEW_HEIGHT),)),
        ("07-library.jpg", "library.png", ((REVIEW_WIDTH, REVIEW_HEIGHT),)),
        ("08-github.jpg", "github.png", ((REVIEW_WIDTH, REVIEW_HEIGHT),)),
        ("09-settings.jpg", "settings.png", ((REVIEW_WIDTH, REVIEW_HEIGHT),)),
    )
    for out_name, src, allowed in review_shots:
        targets.append(
            TargetSpec(
                rel_path=f"docs/screenshots/review/{out_name}",
                group="phone_ru",
                source_name=src,
                kind="review_jpg",
                fmt="jpeg",
                width=REVIEW_WIDTH,
                height=REVIEW_HEIGHT,
                allowed_sizes=allowed,
            )
        )

    # 5. TV README PNG (6 files)
    for prefix, group in (("docs/screenshots/tv", "tv_ru"), ("docs/screenshots/tv/en", "tv_en")):
        for name in ("home.png", "app-page.png", "my-apps.png"):
            targets.append(
                TargetSpec(
                    rel_path=f"{prefix}/{name}",
                    group=group,
                    source_name=name,
                    kind="tv_png",
                    fmt="png",
                    width=TV_WIDTH,
                    height=TV_HEIGHT,
                )
            )

    # 6. TV Store PNG (16 files)
    tv_store_shots = (
        ("01-home.png", "home.png"),
        ("02-categories.png", "categories.png"),
        ("03-search.png", "search.png"),
        ("04-app-page.png", "app-page.png"),
        ("05-screens-reviews.png", "screens-reviews.png"),
        ("06-github.png", "github.png"),
        ("07-my-apps.png", "my-apps.png"),
        ("08-settings.png", "settings.png"),
    )
    for prefix, group in (("docs/screenshots/tv/store", "tv_ru"), ("docs/screenshots/tv/store/en", "tv_en")):
        for out_name, src in tv_store_shots:
            targets.append(
                TargetSpec(
                    rel_path=f"{prefix}/{out_name}",
                    group=group,
                    source_name=src,
                    kind="tv_png",
                    fmt="png",
                    width=TV_WIDTH,
                    height=TV_HEIGHT,
                )
            )

    return tuple(targets)


TARGETS: tuple[TargetSpec, ...] = _build_targets()

EXPECTED_INPUTS: dict[str, tuple[str, ...]] = {
    "phone_ru": (
        "home.png",
        "categories.png",
        "search.png",
        "app-page.png",
        "reviews.png",
        "github.png",
        "updates.png",
        "library.png",
        "settings.png",
    ),
    "phone_en": (
        "home.png",
        "categories.png",
        "search.png",
        "app-page.png",
        "github.png",
        "updates.png",
        "library.png",
        "settings.png",
    ),
    "tv_ru": (
        "home.png",
        "categories.png",
        "search.png",
        "app-page.png",
        "screens-reviews.png",
        "github.png",
        "my-apps.png",
        "settings.png",
    ),
    "tv_en": (
        "home.png",
        "categories.png",
        "search.png",
        "app-page.png",
        "screens-reviews.png",
        "github.png",
        "my-apps.png",
        "settings.png",
    ),
}


def find_ffmpeg() -> str:
    env_path = os.environ.get("FFMPEG")
    if env_path and Path(env_path).is_file():
        return env_path
    found = shutil.which("ffmpeg")
    if found:
        return found
    if os.name == "nt":
        winget_root = Path.home() / "AppData" / "Local" / "Microsoft" / "WinGet" / "Packages"
        if winget_root.is_dir():
            for candidate in sorted(winget_root.glob("Gyan.FFmpeg*/ffmpeg-*/bin/ffmpeg.exe"), reverse=True):
                if candidate.is_file():
                    return str(candidate)
    raise RuntimeError("ffmpeg executable not found on PATH (or set FFMPEG env var)")


def _inspect_png(data: bytes) -> ImageInfo:
    if len(data) < 33 or data[:8] != b"\x89PNG\r\n\x1a\n":
        raise ValueError("not a valid PNG file")
    length, chunk_type = struct.unpack(">I4s", data[8:16])
    if chunk_type != b"IHDR" or length < 13:
        raise ValueError(f"missing PNG IHDR chunk (got {chunk_type!r})")
    width, height, bit_depth, color_type = struct.unpack(">IIBB", data[16:26])
    if width <= 0 or height <= 0:
        raise ValueError(f"invalid PNG dimensions: {width}x{height}")
    return ImageInfo(fmt="png", width=width, height=height, color_type=color_type, bit_depth=bit_depth)


def _inspect_webp(data: bytes) -> ImageInfo:
    if len(data) < 20 or data[:4] != b"RIFF" or data[8:12] != b"WEBP":
        raise ValueError("not a valid WebP file")
    chunk_type, chunk_size = struct.unpack("<4sI", data[12:20])
    payload = data[20 : 20 + chunk_size]
    if chunk_type == b"VP8 ":
        if len(payload) < 10 or payload[3:6] != b"\x9d\x01\x2a":
            raise ValueError("invalid WebP VP8 keyframe header")
        raw_w, raw_h = struct.unpack("<HH", payload[6:10])
        return ImageInfo(fmt="webp", width=raw_w & 0x3FFF, height=raw_h & 0x3FFF)
    if chunk_type == b"VP8L":
        if len(payload) < 5 or payload[0] != 0x2F:
            raise ValueError("invalid WebP VP8L header")
        b0, b1, b2, b3 = payload[1:5]
        width = 1 + (((b1 & 0x3F) << 8) | b0)
        height = 1 + (((b3 & 0x0F) << 10) | (b2 << 2) | ((b1 & 0xC0) >> 6))
        return ImageInfo(fmt="webp", width=width, height=height)
    if chunk_type == b"VP8X":
        if len(payload) < 10:
            raise ValueError("invalid WebP VP8X header")
        width = 1 + int.from_bytes(payload[4:7], "little")
        height = 1 + int.from_bytes(payload[7:10], "little")
        return ImageInfo(fmt="webp", width=width, height=height)
    raise ValueError(f"unsupported WebP chunk type: {chunk_type!r}")


def _inspect_jpeg(data: bytes) -> ImageInfo:
    if len(data) < 4 or data[:2] != b"\xff\xd8":
        raise ValueError("not a valid JPEG file")
    pos = 2
    size = len(data)
    sof_markers = {
        0xC0, 0xC1, 0xC2, 0xC3,
        0xC5, 0xC6, 0xC7,
        0xC9, 0xCA, 0xCB,
        0xCD, 0xCE, 0xCF,
    }
    standalone = {0x01, 0xD8, 0xD9} | set(range(0xD0, 0xD8))
    while pos < size:
        while pos < size and data[pos] != 0xFF:
            pos += 1
        while pos < size and data[pos] == 0xFF:
            pos += 1
        if pos >= size:
            break
        marker = data[pos]
        pos += 1
        if marker in standalone:
            continue
        if marker == 0xDA:  # Start of Scan without SOF
            break
        if pos + 2 > size:
            raise ValueError("truncated JPEG segment length")
        seg_len = struct.unpack(">H", data[pos : pos + 2])[0]
        if seg_len < 2 or pos + seg_len > size:
            raise ValueError(f"invalid JPEG segment length {seg_len}")
        if marker in sof_markers:
            if seg_len < 7:
                raise ValueError("truncated JPEG SOF segment")
            precision, height, width = struct.unpack(">BHH", data[pos + 2 : pos + 7])
            if width <= 0 or height <= 0:
                raise ValueError(f"invalid JPEG dimensions: {width}x{height}")
            return ImageInfo(fmt="jpeg", width=width, height=height, bit_depth=precision)
        pos += seg_len
    raise ValueError("JPEG Start-of-Frame (SOF) marker not found")


def inspect_image(path: Path) -> ImageInfo:
    data = path.read_bytes()
    if data.startswith(b"\x89PNG\r\n\x1a\n"):
        return _inspect_png(data)
    if len(data) >= 12 and data[:4] == b"RIFF" and data[8:12] == b"WEBP":
        return _inspect_webp(data)
    if data.startswith(b"\xff\xd8"):
        return _inspect_jpeg(data)
    raise ValueError(f"unrecognized image format in {path}")


def compute_phone_crop(
    in_w: int,
    in_h: int,
    status_crop_px: int | None = None,
    bottom_crop_px: int | None = None,
) -> tuple[int, int, int]:
    """Return (top_crop, bottom_crop, cropped_height) for a phone capture."""
    target_ratio = PHONE_HEIGHT / PHONE_WIDTH
    if status_crop_px is not None:
        if status_crop_px < 0:
            raise ValueError(f"--status-crop-px must be >= 0, got {status_crop_px}")
        top_crop = status_crop_px
    elif in_h / in_w <= target_ratio + 0.005:
        # Already cropped to the target aspect ratio (e.g. 1220x2616).
        top_crop = 0
    else:
        top_crop = round(in_h * DEFAULT_STATUS_CROP_AT_2712 / REFERENCE_CAPTURE_HEIGHT)

    if bottom_crop_px is not None:
        if bottom_crop_px < 0:
            raise ValueError(f"--bottom-crop-px must be >= 0, got {bottom_crop_px}")
        bottom_crop = bottom_crop_px
    else:
        ideal_h = round(in_w * PHONE_HEIGHT / PHONE_WIDTH)
        bottom_crop = max(0, in_h - top_crop - ideal_h)

    cropped_h = in_h - top_crop - bottom_crop
    if cropped_h <= 0:
        raise ValueError(
            f"crop exceeds image height {in_h}: top={top_crop}, bottom={bottom_crop}"
        )
    return top_crop, bottom_crop, cropped_h


def _scale_filter(src_w: int, src_h: int, dst_w: int, dst_h: int) -> list[str]:
    if src_w == dst_w and src_h == dst_h:
        return []
    src_ratio = src_w / src_h
    dst_ratio = dst_w / dst_h
    if abs(src_ratio - dst_ratio) <= ASPECT_TOLERANCE:
        return [f"scale={dst_w}:{dst_h}:flags=lanczos"]
    return [
        f"scale={dst_w}:{dst_h}:force_original_aspect_ratio=increase:flags=lanczos",
        f"crop={dst_w}:{dst_h}",
    ]


def build_filter_chain(
    spec: TargetSpec,
    in_w: int,
    in_h: int,
    status_crop_px: int | None = None,
    bottom_crop_px: int | None = None,
) -> str:
    filters: list[str] = []
    if spec.kind == "tv_png":
        filters.extend(_scale_filter(in_w, in_h, spec.width, spec.height))
    else:
        top_crop, _bottom_crop, cropped_h = compute_phone_crop(
            in_w, in_h, status_crop_px=status_crop_px, bottom_crop_px=bottom_crop_px
        )
        if top_crop > 0 or cropped_h != in_h:
            filters.append(f"crop={in_w}:{cropped_h}:0:{top_crop}")
        if spec.kind == "store_phone_png":
            filters.extend(_scale_filter(in_w, cropped_h, PHONE_WIDTH, PHONE_HEIGHT))
            filters.append(
                f"pad={STORE_PHONE_WIDTH}:{STORE_PHONE_HEIGHT}:(ow-iw)/2:(oh-ih)/2:color={STORE_PAD_COLOR}"
            )
        else:
            filters.extend(_scale_filter(in_w, cropped_h, spec.width, spec.height))
    return ",".join(filters)


def render_target(
    ffmpeg: str,
    src_path: Path,
    dst_path: Path,
    spec: TargetSpec,
    status_crop_px: int | None = None,
    bottom_crop_px: int | None = None,
) -> None:
    src_info = inspect_image(src_path)
    vf = build_filter_chain(
        spec,
        src_info.width,
        src_info.height,
        status_crop_px=status_crop_px,
        bottom_crop_px=bottom_crop_px,
    )
    dst_path.parent.mkdir(parents=True, exist_ok=True)

    cmd = [ffmpeg, "-nostdin", "-hide_banner", "-loglevel", "error", "-y", "-i", str(src_path)]
    if vf:
        cmd.extend(["-vf", vf])

    if spec.fmt == "webp":
        cmd.extend(["-c:v", "libwebp", "-quality", str(SITE_WEBP_QUALITY)])
    elif spec.fmt == "png":
        cmd.extend(["-pix_fmt", "rgb24", "-c:v", "png"])
    elif spec.fmt == "jpeg":
        cmd.extend(["-q:v", str(REVIEW_JPEG_QUALITY)])
    else:
        raise ValueError(f"unsupported output format: {spec.fmt}")

    cmd.extend(["-frames:v", "1", "-update", "1", str(dst_path)])
    proc = subprocess.run(cmd, capture_output=True, text=True, encoding="utf-8", errors="replace")
    if proc.returncode != 0:
        detail = (proc.stderr or proc.stdout).strip()
        raise RuntimeError(f"ffmpeg failed for {spec.rel_path} (exit {proc.returncode}): {detail}")


def verify_target(out_root: Path, spec: TargetSpec) -> str | None:
    path = out_root / spec.rel_path
    if not path.is_file():
        return f"{spec.rel_path}: missing"
    if path.stat().st_size == 0:
        return f"{spec.rel_path}: empty file"
    try:
        info = inspect_image(path)
    except (OSError, ValueError) as exc:
        return f"{spec.rel_path}: {exc}"
    if info.fmt != spec.fmt:
        return f"{spec.rel_path}: expected format {spec.fmt}, got {info.fmt}"
    if (info.width, info.height) not in spec.valid_sizes:
        expected_str = " or ".join(f"{w}x{h}" for w, h in spec.valid_sizes)
        return f"{spec.rel_path}: expected {expected_str}, got {info.width}x{info.height}"
    if spec.fmt == "png" and info.color_type != 2:
        return (
            f"{spec.rel_path}: expected RGB PNG without alpha (color_type=2), "
            f"got color_type={info.color_type}"
        )
    return None


def verify_targets(out_root: Path, specs: tuple[TargetSpec, ...] = TARGETS) -> list[str]:
    problems: list[str] = []
    for spec in specs:
        err = verify_target(out_root, spec)
        if err:
            problems.append(err)
    return problems


def validate_inputs(group_dirs: dict[str, Path]) -> list[str]:
    problems: list[str] = []
    for group, directory in group_dirs.items():
        if not directory.is_dir():
            problems.append(f"{group}: directory not found: {directory}")
            continue
        for filename in EXPECTED_INPUTS[group]:
            if not (directory / filename).is_file():
                problems.append(f"{group}: missing input {directory / filename}")
    return problems


def build_screenshots(
    out_root: Path,
    group_dirs: dict[str, Path],
    status_crop_px: int | None = None,
    bottom_crop_px: int | None = None,
    ffmpeg: str | None = None,
) -> tuple[TargetSpec, ...]:
    input_problems = validate_inputs(group_dirs)
    if input_problems:
        raise FileNotFoundError("Missing required screenshot inputs:\n  " + "\n  ".join(input_problems))

    ffmpeg_bin = ffmpeg or find_ffmpeg()
    selected = tuple(spec for spec in TARGETS if spec.group in group_dirs)
    for spec in selected:
        src_path = group_dirs[spec.group] / spec.source_name
        dst_path = out_root / spec.rel_path
        render_target(
            ffmpeg=ffmpeg_bin,
            src_path=src_path,
            dst_path=dst_path,
            spec=spec,
            status_crop_px=status_crop_px,
            bottom_crop_px=bottom_crop_px,
        )
    return selected


def parse_args(argv: list[str] | None = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Build and verify all 62 Wy Store screenshot targets from raw emulator captures."
    )
    parser.add_argument("--phone-ru", type=Path, help="Directory with 9 Russian phone PNG captures")
    parser.add_argument("--phone-en", type=Path, help="Directory with 8 English phone PNG captures")
    parser.add_argument("--tv-ru", type=Path, help="Directory with 8 Russian TV PNG captures")
    parser.add_argument("--tv-en", type=Path, help="Directory with 8 English TV PNG captures")
    parser.add_argument(
        "--out-root",
        type=Path,
        default=Path("."),
        help="Repository root where docs/ targets live (default: current directory)",
    )
    parser.add_argument(
        "--status-crop-px",
        type=int,
        default=None,
        help="Top status bar crop in pixels (default: auto-scales ~80px for a 2712px-tall capture)",
    )
    parser.add_argument(
        "--bottom-crop-px",
        type=int,
        default=None,
        help="Bottom gesture bar crop in pixels (default: auto-crops to exact 1220:2616 aspect ratio)",
    )
    parser.add_argument(
        "--verify-only",
        action="store_true",
        help="Validate all 62 existing targets under --out-root without regenerating anything",
    )
    return parser.parse_args(argv)


def main(argv: list[str] | None = None) -> int:
    args = parse_args(argv)
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8", line_buffering=True)

    out_root = args.out_root.resolve()

    if args.verify_only:
        problems = verify_targets(out_root, TARGETS)
        if problems:
            print(f"screenshots verify FAILED: {len(TARGETS) - len(problems)}/{len(TARGETS)} OK, {len(problems)} failed")
            for problem in problems:
                print(f"  FAIL {problem}")
            return 1
        print(f"screenshots verify OK: {len(TARGETS)}/{len(TARGETS)} targets valid")
        return 0

    group_dirs: dict[str, Path] = {}
    if args.phone_ru is not None:
        group_dirs["phone_ru"] = args.phone_ru
    if args.phone_en is not None:
        group_dirs["phone_en"] = args.phone_en
    if args.tv_ru is not None:
        group_dirs["tv_ru"] = args.tv_ru
    if args.tv_en is not None:
        group_dirs["tv_en"] = args.tv_en

    if not group_dirs:
        print("Error: provide at least one of --phone-ru, --phone-en, --tv-ru, --tv-en, or pass --verify-only", file=sys.stderr)
        return 2

    try:
        built = build_screenshots(
            out_root=out_root,
            group_dirs=group_dirs,
            status_crop_px=args.status_crop_px,
            bottom_crop_px=args.bottom_crop_px,
        )
    except (FileNotFoundError, RuntimeError, ValueError) as exc:
        print(f"Error: {exc}", file=sys.stderr)
        return 1

    problems = verify_targets(out_root, built)
    if problems:
        print(f"screenshots build verification FAILED ({len(problems)}/{len(built)} failed):", file=sys.stderr)
        for problem in problems:
            print(f"  FAIL {problem}", file=sys.stderr)
        return 1

    print(f"screenshots built and verified: {len(built)}/{len(built)} OK")
    return 0


if __name__ == "__main__":
    sys.exit(main())
