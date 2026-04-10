# Agent scope boundaries

**Critical file. Read this before dispatching Phase 3 (CODE) or Phase 5 (TEST).**

Getting these boundaries wrong causes collisions on shared files, wasted agent turns, and mid-flight redirects via `SendMessage`. The rules below are strict — the dev team is a division of labor, not a committee.

## The scope table

| Agent | Owns | Must NOT touch |
|---|---|---|
| **spec-analyzer** | `docs/acceptance-criteria/AC-NNN-*.md` — parses spec documents into testable checklists | Anything under `composeApp/src/` or app code |
| **designer** | `docs/design-cache/*.md` (cache + delta reports), Figma reads (via MCP), screenshots | Source code. Ever. Even if they find a visual bug, they flag it for a dev to fix. |
| **shared-dev** | Domain interfaces, business logic (validators, use cases), data layer (repositories, mappers, DTOs, API services), Room entities/DAOs, DI modules, `expect` declarations in `commonMain`. **Pure Kotlin. Zero Compose imports.** | Anything UI: `core/designsystem/`, `*/presentation/`, ViewModels, theme, Compose components. Platform actuals (that's `android-dev` / `ios-dev`). |
| **presentation-dev** | All UI in `commonMain`: `core/designsystem/` (colors, typography, theme, buttons, text fields, scaffolds, new DS components), `*/presentation/` screens, ViewModels, navigation, string resources, Compose previews | Domain logic, data layer, `expect`/`actual`, platform code, DI bindings for anything non-VM |
| **android-dev** | `androidMain/` — `actual` implementations (Keystore, DataStore, ConnectivityManager, WorkManager, Media3, etc.), `AndroidManifest.xml`, Android-specific drawable resources, `androidApp/` build config | commonMain code, iOS code, design system (even Android-specific resources referenced by it go through presentation-dev's call site) |
| **ios-dev** | `iosMain/` — `actual` implementations (Keychain, NSUserDefaults, NWPathMonitor, BGTaskScheduler, CryptoKit), `Info.plist`, iOS-specific assets, Xcode project tweaks | commonMain code, Android code |
| **code-reviewer** | Read-only review. Writes to `docs/reviews/*.md`. | Production code. No edits. |
| **acceptance-verifier** | Read-only mapping of ACs to implementation. Writes to `docs/reviews/*.md`. | Production code. No edits. |

## The design system clarification (important)

`core/designsystem/` lives in `commonMain` but is **UI code**. It belongs to `presentation-dev`, NOT `shared-dev`.

**shared-dev's rule of thumb:** if the file imports anything from `androidx.compose.*` or `org.jetbrains.compose.*`, you don't own it.

**presentation-dev's rule of thumb:** if the file lives under `core/designsystem/` OR `*/presentation/`, you own it. Colors, typography, theme wrappers (`AuthTheme`, etc.), rewrites of `FoldioTextField`, new components like `FoldioSegmentedToggle` — all yours.

This boundary was violated once (session 2026-04-10 Wave 1 pixel-perfect pass) and had to be corrected mid-flight via `SendMessage`. The collision cost a full agent turn.

## The data types that cross layers

Some types genuinely need to cross the domain ↔ presentation boundary. The rule is **domain defines, presentation renders**:

| Type | Defined by | Consumed by |
|---|---|---|
| `PasswordRule` enum + `PasswordRuleResult` data class | `shared-dev` in `auth/domain/AuthValidator.kt` | `presentation-dev` in `FoldioPasswordRulesChecklist` component + `RegisterViewModel` state |
| `DataError` sealed hierarchy | `shared-dev` in `core/domain/util/DataError.kt` | `presentation-dev` via `DataError.toUiText()` mapper |
| `Result<D, E>` sealed interface | `shared-dev` in `core/domain/util/Result.kt` | Everyone |
| `UiText` sealed interface | `presentation-dev` in `core/presentation/util/UiText.kt` | ViewModels (which are presentation-dev territory anyway) |

**Anti-pattern:** `presentation-dev` defining a type in `core/designsystem/` that describes a business rule. If you're tempted to, it means the type should live in domain and the DS component should take it as a parameter. (See `FoldioPasswordRulesChecklist` — the rules are evaluated by `AuthValidator.evaluatePasswordRules()` and passed in as a `List<PasswordRuleResult>`; the component just renders.)

## When a unit of work is "purely X"

Not every unit of work needs all 4 dev agents. Spawn only the ones whose scope is actually touched:

| Work type | Agents to spawn |
|---|---|
| New feature with backend API + UI + platform secure storage | All 4 (`shared-dev`, `presentation-dev`, `android-dev`, `ios-dev`) |
| Pure UI refactor (screens only, no API change) | `presentation-dev` solo. Possibly `android-dev` for drawable assets. No `shared-dev`. |
| Pure domain refactor (repository, validators, DI) | `shared-dev` solo. No team needed. |
| New platform-specific API (camera, biometrics, deep link) | `shared-dev` (expect decl) + `android-dev` + `ios-dev` (actuals) + possibly `presentation-dev` if a screen integrates it |
| New Figma delta → code sync | `designer` audit first → `presentation-dev` solo to apply |
| Dependency upgrade | None. Just do it yourself. |

**Rule:** don't invent work for an agent just because it's "in the team." If `shared-dev` has nothing to do for a pure visual pass, don't spawn it. The ceremony is the enemy.

## Communication between agents

Agents on the same team (spawned via `TeamCreate` with the same `team_name`) can:
- See each other's names via `TaskList` + the team config at `~/.claude/teams/<team-name>/config.json`
- Send direct messages to each other via `SendMessage({to: "teammate-name", ...})`
- Coordinate via the shared task list (`TaskCreate`, `TaskUpdate` with `owner`)
- See peer-DM summaries in each other's idle notifications

Agents NOT on the same team (siblings spawned without `TeamCreate`) can only communicate through the parent (you). This is the incident waiting to happen.

**Rule:** when 2+ agents in the same phase might touch overlapping files, they must be on the same team. No exceptions.
