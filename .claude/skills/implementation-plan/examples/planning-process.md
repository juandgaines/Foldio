# Implementation Planning Process — Step by Step

## Inputs Required

Before starting, ensure you have:
- **Spec documents** — Feature requirements with acceptance criteria
- **API docs** — Backend endpoint reference (paths, request/response schemas, error codes)
- **Codebase** — Current project state (what's built vs missing)
- **Agent definitions** — Available agents with their skills and source set constraints (if using agents)

---

## Phase 1: GATHER (Parallel Agent Analysis)

Deploy 3 agents in parallel to analyze inputs from different angles. Each agent produces a structured report.

### Agent 1: Spec Dependency Analyzer

**Task:** Read ALL spec documents and produce a dependency map.

**Prompt pattern:**
```
Read all spec files. For each spec, extract:
1. Feature name and priority (Critical/Important/Medium)
2. Key acceptance criteria (summarized)
3. Dependencies on OTHER specs (e.g., "uploads depend on auth for tokens")
4. Backend API endpoints required
5. Platform-specific work needed
6. Estimated complexity (S/M/L/XL)

Then produce:
- DEPENDENCY GRAPH showing which features block others
- IMPLEMENTATION ORDER in waves, grouping parallel features
- CRITICAL PATH — the longest chain of dependent features
```

**Output:** Dependency graph, wave ordering, critical path, per-spec profiles.

### Agent 2: Codebase Auditor

**Task:** Assess current project state to understand the starting point.

**Prompt pattern:**
```
Audit the project to understand what's built vs missing:
1. Source code structure (what exists under each source set?)
2. Build config (what dependencies are declared vs needed?)
3. Navigation setup (any existing routes?)
4. Design system (any theme, components?)
5. Core modules (domain, data, presentation, database, test)
6. DI setup (root module, platform init?)
7. Test infrastructure

Report: inventory of EXISTS vs MISSING, organized by layer.
```

**Output:** Gap analysis — what needs building before features can start.

### Agent 3: Agent/Tool Capability Reviewer

**Task:** Map available agents and skills to understand execution capacity.

**Prompt pattern:**
```
Read all agent definitions and skill files. For each agent:
1. Name, model, tools available
2. Skills listed
3. Source set constraints (what files can it touch?)
4. Phase in the pipeline

Also: list all skills and check which agents reference them.
Report: agent capability matrix, orphaned skills, coverage gaps.
```

**Output:** Who can do what, skills coverage, constraints.

---

## Phase 2: SYNTHESIZE (Build the Dependency Graph)

Combine the three reports into a unified plan structure.

### Step 2.1: Identify Infrastructure Prerequisites

From the codebase audit, list everything that must exist before any feature code:
- Error handling types (Result, DataError)
- Networking layer (HTTP client, engine)
- Database (Room, encryption)
- DI setup (root module, platform init)
- Design system (theme, components)
- Navigation scaffold
- Presentation utilities (event handling, text types)

These become **Wave 0** — infrastructure foundation.

### Step 2.2: Order Features by Dependencies

From the spec dependency analyzer:
1. Start with the features that have NO dependencies (usually auth)
2. Group features that depend on the same prerequisite into the same wave
3. Within each wave, identify features that can run in parallel (no shared dependencies)
4. Mark features that are on the critical path vs off it

**Critical path rule:** The longest sequential chain determines minimum project duration. Everything else can absorb delays.

### Step 2.3: Map Cross-Cutting Concerns

Some specs aren't features — they're constraints applied across features:
- Reliability (uploads survive kill)
- Security (encryption at rest)
- Offline access (local DB as source of truth)
- Performance (jank-free scrolling)
- Data durability (no auto-deletion)

These get woven into feature steps, not built as standalone waves.

### Step 2.4: Assign Waves

Typical wave structure:
```
Wave 0: Infrastructure (no features, just core modules)
Wave 1: Auth (root dependency for all API calls)
Wave 2: Read-path features (browsing, listing, caching)
Wave 3: Write-path features (upload, CRUD, creation)
Wave 4: Advanced features (versioning, conflict, preview)
Wave 5: Polish (settings, compatibility, performance audit)
```

---

## Phase 3: SEGMENT (Break Waves into Reviewable Steps)

**Goal:** No step produces more than ~400-600 lines. Each step is one PR.

### Segmentation Rules

1. **Separate layers:** Domain/interfaces in one step, data/API in another, UI in another
2. **Separate platforms:** shared (commonMain) in one step, Android + iOS actuals in another
3. **Separate design from code:** Designer creates Figma + cache; presentation-dev implements from cache
4. **DI wiring is its own step** when it connects multiple features

### Step Template

```markdown
## Step X.Y -- [Short name]

**Agents:** [who does the work]
**Scope:** [packages/directories touched]
**Skill refs:** [skills to load for patterns]
**Depends on:** [step IDs that must complete first]
**Parallel with:** [step IDs that can run simultaneously]

**Deliverables:**
- [concrete file or component, not vague descriptions]
- [each deliverable should be verifiable]
```

### Step Sizing Guidelines

| Size | Lines | Example |
|------|-------|---------|
| S | ~100-200 | Error types, DI module, single dialog |
| M | ~300-500 | API service + DTOs, MVVM screen (5 files), expect/actual pair |
| L | ~500-700 | Repository + Room entities + offline logic, state machine |

If a step feels like L+, split it.

---

## Phase 4: ASSIGN (Map Agents to Steps)

### Source Set Ownership

Agents own source sets, not features:

| Agent | Owns | Never Touches |
|-------|------|--------------|
| shared-dev | commonMain domain + data | androidMain, iosMain |
| android-dev | androidMain | commonMain, iosMain |
| ios-dev | iosMain | commonMain, androidMain |
| presentation-dev | commonMain/presentation | androidMain, iosMain, domain, data |

### Parallelism Rules

- shared-dev and presentation-dev can work in parallel (different packages in commonMain)
- android-dev and ios-dev always work in parallel (zero file overlap)
- Designers work in Figma while devs code (no file overlap)
- Reviewers run after code steps, at wave boundaries

### Assignment Matrix

For each wave, build a table:

```
| Wave | shared-dev | presentation-dev | android-dev | ios-dev |
|------|-----------|------------------|-------------|---------|
| 0    | 0.1->0.4  | 0.6->0.7         | 0.3         | 0.3     |
```

---

## Phase 5: VALIDATE (Cross-Reference for Consistency)

Before finalizing the plan, run consistency checks.

### Checklist

- [ ] Every spec acceptance criterion maps to at least one step
- [ ] Every API endpoint is referenced by at least one step
- [ ] Every step's "Depends on" respects the dependency graph
- [ ] "Parallel with" respects source set isolation
- [ ] Skill refs in steps match skills that agents actually have
- [ ] Review checklists at wave boundaries cover cross-cutting concerns
- [ ] Critical path steps are correctly identified
- [ ] No step references types/files created in a later step

### Cross-Reference Audit

Use the `cross-reference-audit` skill to run a full consistency check between the generated plan and the source documents.

---

## Output Structure

The final plan should be split into files for token efficiency:

```
docs/implementation-plan/
  README.md          -- Index: step summary table, critical path, risk register (~120 lines)
  wave-0-xxx.md      -- Wave 0 step details (~80-100 lines each)
  wave-1-xxx.md      -- Wave 1 step details
  ...
  appendices.md      -- API coverage, platform work inventory, spec-to-step mapping
```

**Load only the wave you're working on.** The README gives the overview; each wave file has full step details.

---

## Risk Register Template

Every plan should include a risk register:

```
| # | Risk | Severity | Step | Mitigation |
|---|------|----------|------|------------|
| R1 | [what could go wrong] | HIGH/MED/LOW | [affected step] | [how to prevent or handle] |
```

Common risks:
- Race conditions in concurrent flows (token refresh, SSE reconnect)
- Platform APIs with fundamentally different lifecycles (WorkManager vs BGTaskScheduler)
- Encryption that must be built before data storage (retrofit is extremely expensive)
- Stale API docs that don't match actual endpoints
- Deprecated APIs in skill examples

---

## Lessons Learned (from prior planning sessions)

1. **Infrastructure MUST come first.** Result types, encryption, DI, and error handling are dependencies of everything. Skip them and you retrofit painfully.

2. **Skills are generic patterns, not project-specific contracts.** Don't compare skill DTO field names against your API docs — they won't match. Skills show HOW to build, not WHAT to build.

3. **Segment aggressively.** A 1000-line PR is unreviewable. If a wave has too many deliverables, split it into more steps.

4. **Parallel tracks need zero file overlap.** The moment two agents touch the same file, parallelism breaks. Source set isolation is the enforcement mechanism.

5. **Cross-reference before coding.** The cost of finding an inconsistency before implementation is near zero. After implementation it's a rewrite.

6. **The critical path is shorter than you think.** Most features are off it. Focus energy on the critical path and let everything else absorb schedule variance.
