# Backend task — breadcrumb / ancestors on folder-level fetch (#106)

> **Handoff artifact.** Author this in the backend repo as a Speckit feature.
> Run the command sequence below in order. The client side (#106 + #90 + #181,
> tracked as **WT-G**) is **parked until this ships** — confirm deploy and the
> client worktree starts.

## Why

The Foldio client renders a breadcrumb at the top of the Files browser. When the
user arrives at a deeply-nested folder via **Recents / Search / deep-link**, the
client has only the target folder's `parentId` — neither the domain `Item` nor
`ItemEntity` carries an ancestor chain, there's no recursive ancestor query, and
`GET /files` returns no ancestors. So the breadcrumb collapses to `root / parent /
current` and **skips every intermediate folder**. The client cannot reconstruct
the chain in one shot without N round-trips up the parent pointers.

**Decision (2026-06-11):** hybrid. The backend returns the breadcrumb **with each
folder-level fetch**; the client persists the ancestor chain to Room and rebuilds
it offline, refreshing it on every level fetch.

## Contract (target shape)

Additive only — must not change or remove existing fields.

`GET /files?parentId={id}` (folder contents) **and** `GET /files/{id}` (single
item) responses gain an ordered array:

```jsonc
{
  // ...existing fields unchanged...
  "breadcrumb": [
    { "id": "root",      "name": "My Files" },   // root first
    { "id": "f_work",    "name": "Work" },
    { "id": "f_projects","name": "Projects" },
    { "id": "f_current", "name": "Assets" }       // the fetched folder (inclusive)
  ]
}
```

- Order: **root → fetched level**, inclusive of the current folder.
- For a **file** fetch (`GET /files/{id}` where the item is a file), the array ends
  at the file's **parent folder** (the file itself is not a crumb).
- Root level → `breadcrumb` is `[]` (or a single synthetic root entry — decide in
  `clarify`; the client tolerates both).
- Each entry is the minimum the client needs to render + navigate: `id` + `name`.

## Speckit command sequence

```
/speckit.specify Add an ordered `breadcrumb` array (root → fetched level,
  inclusive of the current folder) to the folder-listing response
  `GET /files?parentId={id}` and the single-item response `GET /files/{id}`,
  so clients render a full breadcrumb without walking parent pointers in N
  round-trips. Each entry is `{ id, name }`. For a file fetch the array ends at
  the parent folder (the file is not a crumb). Root level yields an empty array.
  Additive only — existing fields and pagination are unchanged.

/speckit.clarify
  # - Root: empty array vs a synthetic { id: "root", name: <account root label> }?
  # - Depth cap (pathological deep trees) — hard limit + truncation marker, or unbounded?
  # - Name source: stored folder name as-is (no localization) — confirm.
  # - Does the breadcrumb reflect the *requesting user's* view if folders are shared? (single-user v1 → moot, confirm.)

/speckit.plan
  # - Ancestor resolution: recursive CTE on the items table (WITH RECURSIVE … walk parent_id to root),
  #   or an indexed materialized path column. Pick by tree-depth + write-amplification trade-off.
  # - Response DTO: add `breadcrumb` to the items list payload + the single-item payload.
  # - Interaction with pagination: the breadcrumb is per-request context, NOT per-page — emit once at the
  #   envelope level, not per item.
  # - Caching/perf: ancestor walk is O(depth); index parent_id; consider caching the path per folder id.

/speckit.tasks
  # DB: recursive ancestor query (or path column + backfill migration)
  # API: extend list + single-item serializers with `breadcrumb`
  # Contract tests: nested fixture (root/a/b/c) → assert ordered ids+names; file fetch ends at parent; root → []
  # Docs: update docs/backend-api/03-items.md (request/response examples) + OpenAPI

/speckit.analyze
  # Cross-check the new field name + shape against the client DTO expectations and docs/backend-api/03-items.md.
  # Confirm no existing field renamed/removed; confirm pagination envelope unchanged.

/speckit.implement
```

## Client consumption (WT-G — parked until deploy)

1. Parse `breadcrumb[]` from the folder/item fetch into the domain layer.
2. Persist the ancestor chain to Room (new `folder_ancestors` projection or a
   `breadcrumb` cache keyed by folder id), **refreshed on every level fetch**.
3. Build `FileBrowserState.folderStack` from the cached chain on deep-link entry
   (Recents / Search / `openParentId`) — fixes #106.
4. Offline: rebuild the breadcrumb from the Room cache (last-known chain).
5. #90 (component unification, Move-dialog selector, create-folder fix, sibling
   picker) + #181 (Recents/Home tap → `FileBrowserRoute(openParentId,
   scrollToItemId)`) ride along in the same worktree.

## Blocked-handoff protocol

Per the user: backend items are tackled separately and the user confirms when
they're deployed. **When `breadcrumb` is live in the deployed API**, ping to spin
up **WT-G**; until then the client breadcrumb fixes stay parked.

## Related backend items (NOT this task — track separately)

- **#160** — `FileVersionDto.plaintextSize` not populated (client renders "0 B" for every version).
- **#161** — `POST /storage/cleanup-versions` for user-level non-pinned-version cleanup.
