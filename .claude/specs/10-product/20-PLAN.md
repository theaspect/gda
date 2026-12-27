# Plan

What the structure optimizer reads, what it should read next, and the work queued on its recommendations. Ordered by
**simplicity × value** (the user, 2026-12-06): the cheapest item with the clearest payoff first.

**Estimate before, measure after.** Every item carries an *expected* effort and value, with a reason, written
before work starts. When it is done, it gets its *actual* effort and value, a decision (D-number), tests, and an
**S** entry in the [journal](../60-research/10-JOURNAL.md) comparing expectation with fact. Then it moves to *Done*.
Estimates that keep missing say something about the estimates.

- **Effort.** **S**: one input and one term, like team ownership (a few hours, ~150 lines with tests). **M**: a new
  reader or model, several files (a day). **L**: a new model capability, such as splitting classes (days).
- **Value.** **high**: changes the recommendations, or answers an open question. **medium**: ranks or explains
  them (a report column, a risk flag, a metric). **low**: nice to know.
- **Actual value** is measured on a run: how many moves change, what a metric shows, whether an assessment agrees.

Every signal is read from the target **read-only**: its sources, its git history, its CI history through the
GitHub API, or a monitoring service. Nothing runs another project's build except gda's own extraction of a trusted
target (CLAUDE.md, Safety).

## Done

| Signal | What it finds | Expected | Actual | Where |
| --- | --- | --- | --- | --- |
| SL6 Pair pull | A class pair's references pull at most 5 in the modularity term; references to a utility used from many packages can pull less | M / high | M / high: three Disagree gone on four targets (Apache POI's helpers, a CLI command into its store, a framework package split by save-helper calls), no Agree lost; the fan-in discount alone changed nothing (R171–R177) | D195 |
| SL5 Compatible moves | A published library's move keeps its old module depending on the new one; the report gives the minor and the major release's gains | S / high | S / high: on POI the metafile split gains 779 in 6.x, 1 187 in 7.0 (R177) | D196 |
| F13 Variant shapes | Enums, sealed types, open interfaces and enums sharing an interface, each judged for a change into the other shapes | M / high (the owner: both ways) | M / medium: 7 families on the Gradle target (5 enums, a sealed type of objects, an interface of three tiny objects), none on gda after two false-positive kinds were closed (framework-built classes, long bodies). R153 assessed 0/1/6; R154 with its lessons: 3 left, each matching the assessment's own advice (the job kinds moved out with their model, a response tag dropped; one low-churn key) | D182 |
| F12 Gathering enums | Enums whose cases have classes of their own in other modules; the split each wants: sealed, an enum per module, or beans | S–M / high (the owner: a path to decomposition) | S / high: 5 of 46 candidates on the Gradle target, the job kinds (74 cases with own classes), the vendors and the ML algorithms among them; none on gda (R152) | D181 |
| Q67 Package tie | A class leaving the classes of its package that use it | S / high | S / high: one Disagree left of 31 judged before, agreed moves kept (R082, S018); the "one above" half dropped (R081) | D132 |
| Q33 Declared closures | Applications' closures through stale project declarations; each line priced | M / medium | S / high: library savings six times smaller and honest; one ready finding (R079, S017) | D128 |
| K3 Public but module-local | Members and classes only their module uses | S / medium | S / medium: the report section *Public, but only their module uses them* (listed as open by mistake) | D095 |
| G4 Code age (churn) | Each move's classes' commits in the history window | S / low | S / low: a line per move; not yet read on a run | D127 |
| S2 Configuration keys | Settings defined and never read; keys read with no definition | S / low | S / low: three unread keys in a development configuration once placeholders and nullable parameters counted (R078) | D126 |
| L2 Library weight as a cost term | Each application pays per MB of the libraries its closure needs | M / high | M / high: the first move of R075 cut 197 MB from one application held to a shared library by one call | D122 |
| B2 Classpath clashes | Classes two jars of an application's runtime classpath hold, differing or equal | S / medium | S / medium: two API generations side by side in six applications (54 differing classes), the persistence API's two groups in two (R074) | D121 |
| G1 Moves on the module graph | The Mermaid graph of the net moves (Q26) now colours the module dependencies the moves remove (red) and add (green) | S–M / medium | S / medium: the graph existed; the arcs' change was missing | Q26, MoveReport |
| L1 Library weight per application | Runtime jars' MB per application, unneeded ones with proposals, slimming candidates | S / high | M / high: a 49.5 MB native library in six applications that don't use it, the SDK in five, unused code libraries up to 154 MB per application (R072) | D120 |
| J2 Jar split refined | The async side a jar of its own; consumer families depend on owners' jars | S / high | S / high: core 9.9 → 4.5 MB, the target's need 14.7 → 11.0 MB (J002) | D119 |
| J1 Splitting a library jar | A generated jar's operations, families, a core and per-family jars, one user's need | — (the owner's request) | S / high: the SDK's service jar 47.8 MB → 14.7 MB for the owner's eight operations, 5.8 MB lower bound (J001) | D119 |
| F7 MCP server | gda's runs and reports as MCP tools on stdio | M / medium | S (a JSON reader, a handler, five tools) / to measure in use | D118 |
| F6 The rest of the catalogue | Data clumps, message chains, duplicated methods, one implementation; refused bequest in extension points | M / medium | M / medium: a three-id clump in 24 classes, 4 chains, 1 duplicate, 35 single implementations (R067) | D117 |
| F9 Type aliases and value classes | Raw declarations beside an alias, new alias candidates, value-class pairs, duplicated aliases | M / high | M / high: 20 aliases with raw uses, 18 duplicates (13 shared with the sibling), id pairs in 107 signatures (R062–R063) | D113 |
| F11 Alike classes | Classes sharing a suffix and fields; fields an interface they share lacks | M / medium-high | M / high: export and import parameters (22, 16) repeating three fields the interface lacks (R064) | D114 |
| F4 Role interfaces | An id field many classes declare with no interface | M / high | S / medium: the system code in 63 classes, the client id in 55; few one-field readers (R063) | D114 |
| F8 DSL candidates | Libraries driven by hand: heavy users, wrappers, idioms, mirrored pairs | L / high | M / medium: the spreadsheet library, 1 964 calls, its idioms; mirrored pairs hidden by wrappers (R065) | D115 |
| F5 Repeated test setup | Runs of calls into the target's classes many tests repeat | M / medium-high | S / medium: entity setup and save repeated (R064) | D115 |
| F12 Vendor module trees | A vendor's classes by function, where held and who uses them | M / medium | S / medium: by package, functions split between two modules (R065) | D116 |
| F1 Repeated switches | Enums switched over in several places; copied case lists and their drift | S / high | S / high: 34 enums, the vendor switch in 10 places, drift in 6 of 20 groups (R061) | D110 |
| F2 Middle man | Classes forwarding most methods to one delegate | S / medium | S / low: none true on the target (R061) | D111 |
| F3 Inline class | Small classes with one user | S / medium | S / low-medium: 18, 4 across modules (R061) | D112 |
| Structure now (bytecode) | References between classes, modularity, interfaces, dependency arcs | — (before estimates) | — | D021–D043 |
| Libraries and processors | Libraries a module would have to add | — | — | D046, D052 |
| Applications and entry points | Deployables, foreign entry points, dragged classes, wraps | — | — | D053–D056 |
| Tests as fixed users | A class's tests hold it; its own unit test moves with it | — | — | D058 |
| Vendor boundaries | Core depends on no vendor, a vendor on no other | — | — | D047–D050, D059 |
| Contracts | API modules hold interfaces and DTOs only | — | — | D061 |
| Change frequency (git) | Test suites a change reruns: the rebuild cost; commits or churn | — | — | D062, D063, H001 |
| Team ownership (git) | Commits by a module's non-main team: Conway's law | — | — | D064, D066 |
| Planned consumers | What a library would carry into another service; its published modules; what it can't load; its copies | — | — | D065, D067–D069 |
| Plain metrics | Counts to compare a build before and after a pull request | — | — | D070 |
| G0 Change coupling (git) | Classes changed together across modules: hidden coupling | S / high: reuses the history already read; finds coupling the references don't show | S (as expected) / not yet known: 8 of 20 moves change, partly against moves an assessment agreed with; 47.5 % of joint changes cross a module bound | D071, S001 |
| A1 Triage file | Moves judged once are skipped while their sources stay the same | S / high: agents reread the same moves run after run (R014→R016 shared most) | S / high: on its first reuse, 12 of R021's 20 moves were judged already (from R016) | D072, S002 |
| G1 Feature scatter (git) | Modules one task's commits touch: features cut by module bounds | S / high: the same log plus a regex | S / low as a weight at 20, medium as a metric (2.88 modules per task) | D073, S004 |
| G2 Fix density (git) | Fix commits on each move's classes: a risk to check | S / medium: ranks, doesn't change moves | S / medium: 7 of 20 moves flagged | D074, S004 |
| G3 Knowledge per module (git) | Authors per module; bus factor | S / medium: a risk report, not a move | S / medium: 22 modules with bus factor 1 | D076, S004 |
| K2 Constructor dependencies (bytecode) | Classes injecting the most collaborators | S / medium | S / medium: four classes with 28–41 | D077, S004 |
| K6 Copies inside the build | Same source path in several modules | S / medium | S / medium: 22 files, 1 identical | D077, S004 |
| K5 Runtime lookups (bytecode) | Classes finding classes or beans at runtime | S / medium | S / low on the real target: 5 bean lookups, no `Class.forName` | D079 |
| K4 Package cycles (bytecode) | Packages of a module in a reference loop | S / medium | see S004 | D080 |
| A3 Re-evaluate dropped judged moves | Store each judged move's spec; a report tells "past the budget" from "a term fights it" | S / high: R028 showed half the drops were the budget | S / high: eleven drops sorted into five reasons (R031) | D072 |
| A4 Net moves | Where classes end against where they started, chains of moves collapsed | S / high: a greedy path through a temporary module (R029) | S / high: 25 module pairs (R031) | D081 |
| K1 Cohesion inside a class (bytecode) | Classes whose method groups share nothing (LCOM4) | M / high | S / medium after filtering generated code and controllers; unassessed | D082 |
| C2 What triggers CI | Workflow path filters | S / medium | S, no code / medium: no path filters; CI seeds Gradle's build cache, so unchanged modules' tests come from cache and the rebuild cost holds for CI too | — |
| B1 Declared vs used project dependencies | From the build files and the main bytecode | M / high | S / medium–high: 22 unused, 30 undeclared (R031) | D083 |
| S1 Table ownership (sources) | Each table's entity module and the modules reaching it | M / high | S / high: 26 of 80 tables reached from more than one module (R031) | D084 |
| A2 Dropped recommendations | Judged moves a run no longer makes: kept/dropped counts by verdict | S / high: a weight that drops agreed moves is miscalibrated | S / high: R021 dropped 7 of 13 agreed moves (three findings) and kept its one disagreed move: points at the co-change weight | D072, S003 |

## TODO: what the model can't predict

What the cost model can't see or foresee, found by the assessing agents and the worktree checks; each needs a new input, an
agent's reading, or a check in a worktree. Open items first; an item is done when a run or a check confirms the remedy.

- [ ] **Past teams (the owner, 2026-12-19).** Conway's law is read as "modules follow the team", but a structure
  reflects every team that worked on it: a module boundary can be the trace of a team that split, merged or left
  years ago. The team term sees only today's teams over a recent window, so such a fossil boundary costs nothing
  and a module shared by two of today's teams may be one former team's whole. Remedy: teams over the whole history
  and who shaped the code that survives (CW1–CW4).
- [ ] **A broken read of another repository (R092, Disagree).** The sibling's API application failed to compile; the
  run read what compiled and went on, so that application's classes lost their users and a split of four of them into
  a new module looked free. Remedy: stop the run, or drop that repository's moves and mark its numbers unread (Q104).
- [ ] **An entry point through a library's base class (R092, Disagree).** A health-indicator bean extends the
  framework's abstract indicator, which implements the configured entry supertype; the model saw no entry point and
  moved it into one application, removing a field from every other application's health endpoint. Remedy: follow
  supertypes through library classes (Q105); meanwhile `entry.supertypes` can list the abstract class.
- [ ] **A stop on the way (R092 move 1, Partly).** A split part goes from the shared library to an application first,
  and a later move takes it on to the vendor module: each step is a move to review, and the first names the wrong
  target. Remedy: report a class moved twice by its net destination (merge the chain in the moves table), or the
  lookahead (M3).
- [ ] **A split part takes the whole class's tests (R092 move 1, Partly).** The Tests line moved the class's spec with
  the split part, though the spec tests only methods of the part that stays. Remedy: map a test to a part by the
  methods it calls (Q4's test reading, per part).
- [ ] **A neutral class riding with a vendor group (R092 moves 5 and 32, Partly).** A vendor-neutral service moved with
  its vendor's helpers on the misplaced and team terms, and a later move took it back; the net is right, the first
  step isn't. Remedy: a group move leaves out a member whose own move back the search would take next (or the chain
  merge above).
- [ ] **A Kotlin library into a Groovy application (R092 move 9, Partly, again).** The application's Groovy would
  compile against new Kotlin main sources; the build convention isn't priced. Remedy: a module's languages as a
  capability (Q69).
- [ ] **A helper moved without its package (R092 move 14, Partly, again).** A vendor helper left its package's
  services for the vendor module on the misplaced and team terms (−420); its partners stay. The package tie (D132,
  300 per pair, a guess) didn't outweigh them. Remedy: calibrate the tie on this case, or offer the package as one move.
- [ ] **A method that belongs elsewhere.** The model moves whole classes (or parts of a split class), never one method
  into another module. A vendor's update method split out of a shared service removed 210 MB from four applications
  (worktree check, R079's assessment); no run proposed it. Remedy: a move-method move in the search (Q35; the report
  section lists candidates only).
- [ ] **Typealiases.** A Kotlin typealias leaves no bytecode reference, so a move below the module defining it doesn't
  compile (R036, R085). Remedy: read them from Kotlin metadata (Q76).
- [ ] **Grails and Groovy views.** `grails-app/` code and GSP imports are invisible: a library two Grails applications
  import looked unused (F046's check), a GSP importing an enum by name was missed (R085). Remedy: read them (Q77).
- [ ] **The owner's documented intent.** A package the owner's specs keep general on purpose was moved to its only user
  (R085). Remedy: a pin (configuration); an agent reads the target's specs.
- [ ] **A declaration's real weight.** Library megabytes follow code use; a declaration that is used (not stale) can
  still carry far more than the code needs (a web-service client bringing 46 libraries, about 53 MB per application),
  and the model priced only the stale part (7.5 MB predicted, 24 MB and 210 MB measured). Remedy: price each declared
  module's libraries against what its users reach; verify in a worktree.
- [ ] **Removing a library changes versions elsewhere.** Dropping a declaration can downgrade the library for other
  applications that also get an older version transitively (F046's check). Remedy: compare the resolved versions
  before and after a library move; flag a downgrade.
- [ ] **Work in flight.** A package days old, its ticket still landing, was moved (R079): right, but to file later.
  Remedy: mark recent churn or an open ticket (Q74).
- [ ] **Runtime behaviour.** A verified finding builds and passes the tests; code the tests don't reach (a call to a
  live service, a controller no spec creates) is checked by compilation only (F002's check). Remedy: start the
  applications in the worktree when the owner can spare them.
- [ ] **A test that needs the network.** A test fetching a real token failed on the unchanged base and passed alone
  (F042's check): a verification can't tell such a failure from a regression without a rerun on the base. Remedy:
  always run the base's tests first and rerun a failure there (docs/VERIFYING-A-FINDING).
- [ ] **The customer axis.** Customer configurations configure one vendor each but belong to a core registry; labels
  from content gave them the vendor (R086). Remedy: D135 amended (a family keeps its label); a customer axis as an input
  if more builds have one.
- [ ] **Kotlin `internal` across a new bound.** Seen in tests (a spec using an `internal` member, R079); bytecode makes
  `internal` public. Remedy: read visibility per member from the sources (Q4's remainder).
- [ ] **Ideas from the target's own history (the owner).** Read the target's work history read-only: its commits,
  its tech-debt items, and especially its umbrella items (one gathers an application cleanup before a framework
  upgrade; its upkeep sweeps; another imports the module-structure findings this model produced, kept current by the
  owner, so it needs no comparison). For each refactoring the team did or planned by hand, ask which input or move
  would have let the model propose it, and add those to this list or the plan.
- [x] **A profile of the target's whole test run (the owner).** Done once (P001): setup and migrations dominate; round trips not yet counted (Q98).
- [ ] **Other languages' sources (an idea, not to do now).** JavaScript and other front-end code reference endpoints, assets and libraries the bytecode can't see; reading them would extend dead code (endpoints no client calls), assets and duplication to the whole repository. The owner: record only.
- [x] **A library every module declares.** Credited as leaving when its users moved (F045's check). Done: D140.
- [x] **A declaration used through re-exports.** Counted as stale and fixed (R079). Done: D129.
- [x] **Ownership taken for vendor.** A neutral class moved into its editors' vendor module (R079). Done: D136.
- [x] **A stale read after a change.** A worktree's after-measurement saw nothing (F045's check). Done: D139.

## Next: from the target's own history (2026-12-08)

Two agents read the target's last six months of commits (2 604, all before gda's first run there) and its tech-debt
notes (95 items, 16 upkeep sweeps; private: `runs/history-refactorings.md`, `runs/techdebt-ideas.md`). Within the six
months few classes moved by rename (about 20 commits), but the foundation modules are extractions (the owner): a
utilities module was cut out of the domain and common modules in 2023 (about 20 files in 11 commits), a shared module
for a generated client and the sibling was created a year ago and filled since (28 files renamed in, 27 more deleted
elsewhere and re-added there, 77 files added), and the common module itself came out of an application and a platform
module. The rest of the structural work was deleting, splitting inside modules, merging copies and narrowing
declarations. Each row: what gda would need, and
how often the team did it by hand (commits) or how many debt items ask for it.

| # | Item | Why | Expected |
| --- | --- | --- | --- |
| Q78 | **Architecture rules as configuration**: `rule.<name> = <from glob> !-> <to glob>` (and "implements X ⇒ extends Y"); violations listed, optionally priced, an exit code so a team runs gda as its rule check in CI | Three debt items ask for checked bounds, one enforced today by a grep; generalizes vendor bounds, application arcs and contracts | S / high |
| Q79 | **What a packaging application runs**: name its real entry points (its handlers), so the closures and the library terms start from them, not from every entry point of what it wraps | A packaged image ships the whole service, 188 MB, including an 18 MB SDK it never runs (three debt items) | S / high |
| Q80 | **Dead code by member, inside out**: methods nothing calls in live classes, then what only they call; one-off admin actions (by name and how long since they changed) | 13 commits removing members and finished one-off actions; four debt items; class-level dead code hides them | S–M / high |
| Q81 | **A test suite's cost before CI data**: weigh each rerun suite by its test classes and the specs that start an application context or a container; local JUnit reports' seconds when present (a stopgap for C1) | Two modules with 40 and 42 context starts take about 300 s each; three debt items | S / high. The target's own measurement: more than half of its two largest modules' test time is setup (196 of 346 s, 198 of 300 s), a fresh database container and its migrations per spec; its planned fix shares one container and separates the specs' data by a generated client id instead of migrating again (the owner: expected to speed the suite up much). gda could count, per module, the specs starting a context or a container and rank where that fix pays most |
| Q82 | **Declarations per origin**: each module's declared libraries with where they come from (its build file, a convention plugin, a BOM), unused ones flagged per declaration; a convention plugin applied to a module that uses none of its libraries | 27 commits narrowing declarations, two dropping convention plugins from modules that didn't use them; D140 hides such libraries from the cost, so the report must show them | S–M / medium-high |
| Q83 | **A move merging copies**: near-duplicates differing only in their own names, kept once in the lowest module all users reach; co-change pairs inside one module as copies drifting together | 18 commits merging copies (a retry loop copied three times, each with its own exception); seven debt items | M / high |
| Q84 | **Splits inside a module**: a file of top-level declarations split by group or vendor (one became 21 files), oversized test specs, package moves within a module | 16 commits; class splits (LCOM4) cover only classes | M / medium |
| Q85 | **Interface extraction for a consumer**: D106's contract parts for non-vendor classes the sibling takes; typealiases (Q76) | 17 commits extracting interfaces and moving typealiases so the sibling could take a shared module | M / medium |
| Q86 | **Unused parts of generated sources**: what hand-written callers reach in a generated source module ("keep 65 of 487"), and the project dependencies only its hand-written wrappers need (pin the generated packages, not the module) | 5 commits, about 680 files cut; a generated client held under two hot modules by 8 wrappers | S / medium-high |
| Q87 | **Version drift across deployables**: per library, the versions each deployable resolves, and a BOM pinning older than what the libraries were built on | 8 commits aligning versions; two debt items | S / medium. Also: libraries whose version only a BOM sets (no build file names them), which a dependency bot never proposes to update (the target's migration library stayed four years behind that way) |
| Q88 | **Known debt on the moved classes**: each move lists the `TODO`/`FIXME` comments in its files and the debt items they cite | The target links each debt item to its code both ways; moves would meet the team's backlog | S / medium-high |
| Q89 | **Dormant code from history**: files or packages untouched for months, or touched only by wide sweeps | A page broken for 21 months unnoticed, a client gone since 2023 (three debt items) | S / medium-high |
| Q90 | **Unused resources and assets by MB per deployable** | The cleanup's largest wins were assets: 91.6 MB of documentation media shipped twice, 27.6 MiB of an old manual, unused vendor scripts | M / high |
| Q91 | **A `@Deprecated` inventory**: callers to migrate, members with no caller to delete | Five debt items | S / medium |
| Q92 | **Library types in public signatures** (`api` against `implementation`), and beans an annotation processor would silently drop | D083 left `api` aside; two debt items | M / medium-high |
| Q93 | **Dead code: test-only and resource users**: a class only tests or a migration changelog use is not dead; a file holding only typealiases is used through them | R089's dead-code list: six typealias-only files the team placed on purpose (one alias named in 196 files), one class a changelog uses | S / high (correctness) → built (D141): test-only users and typealias-only facades listed apart |
| Q94 | **Extract a foundation module for a light consumer**: for a module that must stay light (a generated client, a module the sibling takes), the classes it needs from heavy modules, proposed as one new low module (or an existing one), with interfaces where a class drags too much | The owner: the shared and utilities modules are exactly such extractions, done by hand over months (a generated client's dependencies cleaned up in two passes, then decoupling commits); the consumer move generator does it only for a planned consumer's classes, one at a time | M / high |
| Q95 | **How densely a library is used**: per external library, its weight (jar plus what only it brings) against its use: call sites, methods, classes, packages, modules; its concentration over classes (the effective number of users, 1 / Σ share², and the largest user's share); megabytes per using method. A heavy library one method uses is a candidate to replace (JDK or a few lines) or to isolate (its user into a module only the applications needing it take); a light library spread over hundreds of methods is the codebase's vocabulary, a facade candidate at most | The owner: a document library spread over many services and methods against a library only one method of one class uses; the report has the spread side (DSL candidates) and the applications' unneeded libraries, not concentration against weight | S / high |
| Q96 | **Evaluate a price for emptying a module the owner keeps** (an API module with its contract): count first how often runs empty a module and how the agents judged those moves, then decide between a weight, a pin list of modules, or nothing | The first API-module finding folded the module; the owner wants the module kept with a contract. Unknown whether it recurs: measure before deciding | S (measure) / unknown |
| Q97 | **Queries in a loop (N+1)**: a repository, declarative HTTP client or SDK call inside a loop over a collection whose element feeds the call's argument (bean kinds and value flow, F10, are read; the loop from the sources): the places a team later rewrites to load in batches. Calibrate on the target's history (its report processing and record-tree refactorings for performance): found before they were fixed? | The owner: several places needed a complex refactoring for performance (large report processing, a record tree), loading much data and run in batches | M / high |
| Q98 | **Queries per caller at runtime**: from a test run's profile, the database driver's samples folded by the first project method on the stack: who queries how often per test (evidence for Q97) | The same; the test profile is being taken | S / medium. P001: the suite's profile shows the in-test time is database round trips (93 of 98 native samples), but the recorder's default drops socket reads under 10 ms: rerun with the socket events' threshold at 0 to count them per caller |
| Q99 | **Preload or load on demand**: for each Q97 place, the cost of both strategies over the production distribution of sizes (records per client), and the size where they cross | The owner: preloading everything loses on small requests, loading on demand on large ones; the choice needs the real distribution (Q91 open: where it comes from) | M / high. Data in (Q91): the target's clients are bimodal (11 of 34 hold 25k–184k input records, the rest 6k or fewer); its record trees are tiny (p99 51 nodes, depth ≤ 2) but 165k of them, so a query per tree is the cost; its data sources are bounded (p99 9.5k records), its largest domains not (179k). Next: the round-trip and per-row constants from the test profile (Q98) |
| Q100 | **Libraries without an explicit version**: every library on the runtime classpaths whose version no build file writes (set by a BOM or a platform, or only transitive), with what sets it, its age, and the newest release in its major line; flag those a dependency bot can't propose | The owner: the migration library sat four years behind (4.19.1 against 4.33.0 in its major), set only by an old framework BOM pinned for compatibility, so the bot never saw it; its old version cost the test suite most of its migration CPU | S / high |

## Next: signals

### From git (cheap: the history is read already)

| # | Signal | What it finds | Use | Expected |
| --- | --- | --- | --- | --- |
| CW1 | **Team eras**: authors grouped by the files they changed together, per period (a year, or between changes in who commits), over the whole history; who joined and left | The teams that existed, not only today's, and when each was active | The input of CW2–CW4; the survey proposes them for the owner to name, as it does today's teams | M / high: Conway's law read over the system's life |
| CW2 | **Who shaped what survives**: `git blame` of each class's current lines, credited to authors and their era's team | The code as it is reflects the authors of its surviving lines, not the latest commits; a module can be mostly a former team's code | A team term weighting surviving lines beside recent commits (a setting); the report's knowledge per module gains the era | M / high |
| CW3 | **Fossil boundaries**: module boundaries that match a former team's split but no current one; modules whose creating team differs from the team changing them now | Structure left by an organisation that no longer exists: merge or realign candidates, each with its history as evidence | A report section first; a cost term only if the assessments agree | S / high, after CW1 |
| CW4 | **Orphaned modules**: modules whose surviving lines' authors have all left | Knowledge risk the bus factor (recent authors) understates | The report's knowledge per module | S / medium, after CW2 |

### From CI (GitHub Actions history through `gh api`)

| # | Signal | What it finds | Use | Expected |
| --- | --- | --- | --- | --- |
| C1 | **Real test time per module**: job and step durations, test-report artifacts | A rerun suite costs its seconds, not 1: an 11-minute suite and a 5-second one differ | The rebuild cost and `suitesPerChange` in CI minutes | M / high. **Waiting on data:** the real CI logs show each module's test outcome (from cache, run, no source) but not its time; the job summary lists only the 20 slowest specs; full reports are uploaded only on failure. The one-step CI change that publishes seconds per module (a private finding) is ready, checked in a worktree on the target's own test reports (2026-12-06); it waits on the owner's pull request |
| C3 | **Flaky and failing tests** over the run history | Unreliable suites | Ranks findings; a risk next to moves touching them | M / medium: needs test reports per run |

(Local `build/test-results` of a developer's checkout hold partial runs only: not a source for C1.)

### From the build

| # | Signal | What it finds | Use | Expected |
| --- | --- | --- | --- | --- |

### Deeper in the bytecode

| # | Signal | What it finds | Use | Expected |
| --- | --- | --- | --- | --- |

### Schema and configuration

| # | Signal | What it finds | Use | Expected |
| --- | --- | --- | --- | --- |
| S3 | **HTTP contracts** (declarative clients ↔ controllers by path) | Which application calls which over the network | The service graph; DTO compatibility when a contract moves | M / medium |

### Runtime and outside services

| # | Signal | What it finds | Use | Expected |
| --- | --- | --- | --- | --- |
| R1 | **Errors per class** (an error tracker) | Classes and modules failing most in production | Ranks findings; a risk factor | M / medium: an API reader; ranks only |
| R2 | **Traffic per endpoint** (metrics or traces) | Endpoints nobody called in 90 days: dead in production, not only statically | Findings: delete | M / high: real dead code, the cheapest pull requests |
| R3 | **Reviews** (pull requests through `gh`) | Who actually reviews which modules; pull requests spanning many modules | Refines team ownership and feature scatter | S / medium |

## Next: recommendation quality (from the agent assessments)

| # | Item | Why | Expected |
| --- | --- | --- | --- |
| D1 | **Compile closures and declared dependencies apart** (the compile closures **built**, D199; the `api` paths open): a reference to a class needs its supertypes' modules on the compile classpath too; and a code arc reached through another module's `api` is no build-file line to delete, so dropping it gains nothing | R180 (disagreement 83): two module dependencies "gone" were neither declared nor droppable, a supertype left behind kept the module; R174's move 40 had the same `api` path | M / high: the build files are read already (Q33 declared closures); expected to cut the dependency term's false gains on Kotlin builds |
| Q1 | Assess R017–R020 with an agent, through the triage file (D072); R021 done (4/2/2 on its 8 new moves) | The team, consumer, copy and coupling terms are unassessed; their weights are guesses | S / high: the only check on four new terms |
| J3 | Jars by resource, not family, when a family is large: the model family has 38 operations, the target uses 3; and the check on a real run that a family jar left off the classpath doesn't break the client's linking | J002: 11.0 MB against a 3.9 MB lower bound | S / high |
| Q2 | ~~A constants-only class travels with its package or file~~ done with Q6 (D075) | Pinning it (D060) leaves inlined constants behind: the moves don't compile (R016) | S / high: turns non-compiling findings into ready ones |
| Q3 | Prefer an existing vendor module to a new single-user one | Three Partly verdicts in R016 | S / high → `newModuleWeight` (D078); actual S / high: module arcs stay at 137 (151 without), vendor parsers end in vendor modules (S006) |
| Q4 | See test fixtures extending a moved class, Kotlin `internal` across the new bound, re-exports through a removed module's `api(...)` | Ready findings needed extra steps for each (R016) | M / medium; R079: 3 of 5 Partly verdicts were tests the move must carry (a test fixture extending the class, another module's spec building it, an `internal` member a spec uses) |
| Q6 | Read inlined constants from the sources for classes that also hold code | R021: a class with constants and code moved away from users of its inlined constants; it doesn't compile | S / high → done (D075); actual S / high (S005) |
| Q7 | Share a file's team counts among its classes | R021's assessment: each class gets its file's full counts, as co-change did | S / medium → done (D064 amended) |
| Q8 | Price beans dragged onto an application above plain classes | R021: folding a library of 25 repositories into a widely used one cost 3 per class | S / medium → built (D085); actual S / negative at 20: it fought agreed moves (journal R030–R032) |
| Q9 | Price only beans an application doesn't use | A bean moved from an application into a library it depends on stays in its context; only beans reaching applications that never call them hurt | M / medium → built (D085 amended); actual S / medium: Agree kept back at 13 of 17 with beans at 20 (S008) |
| Q10 | Offer a package's vendor module as a target of package moves | R031: a vendor package went to a new module where the vendor's fit; package moves only target tied modules or a new one | S / high → done (package and cluster moves) |
| Q11 | Inlined constants: enum `.name` uses, and credit a use to the class using it, not every class in its file | R031: two moves didn't compile; false ties | S / high → done (D075 amended) |
| Q12 | A vendor's class in another vendor's module costs more than in core; misplacement weighed by size | R031: a chain put core and four vendors' classes into a fifth vendor's module; a two-field class weighed as a service | S / high → the first half done (D086); size weighting needs a size signal |
| Q13 | Split the report's dependency term (new modules, team, co-change, rebuild…) | R031: what drove a move was hidden | S / medium → done |
| Q14 | Each move's alternative targets, and the forbidden ones | R036: the expected vendor module was forbidden (a cycle), not outbid; only a report can tell | S / high → done |
| Q15 | ~~Name the earlier move that formed a cycle forbidding a later move's best target~~ dropped: no cycle formed; the vendor's module was outbid (journal R034–R036) | — | — |
| Q16 | Inlined constants imported through a companion object (`import a.Holder.Companion.CONST`, `Holder.Companion.CONST`) | R036: a move that doesn't compile | S / high → done (D075 amended); actual S / high: the target has 250 distinct companion-constant imports and 251 files naming `X.Companion.CONST`, all invisible before |
| Q17 | A Kotlin file facade moves with its file's classes even when no class shares the file's name | R036: a 34-line file split for nothing | S / medium → done: the file's first class takes the facade |
| Q18 | Tie a bean to the modules that inject its interface | R035: the only implementation of an injected interface moved to an application; another module's tests lose the bean at runtime | M / medium → done (D089); actual S |
| Q19 | The dropped-moves table names a cycle (and the arc forming it) instead of "a pin or a frozen module" | R036: three agreed moves mislabelled; each waited for a package past the budget | S / medium → done: `Layout.violation` names a pin, a frozen module or the cycle's path; the reference closing the cycle named too (R079: judged moves "blocked by a cycle" whose imports all resolved in the target) |
| Q21 | A package segment starting with a vendor keyword (`<vendor>activity`) labels its classes | R040: two data classes in a vendor-named package counted as core and left the vendor module | S / high → done; actual S / high: R041 kept 24 of 36 Agree, dropped 13 of 14 Disagree, gain 96 672 against 62 547 |
| Q22 | A source file's classes move together (one atom, the file's main class) | R041: a class declared in its user's file moved alone; an `internal` field broke it | S / high → done (D089 amended): a file's classes are one atom, its main class |
| Q23 | Adopted packages: each module's own package (configured or inferred), the packages it holds outside it, a rename per package as its own pull request | The user: moves kept packages to keep pull requests small; the target has many such packages | S / high → built (D091); actual S / high: on the target 46 packages, 283 classes in 7 modules (mostly a library living in an application's packages) |
| Q24 | **Hand-edited generated code**: generated files (an OpenAPI or WSDL client checked in) edited by small commits between regenerations, and cross-cutting imports into them (logging, audit) | The target's vendor clients carry audit logic woven into generated classes: every regeneration is a manual merge. An extension point (an HTTP client interceptor, a wrapper) would keep them regenerable | M / high: a report section and a finding per client; measured by hand first (a private finding: 65 small commits edited 181 generated files in a year; 27 generated classes import the audit loggers) → built in the survey (D094); actual M / high: finds exactly the two hand-edited clients the agents then fixed (S010) |
| Q25 | **A survey before the first run**: committers (aliases merged), proposed teams (authors clustered by the modules they change), the module hierarchy (applications, layers from the build files), vendor candidates (a module-name word used as a package segment in other modules), generated code (freeze candidates), a draft configuration | The setup phase asks the owner questions; a survey proposes the answers to confirm | M / high → built (D092); actual M / high: on the target, every vendor with modules found, 4 of 7 frozen modules, the applications and layers right, two of three teams (S009) |
| Q26 | **Moves drawn on the module graph**: a Mermaid diagram in the report, modules by layer, dependencies, and each move as an arrow with its class count | Seeing what moves where at a glance | S / medium → built: a Mermaid flowchart of the modules the net moves touch, by repository |
| Q27 | No copy tie to an original the other repository can't take (pinned, or forbidden to it) | R043: such a tie kept the sibling reaching a whole library, noise on unrelated moves | S / high → done (D087 amended); found on the way: a pin on a class named in two repositories didn't apply, fixed |
| Q28 | Offer a copy-tied original the modules the other repository imports as targets | R043: the move publishing the original never appeared; two Disagree moves came from its tie instead | S / high → done: the consumer move generator offers them |
| Q29 | An identical copy leaving its repository is a deletion: no repository price, no duplicate; and the tie's price bounded to the original, not its module's closure per application | R043: −98 847 of −166 788 from two copy moves | M / high → built (D093): a tie priced per copy; actual S |
| Q30 | The library term charges a target lacking a framework the moved classes need (command-line subcommands into a library without the CLI framework went −30, R044) | R044 | S / high: a non-compiling move → built: annotation classes count as needed jars (read cache version 11) |
| Q31 | Another repository's own conventions: its settings per repository (where entities live, its API modules, vendors) | R044: an entity of the sibling moved out of its domain module by modularity alone | M / medium → the common case built: `pinAnnotations` (D097) |
| K3b | (built) Public classes only their module uses, declared public in the source: candidates for `internal` | the plan's K3 | S / medium → built (D095); to measure |
| Q32 | A test dependency pointing against the main direction (a module's test needing a module that depends on it) priced like a cycle, as a penalty | R050: a repository a library's test uses moved out of it | S / medium |
| Q34 | Extension points: core classes knowing several vendors; core contracts vendors stub | The owner's target: a vendor-neutral core, vendor implementations holding everything vendor-specific, no contract forcing a vendor to implement what it doesn't need | S / high → built (D100); actual S / high: lists the multi-vendor core classes the owner means (R053). The split: M1b |
| Q35 | Move-method candidates: a method only one other class calls (and working on that class's data) moves into it, what it called becoming private | The user: moving a method to its one caller and making the callee private narrows both | S / medium → report section built (D125, R077); a move-method move in the optimizer to come |
| Q36 | Constants: merge equal constants held in several places, split a constants holder by its users | The user: constants too, merged and split | S / medium → report section built (D124, R076); splitting holders by users to come |
| Q37 | A copy instead of a dependency: a small method that is the only reason for a module dependency may be cheaper copied (priced by size) than depended on | The user: copying a method can beat dragging its dependencies | M / medium → report section built (D123); pricing a copy to come |
| Q65 | Depend on an interface: references a class's interface would serve, and the module dependencies narrowing removes | The owner: small hierarchical domain interfaces; narrowing parameters to them can cascade into removed module dependencies | S / high → built (D105); to measure |
| F10 | Value flow along call chains: for each call, where each argument comes from (a caller's parameter, a field, another call's result, a constant), followed back through the call graph to its origins | What a string parameter holds is known only from where it comes from: a vendor's UUID turned into a string, a human-readable code read from a row (F9 d, the owner). The same flow serves a middle man (arguments passed straight on, F2), feature envy and moving a method (Q35), copying a method instead of a dependency (Q37) and a narrowing move (Q66). Q75: an own light interpreter over ASM's core visitor (no new dependency; flow-insensitive per local, approximate) or ASM's analysis package (exact frames; a new artifact needing the owner's yes) | L / high → the read and the first report built (D109, ASM analysis approved, Q75); the other uses (F2, Q35, Q37, Q66) to come |
| Q66 | A narrowing move: replace a class by an interface in a user's references, priced per user, so the search weighs it against moves | Reward the narrowing in the search, not only report it (the owner) | M / high |
| Q20 | Alternatives show the vendor module's own delta and terms, not only the best three | R036: the expected target was outbid, invisibly | S / medium → done: the vendor's modules are always listed, cycles and freezes apart |
| Q5 | Tell an `*-api` module that is a vendor client layer from a contract module | The contract price fights the owner's plan there (R016) | S / medium: a run setting → done: list `apiModules` explicitly (docs/RUN-CONFIGURATION §5) |
| Q68 | **Package-subtree moves**: `PackageMoves` also offers a package with its sub-packages as one move | With Q67 alone a sub-package moving by itself pays its tie; the experts' moves take a feature's whole subtree (R050's two moves of one feature) | S / medium-high |
| Q69 | **A module's languages as a capability**: a class's language from its `SourceFile`; a module compiling no Kotlin main sources lacks Kotlin, priced through `processorWeight` | One Partly move (a two-class Kotlin library into a Groovy application) filled a slot in 44 consecutive runs | S / medium-low |
| Q70 | **A "label-only" mark** in the moves table and the Triage line: vendor and contract terms pay ≥ 85 % of the gain and the target holds none of the classes' users or partners | 98 of 185 assessed moves were label-driven: 36 Partly, 12 Disagree; the owner batches such tails rather than filing each | S / medium |
| Q71 | **Labels from content**: a class referring to two vendors or more is a bridge (foreign in any one vendor's module, replacing `vendor.class.<X> = core`); a neutrally named package whose classes reference one vendor's classes takes that vendor | R079: a vendor-only package under a neutral name counted as core and pulled a planner out of the vendor's module (Disagree; a private finding); bridges are configured by hand today (D100 lists them) | S / medium |
| Q72 | Ownership isn't vendor: the team term shouldn't pull a neutral class into its owners' vendor module | R079: a vendor-neutral export service went to a vendor module on the team term (−1000) alone (Partly) | S / medium |
| Q73 | Calibration: enable the rebuild term (D062) on the target; `consumerForbiddenWeight` above `dependencyWeight + consumerOutsideWeight` | Experts call hot-package moves "worth more than the delta says", yet the rebuild term was never set in a target run | configuration / medium |
| Q74 | Recent churn or an open ticket marks a move "defer" in the report | R079: a package days old, its ticket still landing, moved (Agree, file later) | S / low |
| Q75 | **Alternative implementations of one capability**: libraries doing the same job side by side (JSON, YAML, HTTP clients, LLM clients, the AWS SDK's HTTP transports), each with its direct users (classes, modules), who brings it transitively, and its megabytes per application; consolidating on one is a pull request per user module | The owner (Q87, Q88). The target, by imports: three HTTP clients written against (the framework's declarative client in 135 files over 9 modules, OkHttp 49 files in 4, the JDK's 7 files in 6), two more declared (Apache HttpClient 5, the SDK's Netty transport); two JSON libraries (176 files over 20 modules, 7 over 3). Category sources, offline first: a built-in catalogue, shared service-provider interfaces (`META-INF/services`: the SDK's HTTP transports all provide one), the POM's description (in the jar and the Gradle cache), the public API's vocabulary (TF-IDF over class names) for pairs outside the catalogue | M / high (expected): S for the catalogue, SPI and usage; the vocabulary similarity is the M → the report part built (D130): catalogue, service interfaces, POM descriptions, site summaries; the vocabulary similarity to come |
| Q76 | Typealiases from Kotlin metadata: a class's references through typealiases (parameters, properties) as edges | R036 and R085: moves that don't compile because a typealias defined above the target leaves no bytecode reference | S–M / medium |
| Q77 | Grails sources in the read: `grails-app/` classes' and Groovy views' references to the build's classes and libraries | F046's worktree check: a library the model thought unused is imported by two Grails applications; GSP imports were invisible in R085 too | M / medium |
| Q104 | **A failed compile of another repository stops the run**, or drops that repository's moves and marks its numbers unread | R092: the sibling repository's API application failed to compile (the read went on with what was compiled), so its classes' users vanished; one move split four classes out of that application on no evidence (Disagree), and the start cost's sibling terms fell by a fifth | S / high: a broken read looks like a real change |
| Q105 | **Entry points through library supertypes**: a class whose entry supertype (a health indicator) is reached through a library's abstract base counts as an entry point | R092: a health-indicator bean moved out of the shared library into one application, removing a field from every other application's health endpoint (Disagree); the configured supertype is the interface, the class extends the library's abstract class | S / medium |

## Next: capabilities

| # | Item | Why | Expected |
| --- | --- | --- | --- |
| SL1 | **Service providers as edges** (**built** as runtime ties for planned consumers, D186; applications' entry points not yet): a `module-info`'s `provides X with Y` and `uses X`, and `META-INF/services` files, as references from the service's users to its providers | R159: a library's image renderers are reached only through the module path, so a renderer module's split was credited to users who never reach it. Checked on Apache POI 6.0.1's sources (2026-12-26): the metafile packages `hemf` and `hwmf` (68 files) import nothing else of the scratchpad, and nothing in it imports them; the scratchpad's `provides ImageRenderer` and `DrawPictureShape`'s `ServiceLoader` are the only tie, and the OOXML slide renderer (`xslf.util.EMFHandler`) needs the whole scratchpad (521 files) for those 68. To build: the loading class reaches the providers for closures and consumers, not for module dependencies; a move carrying a provider carries its registration; a provider stops counting as unreferenced (D060) | S / high → actual S; value measured in R163 |
| SL2 | **SOURCE-retention annotations from the sources**: an annotation the class file drops still needs its class at compile time | R159: a move would have broken a module's compilation (an annotation with 8 users) | S / medium |
| SL3 | **Dead public API**: a public class no class of the build or any consumer reaches gains nothing from a move; list it as a deprecation candidate instead | R159: unreferenced classes drifted into a new module | S / medium |
| SL4 | **Library mode**: a published library's public packages as one consumer each by default, its tool modules closed, the split-package term on when every jar has a `module-info`; names fixed (no class changes package, packages move whole, module names kept; the owner, 2026-12-26) | R155–R161: four configuration lessons in a row for one library; the next library starts from them | M / high |
| RS1 | **Sharing a public target's runs** without bloating gda (POI's gist published 2026-12-26: https://gist.github.com/theaspect/7727921dc844c33cce0c59089f35a2cd): today a gist per target (the configuration without its local path, an editable markdown summary); later perhaps a separate public repository of runs (one folder per target: configurations, findings, patches, reports) and a script copying a run there with the private targets' privacy scan. Open decisions: Q131 (gist or repository), Q132 (committers' names in shared reports), Q133 (which reports) | The owner (2026-12-26): "we need a way to share config and finding without bloating the core repo"; 132 and 133 deferred, "но запомним на будущее" | S / medium |
| RS2 | **A reproducible run** (**built**, D187; the bundle's README with the POI gist): anyone reruns a shared study locally and gets the same recommendations. (a) The configuration names the target (`target.repository`, `target.commit`) and pins `historyUntil` (D134); gda checks the checkout's commit and says so. (b) The report's head states gda's version (the build's commit), the JDK, the target's commit and a fingerprint of the result (start and end cost, the moves' keys). (c) `--expect <fingerprint>` compares a rerun with the shared one and names what differs. (d) The shared bundle (RS1) carries a README: clone the target at the commit, take gda at its version, run, compare. Checked 2026-12-26: R164 run twice on one machine gave identical moves and costs (`threads` parallel scoring included) | The owner (2026-12-26): "идея что человек должен иметь возможность быстро воспроизвести исследование локально и получить те же самые рекомендации"; the format of RS1 is still open | S–M / high. Open: whether another JDK's bytecode changes reference counts (the target's toolchain usually pins it); a gda release to name (CI1) → actual S; R165 reproduced R164 and itself |
| A1 | **Apply a recommended move** (**built**, D189): `optimize --apply <n>` in a clean worktree: files moved, a new module's skeleton, build-file dependencies, service registrations; the rest as a checklist | The owner (2026-12-26): a proposed change applied by a command, so a study reproduces the change too | M / high → actual M; R167: on the 6.0.1 tree the same 78 file moves as the hand-made patch, the new module compiles from its skeleton |
| CI1 | **A CI build, releases only from tags** (**built**: the CI build D191, no action, Corretto by its hash; releases from tags D193): build and test on every push and pull request; publish a release (the `installDist` distribution as an archive) only when a version tag is pushed | The owner (2026-12-21), with the repository public: a broken master or a release by hand goes unnoticed; a tag makes a release deliberate | S / medium. Each action it uses is a dependency: pinned by commit hash, with the trust analysis first (global rules); the Gradle wrapper already pins its checksum; a JDK only from Amazon Corretto (the owner, 2026-12-26) |
| Q110 | **A project outside git**: run without the history terms (change frequency, teams, co-change, tasks), say so in the report, instead of a stack trace | Writing the quick start: a copied fixture with no `.git` stopped the first run with `git log failed`; a source export or a fresh copy has no history | S / medium: a first impression |
| M1 | Methods as atoms: split a class | A god class blocks every extraction it sits in (R018) | L / high → built as parts decided beforehand (D101): actual M; to measure |
| M2 | Extract, inline and split interface moves (D035, D041) | Dependency inversion where a move alone can't cut an arc | L / high → extract a contract built as parts (D106), split interfaces by clients (D104); inline still open |
| M3 | A lookahead search (two moves) | Joint gains greedy single moves miss, without a generator per case | M / medium: slower search |
| M5 | **An inversion through a service**: for a reference from the core into a plugin, propose the plugin publishing a service the core asks a registry for (a contract part, D106, without the class move); with a registry in the code, list those references as its candidates | R095: what the target architecture asks for, a registry call instead of an import, was no move; the moves gamed the price instead | M / high |
| M6 | **Boundaries priced per reference or per reaching file**, or no gain for a move gathering reaching files where the dependency already is | R095: 7 500 of 8 581 came from concentrating offenders (crossingArc 1 500 per pair against crossing 5 per reference) | S / high: a weight study first |
| M7 | **No attic**: `dragged` gains nothing for a move into a module the file has no references to or from; a file several applications carry and few use gets a new module of its own instead | R098: a source's throttle, the upgrade plan and the transitions parked in leaf modules no plugin reaches (disagreement 44) | S / medium |
| M8 | **Min-cut generator and "invert these imports" section** (GA5; part (a) **built**, D197: the report's *Cuts that free a consumer*, the entering references as the cut; (b) **built**, D200: each reference's kind read from the bytecode, the minor release's reach, the subtree's move with the classes moving along and the carried classes, the cuts in the fingerprint; pricing a class moving along against a cut stays open): per (core entry, plugin) pair, the least set of references to cut or invert; the source side as a move, the cut as M5's candidates | The search analysis (30-APPROACHES): the change row 39's experts asked for, which greedy can't express. Apache POI (R159, the owner 2026-12-26: "что нам нужно сделать чтобы это предложить?"): the best split found was by hand, ten references from the shared code into HSSF whose cut takes an .xlsx user from 1 009 to 566 of `poi`'s classes, then HSSF as a module. Greedy can't find it: a cut alone changes nothing at module level, and HSSF's move alone is held back by those ten references, so the candidate is the pair, cut plus the sink side relocated. Parts: (a) S, a diagnostic: per consumer and package subtree, the references holding it in the closure and the classes their cut frees (`--try cut:<packages>`); (b) M, the generator: Dinic over atoms, the source a consumer's entries, the sink a subtree; a reference's capacity by kind (a static helper call cheap, a type in a public signature dear, a public exception name dearer still, an inlined constant free), an atom's its move price, so moving a class into the core competes with cutting its references (the agent's palette verdict); a new term `cutReferenceWeight` per kind. A published library's names are fixed (the owner, 2026-12-26: "это старый публичный пакет и мы не можем менять названия классов и пакетов"): a reference in a body has compatible cuts (a delegating static, a default method, a new interface on the old class, a lookup by name), a type in a public signature only a major release; the report says which cuts a minor release can ship. On POI five of eight groups were minor-compatible, three need 7.0 | M / high |
| M9 | **Net moves** (**built** as chain lines per move, D170; actual S; the lookahead not built): a chain of moves of one file reported once, at its destination; a two-move lookahead on the top candidates (M3, local) | R098 moved one file twice; rows 36, 38 | M / medium |
| M10 | **Roles per file** (DM7): imports a layer may not make (`layer.<module>.forbid`), priced like a misplaced file; roles proposed from imports (**built** as `forbid.<name>` and packages in `apiModules`, D175; roles proposed from imports not built) | The approaches analysis: separates "move the callee down" from "the callee belongs up" (row 43) | S–M / high |
| M4 | Calibrate weights on the assessments | Agree/Disagree verdicts are labels: fit the weights that agree most | M / high, once enough runs are assessed |
| L1 | **Repositories as a level** (built: D087; a run on the target and its sibling pending) above modules: a team's builds read together, one importing modules of another as published artifacts (coordinates matched to the other build's modules) | A team has several repositories; a sibling imports some of the target's modules, and holds copies of its classes. Today the sibling is a planned consumer seeded by hand from its sources | L / high. Must keep what the copy and inlined-constant work found (Q58): copies across repositories recommended for merging, enum `.name` uses as ties |

## Next: search and graph algorithms (to investigate)

Today: the cost is Newman's directed modularity (unnormalized, a Reichardt–Bornholdt resolution per level) plus the
penalty terms; the search is greedy local search (hill climbing: the best single move, repeated); cluster moves come
from connected components; package cycles from Tarjan's strongly connected components (a report section only). Each
item below is an alternative to investigate, not a decision: first a synthetic experiment (an **E** entry: planted
packages and modules, the greedy result as the baseline, final cost and recovered partition compared), then a run
on a real target with its moves assessed. A library needs the dependency analysis first (CLAUDE.md §Dependencies);
an own implementation is preferred for anything small.

| # | Item | Why | Expected |
| --- | --- | --- | --- |
| GA1 | **Leiden for cluster moves** (D032 deferred it): communities inside a group instead of its connected components | Components take anything connected, so one shared helper fuses two features into one cluster; Leiden finds dense, well-connected sub-communities (Louvain can return disconnected ones) | M / medium: better cluster candidates; measure how many cluster moves the agents Agree with, against components |
| GA2 | **Louvain, multilevel**, as a reference optimum for the modularity term alone | Shows how far greedy single moves stop from what modularity could reach, and whether the gap matters once the penalty terms count | S / medium: a benchmark in `./gradlew experiment`, not a replacement |
| GA3 | **Kernighan–Lin / Fiduccia–Mattheyses** passes: move each atom once (locked after), accepting worsening moves, keep the best prefix of the pass | Minimum-cut partitioning (from circuit layout: the least "traffic" between blocks); escapes the local minima greedy stops in, the joint gains M3 targets with a lookahead | M / medium-high: compare final cost and agreed moves with greedy; `Layout`'s incremental deltas already fit it |
| GA4 | **Simulated annealing or tabu search** | The same goal as GA3, stochastic; needs a fixed seed for reproducible runs, and a report that explains a chain holding worsening steps | M / low-medium: only if GA3 leaves gains on the table |
| GA5 | **Max-flow / min-cut for extractions** (Edmonds–Karp or push–relabel; capacities from the cost terms) | "What is the least to cut so a planned consumer's classes stop reaching what it may not load, or an application stops dragging a library": a minimum cut answers it exactly, where consumer moves search greedily | M / high: a candidate generator for consumer and application moves, checked against `ConsumerMoves` on a real run |
| GA6 | **Multilevel partitioning (METIS-style: coarsen, partition, refine)** for a layout from scratch | A green-field proposal shows the structure the model wants; gda's moves stay incremental, one pull request each | L / low: a reference picture, not pull requests |
| GA7 | **Label propagation or spectral clustering** as cheaper community detection | Near-linear time on large builds; compared with GA1 on the same groups | S / low: only if GA1 is too slow |
| GA8 | **Min-cost flow** | Checked whether any term maps to a flow problem (dependency direction, library weight); none obvious yet | S / low: a note, until a term needs it |

## Next: decomposition methods to investigate (the owner, 2026-12-19)

How others decompose a system into modules, and what gda could take from each: a signal, a cost term, a move
generator or a report check. The effect-based decomposition comes first: it was read (2026-12-19) and fits what gda
already reads. The one-line summaries of the other methods are **from memory, unverified**: reading the source is
each item's first step, and its row records what it turned out to say.

### ED1: effect-based decomposition (read)

Source: Alexey Zhidkov, "A rational approach to decomposing systems into modules or microservices" (in Russian,
2023-04-15, https://azhidkov.pro/posts/23/04/ergonomic-decomposition/; his JPoint 2023 talk). It cites
Tyszberowicz et al., "Identifying Microservices Using Functional Decomposition", for a similar approach.

- **The model.** A system is **operations** (endpoints, jobs), **resources** (tables, message topics, external API
  clients) and **effects** between them: an operation **reads** a resource (SELECT) or **writes** it (INSERT,
  UPDATE, DELETE). In code: operations are service methods, resources entities and repositories, effects repository
  calls.
- **Why.** A resource is a global variable: every module touching it shares *common environment coupling*. Keep
  that coupling inside one module. Writes couple more than reads: concurrent writes need ordering.
- **A good clustering:** no cycles between clusters; **every write effect inside one cluster**; reads across
  clusters few; each cluster easy to name.
- **The algorithm**, repeated until nothing changes:
  1. each unclustered resource with the operations that touch only it, write only it, or read it as their main
     resource;
  2. any unclustered element connected to one cluster only joins it;
  3. two unclustered resources sharing an operation join as one when "deleting one makes the other meaningless";
     an operation that both reads and writes a group counts as writing it.

  Operations touching several clusters are decided last: their own cluster, the cluster of the actor that calls
  them, or the clusters merged, by a score of **crossing reads + 2 × crossing writes** (lower is better), each
  option checked by naming: a low-level name means pathological decoupling, no name means a god object. When no
  option works, change the design: split a resource by columns, decouple a write through a queue, copy a read-only
  resource.
- **Its limits** (the author's): needs a clear picture of the system; tried on projects up to about one
  person-year; fits stateful systems with rich state rules, not stateless ones such as compilers.

What gda has: tables with their entity's module and the modules whose repositories or queries reach them (D084, the
report's *Tables* section); entry points (controllers, jobs, listeners); repository-to-entity ties. What it lacks:

| # | Item | Why | Expected |
| --- | --- | --- | --- |
| ED1a | **Read and write effects**: each repository method and `@Query` classified read or write (method name `save`/`update`/`delete`…, SQL verb), and each call from an operation's reach to it (**built**, D176: per calling class, by method name and SQL verb) | The effect diagram's edges; today a table's users are counted with no direction | M / high: the input every other ED item needs |
| ED1b | **The effects report**: per table, the modules writing it and the modules reading it; tables written from two modules first; the score reads + 2 × writes across module bounds (**built**: the *Effects on tables* section, D176) | A checkable claim per table ("written from three modules"), cheap pull requests where one module should own the writes | S / high, after ED1a |
| ED1c | **An effects cost term**: crossing reads + 2 × crossing writes (weights as settings, default 0) (**built**, D177: `effectReadWeight`, `effectWriteWeight`) | Moves that gather a table's writers into one module, which the class-reference terms don't see (a repository call is one reference like any other) | M / high: the CLAUDE.md checklist for a new term |
| ED1d | **An effect-cluster move generator**: the article's three steps as candidate moves (a table's writers and its entity into one module) (**built**, D178: an entity with its repositories, tables with the same writers) (closures in its module added, R145) | Joint moves greedy single moves miss (like `ConsumerMoves`); compare with cluster moves (GA1) | M / medium |
| ED1e | **Agent naming check** in the assessment: a cluster the agent can't name, or names only technically ("read notifications"), is Partly | The article's naming test, which no cost term can compute; it fits the agents' role | S / medium: a line in the gda skill |
| ED1f | **Data flow through tables**: the effects as a directed graph, a write class → table, a read table → class; cycles between modules through the database (A writes a table B reads, B writes one A reads), and module dependencies only the data makes (a reader of a table another module writes depends on it at run time), reported beside the class-reference cycles | The owner (2026-12-20): the class graph is directed by compile-time knowledge, a read and a write are one edge there; the data's direction is another coupling, unseen by the cycle and layer terms | S–M / medium: the effects are read already (D176) |
| ED1g | **Raw SQL as effects**: `JdbcTemplate`, prepared statements, native queries; the SQL strings' verbs and tables, like a `@Query` | A target's code reaching tables past the repositories (13 files on the Gradle target, most in one service's data module): unseen by ED1a | S / medium |
| ED1h | **Tables tied to each other**: foreign keys in the migrations, tables joined in one query, tables written in one transaction (`@Transactional`); the article's step 3 (deleting one makes the other meaningless) as aggregates, a tie like a subtree tie | The effects price each table alone; an aggregate split over two modules is the costlier mistake | M / high |
| ED1i | **Schema ownership**: which module's migrations create and alter each table (one migration module for all on the Gradle target: then the history of its change sets by the modules whose code they serve) | Extracting a module as a service needs its tables' migrations to go with it | M / medium |
| ED1j | **Effects on a Python target and on files**: SQL strings and ORM models in Python; files and caches as resources (a cache directory, a verdicts file) | The other two targets have no repository interfaces: ED1 sees nothing there | M / low |
| ED1k | **Shared core types first**: the classes of a module that many of its feature areas use (ids, enum dictionaries, base types), found by how many of the module's clusters reach them, as one move down into a core module, so feature modules can leave above it without cycles (**built** as recast by the owner, Q120, D180: the module stays the core, its weakly coupled clusters leave above it) | R144–R145: every way out of the domain module for the job classes ran through shared base classes and closed a cycle | M / high: the precondition of the owner's split |
| ED1l | **Writers with their table**: classes writing only one table cluster (the article's operations touching only it) move with its entity and repositories (**built**, D180) | R145: an entity with its repositories gains nothing from the effects term while its writing services stay behind | S–M / high |

### DM: other decomposition methods (from the owner's list; summaries unverified)

| # | Method | What gda could take (to check) | Expected |
| --- | --- | --- | --- |
| DM1 | **Package principles** (Robert Martin): REP, CCP, CRP, ADP, SDP, SAP | CCP is co-change (built); CRP: classes used together; ADP: no module cycles; SDP and SAP as metrics: instability I = Ce/(Ca+Ce), abstractness A, distance from the main sequence D = abs(A + I − 1) per module | S / high: plain metrics for `Metrics` and the report |
| DM2 | **Parnas's criteria** (information hiding, 1972) | A module hides a design decision likely to change: change history and co-change as the signal (built); the report could name each module's "secret" (what changes inside it only) | S / medium |
| DM3 | **Volatility-based decomposition** (Juval Löwy, *Righting Software*) | Decompose by what changes, not by function: change frequency and co-change clusters as module seeds; his layers (managers, engines, resource access, resources, utilities) as a direction rule | M / medium |
| DM4 | **Structured design** (Larry Constantine; with Yourdon) | Coupling kinds (data, stamp, control, common, content) and cohesion kinds; common coupling = shared global state, the same idea as ED1; classify references by kind from the bytecode | M / medium |
| DM5 | **Composite/structured design** (Glenford Myers) | Module strength and coupling scales, the same family as DM4; a check against gda's terms | S / low |
| DM6 | **Layered architecture** | A declared layer order and violations of it: a direction rule like vendors (penalty per upward reference) | S / medium: a setting → **high** after R098: with the larger terms off, 16 of 25 moves shuffled files between one label's layers on modularity alone (disagreement 43) → **built** (D153, `layers`, `cost.upwardWeight`); actual S. Measured (R103): no file moves up to its users any more, and an unlisted module on top closes the escape R101 found; moves down the order, and up to drop the file's own upward import, remain |
| DM7 | **Clean architecture** (Robert Martin) | The dependency rule (inner circles know nothing of outer ones): entities and use cases free of frameworks; check framework imports per module | S / medium |
| DM8 | **Hexagonal architecture** (Alistair Cockburn, ports and adapters) | Vendor and infrastructure code as adapters behind ports: gda's vendor and contract terms are close; check a port per adapter | S / medium |
| DM9 | **Screaming architecture** (Robert Martin) | Top-level packages named after the domain, not the framework: a report check on package names | S / low |
| DM10 | **Feature-based decomposition** (package by feature) | Feature scatter is built (task ids in commits, `taskModules`); compare package-by-layer against package-by-feature trees | S / medium |
| DM11 | **Component decomposition** (Simon Brown, C4) | Package by component: a component's public interface and its hidden implementation; the "public, only their module uses them" section is close | S / low |
| DM12 | **Domain-driven design** (Eric Evans) | Bounded contexts and aggregates (a consistency boundary: one aggregate written by one module, as in ED1); the context map as a picture of module relations; the ubiquitous language as a naming check | M / high: overlaps ED1 |
| DM13 | **GRASP** (Craig Larman) | Information Expert (methods to move, built), Creator, Controller, Low Coupling / High Cohesion, Pure Fabrication, Indirection, Protected Variations: which are checkable from bytecode | S / medium |
| DM14 | **Object Design / responsibility-driven design** (Rebecca Wirfs-Brock) | Roles, responsibilities and collaborations: role interfaces (alike classes, built) and stereotypes per class | S / low |
| DM15 | **Object Thinking** (David West) | Objects by behaviour, not data: data classes with logic elsewhere (anemic models) as a report check | S / low |
| DM16 | **OOSE** (Ivar Jacobson) | Use-case driven, entity / control / boundary classes: a stereotype per class from its references, and use cases from entry points | M / low |
| DM17 | **OORam** (Trygve Reenskaug) | Role modelling: collaborations as role models; overlaps DM14 and DM18 | S / low |
| DM18 | **Data Context Interaction** (Reenskaug, Coplien) | Data objects separate from use-case contexts that cast them in roles; contexts from entry points | M / low |
| DM19 | **Lean Architecture** (James Coplien) | Domain structure (what the system is) apart from behaviour (what it does, DCI); overlaps DM12 and DM18 | S / low |
| DM20 | **Object-Oriented Software Construction** (Bertrand Meyer) | Design by contract, abstract data types, the open-closed principle: contracts as a signal (contract modules are built) | S / low |
| DM21 | **Rational Unified Process** | Use-case driven, the 4+1 views: a process more than a decomposition rule; likely nothing to compute | S / low |
| DM22 | **Righting Software** (Juval Löwy) as a whole | The method behind DM3: its layer rules and "decompose by volatility" with examples to test gda's terms against | S / medium |

## Next: new uses (the owner, 2026-12-19)

### PY: Python projects

The owner has a Python project to analyze. gda's reader is JVM-only (the Gradle Tooling API, bytecode), but the
optimizer, the cost terms and the reports work on a language-neutral `Problem` (atoms, groups, edges, users): a
Python project needs a reader that builds one, and nothing past it changes. A gain on the way: reading Python
needs no build, so nothing of the project runs (gda runs a Gradle build's scripts today).

| # | Item | Why | Expected |
| --- | --- | --- | --- |
| PY1 | **The structure**: distributions (each `pyproject.toml` / `setup.cfg`, a workspace's members) as modules, packages as groups, modules (files) and their top-level classes and functions as atoms; edges from `import` and `from … import` statements read with the standard `ast` module, without executing anything | The `Problem` the optimizer needs; relative imports, `__init__` re-exports and `TYPE_CHECKING` imports handled | L / high → **done** (D147): actual M / high (R093: 129 files read in a second, the search in 1.4 s) |
| PY2 | **Declared and used dependencies**: `[project.dependencies]`, lock files (`uv.lock`, `poetry.lock`, `requirements*.txt`) against what the imports use; sizes from installed distributions when a virtual environment is given | The library terms and the declared-but-unused report, as for Gradle | M / medium |
| PY3 | **Entry points and frameworks**: `[project.scripts]`, `__main__`, web routes (FastAPI, Flask, Django URL configurations) and task decorators as entry points | Applications and their reach, dead code | M / medium |
| PY4 | **Tests as fixed users**: `tests/` and `test_*.py` modules, pytest fixtures (`conftest.py`) | A test moves with its code; tests reached by a change (the rebuild term) | S / medium → **done** with PY1 (D147) |
| PY5 | **History, teams, co-change, effects**: the git readers are language-neutral already; repository and ORM calls (SQLAlchemy, Django ORM) as read and write effects for ED1 | Reuse | S / medium, after PY1 |

The owner's project (Q114, read 2026-12-19, its sources only): one distribution, Python 3.12 or newer, standard
library only (no dependencies, no lock file), about 115 source files in 13 subpackages, 73 test files in a flat
`tests/`, a `__main__` entry point, its own `http.server` viewer, sqlite storage, native code in git submodules
(not Python), one author. So: the module level is the top-level subpackages (a setting: which package depth is
a module), PY2 has nothing to weigh, PY3 needs no framework, the team terms say nothing; layering, cycles
between subpackages, dead code and co-change are what it can show.

| # | Item | Why | Expected |
| --- | --- | --- | --- |
| PY0 | **How to parse** (Q116, decided: D146): one standard-library script gda ships, `ast.parse` only, JSON out, behind a `PythonParser` interface; run by the system Python now, by GraalPy inside the JVM if gda is distributed without a Python | The system Python needs no dependency and parses the project's own grammar; the same script under GraalPy keeps one parser when the runner changes | S / high → decided; the GraalPy runner waits for a distribution need (its dependency analysis then) |
| PY7 | **Local imports apart**: an import inside a function is a deliberate deferral (the usual way around a circular import); count it as a dependency of its own kind, shown apart, weighed apart | R093: most imports on the start's module cycle were local | S / high → **done** (D149): actual S |
| PY8 | **Module cycles in the report and the cost**: a report section with each cycle and the imports closing it; a term per dependency on a cycle, so moves that break one win | R093: one cycle held eight of twelve modules, only logged | M / high → **done** (D150): actual M; to measure on a run |
| PY9 | **A flat layout's history**: packages at the project's root, not under `src/`, get no history key | The history keys only `src/` files | S / medium → **done**: `Git.pythonPackages` keys a file under one of the project's packages by its own path |
| PY10 | **Skip the JVM-only source scans** (inlined constants, copies) on a Python project, and vendored trees (`third_party/`) | R093: 16 s of 18 went to scanning for Kotlin constants in a tree of native submodules | S / low → **done**: the inlined-constants scan skipped on a Python project |
| PY11 | **Assess R093** with an agent of the project's context, then tune: the defaults were made for JVM builds (moves into the root package, `__init__` files moving) | The first run is untuned and unassessed | S / high |
| PY12 | **A package's `__init__.py` stays in its package**: a reference from every file to its package's `__init__` and each ancestor's (Python runs them on `import pkg.mod`), so it is never unused and moving it costs the references; never dead code | R095: eight moves of docstring-only `__init__` files (dragged −21 each), all Disagree; R096 (pinned by configuration): all gone | S / high → **built** (D154): references and a pin, since references alone let one move (R099); actual S, value high: R102 no `__init__` move, nothing else changed |
| PY13 | **Dynamic imports** (**built**, D157; actual S, value high: R107 the transitions stay): `importlib.import_module` over a list of dotted names (a plugin list) as references | R095: the plugins' manifests looked unused; their list is the build's one place naming them | S / medium |
| PY14 | **Unused imports** as findings: an import whose bound name is never used | R095: two unused imports held two plugin → plugin dependencies, 3 000 of the start cost, invisible in the report | S / high |
| PY15 | **A merge-proof cycle measure**: the references a cycle needs (a feedback arc set's weight) rather than the arcs, or no gain for a move that merges modules on a cycle | R094: merges escaped the cycle term | M / medium |
| PY16 | **Python file splits** (**built** as cohesion and upward-import splits, D158–D159; actual M; measured R112–R115: the cohesion split leaves the two files whole, the import split moves a plugin's command function to its plugin; splits by users still open, PY16c): a file's top-level functions and names as parts (M1 for Python), by cohesion (those sharing no name and calling each other not at all) and by users (those used by different modules: a settings catalog used by three layers apart from its page used by one); needs references per function | R103, R111: two Disagree moved a whole file where the right change moves part of it (a catalog into the core, a summary and its one import out of the store) | M / high |
| PY17 | **`dragged` per file for Python**: Python loads the files it imports, not a module's every file, and a program ships whole; count only files an application's imports reach, or leave the term off | R103 assessment (moves 10, 11, 19), R108: off, three attic moves gone | S / medium |
| PY16c | **A file split by its users** (**built**, D161, D162; actual S–M; measured R118–R122: the settings catalog part moves to the core and the page stays, with `upwardWeight` 20 and the page pinned) (Extract Class): the functions and data used from a lower layer (a settings catalog: three layers) apart from those used by the file's own layer (the page drawing it), shared data going with the lower part | R111's assessment names the parts of two files (the settings page, the installer); R115 pins the page meanwhile | M / high |
| PY18 | **References by name** (**built** for `getattr`, D166; actual S; measured R124: the command parts' moves now close a cycle and stop; command lines in data open): `getattr(module, name)` with a literal or a name from a table, and command lines in data (`["orders", "export"]`) naming the project's functions | R115: a command reached that way looked free to move (disagreement 47) | S–M / medium |
| PY19 | **A split part's report lines** (**built** for the tests line and the triage, D167; actual S; the callers' "0" was PY18's) (its callers, the tests to change, dead code) counted for the part, not the whole file | R117's assessment: a part listed as "only tests use" and "0 callers" while the core called it by name and the tests counted were the file's | S / medium |
| PY20 | **A part's closure over module-level code and its users' siblings** (**built**, D164–D165; actual S–M; measured R123–R124: the catalog part takes its builder, constants, sections and when-applies table): a part holding a module-level name takes the statements assigning or rebinding it (a merge of the plugins' declarations at import) and what they call, the constants its literal reads, and the members the part's other users read beside it | R122's assessment: the catalog part, moved alone, would refuse every plugin's setting; its sections and two constants stayed behind | S–M / high |
| PY21 | **A function split by its statements** (**built** as a report, D172; actual S–M; measured R127: the summary's lines as the owner's fix names them) (Split Phase): a function whose one upward import serves some of its statements (a dict's models list) becomes two, the upward half beside what it imports | R122's assessment: the data folder's summary should keep the folder's facts and give the models list up, not move whole | M / medium |
| M11 | **Cut an import instead of moving a file**: for a file whose only upward reference is one name (a constant, a table entry), propose moving that name down or passing it in, as a move kind | R103, R120: a ground file escaping its one upward import (urls → the store for one constant); D160 stops the move, nothing proposes the cut | M / medium |
| M12 | **Module knowledge at package level** for a one-module build: `layers` over packages, the cycle term over package cycles, `displacedWeight` and `liftedWeight` counting packages (**built**, D173; actual S–M; measured R131–R133: with package layers and resolution 1 at packages, R129's 20 moves to 8–10, Agree 0 → 1) | R129 on gda: 17 of 20 moves Disagree, the module terms that carry a package's role don't reach packages inside one module | S–M / high |
| M13 | **A composition root attracts nothing**: references from an entry point or a class calling many analyses (a command) don't pull their callees into its package | R129: seven analyses moved into the command package | M / medium |
| M14 | **A cluster move against existing packages**: a new package only when it beats moving the cluster into the best existing one (a single file into a new package built, D174) | R129: two new packages gaining less than their listed alternatives | S / medium |
| SB1 | Chain lines (D170) compare the net change at the move's level, not the module's (**built**; actual S: R130's chains and *Net result* show the package moves) | R129: at package depth every chain said "nothing moves" | S / bug |
| SB2 | Configuration keys: skip comments (**built**: a small lexer blanks comments, strings kept; actual S) | R128: an example in a doc comment read as an undefined key | S / bug |
| SB3 | Library use density: annotations aren't calls (**built**: listed apart under the table; actual S) | R128: nullability annotations counted as 2 770 methods' use | S / bug |
| SB4 | *Public, but only their module uses them*: left out in a one-module build; test idioms: one row per rotation (**built**: the section left out with one module; the strongest rotation stands for the others; actual S) | R128: 72 of 73 classes; one idiom three times | S / bug |
| SB5 | *Layers at the start* reads packages when `layers` names them (**built**; actual S) | R132: the section said nothing goes up while the term counted ten references | S / bug |
| SB6 | Plain metrics at package level in a one-module build: packages, package arcs and cycles, upward references (**built**; actual S: R138 shows R135's refactoring as packages 10 → 11, cycle arcs 2 → 0, upward references 4 → 0) | R135: every module-level count 0 before and after a refactoring that removed a cycle and four upward references | S / medium |
| SB7 | A project outside git: skip the history read with a note instead of aborting (**built**: the optimize run reads no history outside a git work tree and says so; actual S) | R135: a copy without `.git` failed at `git log` | S / bug |
| PY22 | **Command lines kept as data** (**built**, D171; actual S–M; measured R127: the job list's five commands seen, report-only): a tuple of strings naming a command table's key path refers to what the entry reaches | R115, R123: a job list starting commands by their command line | S–M / medium |
| PY23 | **A Split Phase's parameters and callers' keys**: the local variables crossing the split listed as the new function's parameters; which callers read which entries of a returned dict, as the evidence; the function's one caller as the home when it sits where the import goes | R127's assessment of two Agree rows | S / medium |
| PY6 | **gda as a GraalVM native image** (separate from Python) | One binary, fast start; the Tooling API and ASM need reflection configuration | M / low |

### MG: planning a migration to a newer stack

The owner's target can't move to a newer Java, its web framework's next major version and its DI framework's next
major version, because of old code; some of it can probably be deleted. Planning that is a graph task: what blocks
each module, what to delete first, in which order modules can move, and what to isolate so the rest moves now.
Related: the deferred web study of a framework's migration (§Deferred), plan Q87 and Q100 (versions), Q91
(`@Deprecated`), GA5 (min-cut), the dead-code report. The target's own umbrella item for a cleanup before the
upgrade (read-only, private) is the first evidence to read.

| # | Item | Why | Expected |
| --- | --- | --- | --- |
| MG1 | **A stack profile** (a run setting or a resource file): what the target stack removes, renames or breaks: package renames (`javax.*` → `jakarta.*`), removed classes and annotations, plugin and bean-definition APIs, the minimum Java version, per library the first version supporting the target | The blockers have to be named before they can be counted; a profile per migration (framework X major N to N+1), shared like `alternatives.tsv` | M / high: the input of MG2–MG5; its facts checked from release notes (unverified until read) |
| MG2 | **Blockers per class and module**: references from the bytecode (and the Groovy and GSP sources, plan Q77) to what the profile names, counted per class, package, module | Where the work is, in numbers a team can plan with | M / high |
| MG3 | **Libraries that pin the old stack**: in the resolved graph, the libraries (direct and transitive) with no version for the target, and what declares them | Libraries block a migration as often as code; the graph shows which declaration to change | M / high |
| MG4 | **Delete first**: dead code and `@Deprecated` code (Q91) that holds blockers, ranked by blockers removed per class deleted | The cheapest step, and what the owner expects ("probably get rid of it") | S / high, from the dead-code report |
| MG5 | **Waves**: modules in a dependency order that can move once their dependencies have; for what can't move yet, a minimum cut (GA5) isolating its blockers into one module (a strangler), so the rest moves now; per wave the classes and references to change and the tests covering them | The migration plan itself, as reviewable steps, each a pull request or a few, assessed by agents like moves | L / high |
| MG6 | **A dual-stack check**: modules another repository loads under a different framework version (the sibling's newer DI framework, B001) as a constraint on the order | A shared library must load in both stacks until both move | S / medium |

Target versions (Q115, the owner): **the latest possible** of each, so a stack profile is written against the
newest releases when it is made, each version confirmed then from its release page (unverified until read), and
the plan says which constraint stops short of the latest (a library with no compatible release, a dual-stack
module). The target's cleanup umbrella item stays the first evidence to read (read-only, private).

## Next: checking in practice

| # | Item | How | Expected |
| --- | --- | --- | --- |
| K1 | **A skill for the whole cycle** (written: `.claude/skills/gda`, D088; `gda analyze test-times`; first use pending): setup (an empty run, the people and repositories, a first assessment, questions that write the configuration) → run, assess, tune → implement the moves the assessment fully agrees with, each by an agent in the modified repository's context, in a detached worktree, measured before and after (structure metrics, tests and their times) → an anonymized pull request to gda with the statistics, the decisions and the proposed improvements | Anyone can run the cycle on their own build; what it learns comes back anonymized. It reads source code, so it must run so the code can't leak (Q57) | M / high |
| P1 | Measure a finding as a real pull request (**deferred** by the user, 2026-12-06: first F001, when they say so) | With the user's consent: apply it in a detached `git worktree` of the target (no branch, no commit), build and test, run `--metrics --baseline <main> --metrics-file <own>`, compare with the optimizer's prediction ([procedure](../../../docs/VERIFYING-A-FINDING.md)) | S / high: the first check of the metrics and the model against a real change |

## Deferred

| Item | Why deferred |
| --- | --- |
| A web-search study of a framework's major-version migration, for a target's blocker | The user, 2026-12-06: later |
| Splitting third-party libraries by what a module uses of them | Earlier: later |
