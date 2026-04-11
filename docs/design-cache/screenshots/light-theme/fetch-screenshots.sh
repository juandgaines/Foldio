#!/usr/bin/env bash
# fetch-screenshots.sh
#
# Downloads the 11 light-theme page screenshots from Figma and saves them as PNGs.
# Required: bash, curl, jq. Export FIGMA_TOKEN before running:
#
#   export FIGMA_TOKEN="<your_personal_access_token>"
#   bash fetch-screenshots.sh
#
# The designer agent could not write PNG binary data directly from its available
# tools (no Bash execution, and the Write tool cannot persist non-UTF8 bytes).
# This script is the closest thing to an on-disk proof: one command run locally
# and all 11 PNGs appear in this directory.

set -euo pipefail

if [[ -z "${FIGMA_TOKEN:-}" ]]; then
  echo "ERROR: FIGMA_TOKEN is not set. Create a Figma personal access token at" >&2
  echo "https://www.figma.com/developers/api#access-tokens and export it first." >&2
  exit 1
fi

FILE_KEY="p3GmbWG5ZFgHFM4BzXHzCw"
DIR="$(cd "$(dirname "$0")" && pwd)"

declare -a NODES=(
  "309:2:splash-onboarding-auth"
  "310:2:design-system"
  "311:2:home-screen"
  "312:2:browse-files-folders"
  "299:2:search"
  "313:2:recents"
  "314:2:sync-tab"
  "315:2:dialogs-notifications-edge-cases"
  "316:2:settings-offline-files"
  "317:2:camera-scan-upload-flows"
  "318:2:file-preview-detail"
)

IDS=$(IFS=,; printf '%s' "${NODES[*]%%:*}")
# IDS will be like 309:2,310:2,... built more carefully below:
IDS=""
for entry in "${NODES[@]}"; do
  node_id="${entry%%:*}:${entry#*:}"
  node_id="${node_id%:*}"
  if [[ -z "$IDS" ]]; then
    IDS="$node_id"
  else
    IDS="$IDS,$node_id"
  fi
done

echo "Requesting image URLs from Figma REST API..."
response=$(curl -sS -H "X-Figma-Token: $FIGMA_TOKEN" \
  "https://api.figma.com/v1/images/$FILE_KEY?ids=$IDS&format=png&scale=1")

err=$(echo "$response" | jq -r '.err // empty')
if [[ -n "$err" ]]; then
  echo "ERROR from Figma API: $err" >&2
  exit 1
fi

for entry in "${NODES[@]}"; do
  # entry is like "309:2:splash-onboarding-auth"
  # Split on the last colon to separate node id and slug
  node_id="${entry%:*}"
  slug="${entry##*:}"
  out="$DIR/$slug.png"

  url=$(echo "$response" | jq -r --arg id "$node_id" '.images[$id] // empty')
  if [[ -z "$url" || "$url" == "null" ]]; then
    echo "WARN: no URL returned for $node_id ($slug)" >&2
    continue
  fi

  echo "Downloading $slug.png"
  curl -sS -o "$out" "$url"

  if [[ ! -s "$out" ]]; then
    echo "ERROR: $slug.png is empty or missing" >&2
    exit 1
  fi
done

echo "Done. PNGs written to $DIR"
ls -l "$DIR"/*.png 2>/dev/null || true
