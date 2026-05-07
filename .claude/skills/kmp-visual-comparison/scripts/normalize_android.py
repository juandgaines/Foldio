#!/usr/bin/env python3
"""Normalize android-cli `android layout --pretty` output into a hierarchical tree in dp.

Input is a flat JSON array of UI elements. We:
  1. Convert px bounds to dp using device density (--density or `adb shell wm density`).
  2. Reconstruct nesting via bounds containment (smallest enclosing node = parent).
  3. Drop noise: status bar, navigation bar, decor view, system UI overlays.

Output JSON shape mirrors normalize-figma so the diff script can compare them.
"""

from __future__ import annotations

import argparse
import json
import re
import subprocess
import sys
from typing import Any

_BOUNDS_RE = re.compile(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]")

# resourceIds (substring match) we strip from the tree — they belong to system chrome.
_NOISE_RESOURCE_IDS = (
    "android:id/statusBarBackground",
    "android:id/navigationBarBackground",
    "android:id/content",
    "com.android.systemui",
)


def _parse_bounds(bounds: str | None) -> dict[str, int] | None:
    if not bounds:
        return None
    match = _BOUNDS_RE.match(bounds)
    if not match:
        return None
    x1, y1, x2, y2 = (int(v) for v in match.groups())
    return {"x": x1, "y": y1, "width": max(0, x2 - x1), "height": max(0, y2 - y1)}


def _detect_density() -> int | None:
    """Run `adb shell wm density` and parse the override-or-physical density."""
    try:
        result = subprocess.run(
            ["adb", "shell", "wm", "density"],
            capture_output=True, text=True, timeout=5, check=False,
        )
    except (FileNotFoundError, subprocess.TimeoutExpired):
        return None
    if result.returncode != 0:
        return None
    # Output looks like:
    #   Physical density: 420
    #   Override density: 480
    override = re.search(r"Override density:\s*(\d+)", result.stdout)
    if override:
        return int(override.group(1))
    physical = re.search(r"Physical density:\s*(\d+)", result.stdout)
    if physical:
        return int(physical.group(1))
    return None


def _px_to_dp(bounds: dict[str, int], density: int) -> dict[str, float]:
    factor = 160.0 / density
    return {key: round(value * factor, 1) for key, value in bounds.items()}


def _is_noise(resource_id: str | None) -> bool:
    if not resource_id:
        return False
    return any(noise in resource_id for noise in _NOISE_RESOURCE_IDS)


def _contains(outer: dict[str, float], inner: dict[str, float]) -> bool:
    """True if outer fully encloses inner. Uses inclusive equality on edges."""
    return (
        outer["x"] <= inner["x"]
        and outer["y"] <= inner["y"]
        and outer["x"] + outer["width"] >= inner["x"] + inner["width"]
        and outer["y"] + outer["height"] >= inner["y"] + inner["height"]
    )


def _area(bounds: dict[str, float]) -> float:
    return bounds.get("width", 0) * bounds.get("height", 0)


def _build_node(item: dict[str, Any], bounds_dp: dict[str, float], index: int) -> dict[str, Any]:
    return {
        "nodeId": f"android:{index}",
        "name": item.get("resourceId") or item.get("contentDesc") or "",
        "type": "View",
        "bounds": bounds_dp,
        "tokens": {},  # android-cli does not expose colors/typography
        "text": item.get("text"),
        "resourceId": item.get("resourceId"),
        "contentDesc": item.get("contentDesc"),
        "interactions": item.get("interactions") or [],
        "state": item.get("state") or [],
        "children": [],
    }


def _bounding_box(nodes: list[dict[str, Any]]) -> dict[str, float]:
    if not nodes:
        return {"x": 0.0, "y": 0.0, "width": 0.0, "height": 0.0}
    xs = [n["bounds"]["x"] for n in nodes]
    ys = [n["bounds"]["y"] for n in nodes]
    x2s = [n["bounds"]["x"] + n["bounds"]["width"] for n in nodes]
    y2s = [n["bounds"]["y"] + n["bounds"]["height"] for n in nodes]
    return {
        "x": min(xs), "y": min(ys),
        "width": max(x2s) - min(xs),
        "height": max(y2s) - min(ys),
    }


def _nest_by_containment(nodes: list[dict[str, Any]]) -> dict[str, Any]:
    """Place each node under its smallest enclosing ancestor; synthetic root holds the rest."""
    root: dict[str, Any] = {
        "nodeId": "android:root",
        "name": "root",
        "type": "View",
        "bounds": _bounding_box(nodes),
        "tokens": {},
        "text": None,
        "children": [],
    }
    if not nodes:
        return root

    sorted_nodes = sorted(nodes, key=lambda n: _area(n["bounds"]), reverse=True)
    for candidate in sorted_nodes:
        parent = _find_smallest_container(root, candidate["bounds"])
        if parent is None:
            root["children"].append(candidate)
        else:
            parent["children"].append(candidate)
    return root


def _find_smallest_container(node: dict[str, Any], bounds: dict[str, float]) -> dict[str, Any] | None:
    if not _contains(node["bounds"], bounds) or node["bounds"] == bounds:
        # Equal bounds → not a strict container; skip to avoid self-parenting.
        if node["bounds"] != bounds:
            return None
    smallest = node if _contains(node["bounds"], bounds) and node["bounds"] != bounds else None
    for child in node["children"]:
        deeper = _find_smallest_container(child, bounds)
        if deeper is not None:
            smallest = deeper
    return smallest


def normalize(items: list[dict[str, Any]], density: int) -> dict[str, Any]:
    nodes: list[dict[str, Any]] = []
    for index, item in enumerate(items):
        if _is_noise(item.get("resourceId")):
            continue
        bounds_px = _parse_bounds(item.get("bounds"))
        if bounds_px is None or _area(bounds_px) <= 0:
            continue
        bounds_dp = _px_to_dp(bounds_px, density)
        nodes.append(_build_node(item, bounds_dp, index))
    return _nest_by_containment(nodes)


def main() -> None:
    parser = argparse.ArgumentParser(description="Normalize android-cli layout JSON into a dp tree.")
    parser.add_argument("layout", help="Path to layout JSON file (or '-' for stdin)")
    parser.add_argument("--density", type=int, help="Device density (dpi). If omitted, auto-detect via adb.")
    parser.add_argument("--output", "-o", help="Write JSON here (default stdout)")
    args = parser.parse_args()

    if args.layout == "-":
        raw = sys.stdin.read()
    else:
        with open(args.layout, "r", encoding="utf-8") as f:
            raw = f.read()
    items = json.loads(raw)
    if not isinstance(items, list):
        raise SystemExit("normalize-android: expected a JSON array of layout items")

    density = args.density if args.density is not None else _detect_density()
    if density is None:
        raise SystemExit(
            "normalize-android: could not detect density via adb. "
            "Pass --density=<dpi> explicitly (e.g., 420)."
        )

    tree = normalize(items, density)
    tree["_density"] = density
    output = json.dumps(tree, indent=2, ensure_ascii=False)

    if args.output:
        with open(args.output, "w", encoding="utf-8") as f:
            f.write(output)
            f.write("\n")
    else:
        print(output)


if __name__ == "__main__":
    main()
