#!/usr/bin/env python3
"""PNG↔PNG pixel diff for kmp-visual-comparison.

Computes per-pixel perceptual distance between two PNGs and appends a
dimension:"pixel" finding to a drift-report.json. Density handling:
LANCZOS-downscale the larger image to the smaller's dimensions before diffing,
so a high-density ADB screenshot can be compared to a 160dpi Compose golden
without false bounds.

Perceptual distance uses Pillow's ITU-R 601-2 luma transform
(0.299*ΔR + 0.587*ΔG + 0.114*ΔB), applied per-pixel on the absolute RGB
difference. This is cheap, dependency-free, and captures the bulk of
"these pixels look different" signal without needing CIEDE2000 + ICC profiles.

Severity bands (configurable):
  CRITICAL  diffPctAboveThreshold > 30%       (likely different screen)
  MAJOR     diffPctAboveThreshold > --max-acceptable-pct (default 5%)
  MINOR     diffPctAboveThreshold > 1%
  none      below 1%

Output:
  * Appends a finding to the provided drift-report.json (creates a fresh one
    with schemaVersion: 2 if the path does not exist).
  * Writes a side-by-side <output-base>-diff.png montage (A | B | mask) next
    to the input A image for human review.
"""

from __future__ import annotations

import argparse
import json
import os
import sys
from pathlib import Path
from typing import Any

from PIL import Image, ImageChops, ImageStat

CRITICAL = "CRITICAL"
MAJOR = "MAJOR"
MINOR = "MINOR"
SCHEMA_VERSION = 2


def _load_rgb(path: str) -> Image.Image:
    img = Image.open(path)
    if img.mode != "RGB":
        img = img.convert("RGB")
    return img


def _match_size(a: Image.Image, b: Image.Image) -> tuple[Image.Image, Image.Image]:
    """Downscale the larger image to the smaller's dimensions with LANCZOS.

    Goldens render at the layout-lib baseline 160dpi; ADB screenshots come in
    at device density (often 420-560dpi). Always normalize the variable side
    to the stable reference rather than upscaling the golden.
    """
    if a.size == b.size:
        return a, b
    target = a.size if a.size[0] * a.size[1] <= b.size[0] * b.size[1] else b.size
    if a.size != target:
        a = a.resize(target, Image.LANCZOS)
    if b.size != target:
        b = b.resize(target, Image.LANCZOS)
    return a, b


def _severity(pct: float, max_acceptable_pct: float) -> str | None:
    if pct > 30.0:
        return CRITICAL
    if pct > max_acceptable_pct:
        return MAJOR
    if pct > 1.0:
        return MINOR
    return None


def _write_montage(a: Image.Image, b: Image.Image, mask: Image.Image, out_path: str) -> None:
    w, h = a.size
    gap = 8
    canvas = Image.new("RGB", (w * 3 + gap * 2, h), (24, 24, 28))
    canvas.paste(a, (0, 0))
    canvas.paste(b, (w + gap, 0))
    canvas.paste(mask.convert("RGB"), (w * 2 + gap * 2, 0))
    canvas.save(out_path, "PNG")


def _empty_report() -> dict[str, Any]:
    return {
        "schemaVersion": SCHEMA_VERSION,
        "summary": {"critical": 0, "major": 0, "minor": 0, "deviation": 0},
        "matchedPairs": 0,
        "unmatchedFigma": 0,
        "unmatchedApp": 0,
        "toleranceDp": None,
        "findings": [],
    }


def _load_or_init_report(path: str | None) -> dict[str, Any]:
    if not path or not os.path.exists(path):
        return _empty_report()
    with open(path, "r", encoding="utf-8") as f:
        report = json.load(f)
    report.setdefault("schemaVersion", SCHEMA_VERSION)
    report.setdefault("summary", {"critical": 0, "major": 0, "minor": 0, "deviation": 0})
    report.setdefault("findings", [])
    return report


def diff_pngs(
    path_a: str,
    path_b: str,
    label_a: str = "A",
    label_b: str = "B",
    threshold: int = 30,
    max_acceptable_pct: float = 5.0,
    montage_path: str | None = None,
) -> dict[str, Any] | None:
    """Diff two PNGs. Returns a finding dict, or None if difference is below MINOR."""
    a = _load_rgb(path_a)
    b = _load_rgb(path_b)
    a, b = _match_size(a, b)

    abs_diff = ImageChops.difference(a, b)
    # Pillow's L-mode conversion is ITU-R 601-2: 0.299*R + 0.587*G + 0.114*B.
    luma = abs_diff.convert("L")
    mean = ImageStat.Stat(luma).mean[0]
    mask = luma.point(lambda v: 255 if v > threshold else 0)

    histogram = mask.histogram()
    total = a.size[0] * a.size[1]
    above = histogram[255] if len(histogram) >= 256 else 0
    pct_above = (above / total) * 100.0 if total else 0.0
    bbox = mask.getbbox()  # None if mask is fully black

    severity = _severity(pct_above, max_acceptable_pct)
    diff_image_path = None
    if montage_path:
        _write_montage(a, b, mask, montage_path)
        diff_image_path = montage_path

    if severity is None:
        return None

    finding: dict[str, Any] = {
        "severity": severity,
        "dimension": "pixel",
        "message": (
            f"{label_a} vs {label_b}: {pct_above:.2f}% of pixels diverge "
            f"(threshold={threshold}, mean luma diff={mean:.2f})"
        ),
        "figmaNodeId": None,
        "figmaName": None,
        "appResourceId": None,
        "delta": {
            "meanLumaDiff": round(mean, 2),
            "diffPctAboveThreshold": round(pct_above, 2),
            "threshold": threshold,
            "bbox": list(bbox) if bbox else None,
            "labelA": label_a,
            "labelB": label_b,
            "pathA": path_a,
            "pathB": path_b,
            "diffImagePath": diff_image_path,
        },
    }
    return finding


def _append_to_report(report: dict[str, Any], finding: dict[str, Any]) -> None:
    severity_key = finding["severity"].lower()
    if severity_key in report["summary"]:
        report["summary"][severity_key] += 1
    report["findings"].append(finding)


def main() -> None:
    parser = argparse.ArgumentParser(description="Pixel-diff two PNGs into a drift-report.json finding.")
    parser.add_argument("a", help="First PNG (e.g. Figma reference)")
    parser.add_argument("b", help="Second PNG (e.g. ADB screen capture)")
    parser.add_argument("--label-a", default="A")
    parser.add_argument("--label-b", default="B")
    parser.add_argument("--threshold", type=int, default=30,
                        help="Per-pixel luma-diff above which a pixel counts as 'changed' (0-255, default 30)")
    parser.add_argument("--max-acceptable-pct", type=float, default=5.0,
                        help="Percent of changed pixels above which a MAJOR finding fires (default 5%)")
    parser.add_argument("--output", "-o", required=True,
                        help="Path to drift-report.json (created or appended)")
    parser.add_argument("--montage",
                        help="Path for the side-by-side montage PNG (default: <output-dir>/<a-stem>-vs-<b-stem>-diff.png)")
    parser.add_argument("--exit-on-major", action="store_true",
                        help="Exit nonzero if a MAJOR/CRITICAL pixel finding fires (default off)")
    args = parser.parse_args()

    montage_path = args.montage
    if montage_path is None:
        out_dir = os.path.dirname(os.path.abspath(args.output)) or "."
        stem_a = Path(args.a).stem
        stem_b = Path(args.b).stem
        montage_path = os.path.join(out_dir, f"{stem_a}-vs-{stem_b}-diff.png")

    finding = diff_pngs(
        path_a=args.a,
        path_b=args.b,
        label_a=args.label_a,
        label_b=args.label_b,
        threshold=args.threshold,
        max_acceptable_pct=args.max_acceptable_pct,
        montage_path=montage_path,
    )

    report = _load_or_init_report(args.output)
    if finding is not None:
        _append_to_report(report, finding)

    with open(args.output, "w", encoding="utf-8") as f:
        json.dump(report, f, indent=2, ensure_ascii=False)
        f.write("\n")

    if args.exit_on_major:
        crit = report["summary"].get("critical", 0)
        maj = report["summary"].get("major", 0)
        sys.exit(0 if crit == 0 and maj == 0 else 1)


if __name__ == "__main__":
    main()
