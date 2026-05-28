# Plan — File Versioning feature

> **Status:** scaffold only (this PR). Implementation work begins once Track 1
> (PR #156 — refresh-in-place items) lands and @juandgaines completes Android
> verification of the merged main + #154 sweep. The scaffold gives the
> pipeline stable interfaces to develop against and no cross-PR file
> collisions with Track 1.

## What this PR delivers

- This plan doc (`docs/plans/file-versioning.md`).
- An empty `versioning/` module skeleton in `commonMain` with `TODO()` bodies:
  - `domain/Version.kt` — the canonical domain shape mirroring `FileVersionDto`.
  - `domain/VersionRepository.kt` — interface only; every method `TODO()`.
  - `data/VersionsApiService.kt` — placeholder; one method per endpoint in
    `docs/backend-api/06-versions.md`, all `TODO()`.
  - `data/VersionRepositoryImpl.kt` — placeholder skeleton.
  - `presentation/FileVersionsScreen.kt` — renders "Versions for `<fileName>`"
    and an empty list.
  - `presentation/FileVersionsViewModel.kt` — placeholder.
  - `di/VersioningModule.kt` — registered in `initKoin` but empty.
- `navigation/Routes.kt` — adds `FileVersionsRoute(fileId, fileName)`.
- `navigation/HomeNavGraph.kt` — adds an empty `composable<FileVersionsRoute>`
  that renders the placeholder screen.

**Out of this PR:** any real list rendering, the Versions row in the file
actions sheet (will be wired up by the pipeline run), the 3 new DS atoms
(`FoldioVersionRow`, `FoldioVersionActionsSheet`, `FoldioVersionCell`), all
networking, all DAOs / Room work, all tests.

## Scope (the eventual feature)

**Spec:** `docs/spec-sections/005-file-versioning-spec.md` (92 lines, 16 ACs).
**Backend API:** `docs/backend-api/06-versions.md` (6 endpoints).
**Figma:** `version-row` 1819:11221, `version-actions-sheet` 1819:11261,
`version-cell` 1535:8723 (all flagged NEW in
`docs/design-cache/ds-components-summary.md`).

### Endpoints to wire (from `06-versions.md`)

| Endpoint | Repo method (placeholder name) |
|---|---|
| `GET /files/:fileId/versions` | `observeVersions(fileId)` → cached + revalidated |
| `GET /files/:fileId/versions/:versionId/download-url` | `getDownloadUrl(fileId, versionId)` |
| `POST /files/:fileId/versions/:versionId/restore` | `restoreVersion(fileId, versionId)` |
| `POST /files/:fileId/versions/:versionId/pin` | `pinVersion(fileId, versionId)` |
| `DELETE /files/:fileId/versions/:versionId/pin` | `unpinVersion(fileId, versionId)` |
| `POST /files/:fileId/versions/cleanup` | `cleanupNonPinnedVersions(fileId)` |

### User stories covered (from the spec ACs)

- AC-005-001..016: Version list, pin/unpin, restore, bulk cleanup with
  confirmation, last-modifier display, sort order (newest-first), preview of
  past versions (read-only).
- **Restore propagation:** restore triggers a server-side `ITEM_UPDATED` SSE
  event for the file's `currentVersionId`. **This depends on Track 1's
  `refreshItem` contract** so the file row updates in-place without flicker.

### Out of scope (spec § 5.1)

- No diff view (per spec).
- No automatic merge (per spec).
- Preview of past versions uses the existing decrypt-on-access path
  (ADR-019/020); when ADR-022 `ViewCacheStore` lands, this surface migrates
  to it.

## Parity

Per the standing parity rule (project memory
`project_android_ios_parity_principle`), this feature ships Android + iOS
together. **The data + presentation layers are entirely commonMain**, with
no platform-specific surface anticipated. Parity is satisfied trivially.

If a platform-specific need surfaces during implementation (e.g., a thumbnail
strip that uses platform Core Image / Bitmap factories), both platforms ship
in the same PR pair.

## Dependency on Track 1

Track 1 (PR #156, `fix(sync): refresh-in-place items + align downloads on
lifecycle`) introduces `FileRepository.refreshItem`. The Versions feature's
**restore** flow triggers a server-side `ITEM_UPDATED` SSE event for the
file's `currentVersionId` — that event is what makes the file row re-render
with the new current-version metadata.

Implementation must not start until #156 is merged. The scaffold can land
before; the empty module imports nothing from Track 1's surface.

## Pipeline (run when ready)

1. **Phase 1 spec-analyzer** — turn the 16 ACs into
   `docs/acceptance-criteria/AC-005-file-versioning.md` with testable
   predicates.
2. **Phase 2 designer** — fetch Figma `1819:11221` + `1819:11261` +
   `1535:8723` via MCP, write `docs/design-cache/versioning.md` with
   screenshots, identify the 3 NEW DS atoms.
3. **Phase 3 CODE** — `TeamCreate(shared-dev + presentation-dev)`.
   shared-dev: API service, DTOs, mappers, repository impl, DI bindings.
   presentation-dev: 3 new DS atoms + `FileVersionsScreen` + VM + wire the
   "Versions" row into `FileContextSheet`.
4. **Phase 4 BUILD:** `:androidApp:assembleDebug` +
   `:composeApp:compileTestKotlinIosSimulatorArm64`.
5. **Phase 5 TEST:** repository + VM tests.
6. **Phase 6 REVIEW + AUDIT:** `code-reviewer` + `designer` via
   `TeamCreate`. Designer must fetch Figma screenshots and compare against
   the running app per rule 12.
7. **Phase 6c external review:** if PR is open.
8. **Phase 7 ACCEPTANCE:** `acceptance-verifier` against AC-005.

## Acceptance (eventual)

- Device: file actions sheet → **Versions** → list shows the file's versions
  (newest first), each row showing timestamp + size + last-modifier device.
- Device: tap a past version → preview opens (read-only, decrypt-on-access).
- Device: restore a past version → new version row appears at the top;
  original versions still present (server never deletes history).
- Device: pin a version → row gets a pin indicator; protected from cleanup.
- Device: bulk cleanup → confirmation dialog → all non-current,
  non-pinned versions removed; success snackbar shows `deletedCount`.
- Multi-device: pin on device A → visible on device B after SSE.

## Cross-references

- Spec: `docs/spec-sections/005-file-versioning-spec.md`
- API: `docs/backend-api/06-versions.md`
- ADRs: 019 (decrypt-on-access foundation), 020 (External-Edit SAF), 022
  (Download vs View cache — when it lands).
- Plan: `/Users/juandroiddev/.claude/plans/transient-squishing-crab.md` —
  Track 2 section.
