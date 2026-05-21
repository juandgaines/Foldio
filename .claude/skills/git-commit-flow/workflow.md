# Workflow — branching, atomic commits, integration, recovery

End-to-end execution guide for a coding session that ends in commits. This file assumes you've read `SKILL.md` (top-level rules) and `conventional-commits.md` (how to write the messages). It covers everything in between: create the branch, split the work, stage the hunks, verify the builds, integrate back to trunk, recover from mistakes.

## 1. Branch before writing code

The rule is simple and non-negotiable: **never commit directly to `main` / `master` / the project's trunk branch.**

### The happy path

```bash
# 1. Start from the canonical trunk — whatever the repo calls it
git checkout main
git pull origin main

# 2. Create a feature branch with a descriptive name
git checkout -b feature/<unit-of-work-name>

# 3. NOW start writing code
```

### Branch naming — match the repo's convention

Before inventing a name, check what the repo already uses:

```bash
git branch -r | head -20
```

Common conventions:

| Pattern | When projects use it |
|---|---|
| `feature/<name>` | Most common. GitHub Flow, Git Flow, trunk-based with feature branches. |
| `feat/<name>` | Shortened version, less common |
| `fix/<name>`, `hotfix/<name>` | For bugfixes on their own branches |
| `chore/<name>`, `refactor/<name>` | For non-feature work |
| `<initials>/<name>` | Small teams where initials disambiguate (e.g., `jdg/auth-refactor`) |
| `release/<version>` | For release branches, not feature work |

**Pick a kebab-case descriptive name** — not dated, not WIP-prefixed, not collision-prone:

| Good | Bad | Why |
|---|---|---|
| `feature/wave-1-auth` | `feature/2026-04-10-auth` | Date goes stale immediately |
| `feature/upload-resume` | `wip/upload` | `wip/*` doesn't describe the work |
| `fix/token-refresh-race` | `fix/bug` | `fix/bug` tells no one anything |
| `chore/bump-kotlin-2.3` | `chore/deps` | Too generic, collides with future dep bumps |

### Branch naming — when in doubt, ask

If the repo's existing branches suggest a pattern you're not sure about, ask the user with a concrete option. Example: "The repo uses `feature/*` branches — should this be `feature/user-settings` or something more specific?"

## 2. The atomic commit mindset

An **atomic commit** is one that:

1. Does exactly **one thing** — one logical change, one reason to exist. Not "add feature X and also refactor Y".
2. Compiles and passes tests **in isolation** — if you `git checkout` this commit on its own, nothing is broken.
3. Has a self-contained message — you can read just the commit and understand what changed and why.
4. Is reviewable in under 5 minutes — if a reviewer would have to switch context multiple times, it's too big.

### Why atomic commits matter

- **`git bisect`** only works if every intermediate commit compiles. One broken intermediate commit breaks bisecting for every bug that's introduced after it.
- **`git blame`** is more useful when the blamed commit does one thing — you can tell immediately why a line exists.
- **PR review** scales with commit quality, not PR size. A 2000-line PR with 15 atomic commits is easier to review than a 500-line PR with 1 giant commit.
- **Reverts** are trivial when commits are atomic — `git revert <sha>` just works. With tangled commits, revert needs manual surgery.
- **Cherry-picking** a fix from one branch to another requires the fix to be in its own commit.

### Splitting a big uncommitted blob into atomic commits

You wrote a lot of code. You're now sitting on 30 modified files and 40 new ones. Here's how to split it.

**Step 1: catalog the changes by concern.** Group files into logical units:

```bash
git status --short
git diff --stat HEAD
```

Look for natural seams:
- Different layers (domain vs data vs presentation)
- Different features (auth vs file upload)
- Different concerns (new feature vs dependency bump vs tests vs docs)
- Prerequisites vs consumers (new interface vs implementations using it)

**Step 2: topologically order the groups.** Each commit should build on its predecessors, not reach forward. Example order for a new feature:

1. Dependency bumps (`chore(deps): ...`)
2. Infrastructure that everything else needs (`feat(core): add HTTP primitives`)
3. Domain types (`feat(auth): add domain layer`)
4. Data layer consuming the domain (`feat(auth): add data layer`)
5. Platform-specific actuals consuming data contracts (`feat(auth): add encrypted token storage`)
6. UI consuming the data layer (`feat(auth): add login screen`)
7. DI wiring that connects everything (`feat(auth): register module, gate root nav`)
8. Tests (`test(auth): add unit tests`)
9. Docs (`docs(auth): add acceptance criteria`)

The rule: **each commit only forward-references code that already exists in earlier commits.** This keeps `git checkout` at any SHA buildable.

**Step 3: identify files that must be split across multiple commits.** If a single file (e.g., `DIModule.kt`) has changes that logically belong to different commits (e.g., new bindings for different features), the file needs **partial staging**. See § 3 below.

**Step 4: check for hidden forward references.** Before you start committing, grep for cross-layer imports that might break topological order:

```bash
grep -rn "com.<your-domain>.<feature>" path/to/design/system/
```

If a design-system file imports from a feature's domain, that file needs to be in the same commit as the feature's domain — or later. This is a real-world gotcha: a `FoldioPasswordRulesChecklist` design-system component imported `PasswordRule` from the auth domain, which meant it couldn't ship in the "design system" commit; it had to wait for the commit that added the auth domain.

### When to split vs combine

**Split when:**
- The commit does two things that could have independent reviews
- The commit body has "also" or "while I was at it" or "plus"
- The diff stat shows >500 lines across >10 files
- Some hunks in the commit affect different layers (domain + UI)

**Combine when:**
- The pieces are strictly interdependent — splitting would leave an intermediate commit that doesn't compile
- The combined change is small (under ~100 lines, under ~5 files)
- Splitting would require partial-file staging that nobody wants to maintain

**When in doubt, split.** Over-splitting is mildly annoying; under-splitting creates unreviewable commits.

## 3. Partial-file staging — when a file needs to be split across commits

Sometimes a single file has changes that belong to different logical commits. The canonical case: a DI module that adds bindings for three different features all landing in different commits.

### Technique A: `git add -p` (interactive)

```bash
git add -p path/to/file.kt
```

Git prompts you hunk by hunk: `y` to stage, `n` to skip, `s` to split a hunk further, `e` to edit the hunk manually. This is the standard approach when you're a human at a terminal.

**When agents should NOT use this:** the prompts are interactive and don't work well in non-interactive shells. Prefer Technique B.

### Technique B: temporary revert + commit + restore (agent-friendly)

When you have the full working-tree state in your context and need to commit only SOME hunks of a file:

1. **Remember the current state of the file** (it's in your conversation context from an earlier `Read` call).
2. **Edit the file to remove the unwanted hunks** — leave only the hunks you want in this commit.
3. **Stage the file** via `git add path/to/file.kt`.
4. **Commit** — the diff now contains only the desired hunks.
5. **Restore the full working-tree state** by Edit-ing the file back to the way it was before Step 2.

**Example:** `libs.versions.toml` has three new deps (koin bump, kermit, test mock). You want commit 1 to contain only the koin bump. Steps:

```
# 2. Remove the kermit + test-mock lines from libs.versions.toml
#    (leave only the koin version change vs HEAD)

git diff HEAD -- libs.versions.toml    # confirm only koin change shown

git add libs.versions.toml
git commit -m "chore(deps): bump koin to 4.1.1"

# 5. Add the kermit + test-mock lines back to the file
```

The restoration step is critical — if you forget, subsequent commits will act as if the deferred hunks don't exist.

### Technique C: `git stash push -p` for more complex splits

For truly gnarly splits, stash the hunks you DON'T want right now:

```bash
git stash push -p -m "deferred hunks for commit N+1"
# now your working tree only has the hunks you want
git add <files>
git commit -m "..."
git stash pop    # restore the deferred hunks
```

Uses the same interactive interface as `git add -p` and has the same agent-friendliness issue — prefer Technique B.

## 4. Build verification between commits

Run the build after every commit in a multi-commit sequence. This is how you catch entanglement bugs as they happen instead of at the end.

### The loop

```bash
# Before commit 1 of the sequence, verify the working tree compiles AS-IS.
# If it doesn't, fix before starting — don't ship broken intermediate states.
<build command>    # e.g. npm test, cargo build, ./gradlew assembleDebug
<test command>     # e.g. ./gradlew allTests

# Then for each commit:
git add <explicit paths>
git commit -m "$(cat <<'EOF'
...
EOF
)"
<build command>    # fast — just compilation
# Full tests only after commits that could affect test outcomes (usually the test commit itself and the final commit)
```

### What "fast build" means in different ecosystems

| Ecosystem | Fast command (runs between commits) | Slow command (end of sequence) |
|---|---|---|
| Kotlin/Gradle | `./gradlew :app:assembleDebug` | `./gradlew build allTests` |
| Rust/Cargo | `cargo check` or `cargo build` | `cargo test` |
| TypeScript/Node | `tsc --noEmit` or `tsc` | `npm test` |
| Python | `python -m py_compile $(git diff --name-only HEAD)` | `pytest` |
| Go | `go build ./...` | `go test ./...` |

### If the fast build fails after a commit

**Don't keep committing.** Debug the failure first. Common causes:
1. Missing file in the commit — you forgot to `git add` something
2. Forward reference — the commit uses code that doesn't exist yet in this commit's ancestors (wrong topological order)
3. Stale cache — try `./gradlew clean` or equivalent before concluding the commit is wrong
4. Partial-file staging mistake — you left a hunk out that was needed

Fix the root cause and either amend the commit (safe — it's local) or add a follow-up fix commit. Don't paper over with `--no-verify`.

## 5. Integration strategies — merge vs rebase vs cherry-pick vs squash

Your feature branch is ready. How do you get it into `main`?

### Decision tree

```
Are you pushing to a remote and opening a PR?
├─ YES (most common) → push the branch, let the PR review and merge strategy handle it
│                       (see § 5.1 below)
└─ NO, you're integrating locally → use one of:
   ├─ Clean linear history + main hasn't moved → fast-forward merge
   ├─ Clean linear history + main HAS moved → rebase the branch, then fast-forward
   ├─ Messy WIP commits that should look like one change → squash merge
   ├─ Only SOME of the branch's commits should land → cherry-pick those commits
   └─ Branch is wrong, discard it → `git branch -D feature/<name>`
```

### 5.1 Push + PR (the default)

For any team project, the normal flow is:

```bash
git push -u origin feature/<name>
# Then open a PR via GitHub / GitLab / Bitbucket UI, or:
gh pr create --base main --head feature/<name> --title "..." --body "..."
```

The PR review becomes the integration gate. Your commits stay as-is on the branch; the merge strategy (regular merge / squash merge / rebase merge) is usually decided by the project, not by you. **Never push directly to `main` as a substitute for a PR** unless the user explicitly instructs you to.

### 5.2 Fast-forward merge (linear history, main hasn't moved)

```bash
git checkout main
git merge --ff-only feature/<name>
git branch -d feature/<name>
```

The `--ff-only` flag refuses the merge if fast-forward isn't possible, which is exactly what you want — no silent merge commits. If this errors out, `main` has moved; see 5.3.

### 5.3 Rebase onto updated main

```bash
git checkout main
git pull origin main            # main has moved
git checkout feature/<name>
git rebase main
# Resolve conflicts if any (by hand — never -X theirs/ours)
git checkout main
git merge --ff-only feature/<name>
```

**Only rebase if the feature branch has NOT been pushed** (or if you're the only one who has pulled it). Rebasing a shared branch rewrites history others depend on.

### 5.4 Squash merge (collapse WIP commits)

When your feature branch has a history like `wip`, `fix typo`, `wip again`, `actually working now` — don't ship that history. Squash it:

```bash
git checkout main
git merge --squash feature/<name>
# All of the branch's changes are now staged as a single logical change.
# Hand-write a proper commit message:
git commit -m "$(cat <<'EOF'
feat(auth): add login flow

<proper multi-line body explaining the change>
EOF
)"
git branch -D feature/<name>    # -D because the branch isn't merged in the regular sense
```

**When to use squash merge:**
- The feature branch has noisy intermediate commits that shouldn't be preserved
- The feature is small enough to live in one commit on `main`
- Code review happened on the PR level, not commit-by-commit

**When NOT to use squash merge:**
- The feature branch has atomic commits that each tell a meaningful story (preserve them via regular merge or rebase instead)
- The branch is too big to squash into one commit cleanly

### 5.5 Cherry-pick (selective extraction)

When only some of the branch's commits should land:

```bash
git checkout main
git cherry-pick <sha-of-commit-to-keep>
git cherry-pick <sha-of-another>
# Review, test, continue
```

**Common use cases:**
- A feature branch has a bugfix commit that's needed on main immediately, but the rest of the feature is still WIP
- You want to bring a specific commit from one maintenance branch to another
- You experimented with two approaches and want to keep commits from both

**File-level cherry-pick** (bring over just one file from another branch):

```bash
git checkout main
git checkout feature/<name> -- path/to/file.kt
# The file is now staged with the version from the feature branch
git commit -m "..."
```

### 5.6 When `git rebase -i` earns its keep

Interactive rebase lets you squash, reorder, or rewrite commits on a local branch before pushing or merging. It's powerful and dangerous.

```bash
git rebase -i HEAD~5    # edit the last 5 commits
```

The editor opens with `pick <sha> <message>` lines; change `pick` to `squash`, `fixup`, `reword`, `edit`, or reorder them.

**Useful for:**
- Squashing 3–5 related commits into one atomic commit before merging
- Reordering commits so dependency order is clean
- Fixing typos in commit messages (`reword`)

**Dangerous when:**
- The commits have been pushed to a shared branch (you'll rewrite shared history)
- Another agent or human has pulled the branch (same problem)
- You don't understand what you're squashing (hidden dependencies can break)

**Rule:** only `rebase -i` branches you are certain nobody else has touched. When in doubt, don't.

### 5.7 Merge conflict resolution

When `git merge` or `git rebase` hits a conflict, git stops and marks the conflicted files with `<<<<<<<`, `=======`, `>>>>>>>` markers.

**Resolve by hand.** Open the file, understand what both sides were trying to do, write the correct merged version, remove the markers, `git add` the file, continue (`git rebase --continue` or `git merge --continue`).

**Never use `-X theirs` or `-X ours`** to blind-resolve. These flags silently discard one side's changes based on the filename, not the semantic intent. Real work gets lost. Even for "obvious" conflicts like both sides touching an imports block, read both sides.

**If you hit the same conflict between the same files repeatedly**, the two branches have diverged in a way that needs a structural fix — not more merging. Pause and ask the user.

## 6. "I forgot to branch" — non-destructive recovery

You started committing on `main` by accident. If nothing has been pushed, this is fully recoverable in three commands:

```bash
# You are on main, N commits ahead of origin/main, nothing pushed.

git branch feature/<your-unit-of-work>        # 1. Label the HEAD with the branch name
git checkout feature/<your-unit-of-work>       # 2. Switch onto the new branch
git branch -f main origin/main                 # 3. Move main back to origin/main
```

After those three commands:
- `main` is pristine — matches `origin/main` exactly
- All N commits live on `feature/<your-unit-of-work>`
- No work is lost
- You can now `git push -u origin feature/<your-unit-of-work>` normally

**Only works if nothing has been pushed.** If you pushed `main` already:
- **Small team, communicate first**: tell everyone to hold off pulling, force-push `main` back to the correct SHA, tell everyone to `git fetch && git reset --hard origin/main`. Messy but recoverable.
- **Large team or protected branch**: the force-push is blocked and recovery requires either a new commit that reverts your accidental ones, or a maintainer-level operation. Stop and escalate to the user.

### How to detect the mistake early

If you're unsure whether you're on main or a branch, always run `git branch --show-current` before `git commit`. The one-character mistake (`git chekcout` instead of `git checkout -b`) is easy to make; catching it before the first commit costs nothing.

## 7. Never / always — hard rules

### Never

- **Force-push to `main` / `master` / any protected branch.** Ever. If the situation seems to require it, stop and ask the user.
- **Rebase commits that have been pushed** to any remote. You'll rewrite shared history.
- **Commit without running the build first** when a build is available and fast enough.
- **`git add .` or `git add -A`** at the end of an agent session. The risk of accidentally staging secrets is real.
- **Amend commits that have been pushed.** Changes the SHA; anyone who pulled the old version now has divergent history.
- **Skip hooks** (`--no-verify`, `--no-gpg-sign`) unless the user explicitly instructs you to.
- **Auto-delete branches with unmerged work.** `git branch -D` is destructive; use it only when you're certain the branch is dead.
- **Use `-X theirs` or `-X ours`** to resolve merge conflicts blindly.
- **Commit `.env`, credentials, API keys, `google-services.json`, `local.properties`, or other machine-specific files.** Even if they were modified for testing.
- **Use `git reset --hard` as a debugging shortcut.** It destroys uncommitted work. Use `git stash` + investigate instead.
- **Trust commit messages you can't read.** If the diff doesn't match the intended message, rewrite one or the other.

### Always

- **Create a feature branch** before the first code change. `git checkout -b feature/<name>`.
- **Run the build (and tests if fast enough)** before the first commit of a multi-commit sequence. If the working tree is broken before you start, every intermediate commit is broken too.
- **Use Conventional Commits** format matching the repo's existing convention (scoped vs unscoped — check `git log -20`).
- **Use HEREDOC** (`<<'EOF'`) for multi-line commit messages. Never `-m "..."` with `\n` inside.
- **Stage files by explicit path** — never `.` or `-A`.
- **Run the fast build** after every commit in a multi-commit sequence. Catch entanglement early.
- **Verify `git status` is clean** after the last commit of a sequence. If it's not, you missed something.
- **Verify `git log --oneline origin/main..HEAD`** matches your intended sequence before any push.
- **Topologically order commits** so each compiles in isolation (prereq for `git bisect`).
- **Ask the user before pushing** unless they explicitly told you to push in this session.
- **Read the current file content** before acting on a finding from another agent or tool. Stale reads cause false-positive fixes.

## 8. Build verification checklist before the first commit

Before the first `git add` of a multi-commit sequence:

```bash
# 1. Confirm you're on a feature branch, not main
git branch --show-current                # must NOT be main/master

# 2. Confirm working tree compiles AS-IS
<build command>                           # must succeed

# 3. Confirm tests pass (if fast enough to run)
<test command>                            # must succeed

# 4. Confirm nothing obviously wrong in git status
git status --short                        # review for unexpected files, especially secrets

# 5. Confirm no stale untracked files that shouldn't be committed
git status --short | grep '^??' | head   # review untracked files carefully
```

If any of these fail, fix before committing. **Never ship a sequence that starts from a broken working tree.**

## 9. Post-commit checklist before pushing

After the last commit of a sequence, before any push:

```bash
# 1. Working tree clean
git status --short                        # should be empty (or contain only files you intentionally didn't commit)

# 2. Commit count matches plan
git log --oneline origin/<trunk>..HEAD | wc -l

# 3. Every subject matches your intent
git log --oneline origin/<trunk>..HEAD    # read each line

# 4. Final build still green
<build command>
<test command>

# 5. If all the above pass, push — BUT ONLY IF THE USER HAS APPROVED IT
git push -u origin feature/<name>
```

**Do not push automatically.** Wait for explicit user approval. The defaults are:
- After the sequence is ready, report the `git log` + test status to the user.
- Ask whether to push or hold.
- If the user says "push", push the feature branch only — never main.
- If the user says "hold", stop. Do not preemptively push to "save time."

## 10. Stacked PRs — splitting large features for human review

When a feature projects >400 lines of production code, split it into **stacked branches** so each PR stays reviewable in one sitting (~400 lines).

### The pattern

```bash
# PR1: foundational layer
git checkout main && git pull origin main
git checkout -b feature/my-feature-domain
# ... write code, commit ...
git push -u origin feature/my-feature-domain
gh pr create --base main --title "feat(feature): add domain models" --body "..."

# PR2: builds on PR1
git checkout feature/my-feature-domain
git checkout -b feature/my-feature-api
# ... write code ...
git push -u origin feature/my-feature-api
gh pr create --base feature/my-feature-domain --title "feat(feature): add API service" --body "..."
```

Each PR targets the **previous branch** (not main). GitHub shows only the incremental diff, keeping reviews focused.

### Review and merge order

1. Reviewers review **bottom-up**: PR1 first, then PR2, etc.
2. Merge PR1 into main → GitHub auto-retargets PR2 to main.
3. Review + merge PR2 → repeat until stack is done.

### When a reviewer requests changes to a base PR

Fix on the base branch, push, then rebase all child branches:

```bash
git checkout feature/my-feature-domain    # fix the base
# ... make fixes, commit, push ...
git checkout feature/my-feature-api       # rebase child
git rebase feature/my-feature-domain
git push --force-with-lease origin feature/my-feature-api
```

Use `--force-with-lease` (never bare `--force`) to avoid overwriting others' work.

### After squash-merging the bottom of a stack — the cascade

When the bottom PR squash-merges into main, the upper branches now contain the SAME commits with different SHAs (the squash made one new SHA on main; the originals are still on the upper branches). Without intervention every upper PR will show the squashed commits PLUS its own as the diff. Fix:

```bash
# After PR1 (feature/wave-2-file-domain) squash-merges to main, you have:
#   origin/main:         A — B — C — squashed-PR1
#   upper branch (PR2):  A — B — C — D — E   (where C is the old PR1 head)
#
# Cascade PR2 onto the new main:
git fetch origin
git checkout feature/wave-2-file-api
git rebase --onto origin/main C feature/wave-2-file-api
#                              ^^^^ the OLD PR1 head SHA (capture BEFORE merging)
git push --force-with-lease origin feature/wave-2-file-api

# Then PR3 onto the now-rebased PR2:
git checkout feature/wave-2-file-persistence
git rebase --onto feature/wave-2-file-api <old-PR2-head> feature/wave-2-file-persistence
git push --force-with-lease origin feature/wave-2-file-persistence
```

**Capture the old head SHA BEFORE the merge** — `git fetch && git rev-parse origin/feature/wave-2-file-domain` gives you the `C` you'll need. If you forget, you can fish it out of the merged PR's commit list (`gh pr view <n> --json commits`) — but easier to record it ahead of time.

### `--delete-branch` on a stacked-PR base auto-closes the children

GitHub auto-closes any PR whose base branch is deleted. `gh pr merge --squash --delete-branch` on the BOTTOM of a stack will silently auto-close every PR stacked on top of it — they cannot be reopened (the head moved, GitHub considers them divergent).

**Two safe patterns:**

1. **Retarget downstream PRs first.** Before merging the bottom:
   ```bash
   gh pr edit <upper-PR> --base main      # one per upper PR
   gh pr merge <bottom-PR> --squash --delete-branch
   # then cascade-rebase each upper branch onto main as shown above
   ```

2. **Omit `--delete-branch` on the merge, clean the branch manually after the cascade:**
   ```bash
   gh pr merge <bottom-PR> --squash       # branch stays
   # cascade upper PRs as shown above; their bases are still the old branch name
   # GitHub auto-retargets to main once you push the rebased commits
   git push origin --delete feature/wave-2-file-domain     # NOW it's safe
   ```

This bit a real session — PR #102 was auto-closed when its base (`feature/r5-2b-worker-key-slot`) was deleted on the squash-merge of #101. Recovery required opening a replacement PR (#104) with the same cascade-rebased commits.

### Natural split points

| Split by | When | Example |
|---|---|---|
| **Layer** | Feature crosses domain → data → UI | PR1: domain models, PR2: API + persistence, PR3: UI |
| **Read / write** | Feature has both read and write paths | PR1: read path, PR2: write operations |
| **Concern** | Feature has independent subsystems | PR1: items system, PR2: storage usage |

**Each stacked PR must compile on its own.** Adding interfaces without implementations is fine; referencing classes from an unmerged PR is not.

### When NOT to stack

- The feature is ≤400 lines — stacking adds overhead.
- The code is tightly coupled and can't compile in slices — accept a larger PR.
- It would require stub files just to make an intermediate slice compile — keep it together.

For project-specific stacking rules (pipeline integration, PR body templates, branch naming conventions), see `kmp-feature-pipeline/git-flow.md` § 6.
