#!/usr/bin/env python3
"""Self-contained tests for diff_pngs.py.

Generates fixture PNGs in a tmp dir, runs diff_pngs.diff_pngs(), asserts on the
returned finding shape and severity. No external dependencies beyond Pillow
(which diff_pngs.py already requires).
"""

from __future__ import annotations

import os
import sys
import tempfile
import unittest

THIS_DIR = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.dirname(THIS_DIR))

from PIL import Image, ImageDraw  # noqa: E402

import diff_pngs  # noqa: E402


def _solid(color: tuple[int, int, int], size: tuple[int, int] = (200, 400)) -> Image.Image:
    return Image.new("RGB", size, color)


def _solid_with_rect(
    base_color: tuple[int, int, int],
    rect: tuple[int, int, int, int],
    rect_color: tuple[int, int, int],
    size: tuple[int, int] = (200, 400),
) -> Image.Image:
    img = Image.new("RGB", size, base_color)
    draw = ImageDraw.Draw(img)
    draw.rectangle(rect, fill=rect_color)
    return img


class DiffPngsTests(unittest.TestCase):

    def setUp(self) -> None:
        self.tmp = tempfile.TemporaryDirectory()
        self.tmp_path = self.tmp.name

    def tearDown(self) -> None:
        self.tmp.cleanup()

    def _path(self, name: str) -> str:
        return os.path.join(self.tmp_path, name)

    def test_identical_pngs_return_no_finding(self) -> None:
        a = _solid((20, 22, 24))
        b = _solid((20, 22, 24))
        a.save(self._path("a.png"))
        b.save(self._path("b.png"))

        finding = diff_pngs.diff_pngs(
            self._path("a.png"), self._path("b.png"),
            montage_path=self._path("diff.png"),
        )

        self.assertIsNone(finding)
        # Montage still written for human review even when no finding.
        self.assertTrue(os.path.exists(self._path("diff.png")))

    def test_red_rect_overlay_fires_finding(self) -> None:
        # 60x60 red rect on 200x400 canvas → 3600/80000 = 4.5% of pixels differ → MINOR.
        a = _solid((20, 22, 24))
        b = _solid_with_rect((20, 22, 24), (10, 10, 70, 70), (255, 0, 0))
        a.save(self._path("a.png"))
        b.save(self._path("b.png"))

        finding = diff_pngs.diff_pngs(
            self._path("a.png"), self._path("b.png"),
            label_a="Figma", label_b="App",
            montage_path=self._path("diff.png"),
        )

        self.assertIsNotNone(finding)
        assert finding is not None  # for type checker
        self.assertEqual(finding["dimension"], "pixel")
        self.assertIn(finding["severity"], (diff_pngs.MINOR, diff_pngs.MAJOR, diff_pngs.CRITICAL))
        self.assertIsNotNone(finding["delta"]["bbox"])
        # Bbox should contain the rect at (10,10)-(70,70).
        bx0, by0, bx1, by1 = finding["delta"]["bbox"]
        self.assertLessEqual(bx0, 10)
        self.assertLessEqual(by0, 10)
        self.assertGreaterEqual(bx1, 70)
        self.assertGreaterEqual(by1, 70)
        # Labels propagate.
        self.assertEqual(finding["delta"]["labelA"], "Figma")
        self.assertEqual(finding["delta"]["labelB"], "App")

    def test_completely_different_screens_fire_critical(self) -> None:
        a = _solid((20, 22, 24))
        b = _solid((255, 255, 255))  # opposite color
        a.save(self._path("a.png"))
        b.save(self._path("b.png"))

        finding = diff_pngs.diff_pngs(
            self._path("a.png"), self._path("b.png"),
            montage_path=self._path("diff.png"),
        )

        self.assertIsNotNone(finding)
        assert finding is not None
        self.assertEqual(finding["severity"], diff_pngs.CRITICAL)
        self.assertGreater(finding["delta"]["diffPctAboveThreshold"], 30.0)

    def test_density_mismatch_downscales_to_smaller(self) -> None:
        # 400x800 ADB-density vs 200x400 golden — both same content (solid).
        a = _solid((20, 22, 24), size=(400, 800))
        b = _solid((20, 22, 24), size=(200, 400))
        a.save(self._path("a.png"))
        b.save(self._path("b.png"))

        finding = diff_pngs.diff_pngs(
            self._path("a.png"), self._path("b.png"),
            montage_path=self._path("diff.png"),
        )
        # Equivalent solid colors at different resolutions should not flag.
        self.assertIsNone(finding)

    def test_appends_to_existing_drift_report(self) -> None:
        report_path = self._path("drift-report.json")
        # Seed an existing report (as if diff_trees.py ran first).
        seed = diff_pngs._empty_report()
        seed["summary"]["minor"] = 1
        seed["findings"].append({
            "severity": "MINOR",
            "dimension": "bounds",
            "message": "seed finding",
            "figmaNodeId": "1:1",
            "figmaName": "seed",
            "appResourceId": None,
        })
        import json
        with open(report_path, "w", encoding="utf-8") as f:
            json.dump(seed, f)

        a = _solid((20, 22, 24))
        b = _solid((255, 255, 255))
        a.save(self._path("a.png"))
        b.save(self._path("b.png"))

        report = diff_pngs._load_or_init_report(report_path)
        finding = diff_pngs.diff_pngs(
            self._path("a.png"), self._path("b.png"),
            montage_path=self._path("diff.png"),
        )
        assert finding is not None
        diff_pngs._append_to_report(report, finding)

        # Seed survived AND the pixel finding was added.
        self.assertEqual(len(report["findings"]), 2)
        self.assertEqual(report["findings"][0]["dimension"], "bounds")
        self.assertEqual(report["findings"][1]["dimension"], "pixel")
        self.assertEqual(report["summary"]["minor"], 1)
        self.assertEqual(report["summary"]["critical"], 1)
        # schemaVersion preserved on load.
        self.assertEqual(report["schemaVersion"], diff_pngs.SCHEMA_VERSION)

    def test_severity_thresholds(self) -> None:
        self.assertIsNone(diff_pngs._severity(0.0, 5.0))
        self.assertIsNone(diff_pngs._severity(0.9, 5.0))
        self.assertEqual(diff_pngs._severity(1.5, 5.0), diff_pngs.MINOR)
        self.assertEqual(diff_pngs._severity(10.0, 5.0), diff_pngs.MAJOR)
        self.assertEqual(diff_pngs._severity(35.0, 5.0), diff_pngs.CRITICAL)


if __name__ == "__main__":
    unittest.main()
