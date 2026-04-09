---
name: Project Spec Overview
description: All 16 spec documents read as of 2026-04-09; dependency map and phased implementation order captured for future planning sessions
type: project
---

All 16 spec documents in docs/spec-sections/ have been fully read and cross-referenced with the backend API docs (docs/backend-api/).

**Key findings:**
- Auth (001) is the hard root dependency — all other specs require tokens
- SSE/Sync (006) is the second root; Upload (003), File Mgmt (002), Versioning (005), Conflict (007) all emit or consume SSE events
- Upload (003) + Background Tasks (Android WorkManager / iOS BGTaskScheduler) is the most complex single feature
- Conflict resolution (007) has an AMBIGUOUS note: the `fork` endpoint now exists in the backend API (docs/backend-api/06-versions.md) despite spec 007 saying it was not yet implemented — verify before building client-side workaround
- Camera (010) depends on Upload (003) for its delivery path
- Security (015) and Data Durability (016) are cross-cutting constraints, not standalone features to build sequentially

**Why:** Dependency map produced to inform master implementation plan and agent team wave scheduling.
**How to apply:** When assigning work to agents, follow the 5-wave order. Auth → Core Infrastructure → Primary Features → Secondary Features → Polish.
