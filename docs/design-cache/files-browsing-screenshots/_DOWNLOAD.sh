#!/usr/bin/env bash
# Download Files browsing screenshots from Figma MCP short-lived URLs.
# URLs captured 2026-05-07 — expire ~7 days after issue.
# Run from this directory: cd docs/design-cache/files-browsing-screenshots && bash _DOWNLOAD.sh
# If URLs have expired, re-run mcp__figma__get_screenshot for the listed node IDs.
set -euo pipefail
cd "$(dirname "$0")"

declare -A URLS=(
  ["01-list-view.png"]="https://www.figma.com/api/mcp/asset/05dde918-13a0-481a-8e3b-e792ced08958"
  ["02-grid-view.png"]="https://www.figma.com/api/mcp/asset/6b25e02d-f49c-4455-9493-4a589c44fca9"
  ["03-context-menu.png"]="https://www.figma.com/api/mcp/asset/dc7e7b6b-3375-4756-9acf-4586036ba713"
  ["04-multi-select.png"]="https://www.figma.com/api/mcp/asset/4fd62ab9-8821-4aed-ac99-a7e8b4d6d869"
  ["05-empty-state.png"]="https://www.figma.com/api/mcp/asset/08b53870-8f9a-4d6e-8bd1-91c122ba1123"
  ["07-rename-dialog.png"]="https://www.figma.com/api/mcp/asset/40dcde0d-6737-402d-924a-434f21a7de68"
  ["08-breadcrumb-dropdown.png"]="https://www.figma.com/api/mcp/asset/d9c11c6a-1ef0-4480-a18d-a73add772e11"
)

for filename in "${!URLS[@]}"; do
  echo "Downloading $filename..."
  curl -fsSL -o "$filename" "${URLS[$filename]}"
done

echo "All Files browsing screenshots downloaded."
