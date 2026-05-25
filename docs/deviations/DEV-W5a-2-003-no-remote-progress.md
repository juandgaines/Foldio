# DEV-W5a-2-003 — Other devices' in-flight upload progress is not surfaced

| Field | Value |
|---|---|
| Feature | W5a-2 (Sync active transfers feed) |
| Severity | Product/architecture decision (intentional) |
| Status | Accepted (maintainer directive, PR #115) |
| Affected ACs | AC-W5a-2-009..016 (other-device upload rows), AC-W5a-2-013 (stale eviction) |
| Related | [ADR-016](../decisions/016-upload-progress-aggregators.md) |

## Deviation
The Sync tab "Transferring" section shows **only this device's** in-flight uploads. It does **not** consume the SSE `SyncEvent.UploadProgress` mirror, so other devices' in-progress uploads are not rendered as live rows.

This diverges from:
- **Spec §6.4**, which *permits* (not mandates) using `UPLOAD_PROGRESS` to show "a real-time progress bar for uploads initiated on other devices" — and explicitly notes these events are "informational — clients may skip them." We exercise the "may skip."
- **The current Figma** (Sync section `1444:8111`, phone-A) which shows an "Another device · 22%" row.

## Rationale
In-flight uploads are a **local concern**. The originating device owns the upload's lifecycle and can retry it (uploads are durable / survive app-kill per the reliability spec). A peer device cannot act on another device's in-flight upload, so showing its live progress is non-actionable noise. Peers only need **committed** state and **conflicts**:
- Committed: `SyncEvent.ItemCreated` → the existing Wave-3 file-list refresh (already shipped).
- Conflicts: the conflict surface (W5a-4 read-only / W5' resolution).

This is also a net simplification — it removes the local-vs-SSE-echo dedup, the `OtherDevice` row type, the 60s stale-eviction, and origin-based ordering.

## Consequences
- `SyncEvent.UploadProgress` has no consumer (parsed + logged in `SyncEventDispatcher`). GAP-001 (which had added `fileName` to the domain event for the other-device row label) was reverted.
- Acceptance criteria AC-W5a-2-009..016 + AC-W5a-2-013 are **descoped (N/A)** for W5a-2, not failed.

## Reconciliation
The designer can update the Figma (remove the "Another device" row from the Transferring section, or move other-device awareness to a committed/Recent surface) in a follow-up design pass. No code follow-up required.
