#!/usr/bin/env python3
"""Diff a normalized Figma tree against a normalized Android tree, emit drift-report.json.

Matching is greedy best-pair by (bounds IoU + text similarity + name↔resourceId fuzzy).
Per-pair checks: bounds delta (dp), text equality, color/token equality, presence.

Severity:
  CRITICAL — missing required component, double scaffold, structural delta
  MAJOR    — bounds delta > tolerance*2, color token mismatch, text mismatch
  MINOR    — bounds delta within (tolerance, tolerance*2], font weight one step off
  DEVIATION — agent-tagged (added in Phase 4)

Exit code: 0 if no CRITICAL/MAJOR findings, 1 otherwise. Useful as a CI gate.
"""

from __future__ import annotations

import argparse
import difflib
import json
import re
import sys
from typing import Any


CRITICAL = "CRITICAL"
MAJOR = "MAJOR"
MINOR = "MINOR"
DEVIATION = "DEVIATION"
SCHEMA_VERSION = 2

_NON_ALNUM = re.compile(r"[^a-z0-9]+")


def _flatten(node: dict[str, Any], acc: list[dict[str, Any]] | None = None) -> list[dict[str, Any]]:
    if acc is None:
        acc = []
    acc.append(node)
    for child in node.get("children", []):
        _flatten(child, acc)
    return acc


def _normalize_name(value: str | None) -> str:
    if not value:
        return ""
    # Strip package + id/ prefix from resourceIds, lowercase, drop punctuation.
    if ":id/" in value:
        value = value.split(":id/", 1)[1]
    return _NON_ALNUM.sub("", value.lower())


def _iou(a: dict[str, float], b: dict[str, float]) -> float:
    if not a or not b:
        return 0.0
    ax2, ay2 = a["x"] + a["width"], a["y"] + a["height"]
    bx2, by2 = b["x"] + b["width"], b["y"] + b["height"]
    inter_x1 = max(a["x"], b["x"])
    inter_y1 = max(a["y"], b["y"])
    inter_x2 = min(ax2, bx2)
    inter_y2 = min(ay2, by2)
    inter_w = max(0.0, inter_x2 - inter_x1)
    inter_h = max(0.0, inter_y2 - inter_y1)
    inter = inter_w * inter_h
    if inter <= 0:
        return 0.0
    union = a["width"] * a["height"] + b["width"] * b["height"] - inter
    if union <= 0:
        return 0.0
    return inter / union


def _string_sim(a: str | None, b: str | None) -> float:
    if not a or not b:
        return 0.0
    return difflib.SequenceMatcher(None, a.lower(), b.lower()).ratio()


def _match_score(figma: dict[str, Any], app: dict[str, Any]) -> float:
    iou = _iou(figma.get("bounds") or {}, app.get("bounds") or {})
    text = _string_sim(figma.get("text"), app.get("text"))
    name_sim = _string_sim(_normalize_name(figma.get("name")), _normalize_name(app.get("name")))
    # Bounds dominate; text and name are tiebreakers.
    return 0.6 * iou + 0.25 * text + 0.15 * name_sim


def _greedy_match(
    figma_nodes: list[dict[str, Any]],
    app_nodes: list[dict[str, Any]],
    threshold: float,
) -> tuple[list[tuple[dict[str, Any], dict[str, Any]]], list[dict[str, Any]], list[dict[str, Any]]]:
    pairs: list[tuple[dict[str, Any], dict[str, Any]]] = []
    candidates: list[tuple[float, dict[str, Any], dict[str, Any]]] = []
    for f in figma_nodes:
        for a in app_nodes:
            score = _match_score(f, a)
            if score >= threshold:
                candidates.append((score, f, a))
    candidates.sort(key=lambda t: t[0], reverse=True)

    used_figma: set[int] = set()
    used_app: set[int] = set()
    for score, f, a in candidates:
        fid, aid = id(f), id(a)
        if fid in used_figma or aid in used_app:
            continue
        used_figma.add(fid)
        used_app.add(aid)
        pairs.append((f, a))

    unmatched_figma = [n for n in figma_nodes if id(n) not in used_figma]
    unmatched_app = [n for n in app_nodes if id(n) not in used_app]
    return pairs, unmatched_figma, unmatched_app


def _bounds_delta(figma: dict[str, Any], app: dict[str, Any]) -> dict[str, float]:
    fb, ab = figma.get("bounds") or {}, app.get("bounds") or {}
    return {
        "x": abs(fb.get("x", 0) - ab.get("x", 0)),
        "y": abs(fb.get("y", 0) - ab.get("y", 0)),
        "width": abs(fb.get("width", 0) - ab.get("width", 0)),
        "height": abs(fb.get("height", 0) - ab.get("height", 0)),
    }


def _bounds_severity(delta: dict[str, float], tolerance: float) -> str | None:
    worst = max(delta.values()) if delta else 0
    if worst <= tolerance:
        return None
    if worst <= tolerance * 2:
        return MINOR
    return MAJOR


def _normalize_color(value: str | None) -> str | None:
    if not value:
        return None
    value = value.strip()
    if not value.startswith("#"):
        return value.lower()
    hex_part = value.lstrip("#")
    if len(hex_part) == 3:
        hex_part = "".join(c * 2 for c in hex_part)
    return ("#" + hex_part).lower()


def _color_keys(tokens: dict[str, str]) -> list[str]:
    return [k for k in tokens if "color" in k.lower() or k in ("fill", "fills", "background", "stroke")]


def _make_finding(
    severity: str,
    dimension: str,
    message: str,
    figma: dict[str, Any],
    app: dict[str, Any] | None,
    delta: Any | None = None,
) -> dict[str, Any]:
    finding: dict[str, Any] = {
        "severity": severity,
        "dimension": dimension,
        "message": message,
        "figmaNodeId": figma.get("nodeId") if figma else None,
        "figmaName": figma.get("name") if figma else None,
        "appResourceId": (app or {}).get("resourceId"),
    }
    if delta is not None:
        finding["delta"] = delta
    return finding


def _check_pair(
    figma: dict[str, Any],
    app: dict[str, Any],
    tolerance_dp: float,
) -> list[dict[str, Any]]:
    findings: list[dict[str, Any]] = []

    delta = _bounds_delta(figma, app)
    severity = _bounds_severity(delta, tolerance_dp)
    if severity is not None:
        findings.append(_make_finding(
            severity, "bounds",
            f"Bounds drift > {tolerance_dp}dp: Δx={delta['x']:.1f} Δy={delta['y']:.1f} "
            f"Δw={delta['width']:.1f} Δh={delta['height']:.1f}",
            figma, app, delta=delta,
        ))

    f_text = (figma.get("text") or "").strip()
    a_text = (app.get("text") or "").strip()
    if f_text and a_text and f_text != a_text:
        findings.append(_make_finding(
            MAJOR, "text",
            f"Text mismatch: expected {f_text!r}, found {a_text!r}",
            figma, app, delta={"expected": f_text, "actual": a_text},
        ))
    elif f_text and not a_text:
        findings.append(_make_finding(
            MAJOR, "text",
            f"Expected text {f_text!r} not present on app node",
            figma, app, delta={"expected": f_text, "actual": None},
        ))

    # Token comparison only meaningful when app side carries tokens. android-cli does not
    # expose colors today, so this branch typically no-ops — kept so we light up if a
    # future capture adds them (e.g., via Compose semantics).
    f_tokens = figma.get("tokens") or {}
    a_tokens = app.get("tokens") or {}
    if a_tokens:
        for key in _color_keys(f_tokens):
            f_color = _normalize_color(f_tokens.get(key))
            a_color = _normalize_color(a_tokens.get(key))
            if f_color and a_color and f_color != a_color:
                findings.append(_make_finding(
                    MAJOR, "color",
                    f"{key} expected {f_color}, found {a_color}",
                    figma, app, delta={"expected": f_color, "actual": a_color},
                ))

    return findings


def _is_required(figma: dict[str, Any]) -> bool:
    """Heuristic: text-bearing or top-level frames are required components."""
    if figma.get("text"):
        return True
    node_type = (figma.get("type") or "").upper()
    if node_type in {"FRAME", "INSTANCE", "COMPONENT"}:
        return True
    name = (figma.get("name") or "").lower()
    return any(token in name for token in ("button", "field", "input", "label", "icon", "bar"))


def diff(
    figma_tree: dict[str, Any],
    app_tree: dict[str, Any],
    tolerance_dp: float = 4.0,
    match_threshold: float = 0.25,
) -> dict[str, Any]:
    figma_nodes = _flatten(figma_tree)
    app_nodes = _flatten(app_tree)

    pairs, unmatched_figma, unmatched_app = _greedy_match(
        figma_nodes, app_nodes, match_threshold,
    )

    findings: list[dict[str, Any]] = []
    for figma, app in pairs:
        findings.extend(_check_pair(figma, app, tolerance_dp))

    for figma in unmatched_figma:
        if _is_required(figma):
            findings.append(_make_finding(
                CRITICAL, "presence",
                f"Required Figma node {figma.get('name')!r} ({figma.get('nodeId')}) "
                "has no matching app element",
                figma, None,
            ))

    # Double-scaffold heuristic on the app side.
    bottom_nav_count = sum(
        1 for n in app_nodes if "bottom_navigation" in (n.get("resourceId") or "").lower()
    )
    if bottom_nav_count > 1:
        findings.append({
            "severity": CRITICAL,
            "dimension": "structure",
            "message": f"Double scaffold: found {bottom_nav_count} bottom navigation elements (expected 1)",
            "figmaNodeId": None,
            "figmaName": None,
            "appResourceId": None,
        })

    summary = {
        "critical": sum(1 for f in findings if f["severity"] == CRITICAL),
        "major": sum(1 for f in findings if f["severity"] == MAJOR),
        "minor": sum(1 for f in findings if f["severity"] == MINOR),
        "deviation": sum(1 for f in findings if f["severity"] == DEVIATION),
    }

    return {
        "schemaVersion": SCHEMA_VERSION,
        "summary": summary,
        "matchedPairs": len(pairs),
        "unmatchedFigma": len(unmatched_figma),
        "unmatchedApp": len(unmatched_app),
        "toleranceDp": tolerance_dp,
        "findings": findings,
    }


def _exit_code(report: dict[str, Any]) -> int:
    return 0 if report["summary"]["critical"] == 0 and report["summary"]["major"] == 0 else 1


def main() -> None:
    parser = argparse.ArgumentParser(description="Diff a Figma tree against an Android tree.")
    parser.add_argument("figma", help="Path to figma-tree.json")
    parser.add_argument("app", help="Path to app-tree.json")
    parser.add_argument("--tolerance-dp", type=float, default=4.0,
                        help="dp tolerance for bounds drift before flagging (default 4)")
    parser.add_argument("--match-threshold", type=float, default=0.25,
                        help="Minimum match score to consider two nodes paired (default 0.25)")
    parser.add_argument("--output", "-o", help="Write drift-report.json here (default stdout)")
    parser.add_argument("--exit-on-major", action="store_true",
                        help="Exit nonzero if any MAJOR/CRITICAL findings (default off)")
    args = parser.parse_args()

    with open(args.figma, "r", encoding="utf-8") as f:
        figma_tree = json.load(f)
    with open(args.app, "r", encoding="utf-8") as f:
        app_tree = json.load(f)

    report = diff(figma_tree, app_tree, args.tolerance_dp, args.match_threshold)
    output = json.dumps(report, indent=2, ensure_ascii=False)

    if args.output:
        with open(args.output, "w", encoding="utf-8") as f:
            f.write(output)
            f.write("\n")
    else:
        print(output)

    if args.exit_on_major:
        sys.exit(_exit_code(report))


if __name__ == "__main__":
    main()
