import io
import json
import os
import struct
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import build_release_deltas as delta  # noqa: E402


def make_signed_fake_apk(path: Path, payload_bytes: bytes, sig_payload: bytes = b"sig-v2-demo-bytes") -> Path:
    """Create a valid ZIP with an APK Signing Block v2 inserted before the Central Directory."""
    raw_zip = io.BytesIO()
    with zipfile.ZipFile(raw_zip, "w", compression=zipfile.ZIP_STORED) as zf:
        zf.writestr("classes.dex", payload_bytes)
        zf.writestr("AndroidManifest.xml", b"manifest-data")
    zip_data = bytearray(raw_zip.getvalue())

    stream = io.BytesIO(zip_data)
    eocd = delta.find_eocd(stream, len(zip_data))
    assert eocd is not None
    eocd_offset, cd_offset = eocd

    # Build APK Signing Block: <uint64 size><pairs><uint64 size><16-byte magic>
    pair_body = b"\x00" * max(0, 16 - len(sig_payload)) + sig_payload
    block_size = len(pair_body) + 8 + 16
    sig_block = (
        struct.pack("<Q", block_size)
        + pair_body
        + struct.pack("<Q", block_size)
        + delta.APK_SIG_BLOCK_MAGIC
    )

    prefix = bytes(zip_data[:cd_offset])
    tail = bytearray(zip_data[cd_offset:])
    field_in_tail = (eocd_offset - cd_offset) + delta.EOCD_CD_OFFSET_FIELD
    tail[field_in_tail : field_in_tail + 4] = struct.pack("<I", cd_offset + len(sig_block))

    path.write_bytes(prefix + sig_block + bytes(tail))
    return path


class BuildReleaseDeltasTest(unittest.TestCase):
    def test_select_previous_release_apks_respects_window_and_skips_current_and_drafts(self):
        releases = [
            {
                "tag_name": "v0.8.2",
                "draft": False,
                "prerelease": False,
                "assets": [{"name": "wystore-0.8.2.apk", "browser_download_url": "https://github.com/x/082.apk"}],
            },
            {
                "tag_name": "v0.8.2-rc1",
                "draft": False,
                "prerelease": True,
                "assets": [{"name": "wystore-0.8.2-rc1.apk", "browser_download_url": "https://github.com/x/rc1.apk"}],
            },
            {
                "tag_name": "v0.8.1",
                "draft": False,
                "prerelease": False,
                "assets": [
                    {"name": "wystore.apk", "browser_download_url": "https://github.com/x/alias.apk"},
                    {"name": "wystore-0.8.1.apk", "browser_download_url": "https://github.com/x/081.apk"},
                ],
            },
            {
                "tag_name": "v0.8.0",
                "draft": False,
                "prerelease": False,
                "assets": [{"name": "wystore.apk", "browser_download_url": "https://github.com/x/080.apk"}],
            },
            {
                "tag_name": "v0.7.9",
                "draft": True,
                "prerelease": False,
                "assets": [{"name": "wystore-0.7.9.apk", "browser_download_url": "https://github.com/x/079.apk"}],
            },
            {
                "tag_name": "v0.7.8",
                "draft": False,
                "prerelease": False,
                "assets": [{"name": "wystore-0.7.8.apk", "browser_download_url": "https://github.com/x/078.apk"}],
            },
            {
                "tag_name": "v0.7.7",
                "draft": False,
                "prerelease": False,
                "assets": [{"name": "wystore-0.7.7.apk", "browser_download_url": "https://github.com/x/077.apk"}],
            },
        ]

        picked = delta.select_previous_release_apks(releases, current_tag="v0.8.2", window=3)
        self.assertEqual(
            [
                ("v0.8.1", "wystore-0.8.1.apk", "https://github.com/x/081.apk"),
                ("v0.8.0", "wystore.apk", "https://github.com/x/080.apk"),
                ("v0.7.8", "wystore-0.7.8.apk", "https://github.com/x/078.apk"),
            ],
            picked,
        )

    def test_choose_window_log_scales_adaptively(self):
        self.assertEqual(20, delta.choose_window_log(100_000, 100_000))
        self.assertEqual(27, delta.choose_window_log(39_000_000, 39_000_000))
        self.assertEqual(28, delta.choose_window_log(100_000_000, 100_000_000))

    def test_normalize_apk_strips_signing_block_and_updates_eocd(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            apk = make_signed_fake_apk(root / "app.apk", b"A" * 8192, b"signing-block-1")
            norm_out = root / "norm.apk"
            info = delta.normalize_apk(apk, norm_out)

            self.assertIsNotNone(info)
            self.assertLess(info["norm_size"], info["final_size"])
            self.assertEqual(len(info["signing_block"]), info["final_size"] - info["norm_size"])
            # Normalized file must still be a valid ZIP archive.
            with zipfile.ZipFile(norm_out, "r") as zf:
                self.assertEqual(b"A" * 8192, zf.read("classes.dex"))

    def test_build_release_deltas_writes_manifest_and_patch_assets(self):
        if not delta.zstd_available():
            if os.environ.get("CI") == "true":
                self.fail("zstd must be installed in CI to test self-update delta generation")
            self.skipTest("zstd CLI / python-zstandard not installed")
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            shared = bytes((i * 31) & 0xFF for i in range(128 * 1024))
            old_apk = make_signed_fake_apk(root / "wystore-0.8.1.apk", shared + b"OLD" * 200, b"old-sig-block")
            new_apk = make_signed_fake_apk(root / "wystore-0.8.2.apk", shared + b"NEW" * 200, b"new-sig-block")
            out_dir = root / "out"

            manifest = delta.build_release_deltas(
                target_apk=new_apk,
                target_tag="v0.8.2",
                previous_apks=[("v0.8.1", old_apk)],
                output_dir=out_dir,
                min_target_bytes=1024,
            )

            self.assertEqual(1, manifest["schema_version"])
            self.assertEqual("v0.8.2", manifest["target_tag"])
            self.assertEqual("wystore-0.8.2.apk", manifest["target_apk"])
            self.assertEqual(1, len(manifest["deltas"]))
            self.assertIsNotNone(manifest["signature_block"])
            sig_file = out_dir / manifest["signature_block"]["name"]
            patch_file = out_dir / manifest["deltas"][0]["patch"]["name"]
            self.assertTrue(sig_file.is_file())
            self.assertTrue(patch_file.is_file())
            self.assertTrue((out_dir / delta.MANIFEST_FILENAME).is_file())

            # Manifest JSON on disk parses cleanly and matches returned dict.
            parsed = json.loads((out_dir / delta.MANIFEST_FILENAME).read_text(encoding="utf-8"))
            self.assertEqual(manifest, parsed)
            self.assertLess(
                manifest["deltas"][0]["patch"]["size"] + manifest["signature_block"]["size"],
                int(manifest["target_size"] * 0.70),
            )

    def test_build_release_deltas_writes_empty_manifest_when_no_previous_apks(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            new_apk = make_signed_fake_apk(root / "wystore-0.8.2.apk", b"X" * 4096)
            out_dir = root / "out"

            manifest = delta.build_release_deltas(
                target_apk=new_apk,
                target_tag="v0.8.2",
                previous_apks=[],
                output_dir=out_dir,
                min_target_bytes=1024,
            )

            self.assertEqual([], manifest["deltas"])
            self.assertIsNone(manifest["signature_block"])
            self.assertTrue((out_dir / delta.MANIFEST_FILENAME).is_file())

    def test_build_release_deltas_skips_broken_previous_apk_without_aborting(self):
        if not delta.zstd_available():
            if os.environ.get("CI") == "true":
                self.fail("zstd must be installed in CI to test self-update delta generation")
            self.skipTest("zstd CLI / python-zstandard not installed")
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            shared = bytes((i * 31) & 0xFF for i in range(128 * 1024))
            bad_apk = make_signed_fake_apk(root / "wystore-0.8.0.apk", shared + b"BAD", b"bad-sig")
            good_apk = make_signed_fake_apk(root / "wystore-0.8.1.apk", shared + b"OLD" * 200, b"old-sig")
            new_apk = make_signed_fake_apk(root / "wystore-0.8.2.apk", shared + b"NEW" * 200, b"new-sig")
            out_dir = root / "out"

            calls = {"n": 0}

            def flaky_compressor(src_old, src_new, dst):
                calls["n"] += 1
                if calls["n"] == 1:
                    raise RuntimeError("simulated zstd error on broken archive")
                delta.generate_zstd_patch(src_old, src_new, dst, window_log=20)

            manifest = delta.build_release_deltas(
                target_apk=new_apk,
                target_tag="v0.8.2",
                previous_apks=[("v0.8.0", bad_apk), ("v0.8.1", good_apk)],
                output_dir=out_dir,
                min_target_bytes=1024,
                compressor=flaky_compressor,
            )

            self.assertEqual(1, len(manifest["deltas"]))
            self.assertEqual("v0.8.1", manifest["deltas"][0]["from_tag"])


if __name__ == "__main__":
    unittest.main()
