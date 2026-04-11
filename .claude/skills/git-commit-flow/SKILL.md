---
name: git-commit-flow
description: Universal git commit and branching discipline for coding agents. Covers branch-first workflow (never commit to main), Conventional Commits format, atomic commit splitting, partial-file staging, merge/rebase/cherry-pick/squash decisions, build verification between commits, and never/always rules. Load this at the start of any coding session that will end in git commits, or any time the user asks about git operations, commit messages, branches, or integration strategies.
---

# Git commit and branching flow

Universal discipline for any coding agent that writes code the user will want to commit. This skill does NOT assume a specific language, framework, or project — it codifies the rules that apply everywhere: branch before committing, split work atomically, use Conventional Commits, verify builds, and never force-push shared branches.

If the project you're working on has a multi-agent feature pipeline (like Foldio's `kmp-feature-pipeline`), load its git-flow.md **in addition to** this skill for pipeline-specific rules. This skill stays trunk-and-branch agnostic.

## When to load this skill

| Trigger | Load? |
|---|---|
| User asks to "commit this" / "clean up git history" / "push this" | ✅ |
| User asks about branches, merges, rebases, cherry-picks, squashes | ✅ |
| User asks to "split these changes into commits" | ✅ |
| Starting a coding session that will likely end in commits | ✅ (front-load the branch-first rule) |
| User pastes a crash and asks why it happens | ❌ (debugging, not git) |
| User asks to write code without mentioning commits | ❌ (wait for the commit intent to surface) |

## The 5 rules nothing else supersedes

1. **Never commit directly to `main` / `master` / the project's trunk branch.** Create a feature branch before the first code change. If you already started on main by accident, use the 3-command recovery in `workflow.md` § 3 BEFORE adding any more commits.
2. **Never force-push to a shared branch.** Force-push is only safe on local branches that no other human or automation has pulled. `main`, `master`, `develop`, `release/*`, and anything already on a remote is off-limits.
3. **Every commit should compile and pass tests in isolation.** This is non-negotiable for `git bisect` to work. Between commits in a multi-commit sequence, run the build.
4. **Never `git add .` or `git add -A` at the end of a session.** Always stage files by explicit path. The risk of accidentally committing secrets, screenshots, `.env` files, or agent scratch files is real and the blast radius is large.
5. **Never ask an agent to write a commit message without showing it the diff first.** Commit messages should describe what the diff actually does, not what you intended.

## Routing

Load the file relevant to the task at hand. You do NOT need to load everything — each file is focused:

| What you need | File |
|---|---|
| How to write a commit message: type, scope, subject, body, HEREDOC pattern, examples | `conventional-commits.md` |
| How to branch, split atomic commits, stage partial hunks, integrate via merge/rebase/cherry-pick/squash, resolve conflicts, handle recovery | `workflow.md` |

If this is your first time loading this skill in a session, read both files. If you're returning mid-session (e.g., just need to remember the HEREDOC pattern), load only `conventional-commits.md`.

## Quick reference (memorize these)

### Commit message format

```
<type>(<scope>): <subject line under 70 chars, imperative mood, no period>

Optional body explaining WHY the change is being made, what problem
it solves, what alternatives were considered. Wrapped at ~72 chars.
Uses bullet points for multi-change commits:

- Specific change one, with file reference if helpful.
- Specific change two.

Never use shell string escapes — always use HEREDOC with `<<'EOF'`
(quoted delimiter) to preserve backticks, quotes, and newlines
verbatim.
```

**Types in use** (Conventional Commits 1.0.0): `feat`, `fix`, `refactor`, `test`, `docs`, `chore`, `perf`, `style`, `ci`, `build`, `revert`.

**Scope**: match the repo's existing convention. Run `git log --oneline -20` on any new repo and check — if existing commits are unscoped (`feat: add auth`), stay unscoped. If they're scoped (`feat(auth): add login`), stay scoped. Never mix.

### Branch naming

```bash
git checkout main              # or master — whatever the repo uses
git pull origin main
git checkout -b feature/<descriptive-kebab-case>
```

Name patterns to match (check `git branch -r` on any new repo first):
- `feature/<name>` — most common
- `fix/<name>` — for bugfixes
- `chore/<name>` — for tooling, deps, CI
- `<initials>/<name>` — some teams personalize (rarer)

### HEREDOC commit message (most important syntax rule)

```bash
git commit -m "$(cat <<'EOF'
feat(auth): add register endpoint integration

- Wire AuthRepositoryImpl.register to POST /auth/register
- Map 409 response to DataError.Remote.CONFLICT
- Persist the returned token pair before returning Success

EOF
)"
```

The `<<'EOF'` (with `EOF` in quotes) disables variable expansion and backtick execution, so characters like `$`, `` ` ``, `"`, `\` appear in the commit message verbatim. Never use `-m "subject"` with `\n` inside — the shell mangles it.

### The 3-command "I forgot to branch" recovery

```bash
git branch feature/<your-unit-of-work>        # label the HEAD with the branch name
git checkout feature/<your-unit-of-work>       # switch onto the new branch
git branch -f main origin/main                 # move main back to origin/main
```

Only safe if **nothing has been pushed**. If you pushed `main` already, options get much worse — stop and ask the user.

### The build-between-commits loop

```bash
# For each commit in a multi-commit sequence:
git add <explicit paths>                      # NEVER . or -A
git commit -m "$(cat <<'EOF'
...
EOF
)"
./<build command>                              # e.g. npm test, cargo build, ./gradlew assembleDebug
```

If the build fails after a commit, the commit is suspect — either the hunks were wrong or dependency order is wrong. Don't keep piling commits on top of a broken one.

## What NOT to do (common agent mistakes)

| Mistake | Why it's wrong |
|---|---|
| `git add .` to stage "everything that changed" | Risks committing secrets, screenshots, scratch files. Stage by explicit path. |
| `git commit -am "wip"` | WIP commits on a feature branch are fine, but not for a finished unit of work. Split into atomic commits before opening a PR. |
| `git commit -m "fix stuff"` | Unhelpful for `git log`, `git blame`, reviewers, or future debugging. Use a real subject + body. |
| `git push --force` on `main` | Rewrites shared history. Other contributors lose work. Never do this without explicit user instruction. |
| `git rebase -i` on pushed commits | Same problem. Only rebase local, unpublished commits. |
| `git merge -X theirs` / `-X ours` to resolve conflicts | Silently discards one side's work. Always resolve conflicts by hand. |
| Amending a commit that has been pushed | Changes the commit SHA. Anyone who pulled the old version now has divergent history. |
| Stashing without a message | `git stash` with no message produces entries labeled "WIP on branch" — impossible to tell apart later. Always `git stash push -m "..."`. |
| Starting to code before creating a branch | You'll end up with commits on `main` that require the recovery procedure. Branch first. |
| Using `git reset --hard` as a way to "fix" something without understanding it | Destructive. When in doubt, `git stash` + investigate. Never `reset --hard` over uncommitted work. |

## When to ask the user before acting

Git operations fall into two categories: safe-by-default (just do them) and risky-enough-to-pause-and-confirm. The list below is the confirm bucket:

- **Pushing anything** to a remote. The default is "don't push; let the user push."
- **Any destructive operation**: `git reset --hard`, `git push --force`, `git branch -D` on a branch with unmerged work, `git clean -fd`.
- **Skipping hooks**: `--no-verify`, `--no-gpg-sign`. If a hook fails, investigate the failure; don't bypass it.
- **Force-rewriting history**: `git rebase -i`, `git commit --amend` on anything that's been pushed.
- **Committing files that look like secrets** (`.env`, `credentials.json`, `*.key`, `*.pem`, `local.properties`, `google-services.json`). Even if they were staged by git's default behavior, pause and ask.

Safe-by-default (just do them without asking):
- `git status`, `git log`, `git diff` — always read-only
- `git checkout -b feature/<name>` — creates a new branch
- `git add <explicit-path>` — explicit staging
- `git commit -m "..."` — local commit on a feature branch
- Running the build/test suite
- `git stash push -m "..."` — safely parks work

## Learned lessons captured

Real incidents that shaped these rules:

- **"Started on main by accident" (Foldio Wave 1, 2026-04-10)**: 13 commits landed on `main` before the agent noticed. Non-destructive recovery via `git branch feature/... && git checkout ... && git branch -f main origin/main` worked because nothing was pushed. If the commits had been pushed, recovery would have required force-push-and-apologize. The branch-first rule is now hard rule #1 in this skill and in `kmp-feature-pipeline/SKILL.md`.
- **"Four agents wrote `FoldioColors.kt` simultaneously" (Foldio Wave 1, 2026-04-10)**: parallel agents with no shared context collided on the same file. This is NOT a git problem — it's an agent-coordination problem — but the fallout showed up as messy commits that had to be cleaned up post-hoc. Lesson: parallel agents should either work on non-overlapping files (scope discipline) OR share context (TeamCreate in the Foldio pipeline). Either way, the commit splitter pays for coordination mistakes.
- **"Stale reads lead to false-positive fix requests" (Foldio Wave 1, 2026-04-10)**: a reviewer agent flagged `LOGIN-ERR-2` based on an older file snapshot. The fix was already in the code. Lesson captured: always re-read the current file before acting on a finding from another agent. This applies to git flow too — before amending or reverting, read the current state.

## Related skills

- `kmp-feature-pipeline` — if you're running the Foldio multi-agent pipeline, load its `git-flow.md` for pipeline-specific rules (agent worktrees, TeamCreate integration, phase-scoped cleanup).
- `cross-reference-audit` — when specs/docs/code drift out of sync, before starting a new unit of work.
