# DEV-W7-001 — Recents paging source is network-only

**Status:** Accepted deviation from AC-W7-023.

## What the spec said

AC-W7-023: "Previously fetched recents cached in Room are displayed in the
list when offline. The screen does not show an error state if cached data
exists."

## What we built

`RecentsPagingSource` calls `GET /files/recents` and emits the result. On a
network failure with an empty in-memory paging buffer (e.g. cold offline
start), the LoadState.Error path surfaces the full-screen error state via
`FoldioErrorState`. Room upserts happen on every successful page load, but
the paging stream does not read from Room.

## Why

Recents is a transient, server-derived view per spec §002 (the server
decides what's "recent"). A Room-backed `RemoteMediator`-style paging
source would:
1. Require a `recents_order` cache table separate from `items` (because
   `items` is the canonical browse cache, not a recent-ordered list)
2. Risk diverging from the server's own definition of "recent" when local
   clocks drift or when files are touched across devices
3. Add another consumer of the Room migration footprint without a
   user-facing benefit clearly distinguishable from existing offline
   support in file-browser

The plain network-only approach matches user mental model: Recents shows
"what the server says is recent right now". When offline, Recents is
unavailable — but Files (the canonical browse view) is fully offline-
accessible via the existing cache, so the user is not blocked.

## Effect on the user

- Online → recents loads normally
- Offline cold start → full-screen error state with Retry
- Online → offline mid-session → cached items remain visible (Paging 3's
  in-memory buffer); refresh shows the inline error banner from AC-W7-022

## When to revisit

If user data shows people regularly need Recents while offline (e.g. a
"my recent edits" view), build a Room-backed `RecentsViewSource` keyed
on `lastModifiedLocal` distinct from server `updatedAt`.

## References

- AC-W7-023 in `docs/specs/W7-recents-acceptance.md`
- W7 acceptance report `docs/acceptance/w7-acceptance.md`
- Designer audit `docs/audits/w7-designer-audit.md`
