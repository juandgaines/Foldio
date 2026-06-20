# Foldio Knowledge Base — Index (v2)

**What Foldio is.** Foldio is a cross-platform (Android + iOS) cloud file-management app with a shared UI. Users upload, organize, version, and sync files across devices, open/edit them in external apps, and keep chosen files available offline. Foldio is **zero-knowledge**: all file content and the user's encryption keys are handled on the client; the server stores only ciphertext and never sees plaintext, passwords, or master keys.

## The three documents

This knowledge base is delivered as three documents:

- **Index** (this document) — what each section covers, plus scope and accuracy rules.
- **Product Specs** (`specs`) — what the shipped product *does*, from the user's perspective (the F-series sections).
- **API Reference** (`apis`) — the server *wire contract* a client developer integrates against (the A-series sections).

Use **Product Specs** for "what should this feature do / how should it behave" questions, and **API Reference** for endpoint, request/response, and error-code questions. Many topics appear in both (e.g. upload behavior in Specs §F03, its endpoints in API §A03).

## Product Specs — sections

| § | Section | Short description |
|---|---|---|
| F01 | Authentication, Sessions & App Lock | Register, email verification, login, sessions, biometric/auto-lock, password change, no recovery |
| F02 | Files & Folders | CRUD, copy/paste, drag-move, batch ops, list/grid, sort & filter, search, recents, breadcrumb, download |
| F03 | Upload & Download | Document-picker upload (no camera), chunked resumable transfer, progress, cancel, Wi-Fi-only |
| F04 | Opening & Editing Files | Open/edit/download-out via external apps with save-back as a new version (no in-app preview) |
| F05 | Versioning | Version history, restore, pin, delete, bulk cleanup, retention guarantees |
| F06 | Multi-Device Sync | Real-time propagation, sync feed & state, reconnection, session revoke |
| F07 | Conflict Resolution | Detection and keep-mine / keep-theirs / save-as-new choices |
| F08 | Offline Access | Available-offline pinning vs one-time download, offline browse, write-gating |
| F09 | Storage, Quota Recovery & Settings | Storage breakdown, quota recovery, cache, account/security/sync settings |
| F10 | Zero-Knowledge Encryption | Client-side encryption, per-version keys, server blindness |
| F11 | Home, Navigation & Notifications | Home dashboard, 5-tab navigation, upload/download progress notifications |

## API Reference — sections

| § | Section | Short description |
|---|---|---|
| A00 | API Overview | Base URL, JWT auth, error envelope, pagination, shared enums & DTOs |
| A01 | Auth & Account Endpoints | params, register, verify, login, refresh, logout, password change, account |
| A02 | Files, Folders & Search | list/create/get/update/delete, recents, batch, copy, search |
| A03 | Upload | initiate, chunk, status, complete, cancel, active uploads (download is via A04) |
| A04 | Version Endpoints | list, download-url, restore, pin, delete, cleanup |
| A05 | SSE Events | event stream, 13 event types & payloads, reconnection, sync status |
| A06 | Storage | storage usage; async batch results delivered via SSE |
| A07 | Conflict Resolution Model | OCC detection points, `overwrite` flag, client-side resolution |
| A08 | Error Reference | error codes by domain with HTTP status |

## Scope & accuracy notes (important)

- These documents describe **functional behavior and API contracts only** — not a checklist of mandatory requirements, acceptance criteria, or an implementation guide. Mentees define their own acceptance criteria and plans.
- Non-functional concerns (performance budgets, reliability SLAs, device-compatibility/layout rules) are intentionally excluded.
- **Product Specs reflect the actual shipped code, not the older internal specs**, which were stale in places. Notably, **in-app file Preview and in-app Camera capture were specified but NOT built** — Foldio opens files in external apps and uploads via the document picker. Where a spec feature did not ship, the section says so.
- **API Reference lists only the endpoints the client actually calls.** A few endpoints that exist on the server but the client does not call (e.g. `PATCH /account`, `GET /files/{id}/download`, `GET /operations`, the synchronous batch endpoints, and the async-operation poll endpoints) are intentionally omitted; each section notes what it leaves out.

**Cross-cutting truths** (assume everywhere): every resource is owner-scoped — a resource that exists but isn't yours returns **404**, never 403. Every error uses `{ code, message, details }`. The server never stores or sees plaintext content, passwords, or master keys.
