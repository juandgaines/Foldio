#!/usr/bin/env python3
"""Normalize raw Figma MCP output into a hierarchical figma-tree.json.

Inputs:
  - metadata XML produced by mcp__figma__get_metadata, saved to a file
  - optional variables JSON produced by mcp__figma__get_variable_defs

Output:
  - JSON to stdout (or --output) shaped as:
    {
      "nodeId": "1:805",
      "name": "Sign In Default",
      "type": "FRAME",
      "bounds": {"x": 0, "y": 0, "width": 360, "height": 800},
      "tokens": {"backgroundColor": "#FFFFFF", "fontFamily": "Inter", "fontSize": 14},
      "text": "Sign In",
      "children": [...]
    }

Figma metadata is somewhat fluid: node tag casing, attribute names, and which fields
appear vary between calls. We normalize defensively rather than asserting a strict shape.
"""

from __future__ import annotations

import argparse
import json
import sys
import xml.etree.ElementTree as ET
from typing import Any


# Attribute aliases — Figma metadata occasionally uses different casing or names.
_ID_KEYS = ("id", "nodeId", "node-id")
_NAME_KEYS = ("name", "label")
_TYPE_KEYS = ("type", "nodeType")
_TEXT_KEYS = ("characters", "text", "content")
_X_KEYS = ("x", "absoluteX")
_Y_KEYS = ("y", "absoluteY")
_W_KEYS = ("width", "w")
_H_KEYS = ("height", "h")

# Token attribute keys that typically reference a Figma variable id.
_TOKEN_REF_SUFFIXES = ("Id", "Token", "Variable", "Ref")


def _first_attr(elem: ET.Element, keys: tuple[str, ...]) -> str | None:
    for key in keys:
        if key in elem.attrib:
            return elem.attrib[key]
    return None


def _to_float(value: str | None) -> float | None:
    if value is None:
        return None
    try:
        return float(value)
    except ValueError:
        return None


def _resolve_token(value: str, variables: dict[str, Any]) -> str:
    """If `value` is a variable reference, swap it for the resolved token value."""
    if not variables:
        return value
    # Direct id lookup, e.g. "VariableID:1:42" or just "primary".
    if value in variables:
        resolved = variables[value]
        if isinstance(resolved, (str, int, float)):
            return str(resolved)
    return value


def _extract_tokens(elem: ET.Element, variables: dict[str, Any]) -> dict[str, str]:
    """Pull color / typography / spacing tokens off an element's attributes.

    Figma MCP metadata exposes these inconsistently. We collect anything that
    looks like a style attribute and resolve variable refs against the
    variables dict when possible.
    """
    tokens: dict[str, str] = {}
    interesting = (
        "fill", "fills", "background", "backgroundColor",
        "stroke", "strokeColor",
        "color", "textColor",
        "fontFamily", "fontWeight", "fontSize", "lineHeight",
        "cornerRadius", "borderRadius",
        "padding", "paddingTop", "paddingBottom", "paddingLeft", "paddingRight",
        "gap", "itemSpacing",
    )
    for attr_name, attr_val in elem.attrib.items():
        for key in interesting:
            if attr_name == key or attr_name == f"{key}Variable":
                tokens[key] = _resolve_token(attr_val, variables)
                break
    return tokens


def _normalize_node(elem: ET.Element, variables: dict[str, Any]) -> dict[str, Any] | None:
    node_id = _first_attr(elem, _ID_KEYS)
    if node_id is None:
        # Stray wrapper without an id — descend into children but don't emit a node.
        children = [_normalize_node(child, variables) for child in elem]
        children = [c for c in children if c is not None]
        if len(children) == 1:
            return children[0]
        return None

    bounds: dict[str, float] = {}
    x = _to_float(_first_attr(elem, _X_KEYS))
    y = _to_float(_first_attr(elem, _Y_KEYS))
    w = _to_float(_first_attr(elem, _W_KEYS))
    h = _to_float(_first_attr(elem, _H_KEYS))
    if x is not None: bounds["x"] = x
    if y is not None: bounds["y"] = y
    if w is not None: bounds["width"] = w
    if h is not None: bounds["height"] = h

    children: list[dict[str, Any]] = []
    for child in elem:
        normalized = _normalize_node(child, variables)
        if normalized is not None:
            children.append(normalized)

    return {
        "nodeId": node_id,
        "name": _first_attr(elem, _NAME_KEYS) or "",
        "type": _first_attr(elem, _TYPE_KEYS) or elem.tag,
        "bounds": bounds,
        "tokens": _extract_tokens(elem, variables),
        "text": _first_attr(elem, _TEXT_KEYS),
        "children": children,
    }


def normalize(metadata_xml: str, variables: dict[str, Any] | None = None) -> dict[str, Any]:
    variables = variables or {}
    # Tolerate raw XML or XML wrapped in a <root> already.
    try:
        root = ET.fromstring(metadata_xml)
    except ET.ParseError as exc:
        raise SystemExit(f"normalize-figma: invalid XML — {exc}") from exc

    normalized = _normalize_node(root, variables)
    if normalized is None:
        raise SystemExit("normalize-figma: could not extract any node from metadata")
    return normalized


def main() -> None:
    parser = argparse.ArgumentParser(description="Normalize Figma MCP metadata into a tree JSON.")
    parser.add_argument("metadata", help="Path to metadata XML file (or '-' for stdin)")
    parser.add_argument("--variables", help="Path to get_variable_defs JSON (optional)")
    parser.add_argument("--output", "-o", help="Write JSON here (default stdout)")
    args = parser.parse_args()

    if args.metadata == "-":
        metadata_xml = sys.stdin.read()
    else:
        with open(args.metadata, "r", encoding="utf-8") as f:
            metadata_xml = f.read()

    variables: dict[str, Any] = {}
    if args.variables:
        with open(args.variables, "r", encoding="utf-8") as f:
            variables = json.load(f)

    tree = normalize(metadata_xml, variables)
    output = json.dumps(tree, indent=2, ensure_ascii=False)

    if args.output:
        with open(args.output, "w", encoding="utf-8") as f:
            f.write(output)
            f.write("\n")
    else:
        print(output)


if __name__ == "__main__":
    main()
