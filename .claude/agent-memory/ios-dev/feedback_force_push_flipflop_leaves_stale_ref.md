---
name: force-push-flipflop-leaves-stale-ref
description: Rapid reset+force-push back-and-forth across a reviewer's decision reversals can leave origin on the intermediate (wrong) commit — verify origin ref after the FINAL push
metadata:
  type: feedback
---

When a reviewer flip-flops a decision (e.g. #343 finding-5: move → "keep it" → "move it after all"), it's tempting to navigate between two already-built sibling commits via `git reset --hard <A>` + force-push, then `git reset --hard <B>` + force-push. RISK: the final force-push can report "Everything up-to-date" (especially with an origin multi-push URL fanning out to a fork) and NOT actually re-advance the primary ref — leaving origin stuck on the intermediate (wrong) commit. On #343 origin was left at `a2ff3a1` after I'd reset back to `6667a838`; the team lead caught it as a "backwards push" and restored it.

**Why:** force-with-lease + multi-push remotes + a no-op-looking "up-to-date" message hide whether the PRIMARY remote ref moved. The lease check and the per-URL push results aren't obvious in trimmed output.

**How to apply:** after the FINAL force-push of a flip-flopped branch, ALWAYS `git ls-remote <primary-remote> <branch>` and assert the sha equals local HEAD — don't trust the push command's summary line. If they differ, the push didn't take; re-push and re-verify. Also prefer ONE final push over a reset-push-reset-push dance — settle the decision first, then push once. Related: [[feedback_agent_worktree_isolation_not_reliable]], [[feedback_external_pr_replies_need_user_auth]].
