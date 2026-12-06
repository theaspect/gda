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

## Next: signals

### From git (cheap: the history is read already)

| # | Signal | What it finds | Use | Expected |
| --- | --- | --- | --- | --- |
| G4 | **Code age**: each class's last change | Stable code (cheap and safe to move) vs. churning code | A report column; moves of stable code count as safer | S / low: mostly explains |

### From CI (GitHub Actions history through `gh api`)

| # | Signal | What it finds | Use | Expected |
| --- | --- | --- | --- | --- |
| C1 | **Real test time per module**: job and step durations, test-report artifacts | A rerun suite costs its seconds, not 1: an 11-minute suite and a 5-second one differ | The rebuild cost and `suitesPerChange` in CI minutes | M / high. **Waiting on data:** the real CI logs show each module's test outcome (from cache, run, no source) but not its time; the job summary lists only the 20 slowest specs; full reports are uploaded only on failure. The one-step CI change that publishes seconds per module (a private finding) is ready, checked in a worktree on the target's own test reports (2026-12-06); it waits on the owner's pull request |
| C3 | **Flaky and failing tests** over the run history | Unreliable suites | Ranks findings; a risk next to moves touching them | M / medium: needs test reports per run |

(Local `build/test-results` of a developer's checkout hold partial runs only: not a source for C1.)

### From the build

| # | Signal | What it finds | Use | Expected |
| --- | --- | --- | --- | --- |
| B2 | **Classpath clashes** | One class in two jars, two versions of one library | A report section | S / medium: found one live clash in a sibling already |

### Deeper in the bytecode

| # | Signal | What it finds | Use | Expected |
| --- | --- | --- | --- | --- |
| K3 | **Public but module-local** | Members and classes only their module uses | Findings: make them `internal`/private | S / medium: many small findings, no move |

### Schema and configuration

| # | Signal | What it finds | Use | Expected |
| --- | --- | --- | --- | --- |
| S2 | **Configuration keys** (`@Value`, `@ConfigurationProperties` ↔ YAML) | Whose setting it is; settings nobody reads | A report section | S / low |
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
| Q1 | Assess R017–R020 with an agent, through the triage file (D072); R021 done (4/2/2 on its 8 new moves) | The team, consumer, copy and coupling terms are unassessed; their weights are guesses | S / high: the only check on four new terms |
| Q2 | ~~A constants-only class travels with its package or file~~ done with Q6 (D075) | Pinning it (D060) leaves inlined constants behind: the moves don't compile (R016) | S / high: turns non-compiling findings into ready ones |
| Q3 | Prefer an existing vendor module to a new single-user one | Three Partly verdicts in R016 | S / high → `newModuleWeight` (D078); actual S / high: module arcs stay at 137 (151 without), vendor parsers end in vendor modules (S006) |
| Q4 | See test fixtures extending a moved class, Kotlin `internal` across the new bound, re-exports through a removed module's `api(...)` | Ready findings needed extra steps for each (R016) | M / medium |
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
| Q19 | The dropped-moves table names a cycle (and the arc forming it) instead of "a pin or a frozen module" | R036: three agreed moves mislabelled; each waited for a package past the budget | S / medium → done: `Layout.violation` names a pin, a frozen module or the cycle's path |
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
| Q33 | An application's closure from its build file's project dependencies too, not only its code's references | R050: a move to shrink a stub application's reach removed nothing (its build file declares the library) | M / medium |
| Q34 | Extension points: core classes knowing several vendors; core contracts vendors stub | The owner's target: a vendor-neutral core, vendor implementations holding everything vendor-specific, no contract forcing a vendor to implement what it doesn't need | S / high → built (D100); actual S / high: lists the multi-vendor core classes the owner means (R053). The split: M1b |
| Q35 | Move-method candidates: a method only one other class calls (and working on that class's data) moves into it, what it called becoming private | The user: moving a method to its one caller and making the callee private narrows both | S / medium |
| Q36 | Constants: merge equal constants held in several places, split a constants holder by its users | The user: constants too, merged and split | S / medium |
| Q37 | A copy instead of a dependency: a small method that is the only reason for a module dependency may be cheaper copied (priced by size) than depended on | The user: copying a method can beat dragging its dependencies | M / medium |
| Q65 | Depend on an interface: references a class's interface would serve, and the module dependencies narrowing removes | The owner: small hierarchical domain interfaces; narrowing parameters to them can cascade into removed module dependencies | S / high → built (D105); to measure |
| F1 | Repeated switches ([Fowler](https://refactoring.com/catalog/replaceConditionalWithPolymorphism.html)): `when` over one enum or type in several places, each a copy of the case list | The owner (Q74); the enrichment gate's four copies of one list, one drifted | S / high |
| F2 | Middle man ([Fowler](https://refactoring.com/catalog/removeMiddleMan.html)): a class whose methods mostly forward to one other class | Removing it can shorten a chain of module dependencies (Q74) | S / medium |
| F3 | Inline class ([Fowler](https://refactoring.com/catalog/inlineClass.html)): a tiny class with one user, folded into it | Fewer atoms crossing modules (Q74) | S / medium |
| F4 | Extract interface ([Fowler](https://refactoring.com/catalog/extractInterface.html)) for narrowing: members many users of a class share and no interface declares, proposed as a new small interface | The owner: one such interface was introduced for a client id; D105 only finds existing ones | M / high |
| F5 | Shared test fixtures and test DSLs: test classes repeating the same setup idioms (the same services driven in the same order, the same stubs); where a spec base already offers a DSL to a few specs, the other specs doing the same by hand migrate to it; repeated helpers inside such a base (one per entity, the same shape) fold into one. The same signals as F8 over test code | The owner (Q72 b): tests deserve a DSL too; the target's pipeline spec base is one (upload a file, run the pipeline, populate reference data, assert the results), used by 6 specs, its populate helpers about 28 lines each and alike | M / medium-high |
| F11 | Alike classes with no common type ([Extract Superclass](https://refactoring.com/catalog/extractSuperclass.html), [Extract Interface](https://refactoring.com/catalog/extractInterface.html)): classes sharing a name suffix and most of their members (name and type), with no supertype in common, get a proposed standard interface of the shared members; near-names that mean the same (a total of lines, a total of employees) shown as candidates to align. Also classes that already share an interface but repeat members it lacks: the shared members pulled up into small role interfaces ([Pull Up Field](https://refactoring.com/catalog/pullUpField.html)), and a method mirroring the fields one to one (each field written under its key) shown as derivable boilerplate (F8). Needs the read to keep classes' declared members with types | The owner: many statistics classes are alike, each implemented its own way; job parameter classes repeat the same parameters though an interface exists. Measured: 88 job parameter classes in 78 files implement an interface declaring one serialization method, 71 write it by hand; a file id is declared in 48, a display name in 45 (and 6 nullable), a system code in 24, a time-zone id (a raw string) in 22. Measured from sources: 18 statistics files, none sharing a supertype; an error list in 9, a total, a success and a skipped count in several, totals named per entity | M / high |
| F12 | Vendor module trees: one vendor's parent module with a nested module per function (its enrichment handlers, its links, its sync), in place of one flat vendor module or vendor code scattered in the application | The owner's idea (Q76): a vendor's code grows by function, and a flat vendor module drags all of it onto every application that needs one part. The model knows vendor labels (M1b) and cohesion; proposing the nesting is clustering inside a vendor's classes, priced like any created module. Start with a report section: per vendor, its classes grouped by cohesion, with the modules that would take each group | M / medium: the clustering exists; nested module paths and the report are new |
| F10 | Value flow along call chains: for each call, where each argument comes from (a caller's parameter, a field, another call's result, a constant), followed back through the call graph to its origins | What a string parameter holds is known only from where it comes from: a vendor's UUID turned into a string, a human-readable code read from a row (F9 d, the owner). The same flow serves a middle man (arguments passed straight on, F2), feature envy and moving a method (Q35), copying a method instead of a dependency (Q37) and a narrowing move (Q66). Q75: an own light interpreter over ASM's core visitor (no new dependency; flow-insensitive per local, approximate) or ASM's analysis package (exact frames; a new artifact needing the owner's yes) | L / high → the read and the first report built (D109, ASM analysis approved, Q75); the other uses (F2, Q35, Q37, Q66) to come |
| F9 | Kotlin type aliases and value classes for primitives ([Replace Primitive with Object](https://refactoring.com/catalog/replacePrimitiveWithObject.html)): (a) a name whose alias exists but some declarations still use the raw type, the cheap migration; (b) a name declared often with a raw `String` (or `Int`, `UUID`) across classes and modules, a new alias or value class; (c) an alias whose mix-ups matter (two aliases of one type passed where the other is meant), a value class, which the compiler checks. (d) duplicated aliases: one name, one type, declared in several modules, merged into one declaration all of them reach (a frozen generated client may keep its own); but one name with different types is never merged: it is several concepts sharing a name (a vendor's UUID id, a UUID held as a string, a human-readable number), so the report shows the name's types per module and vendor and proposes a name per concept and representation (a vendor-qualified id, a number), and a string holding a UUID parsed at the boundary. From the sources (aliases vanish from bytecode): declarations `name: Type` per file | The owner: an alias at least shows the meaning and guards against mixing up two strings; a value class guards for real. Measured on the target from sources: 144 type aliases; the client id alias is declared 630 times, the raw `clientId: String` still 31; a core system code alias 432 against 13; raw-string names repeated most: a time-zone id 69, a lookup code 39, an employee code 36. The owner: some aliases are duplicated; merge them carefully, since a policy id can be a UUID, a UUID in a string, or a human-readable code. Measured: 3 aliases each declared in 3 modules with one type (two vendor ids, in two generated clients and the domain module; a multi-value map in three clients); a policy id parameter is declared with the vendor alias 21 times, a raw UUID 16, a string 5, an int 2 | S / high |
| F8 | DSL candidates: where a library's low-level API is driven by hand in many classes, a small DSL ([Fowler](https://martinfowler.com/books/dsl.html); in the catalogue, [Combine Functions into Class](https://refactoring.com/catalog/combineFunctionsIntoClass.html)) would cut the code and confine the library to one module. To investigate how the model sees it: (1) per class, the density of calls into one external library; (2) repeated call idioms, n-grams of that library's calls inside methods (create a row, a cell, set a value, a style), counted across classes and modules; (3) an existing wrapper bypassed: classes calling the library directly while a heavy, much-used wrapper of it exists, the cheaper migration; (4) the gain priced: modules depending on the library before and after, and the idioms' length times their count. (5) mirrored pairs: an export and an import class per report (a naming pair sharing one definition class), which one declarative description could drive both ways; (6) the build's own half-made DSL (a column definition base) and who bypasses it. Needs the read to keep external calls in order per method | The owner: much spreadsheet code; measured on the target from sources: 148 main files in 6 modules import the spreadsheet library directly, about 100 sites each create rows, create cells and set values, and 31 files already use the build's own column DSL and formatting helpers. The owner: the column definition base is a half-made DSL, and each report has an export and an import class: 14 such pairs, 300 to 1 700 lines a pair; 11 already share a column definition, 3 do not | S to measure (from the read) / M to report / high |
| F7 | gda as an MCP (or ACP) server: run, report, metrics, survey and triage as tools an agent calls, instead of a CLI and files | The owner's side note, for later | M / medium |
| F6 | The rest of the catalogue: refused bequest, message chains, data clumps, pull up method, speculative generality | Q74, measured before each | M / medium |
| Q66 | A narrowing move: replace a class by an interface in a user's references, priced per user, so the search weighs it against moves | Reward the narrowing in the search, not only report it (the owner) | M / high |
| Q20 | Alternatives show the vendor module's own delta and terms, not only the best three | R036: the expected target was outbid, invisibly | S / medium → done: the vendor's modules are always listed, cycles and freezes apart |
| Q5 | Tell an `*-api` module that is a vendor client layer from a contract module | The contract price fights the owner's plan there (R016) | S / medium: a run setting → done: list `apiModules` explicitly (docs/RUN-CONFIGURATION §5) |

## Next: capabilities

| # | Item | Why | Expected |
| --- | --- | --- | --- |
| M1 | Methods as atoms: split a class | A god class blocks every extraction it sits in (R018) | L / high → built as parts decided beforehand (D101): actual M; to measure |
| M2 | Extract, inline and split interface moves (D035, D041) | Dependency inversion where a move alone can't cut an arc | L / high → extract a contract built as parts (D106), split interfaces by clients (D104); inline still open |
| M3 | A lookahead search (two moves) | Joint gains greedy single moves miss, without a generator per case | M / medium: slower search |
| M4 | Calibrate weights on the assessments | Agree/Disagree verdicts are labels: fit the weights that agree most | M / high, once enough runs are assessed |
| L1 | **Repositories as a level** (built: D087; a run on the target and its sibling pending) above modules: a team's builds read together, one importing modules of another as published artifacts (coordinates matched to the other build's modules) | A team has several repositories; a sibling imports some of the target's modules, and holds copies of its classes. Today the sibling is a planned consumer seeded by hand from its sources | L / high. Must keep what the copy and inlined-constant work found (Q58): copies across repositories recommended for merging, enum `.name` uses as ties |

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
