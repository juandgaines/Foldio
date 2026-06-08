# Git flow for the KMP feature pipeline

**See also: the standalone `git-commit-flow` skill** for universal git rules that apply to any coding session regardless of project. This file layers the Foldio-specific pipeline concerns (agent worktrees, `TeamCreate` integration, phase-scoped cleanup, the Wave 1 incident retros) on top of that universal baseline. If you haven't loaded `git-commit-flow` yet, do that first — it has the canonical rules for branching, Conventional Commits, atomic splitting, merge strategies, and the never/always list. This file does not repeat them.

Complements `team-protocol.md` (inter-agent comms) and `scope-boundaries.md` (file ownership) by answering one question: **how does agent-produced code get onto `main` safely, specifically when the agents involved are the Foldio pipeline team?**

This file is required reading before the first commit of any unit of work, and at the end of every pipeline phase when worktree cleanup is due.

## 0. Branch before starting — never work on main

**Hard rule: before a single line of code is written, the team lead creates a feature branch and checks it out.** `main` is a protected trunk that only receives merges via reviewed PRs. Agents, reviewers, and the team lead never commit directly to `main`.

```bash
# Before Phase 1 (PLAN) begins, from a clean main:
git checkout main
git pull origin main
git checkout -b feature/<unit-of-work-name>
```

### Branch naming

Match whatever convention the repo already uses. In Foldio, existing branches are `feature/claude-agents`, `feature/claude-skills`, `feature/projec-setup`, `feature/project-memory` — so new branches follow `feature/<descriptive-kebab-case>`. Examples:

- `feature/wave-1-auth` — a whole wave of work
- `feature/upload-resume` — a specific feature
- `feature/fix-token-refresh-race` — a targeted bugfix that still deserves its own branch

Avoid: branch names with dates (`feature/2026-04-10-auth` goes stale), `dev/*` or `wip/*` prefixes (PR reviewers can't tell what the change does), or bare names like `auth` or `fix` (collide across sessions).

### Why this matters

If you forget and start committing to `main` directly, you end up with a local `main` that has diverged from `origin/main` and can only be recovered by cherry-picking, resetting, or force-pushing — all of which either risk losing work or violate the "never force-push main" rule. Branching first makes every subsequent decision cheap:

- **PR review** is the integration point. No commit hits `main` without human approval.
- **Aborting a feature** is a one-command operation: `git checkout main && git branch -D feature/<name>`. If you were working directly on `main`, aborting means `git reset --hard origin/main` which is scarier and easier to mis-apply.
- **Multiple units of work in flight** are trivially isolated — one branch per feature, switch between them with `git checkout`, no cross-contamination.
- **Bisect + blame** on `main` stay meaningful because `main`'s history is a sequence of reviewed merges, not a grab-bag of mid-development commits.

### Recovery if you DID start on main by mistake

This exact mistake was made on 2026-04-10 during the Wave-1 auth commit sequence (thirteen commits landed on `main` before the team lead noticed). The fix is non-destructive and takes three commands — provided nothing has been pushed yet:

```bash
# You are on main, N commits ahead of origin/main, nothing pushed.
git branch feature/<your-unit-of-work>        # label the HEAD with the branch name
git checkout feature/<your-unit-of-work>       # switch onto the new branch
git branch -f main origin/main                 # move main back to origin/main
```

After those three commands, `main` is pristine (matches `origin/main`), all N commits live on `feature/<...>`, and no work is lost. **Do this immediately if you notice the mistake — if you've already pushed `main` the options get much worse.**

## 1. Direct-to-main vs worktree isolation

**Default: direct-to-main.** Agents spawned into a team via `TeamCreate` + `Agent({team_name})` write directly into the shared working tree. Scope boundaries (enforced via `scope-boundaries.md`) and shared team context are the primary collision-prevention mechanism. Worktrees add moving parts — stale branches, orphaned dirs, merge ceremony — without adding isolation that a well-scoped team doesn't already provide.

**Escalate to `isolation: "worktree"` only when one of these is true:**

1. **Untrusted mass refactor.** An agent is renaming a package, restructuring a module, or running a codemod across 10+ files. A worktree lets you `git diff main...worktree-agent-xxx` before merging, and discard the whole thing via `git branch -D` if it's wrong.
2. **Experimental parallel exploration.** Two agents are asked to try different approaches to the same problem. Worktrees let both run without stomping each other, and you pick the winner.
3. **Known-high-collision agent pair.** Some pairs of agents have a history of touching the same files even when scope boundaries say they shouldn't — usually because the work crosses a genuinely grey boundary. For those pairs specifically, worktree isolation is defensible as a backstop even with `TeamCreate`. Log the incident in `.claude/agent-memory/team-lead/` so the scope boundary can be tightened next session.

**Everything else runs direct-to-main**: Phase 5 test teams, Phase 6 reviewers, Phase 7 acceptance agents. Reviewers and acceptance are read-mostly anyway.

## 2. Merge / rebase / cherry-pick / squash — decision tree for worktree agents

When an agent finishes on `worktree-agent-xxx`, the team lead picks one of the following based on the state of the branch. **Never guess** — inspect the agent's output first (`git log worktree-agent-xxx --not origin/main` + `git diff origin/main worktree-agent-xxx`).

### Agent made clean atomic commits that are acceptable as-is

```bash
git checkout main
git merge --ff-only worktree-agent-xxx
```

If `main` has moved and fast-forward is impossible: rebase the worktree onto main first, then ff-merge.

```bash
git -C .claude/worktrees/agent-xxx checkout worktree-agent-xxx
git -C .claude/worktrees/agent-xxx rebase main
git checkout main
git merge --ff-only worktree-agent-xxx
```

**Never** use a plain `git merge` that creates a merge commit. This project is trunk-based and `main` stays linear until the GitHub PR merge.

### Agent made WIP / noisy commits that should appear as one change

This is the common case for Phase 5 test teams, where agents iterate a lot before tests pass.

```bash
git checkout main
git merge --squash worktree-agent-xxx
# All the agent's changes are staged. Review them, then:
git commit -m "$(cat <<'EOF'
test(feature): add unit tests for Thing

Squashed N commits from worktree-agent-xxx.
EOF
)"
```

The commit message should follow Conventional Commits with scopes.

### Agent's work is partially good

**File-level extraction** (cleanest when the good parts and bad parts are in different files):

```bash
git checkout main
git checkout worktree-agent-xxx -- path/to/good/file.kt path/to/other/good/file.kt
# Review, then commit normally.
```

**Commit-level extraction** (when the good parts and bad parts are interleaved by file):

```bash
git checkout main
git cherry-pick <sha1> <sha3>   # pick only the good commits
# Review + test, then continue normally.
```

After extraction, **delete the branch** so the bad commits don't come back.

### Agent's work is wrong — discard entirely

```bash
git worktree remove --force .claude/worktrees/agent-xxx
git branch -D worktree-agent-xxx
git worktree prune
```

Then re-dispatch the agent with corrected scope. Don't try to "salvage" obviously wrong work; the cost of cleanup exceeds the cost of regenerating.

### When `git rebase -i` earns its keep

- **Useful**: squashing a known-good series of 3–5 intermediate commits into an atomic commit before merging to main. Cleans up exploratory work without losing the logical unit.
- **Dangerous**: when used on commits that have been shared with any other agent, pushed to a remote, or merged into another branch. Treat `rebase -i` as a rewrite-history operation. Only do it on branches nobody else has touched.

### When NOT to `-X theirs` or `-X ours`

Never use `git merge -X theirs worktree-agent-xxx` or `-X ours` to blind-resolve a conflict. These flags silently discard one side's changes based on the filename, not the semantic intent — you will lose real work and never notice until the code breaks in production.

If a merge conflicts, resolve it by hand. And if the same pair of agents conflicts repeatedly on the same file, that's not a merge problem — it's a `scope-boundaries.md` violation. Tighten the scope definition and log it.

## 3. Cleanup protocol — run at end of each phase

Stale worktree branches accumulate fast. Clean them up at the **end of each pipeline phase** (not end of wave) so they don't pile up across Phases 3/5/6.

### Script — runs from repo root

```bash
# 1. Verify every worktree-agent-* branch has no unmerged commits.
for br in $(git for-each-ref --format='%(refname:short)' 'refs/heads/worktree-agent-*'); do
  unmerged=$(git log --oneline "origin/main..$br" 2>/dev/null)
  if [ -n "$unmerged" ]; then
    echo "WARNING: $br has unmerged commits:"
    echo "$unmerged"
    echo "Investigate before deleting — this branch has real work."
  fi
done

# 2. For each branch that's at main (verified safe above), delete it.
#    DO THIS MANUALLY per-branch after you've verified — never auto-delete.
# git branch -D worktree-agent-<specific-id>

# 3. For each worktree dir at .claude/worktrees/agent-<id>/, remove it.
#    Again, per-branch, after verification.
# git worktree remove --force .claude/worktrees/agent-<specific-id>

# 4. Prune stale admin state.
git worktree prune

# 5. Verify clean.
git worktree list       # Should show only main
git branch | grep worktree-agent || echo "All worktree-agent branches cleaned."
ls .claude/worktrees/ 2>/dev/null   # Should be empty or not exist
```

**Never auto-delete a branch that has unmerged commits.** If the verification loop flags a branch, stop and ask the user. Unmerged work is either valuable (integrate it) or was abandoned mid-run (investigate why). Either way, a human decides.

## 4. `.gitignore` policy for `.claude/`

The `.claude/` directory has a mix of transient and permanent artifacts. Get this wrong and you either (a) commit stale worktree dirs that pollute the repo, or (b) accidentally ignore the agent-memory that captures cross-session learnings.

**Ignored** (transient, machine-local, or regenerable):

```gitignore
.claude/worktrees/
.claude/settings.local.json
```

**Tracked** (shared tooling, cross-session knowledge, role definitions — all intentional per CLAUDE.md):

- `.claude/skills/` — reusable skill patterns
- `.claude/agents/` — agent role definitions (team-lead, spec-analyzer, etc.)
- `.claude/agent-memory/` — cross-session learnings produced by agents running the pipeline
- `.claude/.mcp.json` — MCP server config (Figma, etc.)

If a future harness version adds new directories under `.claude/`, decide tracked vs ignored on two questions: **(a)** is it regenerable from code or spec? **(b)** is it machine-specific? If yes to either, ignore it. If it's a durable shared artifact, track it.

## 5. Never / always rules

**Never:**

- Force-push to `main` or `origin/main`.
- Rebase commits that are on `origin/main` (they've been shared).
- Commit `.claude/worktrees/agent-*/` contents — the `.gitignore` is a safety net, but don't rely on it.
- Skip hooks (`--no-verify`, `--no-gpg-sign`) unless the user explicitly requests it. If a hook fails, fix the underlying issue.
- Auto-delete a worktree branch that has unmerged commits.
- Amend commits that have been pushed to any remote.
- Use `git add .` or `git add -A` at the end of an agent session. The risk of committing secrets, screenshots, or stray agent scratch files is real. Always add by explicit path.
- Use `-X theirs` / `-X ours` to resolve merge conflicts blindly.
- Commit without running at least `./gradlew :androidApp:assembleDebug` after a code change (or the test suite when tests land).

**Always:**

- Run full build (`./gradlew :androidApp:assembleDebug :composeApp:compileKotlinIosSimulatorArm64`) and the relevant test scope before the **first** commit of a multi-commit sequence. If the working tree is broken before you start, every intermediate commit is broken too.
- Use Conventional Commits with scopes: `<type>(<scope>): <subject>`. This project uses scopes. Types in use: `feat`, `fix`, `refactor`, `test`, `docs`, `chore`. Example scopes: `auth`, `core`, `deps`, `skills`.
- Run `./gradlew :androidApp:assembleDebug` after **every** commit in a multi-commit sequence — catches entanglement bugs early instead of at the end.
- Verify `git status` is clean after the **last** commit of a sequence. If it's not, you forgot to stage something.
- Verify `git log --oneline origin/main..HEAD` matches your intended sequence before any push. The count should equal the number of commits you planned.
- Topologically order commits so each one compiles in isolation. This is a prerequisite for `git bisect` to work.
- Attribute co-authorship only when the user explicitly asks. Recent Foldio history has no trailers — default to no trailer.
- Cleanup worktrees at the end of each phase (§ 3 above).

## 6. Stacked PRs — splitting large steps for human review

**Hard rule (Rule 15): target ≤400 lines of production code per PR, 500 hard max.** Human reviewers
(staff peers) review every PR. A 400-line PR is reviewable in one sitting; an 800-line PR gets
rubber-stamped. When a unit of work projects >400 lines, it is split into stacked PRs **at Phase 2.5
(SLICE), before a single line of code is written** — never by carving a finished diff after Phase 3 (that
split never happens, so monoliths ship). `scripts/pr-size-check.sh` enforces it per slice at Phase 4:
**≤400 PASS, 401–500 WARN (allowed), >500 BLOCKED.** See ADR-027.

### When to stack

Check the step's estimated size in the plan (S/M/L column in README):

| Size | Estimated lines | PRs |
|------|----------------|-----|
| S | ~200-350 | 1 |
| M | ~400-500 | 1-2 |
| L | ~600-800 | 2-3 |

If a step has 6+ deliverables or spans 3+ layers (domain + data + Room + UI), it almost certainly needs stacking. Count deliverables × ~80 lines each as a quick estimate.

### How to split

Split by **layer or concern**, not by file count. Each stacked PR should be a self-contained, compilable slice:

| Split strategy | When to use | Example for step 2.1 (File domain, ~600L) |
|---|---|---|
| **By layer** | Step crosses domain → data → persistence | PR1: domain models + interfaces (~200L), PR2: API service + DTOs (~200L), PR3: Room entities + DAO + repo impl (~200L) |
| **By read/write** | Step has both read and write paths | PR1: read-only domain + API + Room (~350L), PR2: write operations + error handling (~250L) |
| **By concern** | Step has independent subsystems | PR1: file items system (~300L), PR2: storage usage system (~150L) |

**Rule: each stacked PR must compile and pass tests on its own.** A PR that adds interfaces without implementations is fine (the impl comes in the next PR). A PR that references classes from a not-yet-merged PR is not fine — that's an uncompilable intermediate state.

### Branch naming

Use descriptive kebab-case that makes the stacking order obvious:

```
# Single-PR step (≤400 lines) — one branch
feature/wave-2-browser-ui

# Stacked step (>400 lines) — ordered branches
feature/wave-2-file-domain          ← PR1: models + interfaces + use cases
feature/wave-2-file-api             ← PR2: API service + DTOs (stacks on file-domain)
feature/wave-2-file-persistence     ← PR3: Room + repo impl (stacks on file-api)
```

Names should describe content, not numbers. A reviewer reading `feature/wave-2-file-api` knows immediately what the PR contains. Avoid `part-1`, `part-2` — they tell the reviewer nothing about what's inside.

### PR creation flow

```bash
# PR1: base layer
git checkout main && git pull origin main
git checkout -b feature/wave-2-file-domain
# ... write code, commit atomically ...
git push -u origin feature/wave-2-file-domain
gh pr create --base main --title "feat(filemanagement): add domain models and repository interface" --body "..."

# PR2: stacks on PR1
git checkout feature/wave-2-file-domain
git checkout -b feature/wave-2-file-api
# ... write code ...
git push -u origin feature/wave-2-file-api
gh pr create --base feature/wave-2-file-domain --title "feat(filemanagement): add items API service and DTOs" --body "..."

# PR3: stacks on PR2
git checkout feature/wave-2-file-api
git checkout -b feature/wave-2-file-persistence
# ... write code ...
git push -u origin feature/wave-2-file-persistence
gh pr create --base feature/wave-2-file-api --title "feat(filemanagement): add Room entities, DAO, and repository impl" --body "..."
```

Each PR's `--base` targets the previous branch, not main. GitHub shows only the diff between that branch and its base — so reviewers see ~400 lines, not the accumulated total.

### Human review flow

1. **Reviewers start from the bottom** — review PR1 first (it has no dependencies above it)
2. **Collect all feedback on PR1** before merging. Fix review findings on the `feature/wave-2-file-domain` branch and push.
3. **After PR1 feedback is addressed and approved** → merge PR1 into main.
4. **GitHub auto-retargets PR2** to main (since its base branch was just merged). The diff now shows only PR2's changes.
5. **Review PR2** → fix → merge → PR3 retargets → repeat.

### Handling review feedback on a base PR

When a reviewer requests changes to PR1 and PR2/PR3 already exist:

```bash
# Fix the issue on the base branch
git checkout feature/wave-2-file-domain
# ... make fixes, commit ...
git push origin feature/wave-2-file-domain

# Rebase child branches onto the updated base
git checkout feature/wave-2-file-api
git rebase feature/wave-2-file-domain
git push --force-with-lease origin feature/wave-2-file-api    # safe — only you work on this branch

git checkout feature/wave-2-file-persistence
git rebase feature/wave-2-file-api
git push --force-with-lease origin feature/wave-2-file-persistence
```

Use `--force-with-lease` (not `--force`) to prevent overwriting someone else's push.

### Integration with the pipeline — the stack is built BEFORE the code, not carved after it

The split is a **Phase 2.5 (SLICE) decision**, not a Phase 3 cleanup. By the time agents write code, the
stacked branches already exist and each slice's team commits only onto its own branch. **No 10K-line diff
is ever assembled in one tree, so there is nothing to carve.** The phases map like this:

- **Phase 2.5 (SLICE):** author `docs/slice-manifests/<unit>.md` (template: `docs/templates/slice-manifest.md`)
  — N slices, each ≤400 production LOC (500 hard max), each with a branch name, a base, a scope, and the
  ACs it covers, in dependency order. Then pre-create the branches (recipe below).
- **Phase 3 (CODE):** for each slice **in dependency order**, `git checkout` its branch and dispatch the
  slice's dev team via `TeamCreate` **direct into the working tree**. Their commits land on that slice's
  branch. Move to the next slice only once the current one builds + size-passes.
- **Phase 4 (BUILD + SIZE GATE):** per slice, `git checkout <slice-branch> && ./gradlew :composeApp:assembleDebug`,
  then `scripts/pr-size-check.sh <base>...<slice-branch>`. The script is three-tier — **≤400 PASS, 401–500
  WARN (allowed), >500 BLOCKED (exit 1)**. On BLOCKED, re-slice before opening the PR. Then
  `gh pr create --base <parent-slice>`.
- **Phase 5 (TEST):** tests for a slice land on that slice's branch (same direct-to-tree dispatch).
- **Phase 6 (REVIEW):** agent review can run on the topmost branch (full picture); human peer review runs
  per-PR (~400 lines each — the whole point).
- **Phase 7 (ACCEPTANCE):** runs once the stack's behavior is complete, then merge bottom-up (cascade below).

#### Pre-creating the stacked branches (and why NOT to use `isolation:worktree` here)

`isolation:worktree` agents branch from `main`, not from a parent branch (see §1, and the
`feedback_worktree_from_main` + `feedback_agent_worktree_isolation_not_reliable` memories) — so an
auto-worktree **cannot** produce a branch stacked on the previous slice, and in practice the isolation
often doesn't even fire. The reliable mechanism is the §1 **direct-to-tree default**: pre-create each
slice branch from its base, then check it out and dispatch the team onto the shared working tree.

```bash
# After the manifest is approved — create all slice branches as empty refs, in dep order:
git checkout main && git pull origin main
git branch feature/<unit>-s1-<name> main
git branch feature/<unit>-s2-<name> feature/<unit>-s1-<name>
git branch feature/<unit>-s3-<name> feature/<unit>-s2-<name>
#   ... each slice branched from the one it depends on ...

# Then, slice by slice in dep order:
git checkout feature/<unit>-s1-<name>
#   TeamCreate + dispatch the slice's dev team (direct-to-tree) → commits land here
./gradlew :composeApp:assembleDebug
./scripts/pr-size-check.sh main...feature/<unit>-s1-<name>          # ≤400 PASS / ≤500 WARN / >500 BLOCK
git push -u origin feature/<unit>-s1-<name>
gh pr create --base main --title "feat(<scope>): <slice 1 title>" --body "..."

git checkout feature/<unit>-s2-<name>
#   dispatch slice-2's team → commits land here (it already sees slice-1's code as its base)
./gradlew :composeApp:assembleDebug
./scripts/pr-size-check.sh feature/<unit>-s1-<name>...feature/<unit>-s2-<name>
git push -u origin feature/<unit>-s2-<name>
gh pr create --base feature/<unit>-s1-<name> --title "feat(<scope>): <slice 2 title>" --body "..."
#   ... repeat for each slice ...
```

`isolation:worktree` remains the **escalation** case from §1 (untrusted mass refactor / parallel
exploration) — and only for a slice whose base is `main`. **Parallelism:** sibling slices that share the
same base *and* touch non-overlapping files may run concurrently; stacked slices are inherently
sequential. Default to sequential for reliability and call out any parallel dispatch explicitly.

### PR body template for stacked PRs

Include a stack overview in each PR body so reviewers see the full picture:

```markdown
## Stack

This is PR **2 of 3** for step 2.1 (File Management Domain & API):
1. ✅ #8 — Domain models and repository interface (merged)
2. 👉 **#9 — API service and DTOs** (this PR)
3. ⏳ #10 — Room entities, DAO, and repository impl (waiting)

## Summary
- ...

## Test plan
- ...
```

### What NOT to stack

- **Steps that are already ≤400 lines.** Stacking adds overhead (branch management, rebase churn). Don't over-split.
- **Tightly coupled code that can't compile independently.** If splitting would require stub files or fake imports just to compile, keep it in one PR and accept the larger size.
- **Test-only PRs.** Tests should live in the same PR as the code they test (or in the next PR in the stack if the test infrastructure doesn't exist yet).

## 7. Handling in-progress worktrees during a commit sequence (formerly § 6)

**Rule:** never start committing on `main` while an agent is still writing in a worktree. Finish the agent (shutdown via `SendMessage({type: "shutdown_request"})`) or abort it (`git worktree remove --force`) first. `git status` must be free of worktree-originated surprises before you begin splitting commits.

**Multiple worktrees merging in dependency order:** if Phase 3 spawned `shared-dev` into one worktree and `presentation-dev` into another, merge in topological order — domain/data changes before UI changes that depend on them. Same rule as atomic commit ordering: if commit N depends on commit N-1, you can't ship N first.

**Collision between two worktrees on the same file:** resolve by hand, commit by commit. If it happens more than once between the same pair of agents, file an entry in `.claude/agent-memory/team-lead/` and tighten `scope-boundaries.md` before the next session so it doesn't happen again.

## 8. Case study: the Wave 1 `FoldioColors.kt` collision (2026-04-10)

**What happened.** Phase 3 of the Wave 1 auth pixel-perfect pass was dispatched with 4 `Agent` tool calls in a single message — but no `TeamCreate` call first. The agents were siblings, not teammates. They couldn't see each other's writes, share a task list, or peer-DM each other.

**The collision.** `shared-dev` (additionally mis-scoped to UI work — see the scope-boundaries incident) started writing `FoldioColors.kt` with the new auth color tokens. Simultaneously, `presentation-dev` also started writing `FoldioColors.kt` with the same tokens, having no visibility into `shared-dev`'s writes. When the team lead (me) sent `SendMessage` redirects to correct `shared-dev`'s scope, the agents still couldn't see each other — they had to discover the collision by reading files from disk.

**The damage.** `shared-dev` had to manually revert the design-system files it had created, but `bash rm` was blocked, leaving stray files behind. Two full agent turns were wasted on collision resolution that a proper team would have prevented. Additional worktree cleanup was required because the stale dirs piled up.

**What should have happened.**

1. `TeamCreate({team_name: "wave1-auth-code-team", description: "...", agent_type: "team-lead"})` as the **first** tool call of Phase 3.
2. All 4 `Agent` calls in the same message, each with `team_name: "wave1-auth-code-team"`.
3. Scope correction via `SendMessage` would have been visible to the whole team through peer DM summaries and the shared task list.
4. If `shared-dev` had still touched `FoldioColors.kt` by mistake, `presentation-dev` would have seen the write in near-real-time and either coordinated or backed off — instead of discovering the collision on disk.
5. Zero file collisions, zero stray files, zero wasted turns.

**Where the lesson is encoded.**

- `team-protocol.md` § "The 3-step dispatch pattern" — mandates `TeamCreate` as Step 0 before any parallel agent spawn.
- `scope-boundaries.md` § "The design system clarification" — `core/designsystem/` is `presentation-dev`'s territory, not `shared-dev`'s.
- This file (§ 3) — cleanup protocol that would have caught the stale worktree dirs the incident produced as a side effect.
- The commit that codified the whole protocol: commit 13 of Wave 1 ("chore(skills): add kmp-feature-pipeline skill, git-flow doc, and capture agent-memory learnings"). Anyone reading `git blame` on this file will find the incident retro and the fix in the same commit.
