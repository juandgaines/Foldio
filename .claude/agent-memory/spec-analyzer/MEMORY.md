# Spec Analyzer — Agent Memory Index

- [Project Spec Overview](project_spec_overview.md) — All 16 specs read, dependency map and implementation phases produced
- [AC-001 Auth Sessions](ac001_auth_sessions.md) — 48 AC items for Wave 1 auth; 4 spec gaps flagged; output at docs/acceptance-criteria/AC-001-auth-sessions.md
- [AC-002 File Management](ac002_file_management.md) — 101 AC items for Wave 2 file management; 1 ambiguous item flagged; output at docs/acceptance-criteria/AC-002-file-management.md
- [AC-006 Multi-Device Sync](ac006_multi_device_sync.md) — 72 AC items for Wave 3 SSE sync; 3 ambiguous items flagged; output at docs/acceptance-criteria/AC-006-multi-device-sync.md
- [UPG-001 Auth ZK/Argon2id Delta](upg001_auth_zk_argon2id.md) — 70 new ACs, 18 HIGH-risk regressions, 4 GAPs (2 Phase-3 blockers), closes DEV-001+DEV-002; output at docs/improvements/UPG-001-auth-zk-argon2id.md
- [AC-R5-2b Worker Key Slot](ac_r5_2b_worker_key_slot.md) — 53 AC items (FUNC=23, ARCH=12, SEC=7, LIFECYCLE=4, OOS=7); 7 out-of-scope guards for R5.2c; output at docs/acceptance/r5-2b-worker-key-slot.md
- [AC-R5-2c Upload Worker](ac_r5_2c_upload_worker.md) — 47 AC items across 10 sections; 2 ambiguous items flagged; 7 OOS guards; output at docs/acceptance/r5-2c-upload-worker.md
- [AC-R5-2d Multi-file Batch](ac_r5_2d_multi_file_batch.md) — 55 ACs (VISUAL=14, FUNC=30, INFRA=11); 3 ambiguous items; 6 OOS guards; output at docs/acceptance/r5-2d-multi-file-batch.md
- [AC-W5a-1 Sync Shell](ac_w5a_1_sync_shell.md) — 43 ACs (shell+nav=4, status=7, chips=5, empty=3, xcut=7, platform=3, edge=4, DS=4); 3 ambiguous; 10 OOS guards; output at docs/acceptance-criteria/AC-W5a-1-sync-shell.md
- [AC-W5a-2 Transfers Feed](ac_w5a_2_transfers_feed.md) — 47 ACs; 1 domain-model GAP (SyncEvent.UploadProgress missing fileName — BLOCKER for labeled other-device rows); 4 ambiguous; 7 OOS guards; output at docs/acceptance-criteria/AC-W5a-2-transfers-feed.md
- [AC-W5a-3 Failed + Recent](ac_w5a_3_failed_recent.md) — 42 ACs + 4 SyncAction entries; 2 data-source GAPs (Recent source + session-expired retry); 6 ambiguous; 7 OOS guards; output at docs/acceptance-criteria/AC-W5a-3-failed-recent.md
- [AC-DEK-Migration](ac_dek_migration.md) — 48 additive ACs + 25 REGs + 7 OOS; contradiction resolved 2026-06-01 (wrap AAD = empty); output at /tmp/foldio-wave-v/docs/reviews/dek-migration-acceptance.md
- [AC-W5'-Conflicts+Preview](ac_w5_prime_conflicts_preview.md) — 73 ACs (Part A=28 preview pivot closes #165/#172/#179; Part B=45 conflict UI D1/D2+3 resolve flows); 2 ambiguous; 7 OOS; output at docs/acceptance-criteria/AC-W5-prime-conflicts-preview.md
- [AC-299 Quota Recovery Delta](ac_299_quota_recovery.md) — 67 additive ACs + 6 REGs + 7 OOS; 2 BLOCKER backend-doc gaps (GET /uploads absent, 409 details absent); output at docs/pending/299-quota-recovery-delta.md
- [AC Versions History Polish](ac_versions_history_polish.md) — ~57 additive ACs (8 fix sections) + 12 REGs; worktree Foldio-versions-history; output at docs/acceptance-criteria/AC-versions-history-polish.md
- [AC Settings Storage Redesign](ac_settings_storage_redesign.md) — 6 units, ~90 ACs; 1 HARD CONFLICT (change-pw snackbar over-promises), 3 ambiguous; Units 4+5 device-test-gated; output at docs/acceptance-criteria/AC-settings-storage-redesign.md
