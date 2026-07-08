---
name: export-jobs-migration-already-v18
description: The #298 iOS export_jobs migration is correctly 17→18 / DB v18 — no renumbering needed despite the integration brief claiming a v17 collision
metadata:
  type: feedback
---

When integrating the iOS background-URLSession export (#298, source commit `5071127c`) onto post-#340 main, the integration brief flagged a BLOCKING "Room version collision" assuming the source used 16→17 and would clash with #162's 16→17. That was wrong.

**Fact:** the source commit was authored AFTER #162 landed at v17, so it already targeted `Migration(17,18)` / `@Database(version = 18)`. Current main is at v17, so 17→18 / version 18 is correct as-is. No `Migration_18_19`, no renumbering. The source `schemas/.../18.json` is byte-identical to main's `17.json` plus the `export_jobs` table (verified all 10 shared tables match via JSON diff); Room/KSP regenerated v18 clean on `:composeApp:compileAndroidMain`.

**Why:** a "BLOCKING DB collision" in a hand-off brief is a claim about the source's migration NUMBER, not a fact — verify the source's actual `Migration(start,end)` + `version=` against main's current `FoldioDatabase.version` BEFORE renumbering. Renumbering an already-correct migration would have created a phantom v18→v19 and a broken schema.

**How to apply:** before acting on any "renumber the migration" instruction, run: current main `version=` in `FoldioDatabase.kt`, the source migration's `Migration(a,b)`, and a JSON diff of the schema files' shared tables. Only renumber if `b <= main.version`.

Related: the integration also moved the export scheduler/writer to `downloads.data` and switched the engine from `upload.WorkerMasterKeyProvider` to injecting `MasterKeyStore` directly (the #340 boundary — no lateral feature deps), and adopted `FileDecryptor.decryptStream` to bound memory. See [[feedback_write_routes_to_isolated_worktree]] for the worktree-isolation gotcha that put sibling design-cache commits on this branch (rebased off before push).
