# Writing a run configuration

A **run** is one optimizer pass over a build: `gda analyze optimize --config <run>.properties`. The configuration
says what gda may move, what it must know about the build that the bytecode doesn't tell, and what each kind of
damage costs. The defaults suit no real build. The cost model is a hypothesis, and a run configuration is where you
state your part of it.

This file explains each setting: what it does, why it exists, and how to choose a value. The full model is in
[20-STRUCTURE-COST](../.claude/specs/20-technical/20-STRUCTURE-COST.md); the reasons behind each setting are the
decisions it names (D0NN, in [10-DECISIONS](../.claude/specs/50-decisions/10-DECISIONS.md)).

## How to work with runs

- **One file per run, numbered**: `R017-<target>-<what changed>.properties`. A run is an experiment. Its number ties
  the report (`R017-….report.md`, written next to it), the journal entry and the assessment together.
- **Start from the previous run and change one thing.** If two things change, you can't tell which one moved the
  recommendations.
- **Say why at the top**, in a comment: what changed against the previous run and what you expect.
- **Mark guesses as guesses.** Next to each weight, say what you meant it to equal: "a 200-class module dragged in
  costs 600". When an assessment disagrees, you'll know which assumption to revisit.
- **Keep runs about a private project private.** A configuration names modules, classes, people. Keep it out of a
  public repository (here: `.claude/specs/60-research/runs/`, git-ignored). Paths are relative to the file.
- **The report repeats the whole configuration**, defaults included, so a report alone reproduces its run.
- **An unknown key is an error**, not a silent no-op. A typo in a weight's name would otherwise run with the
  weight off.
- **Read what the cost is made of before guessing.** The log prints every non-zero term at the start (`start cost
  <term> = …`), each move's report shows a *Breakdown* of the terms it changed, and the report ends with a *Cost
  terms* table (start, end, change). A term named with an application (`dragged :app`) is that application's share.
  A jump in the start cost between two runs reads off these lines (R043: 734 000 of a 1 070 000 start came from one
  misapplied default).
- **Stopping a run:** stop the Java process, not only the shell running it; a stray JVM keeps writing into the same
  log and report, and two runs mix (R043). Don't rebuild gda (`installDist`) while a run uses its jars.

The format is Java `.properties`: `key = value`, `#` comments, lists comma-separated, `\` continues a line.

## 1. The target and the search

| Key | Default | What and why |
| --- | --- | --- |
| `project` | the `--project` directory | The build's root, relative to this file. gda compiles it and reads its bytecode. **gda runs its build scripts**: only trusted builds. |
| `python.executable` | the first of `python3`, `python` that runs a Python 3 | A Python project (a `pyproject.toml`, `setup.py` or `setup.cfg` and no Gradle build) is parsed by this Python, a command on the `PATH` or an interpreter's path: it only parses the sources (`ast`), nothing of the project runs (D146, D147). |
| `python.deferredImportWeight` | 1 | A Python import inside a function, against one at load time (D149): the usual way around a circular import, so the design still has the dependency. 0 drops it; 0.5 halves it (rounded up). |
| `python.typeOnlyImportWeight` | 1 | A Python import under `if TYPE_CHECKING:` (D149): only the type checker needs it. |
| `python.module.<name> = a.b, a.c.d` | the root package's subpackages | A Python module of your own: the files under each listed package, or the listed files, become the module `:<name>` (D151). For a plugin that is one file in a shared package (`steps/ocr.py`), or a launcher apart from the code it launches. The longest listed prefix wins. |
| `include` | the whole build | Only this project and what it depends on, e.g. `:svc`. Everything is still read: projects outside it are frozen, because they still use classes that might move. |
| `depth` | `module` | `module` moves classes between modules; `package` also moves them between packages (slower, finer). A one-module build at `package` counts displaced files and cycles at its packages (M12, D173). |
| `maxMoves` | 50 | Stop after this many moves. 20 is enough to judge a run; the first moves matter most. |
| `minGain` | 0 | The least a move must gain, after every price, to be made (D156): a break-even move is no recommendation. 1 is enough to drop moves gaining 0.0 |
| `skipGenerated` | true | Drop the references of code generated for another class (a framework's bean definitions), which would tie the class to its generator. Lambdas are kept. |
| `threads` | all cores | Each step's candidates are scored in parallel (D057). |
| `checkpointEvery` | 1 | Save the moves every N steps, so `--resume` continues a long run. |
| `verifyEvery` | 10 | Every N steps, recompute the cost from scratch and compare with the incremental one: a guard against bookkeeping bugs. |

### Starting a Python project

What R093–R117 learned on a Python project with a lean core and plugins, as a starting configuration. Each value is
a guess the runs confirmed, not a measured optimum.

- **Modules:** the root package's subpackages by default; a plugin that is one file, or a launcher, as a module of
  its own with `python.module.<name>`. A module that holds one thing by design (a plugin list, removable transition
  code) goes in `freeze`.
- **Plugins:** each one an application and a vendor (`vendor.<name>`), its manifest in `entry.classes`, wrapped by the
  launcher. Plugins may not depend on each other: no `vendor.allow`. A file only one plugin uses but named neutrally
  gets its label with `vendor.class.<file> = <plugin>`.
- **Prices:** `crossingWeight` 5 and `crossingArcWeight` 0, since a price per pair rewards gathering the offenders
  (R095). Also `misplacedWeight` 300, `cycleWeight` 0 (it rewards merges, PY15) and `draggedWeight` 0 (Python loads
  what it imports and ships whole, R108).
- **The core's layers:** `layers` from the project's own architecture, the ground first, with `cost.upwardWeight` 20
  (an import the order forbids: R119, where 5 left a lower layer's use of a page's catalog unpaid) and
  `cost.liftedWeight` 50 (a file moved up the order was judged wrong 17 times of 21: D160). A plugin, in no layer,
  sits above them all.
- **Roles the architecture names:** `pin` for a file whose home it states (a schema, a page, a catalog). On a Python
  file a pin keeps the file; a part split off by its users or an import may still move (D162).
- **The search:** `cost.displacedWeight` 10 and `minGain` 1, so no move is recommended for less than its review.
  `splitClasses = true` with `cost.classSplitWeight` 20 and `cost.splitScopeWeight` 2 lets part of a file move
  (D158, D159, D161).
- **Asking why not:** `--try '0|<file or part>|=<module>'` prints a move's delta and terms at the start (D163), for an
  assessment's "the right change is this one". `--try 'generator:<Name>[:<text>]'` prices every move one generator
  (`FeatureMoves`, `EffectMoves`…) offers at the start, those moving a class whose name holds the text: how many are
  allowed, what forbids the rest, the best ten with their terms (why a generator's moves never win).
- **A study others repeat:** `target.repository`, `target.commit` and `historyUntil` in the configuration, a comment on
  every key saying why it has its value; the report's *Reproduction* section and `<run>.fingerprint` hold the result's
  fingerprint (the moves, and with consumers their needs and cuts, D200), and `--expect <file>` reruns against it (RS2, D187); the report's configuration block names the decisions behind each key (D188).
- **Applying a move:** `--apply <n>` (and `--module-name new-1=:name`) in a clean worktree of the target makes move n's
  file and build changes and writes `<run>.apply.md` with what is left (D189).
- **Automatic:** a package's `__init__` is pinned (D154); modules imported by name in the file that imports them are
  references (D157).

### Starting a one-module build

What R128–R134 learned on gda itself (one Gradle module, ten packages). Guesses one run confirmed.

- **`depth = package`**: the packages are the units; displaced files and cycles count there (D173).
- **`layers` naming packages** (no colon), from the project's own architecture, the ground first. Check the order
  against what each package really uses: a package placed too high makes the search move files out of its way.
- **`cost.resolution = 1`**: at 2 (the default) a large package's size decides every move (R131).
- **Prices:** `cost.upwardWeight` 20, `cost.liftedWeight` 50, `cost.displacedWeight` 10, `cost.cycleWeight` 20 (a
  package dependency on a cycle, R134), `minGain` 1.
- **What stays open:** a package's role. A file whose only imports are a ground package's may move down into it
  (a renderer into the data model); pin it, or judge the move.

## 2. What must not move

The optimizer moves anything not held. These settings hold what the bytecode can't show is held.

| Key | Default | What and why |
| --- | --- | --- |
| `freeze` | none | Projects nothing moves into, out of or within: generated clients, vendored SDKs, a test-support module. References to their classes still count. |
| `closed` | none | Projects nothing moves into or out of whose uses, unlike `freeze`'s, pin nothing: a library's examples, benchmarks, fuzzers and integration tests, whose build files can follow a moved class. Without it a library's public classes move into the examples, their only user inside the build (D184). |
| `target.repository` | none | The target's repository, for whoever reruns the study (RS2, D187); the report's *Reproduction* section names it. |
| `target.commit` | none | The target's commit the run is meant for: gda warns when the checkout is at another one, and says so in the report. Pin `historyUntil` too when a history window is read, or a rerun reads another window. |
| `pin` | none | Classes that stay where they are, typically classes **another project** takes from a published artifact: moving them breaks that project. Better still, model that project as a consumer (§7). A class named in two repositories is pinned in both. `a.b.*` pins a package and the packages under it: one its owner keeps where it is on purpose. A pinned class's split parts stay with it, except a Python file's part split off by its users or an upward import (D162): the pin keeps the file. |
| `pinEntryPoints` | true | Keep entry points (controllers, schedulers, listeners, `main`, Lambda handlers) in their modules: moving one changes what ships where (D053). |
| `entry.annotations`, `entry.supertypes`, `entry.classes` | common framework annotations and handler interfaces | What counts as an entry point. Add your framework's annotations, and your own entry classes by name. |
| `declaredDependencies` | false | Applications' closures follow the build files' project declarations too (`api`, `implementation`, `runtimeOnly`) that no class uses at the start: such a module stays on the classpath whatever moves, until the line is deleted (Q86). Off, the closures follow code alone and may promise library savings a stale declaration keeps. A declaration a move makes unneeded counts as deleted with the move. One used only through what its module exports by `api` holds while that use lasts (D129). |
| `describeLibraries` | false | The *Alternative implementations* section adds a one-line summary of each conflicting library from its POM's site (D130). Off by default: it goes on the network, and the sites together see the build's libraries. Summaries are cached in `~/.gda/cache/library-summaries.tsv`. |
| `pinUnplaceable` | true | Pin what bytecode can't place: classes holding only constants (their uses are inlined, so they look unused) and beans nothing refers to directly (injected by interface) (D060). |
| `pinAnnotations` | none | Classes carrying one of these annotations stay put: a convention the cost can't see, such as entities and repositories living in the domain module (`io.micronaut.data.annotation.MappedEntity`). One line holds a whole kind (Q31). |
| `splitClasses` | false | Split each class whose methods fall into groups sharing no field and calling each other not at all (the report's *Classes doing unrelated things*) into one atom per group, so a move can take part of a class: "these methods to the vendor's module" (M1, D101). Price it with `classSplitWeight`; entry points and frozen code are never split. A Python file splits the same way, its top-level functions and classes as the methods, in groups of two or more (D158); with `layers`, a function alone importing a layer up is split off with its own helpers, labelled by the plugin it reaches (D159), and the functions and names a lower layer uses, with everything of the file they use, are split off to move down to them (D161), with the module-level code building them and the tables read with them (D164, D165). |
| `splitVendors` | false | Split each core class by vendor: the methods referring to one vendor's classes only (two or more) become a part labelled with that vendor, the rest stays the core, so the vendor term pulls each vendor's part to its module (M1b, D103). The owner's target: a vendor-neutral core with vendor implementations. Priced like any split (`classSplitWeight`, `splitScopeWeight`); a vendor split wins over a cohesion one for its class. |
| `splitInterfaces` | false | Split each interface by its clients (the interface segregation principle, Q64, D104): methods one client class uses together are one role; roles no client shares become parts, each client depending on its own, so a role can move to its clients. Clients the bytecode can't see (HTTP callers, reflection) don't count: an interface with none in the build is left whole. Priced like any split. |
| `extractContracts` | false | Give each vendor part (`splitVendors`) and each vendor class the core calls a contract part (`X^`): the core's calls go to the contract, the implementation refers to it (M2, D106). When the implementation moves to its vendor's module and the contract stays with the core, the core depends on its own contract only: no cycle. Priced as a split; its scope counts the callers that change type. |
| `services` | false | Read service registrations (`provides S with P` in a `module-info.java`, `META-INF/services/S` files, from each module's `src/main`): providers no longer show as dead code, and the report lists services, providers and loaders (a class calling `ServiceLoader.load` and referring to S) (SL1, D186). |
| `consumer.<name>.services` | none | The services whose implementations the consumer needs (`a.Renderer,b.Codec`): reaching a loader of one, it takes that service's providers, which no reference shows, as uses of its own (not module edges: the provider's module depends on the loader's). Only named services: a provider is optional, a factory working with whichever are present (R163: every provider taken gave a binary-format user the other format's module). Turns on reading the registrations (SL1, D186). |
| — | — | The report's *Repeated switches* (F1), *Middle men* (F2) and *Classes to inline* (F3) sections need no key: enums switched over in several places and copied case lists with their drift (D110); classes forwarding most methods to one delegate, with their users' modules (D111); small classes with one user (D112). Generated and frozen classes are left out, entry points too for F2 and F3. |
| — | — | The report's *Gathering enums* section (F12, D181) needs no key: enums whose cases have classes of their own (named after the constant, naming only it) in other modules, with the split each wants: a sealed interface, an enum per module, or an interface with a bean per case. |
| — | — | The report's *Variant shapes* section (F13, D182) needs no key: enums, sealed types, open interfaces and enums sharing an interface that another of these shapes would fit better (a sealed type of stateless objects into an enum, an interface of tiny stateless implementations into an enum, one tested by type into a sealed type, a sealed type whose cases each bring their own module into beans). |
| — | — | The report's *Type aliases and value classes* (F9), *Alike classes* (F11, F4), *DSL candidates* (F8, with mirrored export/import stacks), *Repeated test setup* (F5) and *Vendor module trees* (F12) sections need no key (D113–D116). F9 reads the main Kotlin sources, frozen projects and `repository.*` directories too for its duplicates; F12 uses the `vendor.*` keys. |
| — | — | The report's *More of the catalogue* section (F6) needs no key: data clumps, message chains, duplicated methods and abstractions with one implementation (D117); `apiModules` (or the `-api` suffix) keeps API modules' contracts out of the last. |
| — | — | The report's *External libraries per application* section needs no key (D120): each deployable's runtime jars in extracted MB, those its code doesn't need, proposals (move a library's users out of a shared module; check a library no class refers to), and slimming candidates; `--metrics` adds `appLibraryMB` and `appUnneededLibraryMB`. Entry points come from the `entry.*` keys. |
| — | — | The report's *Configuration keys* section needs no key (D126): settings defined and never read in the code's own namespaces, and keys read with no default nor definition. Groovy isn't scanned. |
| — | — | The report's *Effects on tables* section needs no key (ED1, D176): per table, the modules writing it and those only reading it, by method name (`save`, `update`, `delete`… write; `find`, `get`, `count`… read) or a `@Query`'s SQL verb, its home (the entity's module) and the score crossing reads + 2 × crossing writes. The target's own modules only: another repository runs its own database, whatever its tables are called (D179). |
| — | — | The report's *Methods to move* section needs no key (D125): methods one other class calls, envious of it or far from it. |
| — | — | The report's *Constants* section needs no key (D124): duplicates, one name with several values, one value under several names. |
| — | — | The report's *Thin module dependencies* section needs no key (D123): declared dependencies held by one or two members of one class. |
| — | — | The report's *Classpath clashes* section needs no key (D121): classes two runtime jars of an application hold, with how many differ. |
| — | — | The report's *What string ids hold* section needs no key: for string parameters named like an id or a code, it lists where their values come from, followed back through the callers (D109). Its read needs debug information in the classes (Kotlin and javac keep parameter names by default). |
| — | — | The report's *Declared and used project dependencies* section needs no key: for each declared, unused dependency it reads the sources' imports and says whether to delete the declaration, remove unused imports first, or keep it for inlined constants (D108). |
| `guarded` | (none) | Types split apart for security, as globs (`*WriteApi,*WriteClient`; no dot: the simple name, a nested class's own; with a dot: the full name). Such a type is never split (cohesion, vendor or interface splits), and the report's *Guarded capabilities* section lists who holds one, by module, and first the holders that use only members of an unguarded ancestor: take that instead (least privilege) (D107). A read API beside a writing API extending it, each obtained apart, is the usual shape. |
| `forbid.<name> = prefix,…` | none | Imports a module or package may not make (M10, D175): class-name prefixes (`org.gradle`, `kotlin.text.Regex`). Each file in that group referring to one costs `forbiddenImportWeight`, once per file. The name is a module's path without its first colon (`app/web` for `:app:web`) or, at `depth = package`, a package (every package of a module so named, otherwise). A role the architecture states and imports show: "the cost model uses no Gradle, no ASM, parses no text". A group a move creates forbids nothing; a name matching nothing is an error. |

## 3. Applications

| Key | Default | What and why |
| --- | --- | --- |
| `applications` | the build's deployables (the `application` or `war` plugin, Grails) | Modules that ship. Nothing should depend on one, and whatever one depends on lands on its classpath (D053–D055). |
| `wraps` | none | `A>B`: application A packages application B in another runtime (a Lambda packaging of a service). A depending on B is intended, and B's entry points are A's own (D056). |

## 4. Vendor boundaries

For builds that integrate several external systems ("vendors"): core code should know no vendor, and one vendor no
other. Penalties, not bans (D047).

| Key | What and why |
| --- | --- |
| `vendor.<name> = keyword,…` | A vendor and the keywords that mark its classes and modules (in package or module names): `vendor.acme = acme,acmepay`. |
| `vendor.allow = a>b` | Vendor `a` may depend on vendor `b` (a deliberate bridge). |
| `vendor.class.<class> = <vendor>` or `core` | Override a class's label when its name misleads. |
| `vendor.fromContent = true` | Correct labels by what classes refer to (D135): a neutrally named class referring to three or more classes of one vendor only, a third of what it refers to, takes that vendor; a class named after one vendor working on two or more classes of another it may not depend on is a bridge, the core's. The report's *Vendor labels from content* lists every change; `vendor.class` overrides win. |

How a class gets its label: a package segment equal to a keyword or **starting with one** (`acmeactivity`, D090), a
word of its name, or a name starting with one. A short keyword can over-match (a segment that merely starts with it):
correct the class with `vendor.class.<class>`. A bridge class named after one vendor that works on another's records
needs `= core` (or the other vendor), or it moves the wrong way. Vendor rules are the target's: another repository
(§7b) gets no labels, and its dependencies on the target's vendor modules count as no crossing.

## 5. API modules

| Key | Default | What and why |
| --- | --- | --- |
| `apiModules` | modules whose path ends in `-api` | Modules that hold contracts only: interfaces, enums, data classes, declarative clients. An implementation inside one, or a contract leaving one, costs `contractWeight` (D061). List them explicitly when a `-api` module is something else (a vendor's client layer). The default covers this build's modules only: another repository's `-api` modules (often its applications) are never contract modules. At `depth = package`, names without a colon are packages of contracts only (a data model, M10, D175). |
| `layers` | none | The modules' layer order, lowest first: `:core < :store,:keys < :web`, a comma between the modules of one layer. A reference from a module to one of a higher layer goes up and costs `cost.upwardWeight` (DM6, D153); within a layer or down it is free. A module in no layer (a plugin, an application) sits above them all, so nothing listed may use it for free and moving files into it escapes nothing. A module a move splits off keeps its origin's layer. Write it from the target's own architecture (its docs, its packages' descriptions); the report lists the upward dependencies at the start. At `depth = package`, the entries may name packages instead (`a.b.core < a.b.cli`, no colon): the packages of that name in every module are ordered, for a one-module build's layers (M12, D173). |

## 6. History and teams

Read from the target's git history, read-only, each run.

| Key | Default | What and why |
| --- | --- | --- |
| `historyDays` | 90 | The window. 30 to 365 days barely changed the ranking of modules on one real build (journal H001); pick the period that reflects the current team. |
| `historyUntil` | empty (now) | The window's end, an ISO date-time with its offset (`2026-12-07T11:00:00+07:00`): the run reads the same history after new commits, so two runs, or two builds of gda, compare exactly (D134). |
| `historyMetric` | `commits` | How a file's change frequency is counted: `commits`, `churn` (lines added and removed: skewed by regenerated code) or `none` (D062, D063). |
| `team.<name> = author,…` | none | A team and its people, by name or email, **every identity of each person**. Commits by anyone in no team (a manager, a bot) don't count (D064, D066). |
| `coChangeMaxFiles` | 20 | Commits touching more files say nothing about coupling (renames, reformats, upgrades) and are skipped (D071). |
| `coChangeMin` | 2 | Pairs changed together fewer times are noise (D071). |
| `taskPattern` | `\b[A-Z][A-Z0-9]+-\d+\b` | A task id in a commit subject (`ABC-123`). Commits with the same id are one feature (D073). |
| `fixPattern` | `(?i)\b(fix(es\|ed)?\|bug\|hotfix\|revert)\b` | A commit subject that marks a fix. The report shows each move's fix commits as a risk (D074). |

## 7. Planned consumers

Another service that takes, or will take, classes of this build as a library (D065). The optimizer then prices what
that library would carry.

| Key | What and why |
| --- | --- |
| `consumer.<name> = class,…` | The classes it takes: `com.example.Tool` (with nested classes) or `com.example.jobs.*` (a package and its subpackages). |
| `consumer.<name>.modules = :a,:b` | The modules it may take, the published ones. A class it reaches in any other existing module costs `consumerOutsideWeight`. A module a move creates may be published, so it is free (D068). |
| `consumer.<name>.forbid = prefix,…` | What it can't load: library coordinates (`org.framework`) or annotation names. Use it when it runs another major version of a framework. A class referring to one costs `consumerForbiddenWeight` (D069). |
| — | With consumers, the report's *Cuts that free a consumer* section needs no key: per consumer, a package subtree of a module it drags, the class references into it from what the consumer reaches otherwise, and the classes cutting them frees. The subtree can then leave as a module, a step no single move shows (M8, D197). Each reference's kind (a method body, an `@Internal` signature, a public signature) is read from the bytecode, with what the consumer needs once a minor release's cuts alone are made, the module's other classes that move along, and the classes the consumer carries before and after the move; the fingerprint holds each cut and each consumer's needs (D200). The section gives each consumer's needs, and what each cut frees and the move carries, in class files' bytes too (D201). |
| `consumer.<name>.copies = ../path` | Its source tree. Files at the same path as this build's are compared. An identical copy counts as a class it takes, and the report lists every copy: delete, publish then delete, or a clash (D068). |

## 7b. Other repositories of the team

A team may keep several repositories, one importing some of another's modules as published artifacts. Each one
listed is read as a build of its own (**it runs its build scripts: list only repositories you trust**) and merged
with this one (D087). Its projects are named `<name>:<path>`. The modules of this build it imports are published to
it; its applications may reach those and its own modules. Its real references replace a planned consumer's list
(§7) for what it already uses; a planned consumer still models what it will take.

| Key | What and why |
| --- | --- |
| `repository.<name> = ../path` | Its directory, relative to the run file. Build it once first (its main or master). |
| `repository.<name>.group = com.example` | The group of this build's artifacts it imports; absent: an artifact named like one of this build's projects, of any group. |
| `repository.<name>.forbid = prefix,…` | What it can't load from this build's classes, as `consumer.<name>.forbid` (D069). |

Copies at the same path are compared as for `consumer.<name>.copies`. An identical one is a tie (D093): until the
original sits in a module that repository imports, it costs `copyTieWeight`, once per copy (not per class its
applications would reach: that overpriced copies 40-fold, R043). The search offers the original each imported module
(publish it). The copy moving across into the original's repository reads as deleting the copy: no
`repositoryMoveWeight`. No tie to an original that repository can't take (pinned, or matching its `forbid`). Moving
any other class into another repository's module costs `repositoryMoveWeight`.

Nuances, each met on a real run (R042, R043):

- **Prepare it like a build you'll read.** Fetch it and build its main (or master) in a detached worktree, never in
  its owner's checkout: `git -C ../other fetch && git -C ../other worktree add --detach ../other-main origin/main`,
  then `./gradlew assemble testClasses` there, and point `repository.<name>` at the worktree.
- **It resolves this build's artifacts the way its own build does.** If it lists `mavenLocal()` first, a stale local
  publish of this build shadows newer packages, and its main may not compile (a method missing). Publish this
  build's main to the local repository first (in a detached worktree of it, `publishToMavenLocal` for the published
  modules; back up `~/.m2/repository/<group>` before), or fix the credentials of its package registry.
- **Its read is cached apart** (`~/.gda/cache`), like this build's: after rebuilding it, run once with `--refresh`.
  A cached read keeps only the jars' ids, which is enough to find its imports.
- **Classes named in both repositories** (copies): a reference resolves to the referring repository's own copy
  first, to the other's only through its dependencies; an inlined constant's use is the copy's that can see the
  constant's holder.
- **This build's conventions stay this build's**: vendor labels (§4), the `-api` contract default (§5) and adopted
  packages (§7c) don't apply to it. Name its own API modules in `apiModules` if it has any.
- **Each of its applications is priced as a consumer on its own**: three applications reaching the same unpublished
  module pay `consumerOutsideWeight` and `consumerForbiddenWeight` three times. Weigh with that in mind (the *Cost
  terms* table shows each application's share).
- `repositoryMoveWeight` is a guess (1000 on the first run: a release and a version bump, about ten module
  dependencies). The metrics `repositoryArcs` (module dependencies between repositories) and `repositoryForeign`
  (classes in another repository's module) show what moves did.
- Its own moves are recommendations for its team: pull requests to that repository, findings with their own prefix
  and that team as the owner. Analyze it like this build; only its conventions (vendors, API modules) are its own.

## 7c. Module packages

Moves keep a class's package to keep a pull request small, so a module ends up holding packages that name another
module ("adopted" packages, Q23, D091). The report lists each with a rename under the module's own package, one pull
request each; a move landing a package outside the target module's package says so; the metrics `adoptedPackages` and
`adoptedClasses` count them. A report and a metric only: no cost term.

| Key | Default | What and why |
| --- | --- | --- |
| `package.<module> = com.example.lib` | inferred | The package every class of that module should live under. The key is the module's path without its first colon (`package.lib-core`; `package.app/web` for `:app:web`, since `:` separates keys in a properties file). |
| `packageDepth = 3` | 0 | The project's convention for an inferred package's depth (`com.example.app` is 3). 0 takes the deepest prefix that fits. |

How a module's package is inferred, in order:
1. the package named after the module: a segment, or consecutive segments, spelling its name without separators
   (`appweb` for `:app-web`, `appweb.api` for `:app-web-api`; a leading `lib-` may be dropped: `acme` for
   `:lib-acme`), however deep (a vendor module's package is often a level deeper, `com.example.vendor.acme`);
2. else the prefix at `packageDepth` (or the deepest) that 90% of its classes share, unless several modules share
   that prefix (then it is nobody's) or it is named after another module (the module lives in another's packages
   wholesale: a package `<root>.<name>` is proposed, marked *proposed*; set `package.<module>` to choose).

Not reported: a vendor's package (named by a vendor keyword) wherever it lives (vendor code in its vendor's package
is a convention), frozen (generated) modules, and other repositories' modules.

## 7d. Verifying findings

| Key | Default | What and why |
| --- | --- | --- |
| `verifyTests` | `dependents` | Which tests the skill runs in a worktree before and after applying a finding (Q55): the changed modules and every module depending on them, or `all`. Without the build cache, so every suite really runs. gda itself doesn't read it; `gda analyze test-times` sums the results. |

## 8. Cost weights

`cost.<name> = number`. **A weight of 0 turns its term off**, and every boundary weight defaults to 0. Turn on only
what this build needs, and turn on one at a time to see what each does.

### The structure (defaults from synthetic experiments)

| Key | Default | What |
| --- | --- | --- |
| `levelBase`, `sizeBase` | 2, 1.05 | How much an edge costs by the level and size of the group it crosses (journal E001–E002, D042). |
| `lambda`, `nodeWeight` | 0.1, 1 | The price of a group's interface and of each group (D043). |
| `modularityWeight`, `modularityBase`, `resolution`, `resolutionBase` | 1, 1, 2, 0.25 | Modularity per level, with resolution from 2 at packages to 0.5 at modules (D043, journal E007). |
| `edgeWeight`, `sizeMeasure` | 0, `lca` | Older edge-cost forms, kept for experiments. |

Leave these alone unless you're running experiments: they were tuned together, on synthetic builds only (assumption
A8 in the journal).

| Key | Default | What |
| --- | --- | --- |
| `pairPullCap` | 5 | A class pair's pull in the modularity term saturates at this many references: past a few, more references from one class to one other don't tie them closer (a lookup table naming 85 enum constants, a mapper calling one save helper 90 times). On four targets 5 dropped three moves judged wrong and none judged right; 3 and 10 did the same on Apache POI (SL6, D195). Module dependencies, layers and vendors still count every reference. 0 turns it off. |
| `utilityFanIn` | 0 (off) | A class referred to from more than this many packages other than its own is a utility (constants, byte readers, marker annotations): each reference to it pulls `utilityFanIn / packages` of its weight in the modularity term. On four targets (4 to 32) it changed no move once the pair's pull saturated; kept to recheck on other builds (SL6, D195). |
| `compatibleMoves` | false | A published library whose users upgrade by minor releases: a class leaving module A for B keeps A depending on B (Gradle `api`, JPMS `requires transitive`), so A's users still carry it and a move's gain is what a minor release ships. The report adds the same moves' gain in a major release, which drops those edges (SL5, D196). Applies with applications or planned consumers, whose closures it changes. |

### The boundaries (default 0: off)

| Key | Prices | Example guess, and what it is meant to equal |
| --- | --- | --- |
| `dependencyWeight` | each module dependency (D049) | 100: about one mid-sized modularity gain |
| `misplacedWeight` | a class outside its vendor's modules | 300: three dependencies |
| `foreignVendorWeight` | a vendor's class in another vendor's module, on top of `misplacedWeight` (D086) | 300: twice as bad as waiting in core |
| `repositoryMoveWeight` | a class in a module of another repository than its own: a release and a version bump of the published module (D087) | unchecked guess, 1000: ten module dependencies |
| `copyTieWeight` | each identical copy another repository keeps of a class not in a module it imports (D093): the copy should be deleted and the original published | unchecked guess, 300: three module dependencies |
| `missingLibraryWeight` | each library a module's classes need directly that its classpath lacks in any version (D099): a dependency to add to its build file, whatever the jar's size (`libraryWeight` prices the size) | unchecked guess, 200: two module dependencies |
| `classSplitWeight` | each extra module a split class's parts sit in (`splitClasses`, D101): a new class, a pull request of its own | unchecked guess, 600: six module dependencies |
| `splitScopeWeight` | each class a split makes change, once the class is split (D102): the callers of the methods that leave and the test classes touching them; a test touching both parts counts once (large specs are split anyway). The cheapest split moves a group with callers and tests of its own | unchecked guess, 30 |
| `crossingWeight` | each reference crossing a vendor bound | 5: a class core uses heavily stays (it needs an extension point); one barely used moves |
| `crossingArcWeight` | each (module, vendor) dependency that shouldn't be (D059) | 1500: more than five misplaced classes |
| `applicationArcWeight` | each dependency on an application | 2000: more than any single move gains |
| `foreignEntryWeight` | each entry point an application gets from another module | 100 |
| `draggedWeight` | each class an application drags onto its classpath | 3: a 200-class module dragged in costs 600 |
| `contractWeight` | a non-contract in an API module, a contract leaving one | 2000 |
| `libraryWeight`, `processorWeight` | the size of libraries a module would have to add; a missing annotation processor (D046, D052) | 0.05: a 5000-class library costs 250; 500 |
| `rebuildWeight` | each change of a class × the test suites it reruns (D062) | depends on the history window: compare the term with the others in one report |
| `teamWeight` | each commit to a module by a team other than its main one (D064) | 20: a class another team changed 10 times earns 200 by moving to its team's module |
| `coChangeWeight` | each commit that changed two classes now in different modules (D071) | 2: at 10 it held back moves judged right (journal R021, R022) |
| `subtreeTieWeight` | each pair of classes of one package, one referring to the other, in different modules (D132, Q67) | 150–300: on one build 150 and 300 kept the same rejected moves out and 31–32 of the agreed ones; 600 dropped 6 agreed moves (journal R083–R084) |
| `featureScatterWeight` | each module a task touches beyond its first (D073) | 20: a task spread over three modules costs 40 |
| `newModuleWeight` | each module a move creates (D078) | 500: a module must earn its build file, CI and publishing |
| `upwardWeight` | each reference from a module to one of a higher layer (`layers`; D153), by its weight: one per reference, not per pair, so gathering the offenders gains nothing (M6) | 0 (off); a guess to try: 5, what a reference into a vendor costs (`crossingWeight`), above most modularity gains of a single file |
| `displacedWeight` | each class or file outside the module it started in (D155): the review a moved file costs; a chain of moves pays once, a move back is free In a one-module build at package depth, outside its start package (D173). | 0 (off); 10 on a Python project (R104–R111): a move must gain more than two references into a plugin, which removed every move the assessment judged noise |
| `liftedWeight` | each file in a higher layer of `layers` than it started in (D160): the owner's order says where a file stands; a move into a plugin (no layer) is no lift; a split part pays like any file (D168) | 0 (off); 50 on a Python project with layers |
| `forbiddenImportWeight` | each file in a module or package forbidding one of its imports (`forbid.*`; M10, D175): a file with no place there | 0 (off); 300 on gda itself, what a misplaced file costs (`misplacedWeight` on a Python project) |
| `effectReadWeight`, `effectWriteWeight` | each class reading, or writing, a table from outside its entity's module (ED1, D176–D177): coupling through the database, which a repository call (one reference like any other) doesn't show; the home moves with the entity | 0 (off); the article's ratio is 1 : 2 (reads + 2 × writes) |
| `splitPackageWeight` | each module beyond the first holding one package's classes (D185): in a build of named modules (a `module-info` per jar) the module path refuses a split package, so a class moves only with its whole package | 0 (off); for a JPMS build a weight above any single move's gain (5000 on R160) |
| `cycleWeight` | each module dependency on a cycle: two modules reaching each other (D148, D150) In a one-module build at package depth, package dependencies (D173). | A Python project only (a Gradle build has no module cycles). 1 000: breaking one cycle dependency outweighs a few misplaced files; 0 shows the cycles in the report without steering moves |
| `draggedBeanWeight` | each bean an application drags in but its own code never reaches, on top of `draggedWeight` (D085) | 20: a bean costs about seven plain classes |
| `libraryMBWeight` | each megabyte (extracted) of external libraries an application's closure needs, each library once per application (L2): moving a library's only users out of a shared module saves its megabytes on every application that didn't need it | 0 (off); a guess to try: 30, so a 48 MB SDK dropped from one application weighs like about 500 dragged classes at 3 each |
| `consumerApplicationWeight` | each application on a consumer's classpath (D067) | 1 000 000: prohibitive, short of a ban |
| `consumerOutsideWeight` | each class a consumer reaches outside its published modules | 20 |
| `consumerForbiddenWeight` | each class a consumer reaches that it can't load | 50 |

**The examples are guesses** made on one private build. None is a measured truth.

### Choosing a weight

- **Express it in something you can picture.** "A new module dependency is worth one mid-sized modularity gain."
  Then read each move's *Breakdown* line (every term it changed, by weight name): if one term decides every move, its
  weight is too high next to the others.
- **Use a huge weight, not a ban, for "never".** The report still shows the price, and the search can still weigh
  it against a larger gain.
- **Let the assessment correct you.** An agent with the target's context judges each move. Each disagreement names
  a weight that's off or knowledge that's missing. Change one weight and rerun.

## A complete example

```properties
# R018: R017 plus team ownership. Expect moves towards each team's modules.
project = ../../../../../my-build
freeze = :generated-client,:vendor-sdk,:test-support
pin = com.example.shared.UsedByOtherService
depth = module
maxMoves = 20

vendor.acme = acme
vendor.globex = globex
vendor.allow = acme>globex

wraps = :svc-lambda>:svc

historyDays = 180
team.platform = Ann Example,ann@example.com,ann.example@users.noreply.example.com
team.payments = bob@example.com

consumer.other = com.example.jobs.*,com.example.Tool
consumer.other.modules = :shared,:util
consumer.other.forbid = org.framework,jakarta.inject.Singleton
consumer.other.copies = ../../../../../other-service

# Guesses: a dependency about one mid-sized modularity gain; a misplaced class three.
cost.dependencyWeight = 100
cost.misplacedWeight = 300
cost.crossingArcWeight = 1500
cost.applicationArcWeight = 2000
cost.draggedWeight = 3
cost.teamWeight = 20
cost.consumerApplicationWeight = 1000000
cost.consumerOutsideWeight = 20
```
