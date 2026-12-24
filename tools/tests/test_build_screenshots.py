import importlib.util
from pathlib import Path
import struct
import subprocess
import sys
import tempfile
import unittest
import zlib


REPO_ROOT = Path(__file__).resolve().parents[2]
SCRIPT = REPO_ROOT / "tools" / "build_screenshots.py"
spec = importlib.util.spec_from_file_location("build_screenshots", SCRIPT)
mod = importlib.util.module_from_spec(spec)
sys.modules[spec.name] = mod
spec.loader.exec_module(mod)


def _make_synthetic_rgba_png(ffmpeg: str, path: Path, width: int, height: int, top_band_px: int = 0) -> None:
    """Create a synthetic RGBA PNG (color_type=6) to verify alpha stripping and cropping."""
    path.parent.mkdir(parents=True, exist_ok=True)
    if top_band_px > 0:
        # Bright red status bar strip at the top, solid blue content below.
        vf = (
            f"format=rgba,"
            f"drawbox=x=0:y=0:w={width}:h={top_band_px}:color=red@1.0:t=fill"
        )
        base_color = f"color=c=blue:s={width}x{height}:d=1"
    else:
        vf = "format=rgba"
        base_color = f"color=c=green:s={width}x{height}:d=1"

    cmd = [
        ffmpeg,
        "-nostdin",
        "-hide_banner",
        "-loglevel",
        "error",
        "-y",
        "-f",
        "lavfi",
        "-i",
        base_color,
        "-vf",
        vf,
        "-pix_fmt",
        "rgba",
        "-frames:v",
        "1",
        "-update",
        "1",
        str(path),
    ]
    proc = subprocess.run(cmd, capture_output=True, text=True, encoding="utf-8", errors="replace")
    if proc.returncode != 0:
        raise RuntimeError(f"failed to create synthetic PNG {path}: {proc.stderr}")


def _read_png_pixel_rgb(path: Path, x: int, y: int) -> tuple[int, int, int]:
    """Decode an uncompressed/filtered 8-bit RGB PNG enough to sample pixel (x, y)."""
    data = path.read_bytes()
    assert data[:8] == b"\x89PNG\r\n\x1a\n"
    pos = 8
    idat = bytearray()
    width = height = 0
    while pos < len(data):
        length, chunk_type = struct.unpack(">I4s", data[pos : pos + 8])
        payload = data[pos + 8 : pos + 8 + length]
        pos += 12 + length
        if chunk_type == b"IHDR":
            width, height, bit_depth, color_type = struct.unpack(">IIBB", payload[:10])
            assert bit_depth == 8 and color_type == 2
        elif chunk_type == b"IDAT":
            idat.extend(payload)
        elif chunk_type == b"IEND":
            break
    raw = zlib.decompress(bytes(idat))
    stride = width * 3
    prev = bytearray(stride)
    offset = 0
    for row_idx in range(y + 1):
        ftype = raw[offset]
        offset += 1
        row = bytearray(raw[offset : offset + stride])
        offset += stride
        if ftype == 1:
            for i in range(3, stride):
                row[i] = (row[i] + row[i - 3]) & 0xFF
        elif ftype == 2:
            for i in range(stride):
                row[i] = (row[i] + prev[i]) & 0xFF
        elif ftype == 3:
            for i in range(stride):
                left = row[i - 3] if i >= 3 else 0
                row[i] = (row[i] + ((left + prev[i]) >> 1)) & 0xFF
        elif ftype == 4:
            for i in range(stride):
                a = row[i - 3] if i >= 3 else 0
                b = prev[i]
                c = prev[i - 3] if i >= 3 else 0
                p = a + b - c
                pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
                pr = a if (pa <= pb and pa <= pc) else (b if pb <= pc else c)
                row[i] = (row[i] + pr) & 0xFF
        prev = row
    idx = x * 3
    return prev[idx], prev[idx + 1], prev[idx + 2]


class BuildScreenshotsTests(unittest.TestCase):
    def test_manifest_has_exact_62_unique_targets(self):
        self.assertEqual(len(mod.TARGETS), 62)
        paths = [spec.rel_path for spec in mod.TARGETS]
        self.assertEqual(len(paths), len(set(paths)))

    def test_verify_only_passes_on_existing_repo_screenshots(self):
        problems = mod.verify_targets(REPO_ROOT)
        self.assertEqual(problems, [])

    def test_end_to_end_build_generates_all_62_valid_targets(self):
        ffmpeg = mod.find_ffmpeg()
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            inputs_root = root / "raw"
            out_root = root / "repo"

            phone_template = inputs_root / "_phone_1220x2712.png"
            tv_template = inputs_root / "_tv_1920x1080.png"
            _make_synthetic_rgba_png(ffmpeg, phone_template, 1220, 2712, top_band_px=80)
            _make_synthetic_rgba_png(ffmpeg, tv_template, 1920, 1080)

            # Confirm synthetic inputs genuinely have an alpha channel before conversion.
            self.assertEqual(mod.inspect_image(phone_template).color_type, 6)
            self.assertEqual(mod.inspect_image(tv_template).color_type, 6)

            group_dirs = {}
            for group, filenames in mod.EXPECTED_INPUTS.items():
                group_dir = inputs_root / group
                group_dir.mkdir(parents=True, exist_ok=True)
                template = phone_template if group.startswith("phone_") else tv_template
                template_bytes = template.read_bytes()
                for name in filenames:
                    (group_dir / name).write_bytes(template_bytes)
                group_dirs[group] = group_dir

            exit_code = mod.main(
                [
                    "--phone-ru", str(group_dirs["phone_ru"]),
                    "--phone-en", str(group_dirs["phone_en"]),
                    "--tv-ru", str(group_dirs["tv_ru"]),
                    "--tv-en", str(group_dirs["tv_en"]),
                    "--out-root", str(out_root),
                ]
            )
            self.assertEqual(exit_code, 0)
            self.assertEqual(mod.verify_targets(out_root), [])
            self.assertEqual(mod.main(["--verify-only", "--out-root", str(out_root)]), 0)

            # Every PNG target must be 24-bit RGB without alpha.
            png_count = 0
            for spec in mod.TARGETS:
                info = mod.inspect_image(out_root / spec.rel_path)
                self.assertEqual(info.fmt, spec.fmt)
                self.assertEqual((info.width, info.height), (spec.width, spec.height))
                if spec.fmt == "png":
                    self.assertEqual(info.color_type, 2, spec.rel_path)
                    png_count += 1
            self.assertEqual(png_count, 44)

            # Top 80px red status bar must be preserved by default (no cropping).
            r, g, b = _read_png_pixel_rgb(out_root / "docs/screenshots/home.png", 10, 0)
            self.assertGreater(r, 240)
            self.assertLess(b, 10)
            r_body, g_body, b_body = _read_png_pixel_rgb(out_root / "docs/screenshots/home.png", 10, 100)
            self.assertLess(r_body, 10)
            self.assertGreater(b_body, 240)

            # Store phone PNG must be padded on left/right with #15161a (21, 22, 26) and preserve full height.
            store_home = out_root / "docs/screenshots/store/01-home.png"
            self.assertEqual(_read_png_pixel_rgb(store_home, 0, 10), (0x15, 0x16, 0x1A))
            self.assertEqual(_read_png_pixel_rgb(store_home, 1319, 10), (0x15, 0x16, 0x1A))
            cr, cg, cb = _read_png_pixel_rgb(store_home, 660, 100)
            self.assertLess(cr, 10)
            self.assertGreater(cb, 240)

            # Explicit --status-crop-px still crops when requested.
            top_crop, bottom_crop, cropped_h = mod.compute_phone_crop(1220, 2712, status_crop_px=80)
            self.assertEqual((top_crop, bottom_crop, cropped_h), (80, 0, 2632))
            self.assertEqual(mod.compute_phone_crop(1220, 2712), (0, 0, 2712))

    def test_verify_rejects_alpha_png_and_wrong_dimensions(self):
        ffmpeg = mod.find_ffmpeg()
        with tempfile.TemporaryDirectory() as tmp:
            out_root = Path(tmp)
            rgba_path = out_root / "docs/screenshots/home.png"
            _make_synthetic_rgba_png(ffmpeg, rgba_path, 1220, 2712)
            home_spec = next(s for s in mod.TARGETS if s.rel_path == "docs/screenshots/home.png")
            err = mod.verify_target(out_root, home_spec)
            self.assertIsNotNone(err)
            self.assertIn("color_type=6", err)

            wrong_size_path = out_root / "docs/screenshots/tv/home.png"
            _make_synthetic_rgba_png(ffmpeg, wrong_size_path, 1280, 720)
            tv_spec = next(s for s in mod.TARGETS if s.rel_path == "docs/screenshots/tv/home.png")
            tv_err = mod.verify_target(out_root, tv_spec)
            self.assertIsNotNone(tv_err)
            self.assertIn("1920x1080", tv_err)

    def test_all_review_targets_expect_uncropped_900x2000(self):
        review_specs = [s for s in mod.TARGETS if s.kind == "review_jpg"]
        self.assertEqual(len(review_specs), 9)
        for spec in review_specs:
            self.assertEqual(spec.valid_sizes, ((900, 2000),), spec.rel_path)

    def test_webp_and_jpeg_header_parsers(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)

            # Minimal VP8L header encoding 560x1245
            w_m1, h_m1 = 560 - 1, 1245 - 1
            b0 = w_m1 & 0xFF
            b1 = ((w_m1 >> 8) & 0x3F) | ((h_m1 & 0x03) << 6)
            b2 = (h_m1 >> 2) & 0xFF
            b3 = (h_m1 >> 10) & 0x0F
            vp8l_payload = bytes([0x2F, b0, b1, b2, b3])
            vp8l_file = root / "vp8l.webp"
            vp8l_file.write_bytes(
                b"RIFF" + struct.pack("<I", 4 + 8 + len(vp8l_payload)) + b"WEBP"
                + b"VP8L" + struct.pack("<I", len(vp8l_payload)) + vp8l_payload
            )
            info_l = mod.inspect_image(vp8l_file)
            self.assertEqual((info_l.fmt, info_l.width, info_l.height), ("webp", 560, 1245))

            # Minimal VP8X header encoding 560x1245
            vp8x_payload = b"\x00\x00\x00\x00" + (560 - 1).to_bytes(3, "little") + (1245 - 1).to_bytes(3, "little")
            vp8x_file = root / "vp8x.webp"
            vp8x_file.write_bytes(
                b"RIFF" + struct.pack("<I", 4 + 8 + len(vp8x_payload)) + b"WEBP"
                + b"VP8X" + struct.pack("<I", len(vp8x_payload)) + vp8x_payload
            )
            info_x = mod.inspect_image(vp8x_file)
            self.assertEqual((info_x.fmt, info_x.width, info_x.height), ("webp", 560, 1245))

            # Minimal progressive JPEG (SOF2) header encoding 900x2000
            sof2_body = struct.pack(">BHHB", 8, 2000, 900, 3) + b"\x01\x11\x00" * 3
            jpg_file = root / "sof2.jpg"
            jpg_file.write_bytes(
                b"\xff\xd8"
                + b"\xff\xe0" + struct.pack(">H", 4) + b"\x00\x00"
                + b"\xff\xc2" + struct.pack(">H", len(sof2_body) + 2) + sof2_body
                + b"\xff\xd9"
            )
            info_j = mod.inspect_image(jpg_file)
            self.assertEqual((info_j.fmt, info_j.width, info_j.height), ("jpeg", 900, 2000))

    def test_missing_input_file_fails_cleanly(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            empty_dir = root / "phone-ru"
            empty_dir.mkdir()
            exit_code = mod.main(["--phone-ru", str(empty_dir), "--out-root", str(root / "out")])
            self.assertEqual(exit_code, 1)


if __name__ == "__main__":
    unittest.main()
