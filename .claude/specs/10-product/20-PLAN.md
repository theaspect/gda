# Plan

What the structure optimizer reads, what it should read next, and the work queued on its recommendations. Ordered by
**simplicity × value** (the user, 2026-12-06): the cheapest signal with the clearest payoff first. Each item, when
done, gets a decision (D-number), tests, and a run in the journal; then it moves to *Done*.

Every signal is read from the target **read-only**: its sources, its git history, its CI history through the
GitHub API, or a monitoring service. Nothing runs another project's build except gda's own extraction of a trusted
target (CLAUDE.md, Safety).

## Done

| Signal | What it finds | Where |
| --- | --- | --- |
| Structure now (bytecode) | References between classes, modularity, interfaces, dependency arcs | D021–D043 |
| Libraries and processors | Libraries a module would have to add | D046, D052 |
| Applications and entry points | Deployables, foreign entry points, dragged classes, wraps | D053–D056 |
| Tests as fixed users | A class's tests hold it; its own unit test moves with it | D058 |
| Vendor boundaries | Core depends on no vendor, a vendor on no other | D047–D050, D059 |
| Contracts | API modules hold interfaces and DTOs only | D061 |
| Change frequency (git) | Test suites a change reruns: the rebuild cost; commits or churn | D062, D063 |
| Team ownership (git) | Commits by a module's non-main team: Conway's law | D064, D066 |
| Planned consumers | What a library would carry into another service; its published modules; what it can't load; its copies | D065, D067–D069 |
| Plain metrics | Counts to compare a build before and after a pull request | D070 |
| Change coupling (git) | Classes changed together across modules: hidden coupling | D071 |

## Next: signals

### From git (cheap: the history is read already)

| # | Signal | What it finds | Use | Effort |
| --- | --- | --- | --- | --- |
| G1 | **Feature scatter**: ticket ids in commit messages (`ABC-123`) | How many modules one task touches; features cut across module bounds | A metric and a weight: a task's modules beyond its first | small |
| G2 | **Fix density**: commits whose message says fix, bug, hotfix; reverts | Fragile classes and modules | Ranks findings; a risk factor shown with each move | small |
| G3 | **Bus factor and knowledge loss**: authors per file, the last commit of each author | Modules one person knows; code whose authors stopped committing | A report section; a team risk next to team ownership | small |
| G4 | **Code age**: the last change of each class | Stable code (moving it is cheap and safe) vs. churning code | A report column; weighs moves of stable code as safer | small |

### From CI (GitHub Actions history through `gh api`)

| # | Signal | What it finds | Use | Effort |
| --- | --- | --- | --- | --- |
| C1 | **Real test time per module**: job and step durations, test-report artifacts | A rerun suite costs its seconds, not 1: an 11-minute suite and a 5-second one differ | The rebuild cost and `suitesPerChange` in CI minutes | medium |
| C2 | **What triggers what**: workflow `paths` filters, jobs per module | Which modules' changes start which jobs | The rebuild cost by jobs triggered | small |
| C3 | **Flaky and failing tests** over the run history | Unreliable suites | Ranks findings; a risk next to moves touching them | medium |

(Local `build/test-results` of a developer's checkout hold partial runs only: not a source for C1.)

### From the build

| # | Signal | What it finds | Use | Effort |
| --- | --- | --- | --- | --- |
| B1 | **Declared vs used dependencies** | Unused and undeclared dependencies; `implementation` where a public signature needs `api`, and silent re-exports through `api(...)` | `gda analyze recommend` (the original R-requirement); checks each move's build change | medium |
| B2 | **Classpath clashes** | One class in two jars, two versions of one library | A report section (the sibling clash, found inside the target) | small |

### Deeper in the bytecode

| # | Signal | What it finds | Use | Effort |
| --- | --- | --- | --- | --- |
| K1 | **Cohesion inside a class**: which methods share fields and injected beans | God classes whose method groups don't touch each other | Split candidates; the input to methods as atoms | medium |
| K2 | **Constructor injection count** | Beans with many dependencies | A report column; ranks split candidates | small |
| K3 | **Public but module-local** | Members and classes only their module uses | Findings: make them `internal`/private (exposure) | small |
| K4 | **Package cycles inside a module** | Packages that can't move one at a time | A warning on a move; a joint-move generator | small |
| K5 | **String and reflective lookups** (bean by name, `Class.forName`) | Links the static graph can't see | A risk flag on a move | small |
| K6 | **Copies inside the target** | Near-identical classes within one build | Findings: merge them | small |

### Schema and configuration

| # | Signal | What it finds | Use | Effort |
| --- | --- | --- | --- | --- |
| S1 | **Table ownership**: migrations ↔ mapped entities ↔ repositories | Which module owns which table; tables several modules write | A weight (a shared table is hidden coupling); compares two services' schemas automatically | medium |
| S2 | **Configuration keys** (`@Value`, `@ConfigurationProperties` ↔ YAML) | Whose setting it is; settings nobody reads | A report section | small |
| S3 | **HTTP contracts** (declarative clients ↔ controllers by path) | Which application calls which over the network | The service graph; DTO compatibility when a contract moves | medium |

### Runtime and outside services

| # | Signal | What it finds | Use | Effort |
| --- | --- | --- | --- | --- |
| R1 | **Errors per class** (an error tracker) | Classes and modules failing most in production | Ranks findings; a risk factor | medium |
| R2 | **Traffic per endpoint** (metrics or traces) | Endpoints nobody called in 90 days: dead in production, not only statically | Findings: delete | medium |
| R3 | **Reviews** (pull requests through `gh`) | Who actually reviews which modules; pull requests spanning many modules | Refines team ownership and feature scatter | small |

## Next: recommendation quality (from the agent assessments)

| # | Item | Why |
| --- | --- | --- |
| Q1 | Assess R017–R020 with an agent | The team, consumer and copy terms are unassessed; `teamWeight` and `coChangeWeight` are guesses |
| Q2 | A constants-only class travels with its package or file | Pinning it (D060) leaves inlined constants behind: the moves don't compile (R016) |
| Q3 | Prefer an existing vendor module to a new single-user one | Three Partly verdicts in R016: new modules later gain arcs from the vendor module |
| Q4 | See test fixtures extending a moved class, Kotlin `internal` across the new bound, re-exports through a removed module's `api(...)` | Ready findings needed extra steps for each (R016) |
| Q5 | Tell an `*-api` module that is a vendor client layer from a contract module | The contract price fights the owner's plan there (R016) |

## Next: capabilities

| # | Item | Why |
| --- | --- | --- |
| M1 | Methods as atoms: split a class | A god class blocks every extraction it sits in (R018) |
| M2 | Extract, inline and split interface moves (D035, D041) | Dependency inversion where a move alone can't cut an arc |
| M3 | A lookahead search (two moves) | Joint gains greedy single moves miss, without a generator per case |
| M4 | Calibrate weights on the assessments | Agree/Disagree verdicts are labels: fit the weights that agree most |

## Next: checking in practice

| # | Item | How |
| --- | --- | --- |
| P1 | Measure a finding as a real pull request | Apply it in a detached `git worktree` of the target (no branch), run `--metrics --refresh --baseline <main>`, and compare with the optimizer's prediction |

## Deferred

| Item | Why deferred |
| --- | --- |
| A web-search study of a framework's major-version migration, for a target's blocker | The user, 2026-12-06: later |
| Splitting third-party libraries by what a module uses of them | Earlier: later |
