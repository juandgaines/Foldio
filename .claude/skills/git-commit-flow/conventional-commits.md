# Conventional Commits — format and conventions

Everything you need to write a commit message that is useful to `git log`, `git blame`, reviewers, and future debugging. This file does not repeat the top-level rules from `SKILL.md` — load it when you're about to write a commit message and need to pick the type, scope, or body format.

## The format

```
<type>(<scope>): <subject>

<body — optional, but almost always worth writing for non-trivial commits>

<footer — optional, only if the user asks for trailers>
```

### Type (required)

Pick from Conventional Commits 1.0.0. Use exactly one type per commit — if you can't pick one, the commit probably does too many things and should be split.

| Type | When to use | Example subject |
|---|---|---|
| `feat` | A new user-visible feature or capability | `feat: add password reset flow` |
| `fix` | A bug fix that changes behavior for the better | `fix: prevent double token refresh on 401 race` |
| `refactor` | Code change that neither adds features nor fixes bugs | `refactor: extract SessionStore interface` |
| `test` | Adding or updating tests ONLY (no production-code changes) | `test: add unit tests for AuthValidator` |
| `docs` | Documentation ONLY (markdown, KDoc, comments) | `docs: add wave-1 acceptance criteria` |
| `chore` | Build system, tooling, config, deps — anything not code | `chore: bump Kotlin to 2.3.20` |
| `perf` | Performance improvement that doesn't add/change features | `perf: memoize color scheme lookup` |
| `style` | Formatting, whitespace, imports — no behavior change | `style: reformat with ktlint` |
| `ci` | CI pipeline changes (GitHub Actions, GitLab CI, etc.) | `ci: add iOS simulator test runner` |
| `build` | Build tooling (Gradle scripts, webpack, tsconfig) | `build: enable buildConfig in androidApp` |
| `revert` | Reverting a previous commit | `revert: "feat: add experimental dark mode"` |

**Common mistakes on type:**
- Using `feat` for a bugfix → should be `fix`
- Using `chore` for code refactoring → should be `refactor`
- Using `fix` for a test that was wrong → if the test was wrong because the feature-under-test was wrong, `fix`; if the test had a typo, `test`
- Using `style` for visual UI changes → that's `feat` or `refactor`; `style` is for code formatting only
- Using `docs` for README updates that describe new features → `feat` if the feature is new, `docs` only if the feature already exists

### Scope (optional, but must be consistent)

Scope is a single word (or two hyphenated words) describing what part of the codebase the commit touches: `feat(auth):`, `fix(api):`, `chore(deps):`.

**Before your first commit on any new repo, check whether scopes are in use:**

```bash
git log --oneline -30 | head -20
```

If you see mixed styles (`feat: ...` and `feat(auth): ...` in the same history), default to unscoped — mixing is worse than either pure style. If you see consistent scoped commits, follow the pattern. If you see consistent unscoped commits, follow the pattern.

**Picking the scope:**
- Match a module, directory, or subsystem name: `auth`, `core`, `network`, `design-system`, `deps`, `skills`, `ci`
- Never use file names: `feat(AuthRepository): ...` is too granular
- Never use branch names or ticket IDs as scope: use a trailer instead (if the user wants trailers)
- Use lowercase; kebab-case if multiple words: `feat(design-system): ...`, not `feat(designSystem): ...`

**Examples of well-chosen scopes** (from real Foldio history):

```
chore(deps):    bump Koin to 4.1.1
refactor(core): convert NetworkObserver to interface
feat(auth):     add domain layer with validators and password rules
feat(core):     extend design system with auth tokens, shapes, and components
docs(auth):     add wave-1 acceptance criteria, pixel audits, reviews
chore(skills):  add kmp-feature-pipeline skill, git-flow doc
```

### Subject line (required)

**Hard rules:**
- Imperative mood: "add", "fix", "remove" — NOT "added", "fixes", "removing"
- Start with a lowercase letter (after the `type(scope):` prefix, which also uses lowercase type)
- No period at the end
- Under 70 characters total (including the `type(scope):` prefix). Many git viewers truncate at 72.

**Good examples:**
```
feat(auth): add register endpoint integration
fix: prevent double token refresh on 401 race
refactor(core): extract SessionStore interface
chore(deps): bump Kermit to 2.0.4 for Logcat output
```

**Bad examples:**
```
feat: Added register endpoint.                       ← past tense + capitalized + period
fix stuff                                              ← no type, no information
feat(auth): register                                   ← too terse
feat(auth): add the new register endpoint that calls the backend API and persists tokens
                                                       ← way too long (92 chars)
```

### Body (optional but recommended for non-trivial commits)

Leave one blank line between subject and body. Wrap at ~72 characters per line. Explain the **why** — the diff already shows the what. Use bullet points for multi-change commits.

**Good body:**

```
feat(auth): add encrypted token storage and refresh interceptor

- SecureTokenStore: commonMain interface exposing the 3 session values
  (accessToken, refreshToken, userId) as suspend save/read/clear.
  Introduced AS an interface so tests can fake it without mocks.
- SecureTokenStorage: expect class with a single constructor seam,
  implementing SecureTokenStore.
- Android impl: encrypts each value via the Keystore-backed
  CryptoProvider (AES-256), Base64-encodes the ciphertext, and
  persists in the session DataStore Preferences file.
- iOS impl: Keychain Services (kSecClassGenericPassword, service
  com.plcoding.foldio, three distinct kSecAttrAccount values,
  kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly).
- TokenInterceptor: installs Ktor's native Bearer auth plugin wired
  to SessionManager plus a Mutex serializing the persistence side
  of a refresh. Critical: /auth/refresh is never recursed into;
  sendWithoutRequest + the refreshTokens closure both skip /auth/
  routes.
```

Notice:
- Each bullet explains the reason for one concrete change
- References real class/file names so `git grep` finds the commit
- Doesn't repeat what's obvious from the diff ("added a new file called X")
- Explains the tricky part (why Mutex, why skip /auth/)

**When to skip the body:** truly trivial commits where the subject is self-explanatory. `chore(deps): bump lodash from 4.17.20 to 4.17.21` doesn't need a body. `fix: typo in error message` doesn't either. Anything touching more than ~10 lines of code usually deserves a body.

### Trailers (footer)

Conventional Commits allows git trailers at the end of the body:

```
feat(auth): add password reset flow

<body>

Refs: #123
Reviewed-by: Jane Doe <jane@example.com>
Co-Authored-By: Claude Opus 4.6 <noreply@anthropic.com>
```

**Default: do NOT add trailers unless the user explicitly asks.** Real Foldio history has zero trailers. Injecting `Co-Authored-By` or `Signed-off-by` into a repo that doesn't use them pollutes `git log` and looks presumptuous. Check `git log -20 --format='%(trailers)'` — if that's empty, no trailers.

The only trailer that's sometimes expected without asking: GitHub's issue auto-link `Fixes #123` / `Closes #123` when the commit genuinely resolves an issue AND the repo uses GitHub issue tracking. Even then, confirm with the user on the first commit of a new session and follow their preference from then on.

## HEREDOC pattern — the only safe way to write multi-line messages

```bash
git commit -m "$(cat <<'EOF'
feat(auth): add register endpoint integration

- Wire AuthRepositoryImpl.register to POST /auth/register
- Map 409 response to DataError.Remote.CONFLICT
- Persist the returned token pair before returning Success

Closes #42
EOF
)"
```

### Why HEREDOC?

Three reasons you will regret shell-escaped strings:

1. **Backticks are interpreted as command substitution.** A body with `` `AuthRepository` `` would try to execute `AuthRepository` as a shell command.
2. **`$variable` is interpreted as variable expansion.** A body with `$stable` would be replaced with the (likely empty) environment variable `$stable`.
3. **Newlines are fragile.** `git commit -m "line1\nline2"` does NOT produce two lines — it produces the literal string `line1\nline2`.

The `<<'EOF'` syntax (with `EOF` in quotes) disables ALL of this. Everything between `<<'EOF'` and `EOF` is passed to `git commit` verbatim — backticks, dollar signs, newlines, and all. The outer `"$(cat <<'EOF' ... EOF)"` captures the HEREDOC output as a string argument to `-m`.

### HEREDOC variations

**For a short single-line message**, HEREDOC is overkill — just use `-m`:

```bash
git commit -m "chore(deps): bump lodash to 4.17.21"
```

But if the message has ANY of: backticks, dollar signs, double quotes, or multiple lines — use HEREDOC.

**For a very long commit message**, write it to a file first:

```bash
cat > /tmp/commit-msg <<'EOF'
feat(auth): add wave-1 authentication

(long body here — easier to edit in a file)
EOF

git commit -F /tmp/commit-msg
rm /tmp/commit-msg
```

### Common HEREDOC mistakes

| Mistake | Fix |
|---|---|
| `<<EOF` without quotes (backticks + `$` still expand) | `<<'EOF'` |
| Forgetting the closing `EOF` must be at column 0 with no trailing whitespace | Put `EOF` on its own line, no spaces before or after |
| Using `<<-EOF` and not indenting with tabs | `<<-EOF` strips leading TABs, not spaces. Stick with `<<'EOF'` unless you have a specific reason |
| Nesting a HEREDOC inside another HEREDOC | Possible but very fragile. Write to a file instead |

## Detecting the repo's commit convention (run this first on any new repo)

```bash
# 1. What types are in use?
git log --oneline -50 | grep -oE '^[a-f0-9]+ [a-z]+(\([a-z-]+\))?:' | awk '{print $2}' | sort | uniq -c | sort -rn

# 2. Are scopes in use? (look for parentheses)
git log --oneline -50 | grep -c '([a-z-]*):'     # count with scopes
git log --oneline -50 | grep -cE '^[a-f0-9]+ [a-z]+:'  # count without scopes

# 3. What's the body style? (short vs verbose)
git log -5 --format='%B' --no-merges

# 4. Are there trailers?
git log -20 --format='%(trailers)'

# 5. What's the average subject length?
git log --oneline -50 | awk '{print length($0)}' | sort -n | tail -10
```

Run these commands on the first commit of any new session in an unfamiliar repo. The output tells you:
- Which types are "blessed" (if the history only has `feat:` and `fix:`, don't invent `perf:`)
- Whether to use scopes (all-or-nothing)
- How verbose bodies should be
- Whether trailers are expected
- How long subjects usually are

Match what's already there. Consistency is worth more than whatever you personally think is optimal.

## Examples: good commit messages

### Small feature, no body needed

```
feat(cli): add --verbose flag to debug command
```

### Small bugfix with a one-line body

```
fix(auth): prevent double refresh when two 401 responses arrive at once

The Mutex in TokenInterceptor was guarding the network call but not
the session-manager write, so concurrent callers could both succeed
in refreshing before either persisted. Fixed by moving the Mutex to
wrap the entire refresh-then-persist sequence.
```

### Multi-change refactor with bullet body

```
refactor(core): convert NetworkObserver to interface for testability

- Convert NetworkObserver from expect class to commonMain interface,
  exposing isConnected: StateFlow<Boolean> as the only contract.
- Move the platform implementations into NetworkObserverImpl classes
  in androidMain (ConnectivityManager + NetworkCallback) and iosMain
  (NWPathMonitor on a dedicated dispatch queue).
- Update PlatformModule.{android,ios}.kt to bind NetworkObserverImpl
  to the NetworkObserver interface via Koin's `bind`.
- The interface unlocks fake-based testing: ViewModels that depend on
  NetworkObserver can now be unit-tested with a FakeNetworkObserver
  backed by a MutableStateFlow, without needing a platform context.
```

### Dependency bump with incident retro

```
chore(deps): bump Koin to 4.1.1 to fix iOS IR linkage crash

Koin 4.1.0-Beta7 was binary-incompatible with the
lifecycle-viewmodel-compose version pulled in by Compose
Multiplatform 1.10.3. LocalViewModelStoreOwner$stable could not be
read across module boundaries at runtime — Android JVM was permissive
but iOS Kotlin/Native strict-linked and threw IrLinkageError at the
first koinViewModel<...>() call inside authNavGraph.

4.1.1 is built against a matching lifecycle version. Also add a
KoinPlatformTools.defaultContext().getOrNull() guard in initKoin so
re-invocation on iOS scene recreation becomes a silent no-op instead
of KoinApplicationAlreadyStartedException. KoinPlatformTools is the
commonMain-accessible entry point in Koin 4.x (GlobalContext is
JVM-only).
```

## Examples: bad commit messages

```
fix: stuff                                    ← no information
Fixed bug                                      ← missing type, past tense
feat(login-screen): add login screen.         ← period, redundant scope
WIP                                            ← committed intentionally to a feature branch? fine. but to main? disaster
Update auth                                    ← missing type, vague
feat(auth): I added the new auth system that does login and register and password reset and onboarding and session management
                                               ← no scope this broad exists; this commit should have been 5+ commits
feat: add auth (#123)                          ← ticket number belongs in a trailer or body, not the subject
```

## One-liner quality check before committing

Before running `git commit`, read your draft message and ask yourself three questions:

1. **If I ran `git log --oneline` in 6 months, would the subject line tell me what this commit does?** If not, rewrite.
2. **Would a reviewer who doesn't know the context understand the why from the body?** If not, add more context.
3. **Does this commit do exactly one thing?** If the body has "also" or "plus" or "while I was at it", split the commit.

If all three pass, commit.
