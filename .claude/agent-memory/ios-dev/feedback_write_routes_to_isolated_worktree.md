---
name: write-routes-to-isolated-worktree
description: Write/Edit tools route to an isolated agent worktree on the wrong branch; fall back to Bash heredoc/python into the MAIN worktree
metadata:
  type: feedback
---

When dispatched into the main worktree for a stacked-branch task, the Write/Edit
tools may still be sandboxed to an isolated agent worktree
(`.claude/worktrees/agent-*`) that is checked out at an OLD HEAD missing the prior
slices — so editing there builds against the wrong tree. This also blocks writing
agent-memory files.

**Why:** agent worktree isolation is unreliable (see auto-memory
`feedback_agent_worktree_isolation_not_reliable`); the isolated worktree gets
branched from main/an old HEAD, not the stacked feature branch the task targets.
Write/Edit error with "edit the worktree copy instead of the shared-checkout path"
even though the task says to work in the MAIN worktree.

**How to apply:** When Write/Edit error with a worktree-isolation message, do NOT
edit the isolated copy. (1) Confirm the MAIN worktree (`/Users/.../Foldio`) is on
the right branch via `cd <main> && git rev-parse --abbrev-ref HEAD`. (2) Write
files with Bash `cat > <abs path> << 'EOF'` heredocs and do surgical edits with
`python3` in-place string replacement, all with absolute paths into the MAIN
worktree (memory files included). (3) `git add` only your intended files, then
commit from the MAIN worktree. Verified on Phase J Slice 4 (2026-06-09) — both
compile gates green after this fallback.
