# Smoke test — Claude Code Review fires on fork PRs

This file exists only to open a tiny PR on the fork and verify the
fork-isolated `Claude Code Review` workflow auto-fires on
`pull_request_target` events.

Expected on PR open:
- `Claude Code Review` workflow run shows up in Actions on `juandgaines/Foldio`.
- Run completes (success or commented), posts at least one inline / summary
  comment authored by the Claude bot on the PR.

Safe to delete once verified.
