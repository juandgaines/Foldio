"""Self-contained test runner for diff_trees.diff().

Run: python3 scripts/tests/test_diff_trees.py
No external dependencies (pytest optional — auto-detected and used if available).
"""

from __future__ import annotations

import sys
import traceback
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

from diff_trees import CRITICAL, MAJOR, MINOR, SCHEMA_VERSION, diff  # noqa: E402


def _node(node_id, name, bounds, *, text=None, type_="FRAME",
          tokens=None, children=None, resource_id=None):
    x, y, w, h = bounds
    node = {
        "nodeId": node_id,
        "name": name,
        "type": type_,
        "bounds": {"x": x, "y": y, "width": w, "height": h},
        "tokens": tokens or {},
        "text": text,
        "children": children or [],
    }
    if resource_id:
        node["resourceId"] = resource_id
    return node


def _figma_sign_in():
    return _node("1:805", "Sign In Default", (0, 0, 360, 800), children=[
        _node("1:806", "Title", (24, 56, 312, 32), text="Sign In", type_="TEXT"),
        _node("1:807", "Email field", (24, 120, 312, 56), type_="INSTANCE"),
        _node("1:808", "Password field", (24, 192, 312, 56), type_="INSTANCE"),
        _node("1:809", "Sign In button", (24, 272, 312, 48),
              text="Sign In", type_="INSTANCE",
              tokens={"backgroundColor": "#4F8EF7"}),
    ])


def _app_sign_in():
    return _node("android:0", "root", (0, 0, 360, 800), children=[
        _node("android:1", "title", (24, 56, 312, 32), text="Sign In",
              resource_id="com.example:id/title"),
        _node("android:2", "email", (24, 120, 312, 56),
              resource_id="com.example:id/email_field"),
        _node("android:3", "password", (24, 192, 312, 56),
              resource_id="com.example:id/password_field"),
        _node("android:4", "sign in button", (24, 272, 312, 48), text="Sign In",
              resource_id="com.example:id/sign_in_button"),
    ])


def test_identical_trees_have_no_findings():
    report = diff(_figma_sign_in(), _app_sign_in())
    assert report["summary"]["critical"] == 0, report["findings"]
    assert report["summary"]["major"] == 0, report["findings"]
    assert report["summary"]["minor"] == 0, report["findings"]


def test_report_carries_schema_version_2():
    report = diff(_figma_sign_in(), _app_sign_in())
    assert report["schemaVersion"] == 2, report
    assert SCHEMA_VERSION == 2


def test_color_drift_emits_major_when_app_carries_tokens():
    figma = _figma_sign_in()
    app = _app_sign_in()
    app["children"][3]["tokens"] = {"backgroundColor": "#5A95F8"}
    report = diff(figma, app)
    color = [f for f in report["findings"]
             if f["dimension"] == "color" and f["severity"] == MAJOR]
    assert len(color) == 1, report["findings"]
    assert color[0]["delta"]["expected"] == "#4f8ef7"
    assert color[0]["delta"]["actual"] == "#5a95f8"


def test_missing_required_component_is_critical():
    figma = _figma_sign_in()
    app = _app_sign_in()
    app["children"] = [c for c in app["children"]
                       if c.get("resourceId") != "com.example:id/sign_in_button"]
    report = diff(figma, app)
    presence = [f for f in report["findings"]
                if f["dimension"] == "presence" and f["severity"] == CRITICAL]
    assert presence, report["findings"]
    assert any(f["figmaNodeId"] == "1:809" for f in presence)


def test_bounds_drift_above_tolerance_is_major():
    figma = _figma_sign_in()
    app = _app_sign_in()
    app["children"][3]["bounds"]["y"] = 284
    report = diff(figma, app, tolerance_dp=4.0)
    bounds = [f for f in report["findings"]
              if f["dimension"] == "bounds" and f["figmaNodeId"] == "1:809"]
    assert len(bounds) == 1, report["findings"]
    assert bounds[0]["severity"] == MAJOR


def test_bounds_drift_within_minor_band():
    figma = _figma_sign_in()
    app = _app_sign_in()
    app["children"][3]["bounds"]["y"] = 278
    report = diff(figma, app, tolerance_dp=4.0)
    bounds = [f for f in report["findings"]
              if f["dimension"] == "bounds" and f["figmaNodeId"] == "1:809"]
    assert len(bounds) == 1, report["findings"]
    assert bounds[0]["severity"] == MINOR


def test_text_mismatch_is_major():
    figma = _figma_sign_in()
    app = _app_sign_in()
    app["children"][3]["text"] = "Log In"
    report = diff(figma, app)
    text = [f for f in report["findings"]
            if f["dimension"] == "text" and f["figmaNodeId"] == "1:809"]
    assert len(text) == 1, report["findings"]
    assert text[0]["severity"] == MAJOR


def test_double_scaffold_is_critical():
    figma = _figma_sign_in()
    app = _app_sign_in()
    app["children"].append(_node(
        "android:nav1", "bottom_navigation", (0, 720, 360, 80),
        resource_id="com.example:id/bottom_navigation_1",
    ))
    app["children"].append(_node(
        "android:nav2", "bottom_navigation", (0, 720, 360, 80),
        resource_id="com.example:id/bottom_navigation_2",
    ))
    report = diff(figma, app)
    structural = [f for f in report["findings"]
                  if f["dimension"] == "structure" and f["severity"] == CRITICAL]
    assert structural, report["findings"]


_TESTS = [
    test_identical_trees_have_no_findings,
    test_report_carries_schema_version_2,
    test_color_drift_emits_major_when_app_carries_tokens,
    test_missing_required_component_is_critical,
    test_bounds_drift_above_tolerance_is_major,
    test_bounds_drift_within_minor_band,
    test_text_mismatch_is_major,
    test_double_scaffold_is_critical,
]


def main():
    failed = 0
    for test in _TESTS:
        try:
            test()
        except AssertionError as exc:
            failed += 1
            print(f"FAIL  {test.__name__}: {exc}")
            traceback.print_exc()
        except Exception as exc:  # noqa: BLE001
            failed += 1
            print(f"ERROR {test.__name__}: {exc}")
            traceback.print_exc()
        else:
            print(f"PASS  {test.__name__}")
    if failed:
        print(f"\n{failed}/{len(_TESTS)} test(s) failed")
        sys.exit(1)
    print(f"\nAll {len(_TESTS)} tests passed")


if __name__ == "__main__":
    main()
