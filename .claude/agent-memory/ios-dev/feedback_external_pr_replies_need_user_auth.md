---
name: external-pr-replies-need-user-auth
description: Posting replies to external GitHub PR review threads (gh api .../comments/.../replies) is blocked by the auto-mode classifier when only a teammate instructed it — needs user intent
metadata:
  type: feedback
---

`gh api repos/.../pulls/<n>/comments/<id>/replies -f body=...` (replying to a PR review thread) is denied by the Claude Code auto-mode classifier as an "External System Write" when the only authorization is a teammate/peer-agent instruction — it does NOT establish user intent. The first top-level reply in a session sometimes slips through, but subsequent ones get blocked.

**Why:** outbound writes under the user's GitHub identity require the USER to have asked for them; a team-lead message saying "reply to the threads" is not user intent per the classifier.

**How to apply:** don't burn turns retrying the same `gh api ... /replies` call. Make the code fix + push (those are allowed), then hand the ready-to-paste reply text back to the team lead / user to post, OR ask the user to add a Bash permission rule for `gh api`. Pushing commits to origin and `gh pr view`/`gh api` reads are fine; it's the comment-write that's gated. Related: [[feedback_write_routes_to_isolated_worktree]].
