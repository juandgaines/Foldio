#!/usr/bin/env bash
#
# pr-size-check.sh — Phase 4 (BUILD) blocking gate for the slice-first pipeline.
#
# Counts ADDED production lines in a diff range and refuses (exit 1) when the
# slice exceeds the hard ceiling. The stack is sliced at Phase 2.5 BEFORE code
# (see kmp-feature-pipeline/git-flow.md §6 and ADR-027); this script is the
# machine that keeps an individual slice honest so no PR balloons into a monolith.
#
# Usage:
#   scripts/pr-size-check.sh <range> [--budget N] [--max N]
#
#   <range>   A git diff range. Either a full range ("origin/main...HEAD",
#             "feat/x-s1..feat/x-s2") or a single ref (treated as "<ref>...HEAD").
#   --budget  Soft target. Default 400. At or under = PASS.
#   --max     Hard ceiling / tolerance band. Default 500. Over this = BLOCKED.
#
# Three-tier verdict (400 target, 500 tolerance):
#   total <= budget        ✅ PASS
#   budget < total <= max   ⚠️ WARN  — within tolerance, allowed (exit 0) but flagged
#   total > max            ❌ BLOCKED — exit 1, re-slice
#
# Examples:
#   scripts/pr-size-check.sh origin/main...HEAD
#   scripts/pr-size-check.sh feat/version-domain...feat/version-list-ui --budget 400 --max 500
#
# "Production LOC" = added lines (column 1 of `git diff --numstat`) in source
# files (.kt .kts .java .swift) that are NOT tests, generated code, docs, or
# binaries. Deleted lines are not counted — a PR's review burden is what it adds.
#
set -euo pipefail

BUDGET=400
MAX=500
RANGE=""

while [ $# -gt 0 ]; do
  case "$1" in
    --budget)
      BUDGET="${2:?--budget needs a number}"; shift 2 ;;
    --budget=*)
      BUDGET="${1#*=}"; shift ;;
    --max)
      MAX="${2:?--max needs a number}"; shift 2 ;;
    --max=*)
      MAX="${1#*=}"; shift ;;
    -h|--help)
      sed -n '3,34p' "$0"; exit 0 ;;
    *)
      if [ -z "$RANGE" ]; then RANGE="$1"; shift
      else echo "Unexpected argument: $1" >&2; exit 2; fi ;;
  esac
done

if [ -z "$RANGE" ]; then
  echo "usage: pr-size-check.sh <range> [--budget N] [--max N]" >&2
  exit 2
fi

if [ "$MAX" -lt "$BUDGET" ]; then
  echo "error: --max ($MAX) must be >= --budget ($BUDGET)" >&2
  exit 2
fi

# A bare ref ("HEAD", "feat/foo") becomes "<ref>...HEAD".
case "$RANGE" in
  *..*) : ;;                       # already a range (.. or ...)
  *)    RANGE="${RANGE}...HEAD" ;;
esac

# Path patterns excluded from the production-LOC count.
is_excluded() {
  case "$1" in
    */build/*|*/generated/*) return 0 ;;                 # generated / build output
    */schemas/*|*.api) return 0 ;;                        # Room schema dumps, API dumps
    *Test*.kt|*Test*.java|*Test*.swift) return 0 ;;       # test classes
    */test/*|*/commonTest/*|*/androidTest/*) return 0 ;;
    */androidUnitTest/*|*/androidInstrumentedTest/*|*/androidDeviceTest/*) return 0 ;;
    */iosTest/*|*/jvmTest/*|*/jvmCommonTest/*) return 0 ;;
    */design-cache/*|*/slice-manifests/*) return 0 ;;     # pipeline docs/artifacts
    *) return 1 ;;
  esac
}

# Only these extensions count as production source.
is_source() {
  case "$1" in
    *.kt|*.kts|*.java|*.swift) return 0 ;;
    *) return 1 ;;
  esac
}

total=0
declare -a rows=()

# --numstat columns: <added> <deleted> <path>. Binary files report "-".
# -M detects renames; a renamed path may render as "old => new" — git emits the
# new path as the final field for numstat with -M, so $3 is the destination.
while IFS=$'\t' read -r added _deleted path; do
  [ -z "${path:-}" ] && continue
  [ "$added" = "-" ] && continue            # binary
  is_source "$path" || continue
  is_excluded "$path" && continue
  total=$((total + added))
  rows+=("$(printf '%6s  %s' "$added" "$path")")
done < <(git diff --numstat -M "$RANGE")

echo "Slice size — production LOC added in: $RANGE"
echo "------------------------------------------------------------"
if [ "${#rows[@]}" -eq 0 ]; then
  echo "  (no counted production source files in range)"
else
  printf '%s\n' "${rows[@]}"
fi
echo "------------------------------------------------------------"
printf 'Production LOC added: %d  (target %d, hard max %d)\n' "$total" "$BUDGET" "$MAX"

if [ "$total" -gt "$MAX" ]; then
  echo "❌ BLOCKED — re-slice $RANGE before opening a PR (over the $MAX hard max by $((total - MAX)) LOC)."
  exit 1
fi

if [ "$total" -gt "$BUDGET" ]; then
  echo "⚠️  WARN — $((total - BUDGET)) LOC over the $BUDGET target but within the $MAX tolerance band. Allowed; prefer slicing smaller next time."
  exit 0
fi

echo "✅ PASS — slice is within the $BUDGET target."
exit 0
