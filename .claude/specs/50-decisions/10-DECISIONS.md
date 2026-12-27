# Decisions

Newest on top. Each says what was decided and why, naming the rejected alternative. A decision changed later says so
with
its date; a reversed one keeps its text and names the decision that replaced it (*superseded by Dxxx*).

D007–D009 were historical notes (a Kotlin upgrade forced by Clikt's metadata, two requirement validations) and are
covered by D019 and the requirements' status.

## D201 — The cut section in bytes: the class files' size of what each consumer needs, frees and carries (2026-12-27)

The bytecode reader records each top-level class's class files' bytes, nested classes folded in (`classBytes`, cache
record `CB`, version 37). The cut section opens with a table of each consumer's needed classes and their bytes, and each
cut says the bytes it frees, the needs' bytes before and after a minor release, and the carried bytes before and after
the move. An atom of a split class gets an even share of its class's bytes.

*Why:* a library's reviewer weighs a change by what users ship and load, not by gda's class counts or cost units
(the owner, on the POI write-up). The bytes stay out of the fingerprint: they change with the compiler, the counts don't.
Rejected: jar sizes from gda's read, which sees class directories, not the jars the build packs (compression,
resources); the write-up measures the built jars instead.

## D200 — Cuts planned: each reference's kind from the bytecode, the subtree's move, and the cuts in the fingerprint (2026-12-27)

M8's part (b) and the rest of Q165. The bytecode reader records, per pair of top-level classes, how far a reference
shows in the API (`Exposure`): in a public type's supertypes or a public or protected member's signature, `PUBLIC`;
the same marked `@Internal`, `@InternalApi` or `@VisibleForTesting` (on the member or its class), `INTERNAL`; an object
an API member, or a method of its class it calls, constructs and throws at once, `THROWN` (callers catch it by name: a major release, as `PUBLIC`); else
nothing, a method body or a private member. Each cut lists its references with their kind, how many a minor release
can cut, and what the consumer needs once those alone are cut. Its plan moves the subtree into a module of its own,
with every class of the old module the consumer no longer reaches once cut (never, or only through the subtree) that
refers into it, directly or through such classes,
and counts the classes the consumer's modules carry before and after. The fingerprint gains `need <consumer> <classes>`
and `cut <key> <references> <minor> <frees> <carried after>` lines; a fingerprint without them is compared on its own
kinds of line. The read cache's version goes to 36.
*Why:* on Apache POI the cut section found the references, but whether a 6.x release could cut each, what the
subtree's module would take along, and the jars' sizes after were worked out by hand and measured in a second run
(R186): one run now reproduces what the write-up states. Rejected: weighing each kind as a capacity in a min-cut over
classes (the plan's Dinic idea): the entering references are already the minimum cut once only references into the
subtree may be cut (D197), so a capacity changes no cut, only its price, which the kinds now show; and pricing a class
moving along against a reference cut, which needs a cost per kind nobody has measured.

## D199 — A class used brings its supertypes onto its user's compile classpath (2026-12-27)

`StructureAdapter.compileSupertypes`: per user, an edge of weight 1 and no pull to each ancestor (transitively, within
the build) of a class it refers to, unless it refers to that ancestor already. Module dependencies, layers, cycles,
frozen pins and closures see it; the modularity term, the package ties and the vendor relabelling don't.
*Why:* Kotlin and Java resolve a member through the class's supertypes, so their modules must be on the user's compile
classpath; a move taking a class away from its supertype promised the users a module dependency fewer that the
supertype, left behind, still needs (R180, disagreement 83: a dependency term of -200 for nothing). No pull, so base
classes draw no one toward them; and no weight anywhere a reference's weight counts (`Edge.compileOnly`): counted in the
vendor crossings too, they priced the Gradle target's agreed base move of a vendor's files at +472 and blocked six moves
after it (R185's first run). Rejected: counting a dependency reached through another module's `api` as free, the
other half of 83: the arc's code use is real, and with the compile edges the false gain is gone without it.

## D198 — Typealiases read from the sources, like inlined constants; wildcard imports seen (2026-12-26)

A Kotlin file importing a public or `internal` `typealias`, or naming it in the alias's package or under a wildcard
import of it, uses the class of the alias's file: an edge from the user, as for an inlined constant (D075). Within one
repository only. `import a.*` is now read as a wildcard: the import pattern took `a.` as a name, so no wildcard import
was ever seen, for constants either.
*Why:* bytecode names the aliased type (`String`), so a module using a shared module only through its aliases looked
free of it, and a move taking the shared module's interfaces away from their aliases gained a module dependency that
stays (R174, disagreement 82: Disagree at -128.8; priced again, +1 486.4). Across repositories a package of the same name
is another package: matching it closed a false cycle on the first try. Rejected: reading the aliases from the Kotlin
metadata in the bytecode, which needs a parser of its protobuf (kotlinx-metadata, a new dependency) for what the
sources already show.

## D197 — Cuts that free a consumer: a report section, not a move (M8, 2026-12-26)

Per planned consumer and package subtree of a module it reaches (at least 20 of its classes reached, its seeds outside,
not the whole of what it reaches there), the class references into the subtree from what the consumer reaches without
passing through it, and the classes it no longer reaches once they are cut. Only references into the subtree may be
cut, so that set is the minimum cut and no flow algorithm is needed. At most 30 references; the best five per
consumer by classes freed per reference, distinct cut sets only.
*Why:* the best split found on Apache POI was a cut plus a move (R159), which greedy single moves can't express: the cut
alone changes no module, the subtree's move alone is held by the references. On POI the section finds that split (16
references free 359 classes for an .xlsx user) and one nobody saw: two references keep PowerPoint's 316 classes on every
.xlsx user. Rejected for now: a min-cut over classes priced to move along (Dinic, node capacities by move price) and
reference kinds priced apart (a body call cheap, a public signature dear), which need the kinds the bytecode read drops;
the section shows the cut, the owner judges its compatibility.

## D196 — Compatible moves for a published library (SL5, 2026-12-26)

`compatibleMoves = true`: a class leaving module A for module B leaves A depending on B (Gradle `api`, JPMS `requires
transitive`), so A's users still carry it; the applications' and consumers' closures follow these edges, and a move's
gain is what a minor release ships. The report adds the same moves' gain once a major release drops the edges
(`MoveReport.majorReleaseLine`). The edges count in the closures only, not as module dependencies or cycles.
*Why:* a published library's names and modules can't change under its users within a major version (the owner, about
Apache POI), and R160–R161 credited the metafile module's whole gain to the users of the module it left, who keep the
classes until 7.0 (disagreement 74). On POI the same move gains 779 in 6.x and 1 187 in 7.0 (R177). Rejected: pricing
the compatibility edge as a module dependency, which would fight every split of a published module instead of showing
when its gain arrives.

## D195 — A class pair's pull saturates; references to a utility can pull less (SL6, 2026-12-26)

An edge has a `pull`, its weight in the modularity term, beside its `weight`, which module dependencies, layers and
vendors keep counting. `pairPullCap` (default 5) caps each class pair's pull, shared among its members' edges.
`utilityFanIn` (default 0, off) gives a reference to a class used from more than that many other packages
`utilityFanIn / packages` of its weight. The modularity sums are doubles; with neither on, R165 reproduces its
fingerprint exactly.
*Why:* the plan's fan-in discount (SL6) left disagreement 75 in place at every threshold from 4 to 32 (R171): 85 of
the helper's 106 references went to one enum, used by 4 packages. What the moves judged wrong shared was many
references from one class to one other (a lookup table naming 85 enum constants; a mapper calling one save helper 90
times; a command calling its store 30 times): past a few, more references don't tie two classes closer. Capped at 5,
three Disagree verdicts went on four targets (POI, kept, the Gradle target) and no Agree (R171–R177); one new move
surfaced, judged wrong for another gap (Kotlin typealiases leave no bytecode, disagreement 82); 3 and 10 did the same
on POI. Fan-in changed no move on any target: kept, off, to recheck on other builds (the owner, Q160). Rejected:
a logarithm of the count, which still grows with a table's size.

## D194 — Dependency verification: every artifact's SHA-256 in gradle/verification-metadata.xml (2026-12-26)

`gradle/verification-metadata.xml` holds the SHA-256 of every artifact and metadata file the build resolves (69
components: the plugins, the compiler, the libraries, the tests'), so Gradle refuses a file whose bytes changed. Written
by `./gradlew --write-verification-metadata sha256 test distZip distTar` from the local cache, then each hash's file
checked against the SHA-1 its repository publishes (Maven Central, the Plugin Portal, Gradle's repository): 130 of 130
agree. A bump rewrites the file the same way, in the same commit as depbook's decision.
*Why:* depbook decides which versions may come in, the hashes make sure the bytes are the ones decided on, on every
machine and in CI; a republished or tampered artifact under the same version fails the build. Rejected: PGP signatures
as well, which need every publisher's key fetched and trusted, for little more than the hashes give a project this size.

## D193 — Releases from tags; CI fails on a skipped test; Python found as python3 or python (2026-12-26)

`.github/workflows/release.yml`: a pushed tag `v<version>` matching `build.gradle.kts` runs the tests, then publishes
installDist's distribution (zip and tar) with `SHA256SUMS` on a GitHub release, made by the runner's own `gh` with the
run's token (`contents: write`, that job only). CI and the release fail when any test skipped itself (JUnit's XML
reports). `python.executable` unset means the first of `python3`, `python` that runs a Python 3
(`SystemPython.find`).
*Why:* a release is deliberate (a tag) and built where everyone can see how (CI1). On Linux CI there was no `python`, so
the Python reader's tests skipped quietly: a skip is a test that never ran, so CI now says so. Rejected: a release
action from the marketplace, a dependency for what `gh` already on the runner does.

## D192 — Three privacy hooks and one shared list of private words (2026-12-26)

`scripts/hooks/pre-commit`, `commit-msg` and `pre-push`, turned on with `git config core.hooksPath scripts/hooks`.
Each first runs `privacy_scan.py words`: the file names, the added lines, the message and the author's and committer's
address (GitHub's noreply one only) against `~/.config/private-words.toml`, a list outside every repository with
verdicts per repository or path; without it the hooks stop. `pre-push` checks every commit the remote lacks.
`pre-commit` then runs the term lists of each target and the short names, as before. `PrivacyHooksTest` runs the hooks
with a real git on made-up words.
*Why:* the pre-commit hook alone let a message, an address, a rebased commit or one made with `--no-verify` through,
and a new clone takes the global address, which may be a private one; one list for every repository settles a harmless
match once. A path of this machine had reached the history unnoticed (rewritten, Q156). Rejected: a hook installed by
a shim in `.git/hooks`, which a new clone doesn't have and which covers one hook only.

## D191 — CI on every push and pull request, with no third-party action (2026-12-26)

`.github/workflows/ci.yml` builds and tests on Linux and Windows for every push to master and every pull request, then
runs `depbook lint` and `depbook audit` on Linux. `depbook.yml` runs `stale` and `advisories --used` each Monday; its
exit 2 (no source can tell) is a warning. Both ask for no permission: the checkout is a plain `git fetch`, and the JDK is
Corretto's own archive, checked by its SHA-256 (`scripts/ci/corretto.sh`); `CorrettoPinTest` keeps that pin inside the
range depbook approved, since `audit` can't read a download in a script.
*Why:* a red build or a new advisory shows at once, and no code but this repository's runs beside the build. Rejected:
`actions/checkout` and `actions/setup-java`, each one more supply chain to approve and pin; advisories in every run,
since a new advisory would fail somebody's unrelated change.

## D190 — Exit codes reach the shell: 0 fine, 1 no, 2 wrong usage (2026-12-26)

`Main.kt` parses the command itself and exits with the error's code, a usage error with 2. `gda` and `gda analyze`
without a command print their help and exit with 2; `optimize --expect` that doesn't reproduce exits with 1 once the
report is written.
*Why:* clikt-core's own `main()` exits through a function that does nothing, so every error, a wrong option included,
exited with 0, and CI or a script read failure as success (found when checking the codes). Rejected: Clikt's `main()`;
the full `clikt` artifact for its exit, which brings Mordant and JNA's native code (D001 chose `clikt-core`).

## D189 — Applying a recommended move (A1) (2026-12-26)

`optimize --apply 1[,2]` replays the run's moves on the start layout and, in the checkout, moves each asked move's
source files (`git mv`; a file only when every class it holds moves), a package that leaves whole with its tests and
resources, a provider's service line with it; a created module gets its `include`, a build file with the origin's
`plugins` block and its dependencies; each added module dependency goes into the build file (`api` for a library,
`implementation` for an application). Code edits, split parts, a package left split, `module-info.java` lines and
dependencies left unused go to a checklist (`<run>.apply.md`). Only in a clean git work tree; nothing is committed.
`--module-name new-1=:name` names a created module
*Why:* The owner (2026-12-26): "можно ли как-то сделать чтобы предложенное изменение можно было применить командой?" A
recommendation becomes a diff to build, test and measure (`--metrics --baseline`), and a shared study can reproduce the
change, not only the advice. *Why a replay, not the report's text:* the search is deterministic (RS2), so the moves come
from the same computation, and `--expect` proves it. *Why `api`:* the old module's users keep what moved until a major
release (SL5). *Rejected:* editing `module-info.java` and the build's own conventions (publishing, docs, test setup):
project-specific, listed for a person or an agent instead

## D188 — A report names the decisions behind its settings (2026-12-26)

The build packs docs/RUN-CONFIGURATION.md; the report's configuration block gets a `# D…` comment line before each key
whose reference row names decisions, and permalinks to the settings' reference and the decision log at the commit of the
gda that ran
*Why:* The owner (2026-12-26): "reference the decision in the output file": a shared report should say why each setting
exists, at the version that ran. *Why from the docs, not a table in code:* the reference rows already cite their
decisions, and a second list would drift. *Why a comment line before the key:* a `#` after a value joins the value when
the block is copied as a configuration. *Rejected:* a link per key (the rows have no anchors)

## D187 — A reproducible run (RS2) (2026-12-26)

`target.repository` and `target.commit` in the configuration (a checkout at another commit is warned about); the build
embeds gda's commit; the report's *Reproduction* section states the target's commit, the history window (flagged when
not pinned), gda's version and the JDK, and the result's fingerprint (start and end cost, one line per move: a key from
the moved nodes, where from, where to, a created module as "new", and the delta), also written as `<run>.fingerprint`;
`--expect <file>` compares a rerun line by line and names what differs
*Why:* The owner (2026-12-26): a study shared must be quick to rerun locally with the same recommendations. The search
is deterministic (R164 twice, identical); only the input varies, so the input is pinned and the output fingerprinted.
*Why keys and costs, not the report:* a report holds dates, paths and sections that change with gda's wording.
*Rejected:* a hash of the whole report (a new section breaks every comparison); a container image with the build (the
target's build fetches its dependencies anyway, and a JDK pinned by its toolchain is enough so far)

## D186 — Service providers as runtime ties (SL1) (2026-12-26)

`services = true`: registrations read from the sources (`provides … with`, `META-INF/services`); a class calling
`ServiceLoader.load` and referring to the service is its loader; a planned consumer naming the service
(`consumer.<name>.services`) whose reach (its seeds through the references) meets a loader takes the providers as uses
of its own, and reaches on through them. Providers are dead-code roots; a report section lists them
*Why:* R159 on Apache POI: the metafile renderers are found only through `provides ImageRenderer`, so their module's
gain went to .ppt/.doc users who never reach them, and the slide renderer that does reach them was not credited. *Why
uses, not edges:* an edge from the loader to the provider would put the plugin's module under the core's, a cycle
against the compile order (the injected-bean rule, R035, made the same choice). *Rejected:* every user of the service
interface taking the providers (a class naming the interface needn't load it); every consumer reaching a loader taking
every provider (R163: providers are optional, a factory works with the ones present; a binary-spreadsheet user took the
OOXML provider and with it every module); a dependency from the loader's module (a cycle)

## D185 — Split packages priced (2026-12-26)

A cost term: per package, each module beyond the first holding its classes costs `splitPackageWeight` (default 0),
counted incrementally per atom and from scratch; the package is the atom's main class's
*Why:* R159 on a large open-source library, assessed 0/1/39: every class move left its package in two named modules, and
each jar of that build ships a `module-info` (its build verifies it), so the module path would refuse them. With the
term (R160) the 40 moves fell to 3, each moving whole packages. *Rejected:* a ban on class moves in JPMS builds
(penalties, never bans: a build mid-migration may accept one); detecting JPMS from the jars (the read skips
`module-info`; a key is explicit)

## D184 — Closed modules (2026-12-26)

`closed = :a,:b`: modules nothing moves into or out of (a frozen group in the model), whose uses pin nothing, unlike
`freeze` (D-frozen pins every class a frozen module uses, since generated code can't follow a move)
*Why:* R157 on a large open-source library: its public classes moved into the examples, their only user inside the
build, and benchmark builders into the core library; freezing those modules would have pinned most of the library's API,
which the examples use. *Rejected:* `freeze` (pins the API); `applications` (their carried classes would be priced,
noise for tools); pinning the tools' packages (incoming moves still allowed)

## D183 — A pre-commit hook for privacy (2026-12-21)

`scripts/hooks/pre-commit` runs the privacy scan on the staged diff for each private term list, and greps the added
lines for short names from a private patterns file; either stops the commit. Installed per clone by a one-line shim in
`.git/hooks`; without the private folder it commits and says it skipped
*Why:* The owner (2026-12-21): a hook on pre-commit, after a push nearly published a target's short name the scan skips
(terms under three letters) and the hand grep caught only at push time. *Rejected:* the names in the hook itself (the
repository is public); `core.hooksPath` (a git configuration change for one hook); a Claude Code hook only (the owner's
own commits would go unchecked)

## D182 — Variant shapes (F13) (2026-12-21)

A report section over four shapes of "one of these kinds": an enum's constants (D181), a sealed type's permitted
subclasses (read from the class file), an open interface with three implementations or more, and an interface two enums
or more implement. Read per class: direct supertypes, instance fields (injected ones too), own methods and their
instructions; per method, the classes it tests with `instanceof` (a type switch). sealed → enum: three cases or more,
stateless objects with short bodies; sealed → beans: two cases or more each bringing a module no other part uses, at
most one type switch; beans → enum: stateless, short, framework-free implementations in one module; beans → sealed:
implementations in the interface's module, tested by type in two places or more; enums → enum: one module, most users
naming two of them
*Why:* The owner (2026-12-21): look both ways, sealed types that should open up, interfaces that should become enums,
every shape judged for every other. R153: without the framework rule, abstract repositories a framework implements read
as stateless implementations; without the body rule, the search's move generators (stateless objects, a page of logic
each) read as constants. *Rejected:* the field read F11 keeps (it drops classes without fields and injected
dependencies, the two facts this needs); sealed types from source text (the class file names the permitted subclasses);
method count alone (one method can hold a page). Amended after R153's assessment (0/1/6): a case class holds its
constant (read in a constructor or a getter), a class only comparing with it or passing it on doesn't; cases already
subclasses of one base get *move* (the enum next to them) or, inside the enum's module, *untag* (the base sealed, the
tag dropped); stateless means no instance or static fields and constructors without arguments; with history, rows ranked
by changes × modules above

## D181 — Gathering enums (F12) (2026-12-20)

A report section: per enum of four constants or more, who names each constant. A class naming more than a third of them
(at least three) is a shared user (a switch, a list, a registry); one naming a single constant and named after it
(`IMPORT`: `ImportHandler`) is a case class. Fewer than three cases with classes, or than a quarter of the constants
used, is a vocabulary and stays. Otherwise the split follows where the case classes live: all in the enum's module and
switched over in two places or more, a sealed interface; each case in one module and the cases in several, an enum per
module behind an interface; a case spread over modules, an interface with a bean per case and a registry by id
*Why:* The owner (2026-12-20): enums that things of different modules fall into are a path to decomposition, by beans,
interfaces, sealed types or several enums; R151: the job kinds enum holds every job's knowledge in the domain module.
R152's first cut (any constant's users in other modules) flagged 46 enums, colours and field lists among them: a
vocabulary is named where used, a registry's cases have classes of their own. *Rejected:* users by package or module
alone (vocabularies spread too); co-usage groups as the signal (a field list's users form groups as well); reading the
enum's constructor arguments (an enum in a lower module can't refer to its cases' classes above it)

## D180 — Feature moves: a module's weakly coupled clusters leave above it (ED1k, ED1l) (2026-12-20)

A move generator: in each module, a class reached from three packages of it or more besides its own is the module's
shared core and stays; the rest falls into clusters (the components left without the core, and each package's own
classes), each leaving into a new module above with everything of the module using it (its up closure), so nothing left
refers to it and no cycle can close. With the tables whose entities it takes go their repositories, and then the classes
writing only those tables, each with what it uses in its module (ED1l; also on D178's effect moves)
*Why:* The owner (2026-12-20, Q120): the domain module may stay, slimmed of its weakly coupled clusters. R144–R146:
every way out for the job classes closed a cycle, the down closures taking shared base classes along and the hand-picked
up closure missing users. *Rejected:* a core module extracted below first (the plan's first ED1k: the owner keeps the
domain module as the core); clusters by community detection (packages and components are what an owner reads, and the up
closure decides what leaves anyway); writers with all their tables (D178's objection holds for a service writing other
tables too). The three packages are a guess

## D179 — A table is a database's, not a name's (2026-12-20)

Effects (D176) count only the target's own modules: another repository's classes, and its copies of a repository, touch
tables of their own database even under the same name
*Why:* The owner (2026-12-20): the sibling service runs its own database, its job table a drifted copy, "even if tables
have the same name it doesn't mean it is the same table"; R139 counted the sibling's job services as writers of the
target's job table, through its copy of the repository matched by simple name. *Rejected:* a shared-database key per
repository now (no target shares one; added when one does); matching repositories by full name only (a copy at the same
path has the same full name)

## D178 — Effect moves: a table with its access (ED1d) (2026-12-20)

A move generator: each table's entity with its repositories as one move, into a new module beside the entity's or into
each module writing the table; tables written by exactly the same classes as one move. Also the entity with its closure
in its module: down (what it uses there), or up (what uses it there) with its repositories, at most half the module
(R144: an entity alone closed a cycle). Only where modules are the effects' unit
*Why:* The article's clusters start from a resource and its operations; atom moves take one class at a time, each step
paying the effects and references of the rest (a lone entity leaving its repository). The owner (2026-12-20): split the
domain module, job handling with its entities and repositories in a module of its own. *Rejected:* joining tables by any
shared writer (one service writing many tables would glue them all); moving the writers too (the services hold more than
the table's access)

## D177 — An effects cost term (ED1c) (2026-12-20)

`effectReadWeight` per class reading a table from another group than its entity's, `effectWriteWeight` per class writing
one; the home is wherever the entity atom is, so moving the entity moves it; at the unit level (modules, a one-module
build's packages). Default 0
*Why:* The article's score as a term: moves that gather a table's writers into its module, which the class-reference
terms price like any reference. *Rejected:* the repository's module as the home (an entity and its repository usually
sit together; the entity is the table's definition); one price per module pair (gathering the offenders would gain
nothing, the M6 lesson)

## D176 — Read and write effects on tables (ED1a, ED1b) (2026-12-20)

A class calling a repository method writes or reads the table of the repository's entity: a `@Query`'s SQL verb
(`UPDATE`, `DELETE`, `INSERT`, `MERGE` write), else the method's name by Micronaut and Spring Data's conventions
(`save`, `update`, `delete`, `remove`, `insert`, `persist`, `merge`, `upsert`, `store` write; `find`, `get`, `read`,
`query`, `search`, `stream`, `count`, `exists`, `list`, `select`, `load` read); any other name is no effect. A class
doing both writes. The report lists per table its home (the entity's module), writers and readers by module, and the
article's score crossing reads + 2 × crossing writes
*Why:* Zhidkov's effect-based decomposition (plan ED1): a table couples every class touching it, a write more than a
read, and a repository call is one class reference whatever it does. *Rejected:* reading the generated SQL (needs the
framework at build time); per operation (entry point) reach rather than per calling class (the moves move classes; the
reach can come later)

## D175 — Roles as configuration: imports a group may not make, packages of contracts (M10) (2026-12-20)

`forbid.<name> = prefixes` names the classes a module or package may not refer to; each file there referring to one
costs `forbiddenImportWeight`, once per file. At package depth `apiModules` may name packages: the contract term (D061)
at the package level
*Why:* R134 on gda: four files moved down into the data model and the cost model because those were all they imported of
the project; the architecture states those packages' roles (plain data with no Gradle types; the general model, no
Gradle, no ASM) and the imports show them. *Rejected:* a price on every move down the layers (moving a part down to its
users was the agreed fix on the Python target, D161); a closed package taking no new file (the cycle finder's move into
the cost model was agreed); per reference (one file misplaced once, as the vendor term counts it)

## D174 — A file may move into a new package of its own (package depth) (2026-12-20)

Where level 1 is packages (a module level above), the atom moves offer each file of a package holding more than it a new
package beside its own, keeping that package's layer
*Why:* R132–R133 on gda: the move report's right home, a package of its own, priced -109 against -52 for the commands'
package the search took, because only clusters were ever offered a new package; the assessments named `report` and
`analysis` packages the search couldn't reach. *Rejected:* a new module per class at module depth (single-class modules,
Q3/D078's reason); pricing moves down the layers (the agent's proposal: on the Python target moving a part down to its
users was the agreed fix, D161)

## D173 — A one-module build's packages are its units (M12) (2026-12-20)

At `depth = package` in a build with one module, `Problem.unitLevel` is the package level: the displacement and cycle
terms count packages (the acyclic constraint stays on modules, Gradle's rule). `layers` may name packages (no colon) at
package depth, ordering the packages of that name in every module; a package a move creates keeps the layer of the one
its first file left
*Why:* R129, gda on itself: 17 of 20 moves Disagree, modularity alone moving files and whole packages with nothing
holding a package's role; every module-level key (`layers`, the cycle and displacement terms) counted the one module.
*Rejected:* a separate `packageLayers` key (one order, its level told by its names); the unit switched by a key (a
one-module build has nothing to count at modules)

## D172 — A function to split by its statements is reported (PY21, Split Phase) (2026-12-20)

For a part split off by an upward import (D159), its function's statements (a dict returned or assigned whole, by its
entries) divide into those reaching the import's module and those reading the file's own members; when both exist, the
report lists the lines, in a section and in the part's move. A top-level name many files bind (5 or more and a tenth: a
logger) is no member of the file's own
*Why:* R122: the data folder's summary should keep the folder's facts and give the models list up; R127 lists exactly
those lines. *Rejected:* statements as atoms the search moves (a code change the owner writes; the report names it)

## D171 — A command line kept as data is a command reference (PY22) (2026-12-20)

A tuple of two strings or more matching the key path of a module-level dict elsewhere (`("orders", "export")`, a command
table's group and name) refers to what that entry refers to in other files, as a new kind, `COMMAND`: shown in the
report's layering and cycle tables and in dead code, no edge of the cost
*Why:* R115, R123: the core's job list starts commands by their command line, unseen. R127, first as a deferred import:
the command functions became used from a lower layer and one was split off to move down to the jobs; a process started
by name imports nothing. *Rejected:* matching single strings (any word naming a function)

## D170 — Each move names the chain it belongs to (M9) (2026-12-20)

A move whose files (a split file's parts counting as one file) later moves carry on, undo or continue says so in its
section, with the net start → end of the chain's files: "Judge the net change"
*Why:* R115: three moves for two destinations judged one by one; R119: a part out, the rest after it, the part back to
it. The "Net result" section collapsed chains, but the assessments judge the moves. *Rejected:* a two-move lookahead
first (M3: a slower search, for a case the report can name)

## D169 — An import repeated in several functions counts its uses once (2026-12-20)

The Python reader reads each distinct import (its form, kind and place) once per file
*Why:* R124's assessment: a file importing the page locally in seven functions had its 8 references counted 56; a
quarter of the project's references were such copies (3 171 → 2 411), inflating modularity where files repeat local
imports. *Rejected:* counting per function (the uses are file-wide already)

## D168 — A split part pays the lift like any file (D160 corrected) (2026-12-20)

R122's exemption for parts split off by an upward import is removed
*Why:* R125: once references were counted honestly (D169), a runner's part calling the page's catalog moved up into the
viewer (−3.6) and beat the catalog moving down to the core (−2.5, judged Agree) for the same upward reference; the
exemption had no verdict behind it, and the one exempt lift judged (R122) was Partly. R126: 3 moves, 3 Agree.
*Rejected:* skipping an import split where the callee has a user split (it would free a pinned catalog's part to come
down)

## D167 — A split part's report counts its own tests, and its members are part of its verdict (PY19) (2026-12-20)

The tests line of a part counts the test classes touching its members (the rest: those touching none of the other
parts'); a move's sources hash includes its parts' members, so a part that changed is assessed again
*Why:* R122–R123: a part was said to need the whole file's test classes; R123's grown catalog part was given R122's
verdict. *Rejected:* a new key per part content (the verdict of the same move would be lost, not re-checked)

## D166 — Lookups by name are references (PY18) (2026-12-20)

`getattr(obj, "name")` is the chain `obj.name`; a top-level function passing a parameter to `getattr(obj, param)` (in a
closure too) makes each call of it with a literal the chain `obj.literal`, from the calling function or name
*Why:* R115, R117, R123: a command part reached through such a table looked free to move into its plugin; seen, the move
would add dependencies on a cycle (R124), so it is no longer proposed. *Rejected:* command lines kept as data
(`("orders", "export")` in a job list): a project's own dispatch convention, not a language fact

## D165 — A user split's part is closed over private reads and the tables read with it (2026-12-20)

After the closure over uses (D161): a member left behind reading a private (`_`) member of the part joins it, and the
top-level names an outside function reads together with the part join it, repeated to a fixed point
*Why:* R123: the page kept a section table rebuilt from the part's private merge, and the command reading the catalog
read its sections and its when-applies table too. *Rejected:* functions read together (R124: the page's handlers read
the catalog with the drawing functions, and the part took nearly the whole page)

## D164 — A Python module-level statement counts under the name it builds (PY20) (2026-12-20)

The reader gives a top-level assignment's uses (`X = ...`, `X[k] = ...`, `X += ...`, `X.update(...)`) to the name `X`,
not to module-level code `""`; a tuple target's other names use the first. In a cohesion split, a Python file's members
are its declared functions and classes; its names are fields (a table of its functions joins no halves)
*Why:* R122: a catalog part moved without the merge building it at import, its builder and two constants (it would
refuse every plugin's setting). *Rejected:* module-level code as a member of its own (it would hold the whole file)

## D163 — `--try <move key>` prices a move at the start (2026-12-20)

`gda analyze optimize --try '0|a.B#2|=:core'` prints the move's delta and its terms in the log, or the constraint
forbidding it, before the search
*Why:* R118: the catalog part's move was not made, and why (+12.2: the split's +34 against upward −10) took a code read.
The assessments name the right move; the question is what holds it back. *Rejected:* a report section for every judged
move (the triage's replay does that for moves already judged)

## D162 — A pin on a Python file keeps the file, not the part a split extracts (2026-12-20)

A configured pin holds the file (its name and the rest); the part split off by its users (D161) or an upward import
(D159) is a new file and may move. A class pinned for a frozen module's or an entry point's sake still holds every part,
and so does a package's `__init__`
*Why:* R119: unpinned, the page followed its catalog into the runner by modularity (a chain the split's refund paid).
The owner's architecture names the page's home, not its catalog's. *Rejected:* a pin of the rest by name (the rest's
atom is the file's own name)

## D161 — A Python file split by its users (PY16c, Extract Class) (2026-12-20)

With `splitClasses` and `layers`: the top-level functions and names a module of a lower layer uses, with every member of
the file they use in turn, become a part; the rest stays. Skipped when nothing would stay. An upward-import split (D159)
wins on the same file
*Why:* R111: a settings catalog that three layers use sat in the page drawing it; the whole page moved (Disagree). R118:
the split stops that move; R119–R122: the catalog part moves to the core. Module-level code initialising a moved name
stays with the rest (a known gap). *Rejected:* every user's members as a part (a file used from three places would
shatter)

## D160 — A file lifted up the layer order pays (`liftedWeight`) (2026-12-20)

With `layers`: each atom in a higher listed layer than the one it started in costs `liftedWeight`; a move into a module
in no layer (a plugin) is no lift, and a part split off by an upward import (D159) is exempt: extracted to go up
*Why:* Measured on R095–R117's judged moves: up the listed layers 17 Disagree, 2 Partly, 2 Agree (both before the layers
existed); down 7/5/4; into a plugin 0/2/3. R120: `upwardWeight` 20 paid a ground file escaping its own upward import
(judged wrong in R103). *Rejected:* a ban (a penalty shows what it costs); `upwardWeight` back to 5 (it left the lower
layer's use of a page unpaid, R118)

## D159 — A function alone importing a layer up is a part of its own (PY16b) (2026-12-20)

With `splitClasses` and `layers`: in a Python file, a top-level function that alone imports a module of a higher layer
(or in no layer), with the functions only it calls, becomes a part; a vendor module's import gives the part that
vendor's label (M1b's rule, D103)
*Why:* R112: cohesion kept the data folder whole (its summary and its move code share a helper), and the change the
assessment asked for is cutting the summary's one upward import. R113: unlabelled, a command's function for one plugin
went to the launcher, the one module reaching every plugin; labelled (R114), to its plugin. *Rejected:* every upward
import's users as parts (a file used from three layers would shatter)

## D158 — Python files split into parts (PY16, M1 for Python) (2026-12-20)

The reader gives each reference the top-level function or class it sits in (`fromMember`; `""` for module-level code),
each top-level definition a reference to itself, and each one's uses of the file's own names; with `splitClasses`, M1's
cohesion split (D101) applies to Python files, in groups of two or more
*Why:* R111: two Disagree moved a whole file where part of it should move; a file's functions are its methods. Groups of
two: a Python file's halves are small (a summary and its helper). The self-reference keeps a function referring to
nothing of the project (a helper over the standard library) in its group. *Rejected:* a split per function (hundreds of
parts: R052's slowdown)

## D157 — Modules imported by name (PY13) (2026-12-20)

In a Python file calling `importlib.import_module` or `__import__`, its module-level strings (alone or in a list, tuple
or set) that name one of the project's modules, absolutely or relative to the file's package, are deferred references
*Why:* R103, R106: a package loading its modules by a list of names (`import_module(f"{__name__}.{name}")`) looked like
it had unreachable leaves, and they moved out. Only the file making the call: a list of names another file imports (a
plugin list) is configuration's to model. *Rejected:* every string naming a module, anywhere (strings name modules for
logging and messages too)

## D156 — A least gain per move (2026-12-20)

`minGain`: the optimizer makes no move gaining less, after every price; 0: any gain
*Why:* R109: a move gaining 0.0 after its displacement price was still made (break-even). *Rejected:* a noise estimate
by resampling the counts (the analysis's second hurdle; more work, to measure first)

## D155 — A price for each displaced file (2026-12-20)

`cost.displacedWeight` per atom outside the module it started in: the review a moved file costs. State-based, so a chain
of moves pays once and a move back is free
*Why:* R098, R103: moves gaining 0.3 were proposed, and the assessment judged every move gaining under 10 wrong (11 of
11, R103). Both analyses of the search put a move's own price first. *Rejected:* a filter on the report (it hides what
the move costs; a price lets a large gain pay for it); a price per move (path-dependent: outside the state's cost)

## D154 — A package's `__init__` is pinned (PY12) (2026-12-20)

gda pins every Python package's `__init__`; dead code lists it as a root ("run on its import")
*Why:* An `__init__` is the package itself: it can't move as a file, only by renaming the package, which is no move (a
fact, not a judgment, so no penalty to weigh). *Rejected:* references from each file to its package's `__init__` (R099:
an `__init__` holding code still moved to its one user outside; R103: a moved file kept a reference to its old package's
`__init__`, where Python would run the new one's: a fixed edge can't follow the file); first built with both (D154's
first form, R102)

## D153 — A layer order of the modules (DM6) (2026-12-20)

`layers = :a < :b,:c < :d`: each listed module a layer, the lowest first. `cost.upwardWeight` per unit of reference
weight from a module to one of a higher layer; within a layer or down, free; a module in no layer sits above them all. A
module a move creates takes the layer of the module its first class left. The report lists the upward dependencies at
the start, by kind
*Why:* R098: with the larger terms off, 21 of 25 moves shuffled files between the core's own packages, which one label
can't tell apart. Per reference, not per pair (R095's pair price was gamed by concentration, M6); a split-off module
keeps its layer, or splitting would escape the order; an unlisted module on top, or moving files into it escapes the
order (R101: the whole ground moved into an unlisted module). *Rejected:* a constraint (a ban hides what it costs); a
cycle measure (PY15) alone, since a layering is the owner's knowledge, not the graph's

## D152 — Verdicts per target; no package renames for Python (2026-12-19)

The report's triage counts and its "judged moves no longer recommended" use only the verdicts whose recorded move names
one of the run's classes or groups; a verdict with no recorded move is left out. A Python project's report has no module
packages or renames (Q23)
*Why:* R095: a Python project's report listed 153 verdicts of a JVM target, its class names and reasons, from the shared
triage file: wrong, and a leak if a report is passed on. The rename advice made nonsense of dotted module paths.
*Rejected:* a triage file per target (every existing run's verdicts would need moving; the move names the target
already)

## D151 — Configured Python modules (2026-12-19)

`python.module.<name> = prefixes`: the files under each listed package, or the listed files, form the module `:<name>`,
the longest prefix winning over the subpackage rule; a Python read is not cached (a second's work, and it depends on
this setting)
*Why:* The owner's project names its plugins in one list, three of them single files in a shared package: the subpackage
rule would hide the plugin architecture the run must judge. *Rejected:* a deeper package level for everything (it splits
the core too); reading the project's own plugin list (a convention of one project)

## D150 — A cost per module dependency on a cycle (2026-12-19)

`cost.cycleWeight` × the arcs at the module level whose two modules are strongly connected, a global term (recounted per
trial from the kept arcs, from the edges alone in `costFromScratch`); tests' uses don't count. A report section lists
each start cycle with its dependencies by kind
*Why:* D148 only keeps moves from adding to a cycle; a term makes moves that break one win, as penalties do elsewhere
(D047). *Rejected:* a count of cycles (one move can merge two and look like progress); modules on a cycle (a cycle of
eight weighs no more for each extra tie)

## D149 — Deferred and type-only imports (2026-12-19)

Two reference kinds, `DEFERRED` (an import inside a function) and `TYPE_ONLY` (under `if TYPE_CHECKING:`), from the
Python reader; their edge weight is the count times `python.deferredImportWeight` / `python.typeOnlyImportWeight`
(default 1, rounded up, 0 drops them); the module cycles section shows each dependency's imports by kind. The read
cache's version changes (26)
*Why:* R093: most imports on the start's eight-module cycle were deferred, a deliberate workaround the counts hid.
*Rejected:* dropping them (the design still depends on the module); a weight per edge in the reader (the report could no
longer show them apart)

## D148 — Module cycles in a Python project (2026-12-19)

The start may hold module cycles (Python packages may import each other); a move may not add dependencies on a cycle
(the arcs inside strongly connected modules); the start's cycles are logged. For an acyclic start the rule is the old
one, and a Gradle read still refuses a cycle at the start
*Why:* The first Python run stopped on a cycle of eight modules; refusing it hides the finding, ignoring it lets moves
add to it. *Rejected:* no constraint for Python (moves could tie more modules into the cycle); a cost term now (planned:
PY8, measured first)

## D147 — Reading a Python project (2026-12-19)

`PythonReader` builds the same read as a Gradle build: atoms are Python modules (files; a package's `__init__.py` is
`pkg.__init__`), gda modules the root package's subpackages (a package with only an `__init__` and subpackages is
descended into), references the imports resolved to the project's files (relative imports, attribute chains for members,
`__init__` re-exports followed to the defining file; a class base makes an inheritance reference), module dependencies
the imports between modules, tests (`tests/`) fixed users assigned to their own file by name (`test_x.py` → `….x`) or by
most references; a `src/` layout's files keyed for the history by their path under `src`
*Why:* The optimizer, terms and reports work on the read unchanged, so a second ecosystem costs one reader. *Rejected:*
classes and functions as atoms (a file is what moves, Q22); packages as modules at every depth (a project has one
distribution, its top-level subpackages are its parts)

## D146 — Parsing Python (2026-12-19)

One standard-library script gda ships as a resource (`ast.parse` of each file, never importing the project's code; JSON
out: modules, imports, classes, functions, decorators) behind a `PythonParser` interface; the first runner starts the
system Python (`python -I <script>`), a GraalPy runner can execute the same script inside the JVM when gda is
distributed without a Python
*Why:* The owner: the system Python now, replaceable by GraalVM if gda is distributed. The script and its JSON are the
contract, so a runner swap changes nothing downstream and leaves one parser to maintain. *Rejected:* GraalPy now (a
large dependency for a machine that has Python anyway); a parser per runner (two grammars to keep in step); a Kotlin
Python grammar (ANTLR: a dependency, and a grammar that trails Python's)

## D145 — The license (2026-12-19)

Apache License 2.0, in the repository's first commit (history rewritten before the first public release's users came)
and in the release zip
*Why:* The owner's usual license: permissive, with a patent grant, suits a tool others run on their builds. *Rejected:*
MIT (no patent grant); a license added only at the tip (the published history would hold unlicensed commits)

## D144 — An agent's entry page (2026-12-18)

`docs/AGENT.md`: the page a user points their agent to, with the rules and why (ask first, the target read-only, its
facts stay local, judge every move, count the verdicts, a reproducible test per Disagree, decisions with reasons, the
privacy scan), then the gda skill
*Why:* One URL starts the whole cycle from the team's repository. *Rejected:* the skill alone (an agent outside gda's
checkout doesn't load it)

## D143 — The privacy scan (2026-12-18)

`scripts/privacy_scan.py` (Python, standard library): the target's terms from its git metadata and sources (people,
domains, modules, packages, classes, tables, ticket prefixes, paths; vendor keywords from a run configuration), a scan
of the staged diff, the tree or the whole history, and verdicts per term (Agree a leak, Partly reword, Disagree not a
leak, with the reason) kept in the git-ignored runs folder; a skill says how to judge and fix
*Why:* A hand-made grep list missed a fixture built from the target, its ticket prefix and a vendor abbreviation, found
only by an audit before publishing (2026-12-18). *Rejected:* a gda subcommand (the scan must run before gda is built, in
any clone); a pre-commit hook (an agent judges each hit's meaning; a hook only blocks)

## D022 — Colors (2026-12-05)

Plain ANSI codes; `--color auto` colors when `System.console()` exists and `NO_COLOR` is unset
*Why:* No styling library (D013). On a JDK newer than 21, `System.console()` exists even when output is redirected: use
`--color never` there.

## D142 — Library use density (Q95) (2026-12-08)

A report section: per library, its jar's extracted bytes against its use (call sites; calling methods, classes, modules;
the library's members called; the effective number of users, 1 / Σ share² over calling classes; megabytes per calling
method). Candidates to replace: one or two effective users, five members or fewer, 1 MB or more, each with a verdict:
kept anyway (another library the code uses depends on it or names it), types only (a compile-time need: `compileOnly`),
or replace those members by their implementation (or isolate the user)
*Why:* The owner: a library spread over many methods against one a single method uses; when concentration is high and
density low, replace it by that method's implementation. On the target (R091): of 11 candidates, 8 are kept anyway by
another library (a native runtime the SDK's client loads, a reflection library the JSON module needs), 3 are types only
(an API-documentation annotation, 7.6 MB, in one service). *Rejected:* a cost term first (the verdicts need a person or
an agent); counting by class only (a class with one call and one with hundreds would weigh alike)

## D141 — Dead code: test-only users and typealias files apart (Q93) (2026-12-08)

An unreachable class some test uses is listed as "only tests use" (a test helper or an untested leftover), not dead; an
unreachable file facade that refers to nothing is a file of typealiases, used through them, listed apart like constant
holders
*Why:* R089's dead-code list against the target's history: six typealias-only files the team placed on purpose (one
alias named in 196 files), one class tests and a migration use. *Rejected:* dropping them from the report (an untested
leftover is still worth a look); reading typealiases now (Q76, larger)

## D140 — Libraries every module declares weigh nothing (2026-12-07)

A library that nine in ten code modules declare directly on their runtime classpath (a convention plugin), with what it
brings, has no bytes in the library term
*Why:* F045's check: the model credited about −380 for a serialization library leaving four applications when its users
moved; every module declares it through the convention plugin, so nothing left. *Rejected:* every declared library as
fixed (a move's pull request may drop a module's own declaration, as D128 holds for project ones); counting by plugin
(the build files' plugin logic isn't read)

## D139 — A cached read is stale when the sources change (2026-12-07)

The read cache keeps the sources' fingerprint beside it (`<cache>.sources`: the commit, the changed and untracked files,
the uncommitted diff, hashed); another fingerprint reads again
*Why:* F045's check measured a worktree before and after the change and saw no difference: the cache was keyed by path
and format only. *Rejected:* hashing every source file (slower than git's view, and the build output isn't in git
either); `--refresh` by hand (forgotten once already)

## D138 — A trial undoes its edge counting from a journal (2026-12-07)

While a trial moves its classes, each change counting edges and uses makes to their maps is noted (kind, container, key,
old value); the undo restores them in reverse instead of counting every edge back
*Why:* The owner's idea (MVCC: keep the old version instead of recomputing it): undoing a trial counted all its edges
again, half of the edge counting that was 51 % of a step. Checked: a randomized test predicts every applied move after
many trials; ten moves of R085 gave the same deltas with and without. Speed not yet measurable: 106 and 128 s with the
journal against 124 and 113 s without, on a machine busy with a worktree's build. *Rejected:* persistent maps for every
structure (every read slower, and reads outnumber writes); a copy of the layout per trial (copying costs more than
counting)  Withdrawn (measured on a quieter machine, three alternating pairs of ten moves): 89.8, 140.9, 111.3 s without
the journal against 108.7, 132.0, 112.0 s with it (means 114 and 118): no gain the spread can show; the journal was
removed for simpler code. Noting each change costs about what counting it back saved.

## D137 — Each move names the tests it carries (Q4) (2026-12-07)

Test fixtures (`testFixtures`) are read with the tests and remembered (read cache 25). Each move gets a *Tests* line:
its classes' own tests that move with them, other test classes using them per module (each module's tests need the
target), test fixtures using them (their module must see the target, or they move)
*Why:* R079: three of five Partly verdicts were tests the move had to carry (a fixture extending the class, another
module's spec building it). A report line, not a cost term, first: whether a test moves is the owner's choice.
*Rejected:* a cost per test class (a spec split by size would weigh several times)

## D136 — A misplaced class's commits are all foreign (Q72) (2026-12-07)

In the team term, the commits to a class outside the modules its vendor label puts it in count as foreign whoever made
them
*Why:* R079: a vendor-neutral export service moved into a vendor's module on the team term (−1 000): its editors were
that vendor's team, so its commits became the module's own. Ownership isn't vendor. *Rejected:* dropping a misplaced
class's commits (leaving its module would still credit the move); a vendor-to-team mapping (teams cross vendors)

## D135 — Vendor labels from content (Q71) (2026-12-07)

`vendor.fromContent`: a core class (by name) referring to classes of one vendor only, at least three of them and a third
of the classes it refers to, takes that vendor; a class one vendor's name labels that refers to at least two classes of
another vendor it may not depend on is the core's (a bridge). Overrides win; contract parts stay the core's. The report
lists each change
*Why:* R079/R082: the one Disagree left was an all-vendor package under a neutral name counted as core, pulling a
planner out of the vendor's module; bridges were set by hand (`vendor.class.X = core`). *Rejected:* iterating to a fixed
point (labels feeding labels drift; one pass over names is explainable); a share alone (a hub referring to many classes
of one vendor among hundreds stays core by the third)  Amended (R086's review: 11 of 29 labels right): references to the
class's own subtypes don't count; a subclass of a core base three or more classes extend keeps its name's label (a
registry's members); a bridge needs three classes of the other vendor or a third of its own vendor's.

## D134 — A run may fix its history window's end (2026-12-07)

`historyUntil` (an ISO date-time with offset): git history is read for the `historyDays` before it instead of before now
*Why:* Rerunning R082 to check D133's caches read three commits made in between: the co-change term moved by 6 and so
did every later cost, hiding whether the code or the history changed. *Rejected:* a commit as the end (`--since` stays
relative to now); caching the history read (stale without saying so)

## D133 — A trial computes the global terms once (2026-12-07)

The layout keeps a version, a new one for every change and the old one back when a trial undoes itself; the global terms
are cached per version, and undoing a trial skips scoring. The applications' runtime arcs are kept in step with the arc
weights instead of rebuilt from every level's arcs per closure; each module's libraries are bits ORed along a closure; a
group's missing libraries are cached like their size
*Why:* R081: 45 s a step, the global terms (every application's closure) computed four times per candidate, and the
closures rebuilt from all arcs. The same run with these: identical moves and costs, 15 s a step (30 → 15 minutes); a
profile then showed edge counting (hash maps keyed by group names) as the next cost. *Rejected:* a Bloom filter for the
libraries (a few hundred: an exact bit set is as small and never wrong); caching candidates' deltas between steps
(global terms make every delta depend on every move) Amended (the owner: numbering and caching): atoms numbered, each
edge's ends and each atom's chain in arrays; the edges between groups at an acyclic level kept as edges move (a cycle
check no longer scans every edge); each application's closure cached with the groups it reached, a trial recomputing
only the applications reaching a group it changed; library names memoized. Checked by a randomized test predicting every
applied move's change after many trials; on the target R082 ran in 10 minutes (13 s a step), but its rerun read new
commits, so the identity check needs a fixed window (D134)

## D132 — Package-subtree ties (Q67) (2026-12-07)

`subtreeTieWeight` per class pair (a, b), a referring to b, b's package a's or one above it, the two in different
modules; parts of one split class aside. Default 0
*Why:* The Partly analysis (R079): 4 of the 7 open Partly entries are a class leaving the classes of its own package
subtree that use it, and the kept Disagree moves are single-class tails split from their package; at `depth = module`
nothing priced a package's cohesion. The prefix rule spares the agreed data-class tails, whose users sit in unrelated
packages. *Rejected:* a split-package count (it charges those agreed tails, and rewards consolidating packages already
split for nothing); package depth (the move generators change, and pull requests grow) Amended (R081's assessment): same
package only, one pair per class pair, no subtype-to-supertype pair. The "or above" half pulled classes toward catch-all
parent packages (two Disagree moves) and fought agreed moves through a framework's base package (+1 500 to +8 600); a
class split in two counted each use twice.

## D131 — A judged class replays with the parts it has since gained; a blocked move names the reference closing its cycle (2026-12-07)

The dropped-moves table replays a judged move naming a whole class `X` with `X`'s split parts (`X#2`) and contract
(`X^`) still beside it, when the move as recorded is forbidden; a key naming a part keeps it alone. *Blocked by a cycle*
names the moved class's reference back to what stays (`A → B`)
*Why:* R079: agreed moves recorded before contracts were extracted showed as "blocked by a cycle"; the witness showed
each service referring to its own contract left behind, a cycle the judged move never had. *Rejected:* always expanding
(a key naming `X` alone after the split means the part)

## D130 — Alternative implementations of one capability (Q75, Q87, Q88) (2026-12-07)

A report section: libraries doing the same job side by side (HTTP clients, JSON libraries, an SDK's HTTP transports),
each with the modules whose main classes use it and how many classes (the migration's size), the applications carrying
it and its jar's megabytes; a library no class uses came in transitively. Which libraries are alternatives:
`alternatives.tsv`, committed with gda, holding only conflicts met in an analyzed build (the owner: not every library of
a kind); candidates outside it from the jars, offline: a service interface two libraries provide (`META-INF/services`).
Each member shows its POM's description (in the jar, else Gradle's cache beside it) and, with `describeLibraries`, a
one-line summary from the POM's site (`<meta name="description">`, else the first paragraph), cached in `~/.gda/cache`
*Why:* The owner: two JSON libraries, three HTTP clients and two LLM clients side by side, each a second way of doing
the same thing and its megabytes on every application. Maven Central shows the POM's description and nothing more (no
categories; checked in a browser); a category site has them but bars automated reading. *Rejected:* a cost term first
(Q88: a report first, a term after a run shows it right); the network during an analysis by default (the sites together
would see the build's libraries: opt-in); a catalogue of every library of a kind

## D129 — A declaration used through its `api` exports holds while the use lasts (R079) (2026-12-07)

With `declaredDependencies`, a runtime declaration A → B that no class of A uses, while A uses a module B exports
through `api` (transitively), is not stale: it is an arc of the closures while A's code refers to one of those exports,
and the move ending the last such use deletes it with that use. The *Stale project declarations* section lists them
apart, to replace by the modules used
*Why:* R079's assessment: an API module's declaration, kept for the one client it re-exports, counted as a fixed arc, so
the move that ends the client's use (an agreed one) got no credit for the API module's other clients, and the stale
section priced a line that can't simply go. *Rejected:* treating them as used (the re-exported modules A doesn't use
stay on the classpath through the line, which code-only closures miss); as stale (holds forever)

## D128 — Stale project declarations in the applications' closures (Q86, plan Q33) (2026-12-07)

With `declaredDependencies = true`, a module's runtime declaration (`api`, `implementation`, `runtimeOnly`) of another
module that no class of it uses at the start is a fixed arc of the closures: what it brings stays on the classpath
whatever moves. Declarations a move makes unneeded count as deleted with it. From the build files (D083's reading), the
target's own
*Why:* R075's best library move promised ~197 MB a stale declaration keeps (F031): without the arcs the model credits
moves that need a build-file edit nobody made. *Rejected:* every declaration as a fixed arc (a move could then never
drop a used dependency, and the move's own pull request deletes the line); the Tooling API's resolved graph (another
configuration resolved per project, the cache's shape; the regex reading already serves D083). Off by default, so old
runs are unchanged. With it, the report's *Stale project declarations* section prices each line alone and all together
on the starting layout (R079: 27.7 MB over six applications)

## D127 — Churn of the moved classes (G4) (2026-12-07)

Each move's section says how many commits touched its classes in the history window, and how many of them none: stable
code is safer to move, churning code conflicts with open work. From the change history the run already reads; nothing
without it. A report line, no term
*Why:* The plan's G4. *Rejected:* a cost term (stability is a reviewer's concern, not a structure's)

## D126 — Configuration keys (S2) (2026-12-07)

The keys Kotlin and Java code reads (`@Value`, `@Property`, `@ConfigurationProperties` prefixes, `getProperty`, and any
`${key}` placeholder, the escaped Kotlin form too) against the keys the main `application*.yml` files define (flattened
by indentation; their own placeholders are reads). Only the namespaces the code reads: keys there no code reads are
unread; keys read with no default, no nullable type and no definition are undefined. A report section
*Why:* The plan's S2. *Rejected:* every YAML key (R078's first pass: the framework's keys and the declarative clients'
addresses read through placeholders in other annotations showed as unread)

## D125 — Methods to move (Q35) (2026-12-07)

A method one other class calls: listed when it refers to that class more than to its own (Feature Envy), or when it
lives in another module than its caller and doesn't touch its own class. Interfaces, abstract classes (query method
declarations), generated references, accessors, constructors and nested classes' members aside. A report section
*Why:* The owner (Q35): a method only one other class calls moves into it. *Rejected:* Feature Envy alone (R077: one
candidate; services refer to their parameters' types, not their callers); repositories' query methods (R077: they filled
the table, and moving them isn't the point)

## D124 — Constants declared in several places (Q36) (2026-12-07)

From the main Kotlin and Java sources (frozen projects aside), literal `const val` and `static final` declarations: one
name and value in several files (merge), one name with several values (rename apart or align), one string of eight
characters or more under several names. A report section
*Why:* The owner (Q36): constants merged and split. *Rejected:* bytecode (the compiler inlines constants: their
declarations and uses are only in the sources); splitting holders by their users (the inlined-constant uses of D075 are
per class, a later step)

## D123 — Thin module dependencies (Q37) (2026-12-07)

A declared module dependency whose calls all go to one class of the other module, to one or two of its members
(constructors aside), with the class's size: a copy of a small member, a move of the member or of a small class cuts it.
A report section
*Why:* The owner (Q37): a copy instead of a dependency when the dependency is a small method. *Rejected:* pricing copies
in the optimizer now (a copy duplicates code: the report lists the candidates for review first)

## D122 — Library weight as a cost term (L2) (2026-12-07)

`libraryMBWeight` per megabyte (extracted) of the external libraries an application's closure needs, each library once
per application, its own groups included. An atom needs its libraries (the library model's references, D046) and their
dependencies; the bytes come from the deployables' runtime jars (D120's read), matched by group and name. `Layout`
counts per group at the applications' level the libraries its atoms need, updated on both sides of a move; the closure
walk unions them per application. Default 0
*Why:* R070: moving a 48 MB SDK's only users out of a shared module saved it on four applications and no term saw it;
with the term, the optimizer can propose such a move itself. *Rejected:* pricing only libraries an application doesn't
need (needs reachability from entry points per move, D120's report does it once); pricing by class count (`library`,
D046: a 49.5 MB native library has 300 classes)

## D121 — Classpath clashes (B2) (2026-12-07)

Each deployable's runtime jars (D120's read) are scanned for class files two jars hold (module descriptors and
multi-release entries aside); pairs of jars with their shared classes, and how many differ by CRC; the same pair in
several applications shown once. A report section
*Why:* The plan's B2, cheap once the runtime jars were read: which copy loads depends on the order of jars. *Rejected:*
comparing library versions only (Gradle resolves one version per module; the clashes are between different artifacts
holding the same classes, an API renamed between groups, a fork)

## D120 — External libraries' weight per application (L1) (2026-12-07)

The read takes each deployable's runtimeClasspath jars (init script and parser in step; cache version 24) and weighs
them in extracted bytes. An application needs a library when a class it reaches (its own, the entry points of every
module it packages, and what they refer to) refers to the library, or a needed library depends on it. Unneeded libraries
some class of the build uses are findings: move their users into a module only their applications take; unneeded ones no
class refers to are listed to check (drivers, backends, service providers are runtime-only). A dependency several
unneeded libraries bring is counted under none. For the top 15 proposals, the bytecode of the libraries the carrying
applications need is searched for the candidate's root package: a hit is an optional dependency loaded on some path
(R073: the SDK's checksums and its native library), proposed only as a check. Large needed libraries get the part their
code reaches inside the jar (a generated client by its operations, D119). Metrics `appLibraryMB`, `appUnneededLibraryMB`
(code libraries only). A report section, no cost term yet
*Why:* R070: a 48 MB SDK left four applications and no structure metric moved. *Rejected:* compile classpaths (an
`implementation` dependency's libraries reach the applications at run time, not at compile time); counting runtime-only
libraries as unneeded (R071: drivers and service providers flagged for removal)

## D119 — Splitting a library jar (`gda analyze jar`) (2026-12-06)

A jar read as bytecode, its build never run: each class file's extracted size and the classes it names. An operation is
a `…Request` with its `…Response`; its closure is its request, response, marshaller and paginators and what they reach,
the service's root-package classes (the clients) not entered. Operations group by resource (the name without its verb,
made singular), resources into families by their first word. A family's jar holds the classes only its operations reach;
a family reaching more shared bytes than its own depends on the owners' jars instead; the asynchronous client and its
publishers form a jar of their own; the core keeps the rest. `--uses` sizes one user: the core and its families, and the
lower bound of its operations' closures. Classes keep their packages. `--keep-list` writes slimming level A for `--uses`
(F039): everything outside the model, transform and paginator packages but the async client, every class the synchronous
client names with their builders and supertypes, the modeled exceptions, the used operations' closures
*Why:* The owner's issue against an SDK: a service jar 48 MB extracted, too big for a function's limit; split it without
moving classes between packages. A Maven build gda can't read, and needn't: the published jar holds the structure.
*Rejected:* reading the build (Maven; and running a third-party build); one jar per operation (398 jars)

## D118 — gda as an MCP server (F7) (2026-12-06)

`gda mcp --allow <dir>`: stdio, JSON-RPC 2.0, one message per line, replies on stdout and logs on stderr; a small JSON
reader and writer of its own. Tools: `gda_run` (starts `analyze optimize` as a child JVM, returns a run id at once),
`gda_status`, `gda_stop` (the child and its descendants), `gda_report` (sections, or one section), `gda_assessments`.
Every path must resolve under an `--allow` directory. Registered with `claude mcp add`
([docs/MCP](../../../docs/MCP.md))
*Why:* Agents run gda's long runs and read reports through tools instead of shell and file parsing. *Rejected:* the
official MCP Kotlin SDK (a new dependency needing the owner's yes and a trust analysis; gda needs only stdio JSON-RPC)

## D117 — The rest of the catalogue (F6) (2026-12-06)

One report section. Data clumps: triples of parameters (name, type) met in the methods of four classes or more, two
method names at least (one abstract method's overrides repeat its parameters by design), triples met in the same methods
joined; the compiler's parameters (an enum's name and ordinal) and `copy` aside. Message chains: three getters or more
in a row, each on the previous result's type, safe calls allowed. Duplicated methods: a body of 15 instructions or more
with one fingerprint (opcodes and operands, local slots aside) in two classes or more, with the target's common
supertype if any; lambda bodies and inline functions' copies aside. One implementation: the target's interfaces and
abstract classes implemented once, API modules aside. Refused bequest stays in *Extension points*. Cache version 23
*Why:* Q74: the catalogue's remaining items, measured first. *Rejected:* lambda bodies as duplicates (R066:
configuration DSL blocks and inline functions' comparators filled the table)

## D116 — Vendor module trees (F12) (2026-12-06)

Per vendor (ten classes or more), its classes grouped by the last segment of their package, groups under three classes
joined as `other`, with the modules holding each group and the modules outside the vendor using it. A report section, no
move
*Why:* The owner's idea (Q76): a vendor's parent module with a nested module per function. *Rejected:* clustering by
references first (the package names the function the owner means; clustering can come when packages mislead)

## D115 — DSL candidates and repeated test setup (F8, F5) (2026-12-06)

Per class, calls per library (three package segments) and runs of three calls in a row inside a method. Main code: calls
outside the class's own root, the platform, test frameworks and infrastructure (logging, the DI and AOP framework,
serialization) aside; per library with three heavy users (20 calls or more): its callers' modules, wrappers (heavy users
of the target with five users or more), export/import pairs, and the runs most classes repeat. Test code: runs of calls
into the target's classes repeated by four test classes or more. Cache version 21
*Why:* The owner: a lot of spreadsheet code, a half-made DSL for it, an export and an import class per report; tests
deserve a DSL too. *Rejected:* keeping infrastructure (R064: logging and the framework's generated AOP glue topped the
list)

## D114 — Alike classes and role interfaces (F11, F4) (2026-12-06)

The read keeps each class's instance fields (name, simple type) and direct supertypes, nested classes too; injected
collaborators (a logger, a repository, a service, a client) are left out. Classes sharing a two-word name suffix (else
one) and fields in 60% of them form a group; a supertype 60% of them have and whose getters it declares leaves those
fields out, the rest are to pull up. An id-like field declared by five classes or more with no supertype declaring its
getter is a role interface candidate, with the classes reading only that getter. Cache version 19
*Why:* The owner: statistics classes alike but each its own way; job parameter classes repeating fields an interface
lacks; one interface was introduced for a client id (F4). *Rejected:* supertypes all members share (R063: two of 22 job
parameter classes lacked the interface, and the group showed none)

## D113 — Type aliases and value classes (F9) (2026-12-06)

Read from the main Kotlin sources (bytecode erases aliases): `typealias` and `@JvmInline value class` declarations,
parameter and property declarations, function signatures. (a) declarations whose name an alias names (`parentClientId`
for `ClientId`) typed raw; (b) id-like names declared raw 8 times or more in two modules or more, with no alias, beside
their value-flow origins (D109); (c) two aliases of one type in one signature; (d) alias names declared twice or more,
frozen projects and other repositories included: one type, merge; several, several concepts
*Why:* The owner: an alias at least shows what a string is; duplicated aliases should merge, but one name can hold a
UUID, its text and a human-readable code (F9 d). *Rejected:* reading Kotlin's metadata from bytecode (a new library);
(d) over the target's own sources only (the duplicates the owner saw are the sibling's)

## D112 — Classes to inline (F3) (2026-12-06)

A concrete top-level class with 40 instructions or fewer, no supertype or interface, and one user class in main code.
Left out: entry points, `main` classes, value classes and classes a framework serializes, persists or introspects (by
annotation), generated and frozen classes. Across modules first. Cache version 18
*Why:* [Inline Class](https://refactoring.com/catalog/inlineClass.html): fewer atoms crossing modules (Q74). *Rejected:*
a move to merge them in the optimizer (a fold is a code change, not a move; reported for review first, like dead code)

## D111 — Middle men (F2) (2026-12-06)

A forwarding method: an optional field load, the parameters loaded, one call, a return (Kotlin's null checks skipped). A
class whose public methods forward three times or more, three quarters of them, to one class is a middle man; accessors
of its own fields don't count. Left out: entry points, Kotlin class delegation, generated and frozen classes, and
delegates outside the target (a wrapper of a library confines it on purpose, R061). The report shows its users' modules,
those depending on the delegate's module directly and those that would need a new dependency
*Why:* [Remove Middle Man](https://refactoring.com/catalog/removeMiddleMan.html) can shorten a chain of module
dependencies (Q74). *Rejected:* transitive reach (an `implementation` dependency doesn't compile into its users); value
flow for the shape (the instruction shape is exact for this and needs no frames)

## D110 — Repeated switches (F1) (2026-12-06)

The read keeps, per method, the constants of one enum it switches over (Kotlin's `$WhenMappings`, javac's `$SwitchMap$`,
resolved through the mapping's static initializer) or names three or more of (a set, a chain of comparisons). The report
lists the target's enums switched over in two methods or more, then groups of sites whose constants mostly agree
(Jaccard 0.6) with the constants some copies lack (drift), switches apart from lists of constants. A report section, no
cost term. Cache version 17
*Why:* The owner (Q74): the enrichment gate's case list was copied four times and one copy drifted; a switch repeated by
enum is [Replace Conditional with
Polymorphism](https://refactoring.com/catalog/replaceConditionalWithPolymorphism.html). *Rejected:* one table of all
copies (R060: lists of fields in configurations drowned the switches)

## D109 — Value flow along call chains (F10) (2026-12-06)

The read runs ASM's `Analyzer` with `SourceInterpreter` on every method: for each call, each argument's origin inside
the method (a parameter, through locals and casts; a field; another call's result; a constant; a new object). Kept:
arguments of string, UUID or integer types, and any argument passed on from a parameter. The read also keeps each
method's parameter names and types (debug information). Across methods a parameter origin is followed into its callers'
arguments, at most six calls up; a parameter no caller passes is an entry's input. First use: the report's *What string
ids hold* (F9 d). Members carry their descriptor (overloads, R059); a lambda's creation passes its captures to its body;
numeric constants dropped. Cache version 15
*Why:* The owner: telling a UUID's text from a human-readable code in one string-typed name needs the call chain; the
same flow serves the middle man (F2), moving a method (Q35), copying one (Q37) and narrowing (Q66). *Rejected:* an own
interpreter over the core visitor (approximate; the owner chose exact frames, Q75)

## D108 — Imports behind an unused dependency (2026-12-06)

The dependency section reads each project's main sources for imports of other projects' classes (`import a.b.C.D`
resolved to its longest class prefix, a wildcard to its package's classes). A declared dependency no class uses gets a
note: no import (delete the declaration), unused imports (remove them first, with the files), or imported constant
holders (inlined: needed to compile)
*Why:* The owner: an unneeded import keeps a module dependency the bytecode can't see, since the compiler drops the
import but still needs the module. *Rejected:* a separate section for every unused import (most don't stand between a
module and a removal)

## D107 — Splits made for security (`guarded`) (2026-12-06)

Globs name the types carrying a guarded capability (a writing API beside its read API). They are never split; the report
lists their holders by module, and first the holders using only an unguarded ancestor's members (least privilege).
Narrowing (D105) now also takes a sub-interface to an ancestor, which is how a writing API used only to read shows
*Why:* The owner: some splits are made for security, a read API and a writing API extending it, obtained apart, so
reading code cannot write; the model must not undo them, and a holder that only reads is a privilege to drop.
*Rejected:* freezing the modules (a guarded type can live in an unfrozen module, and freezing hides who holds it)

## D106 — Extracting a contract (M2) as a part decided beforehand (2026-12-06)

`extractContracts`: a vendor part, or a vendor class outside frozen modules, gets a contract part `X^` beside it;
references from core callers (another class, or the core part of the same class) go to the contract, the implementation
refers to it; the contract is one of the class's parts, so separating it costs a split and its scope adds the callers
changing type
*Why:* R055: a vendor part moved to its vendor's module stays called by the core part, a cycle; inverting the dependency
(the core calling its own contract) is what lets the split pay, and the owner's target. *Rejected:* a move creating the
contract during the search (atoms are fixed)

## D105 — Depend on an interface (Q65) (2026-12-06)

A report section: a class referring to a concrete class whose used members are all declared by one of its interfaces
(through the hierarchy) could take the smallest such interface; creating the class or reaching its companion excludes
it. The module dependencies that go when all of one module's references to another narrow to interfaces outside it are
listed first. The read keeps each interface's declared methods (cache version 13). A report first; rewarding it in the
search needs a move kind (Q66)
*Why:* The owner: domain classes have many small, hierarchical interfaces (Kotlin's stand-in for sum types); a parameter
typed by a class but using one interface's member could take the interface, and that can remove a module dependency in
cascade. *Rejected:* a cost term now (no move narrows a type yet)

## D104 — Interfaces split by their clients (Q64) (2026-12-06)

`splitInterfaces`: an interface's methods are joined when one client class uses both; groups no client shares become
role-interface parts; vendor splits leave interfaces alone (by vendor is not by client)
*Why:* The user: interface segregation is a SOLID principle; R054's vendor split of interfaces was the wrong criterion,
and their HTTP callers were invisible. *Rejected:* splitting interfaces by vendor (a method naming a vendor has no
client of its own for that)

## D103 — Splitting a core class by vendor (M1b) (2026-12-06)

`splitVendors`: in a class without a vendor label, each method goes with the one vendor whose classes it refers to; a
vendor's methods (two or more) are a part labelled with that vendor; methods with no vendor or several stay the core
part. Priced as a split (D101, D102)
*Why:* R053: a multi-vendor class shares state among its methods, so cohesion never splits it; the owner's target is
exactly this split (a core and vendor implementations). *Rejected:* cohesion alone (it splits by state, not by vendor)

## D102 — A split priced by its scope, tests included (2026-12-06)

Per split class: the classes calling its leaving methods and the test classes touching them, priced by
`splitScopeWeight` once the class is split; tests touching both parts shown, counted once (the owner splits large specs
by size anyway). The read keeps the tests' member-level references (cache version 12). A class's own tests are found by
prefix (`PipelineSpec`, `PipelineExportSpec`), the longest matching class winning, else by content (the class taking at
least half of a test's references, three or more: a fat service's spec per method group, the owner), so a spec split by
size or by group moves with its class
*Why:* The user: minimize a split's scope, counting the increase for tests; a spec cut by size is acceptable.
*Rejected:* a flat price per split (every split costs the same, so the cheapest real one can't win)

## D101 — Splitting a class (M1) as parts decided before the search (2026-12-06)

`splitClasses`: each class with two method groups or more (LCOM4, the cohesion section) becomes one atom per group
(`a.B`, `a.B#2`); member-level references go to the part holding the member, its own fields to the group using them;
parts in different modules cost `classSplitWeight` per extra module; a pinned class's parts stay; the report says which
methods a part takes
*Why:* The user's target needs splits (a multi-vendor class into a core and vendor parts); creating atoms during the
search would rebuild the layout's indices. Parts fixed beforehand, moved by the ordinary moves, give the split as a
priced move. *Rejected:* atoms created by a move (every incremental counter keyed by a fixed atom set)

## D100 — Extension points (Q34) (2026-12-06)

A report section toward the owner's target architecture (a vendor-neutral core with abstract extension points;
everything vendor-specific, import, export, reports, in the vendor's implementation): *vendor switches*, core classes
referring to two vendors or more (a split into a core contract and vendor implementations, not a move); *wide extension
points*, core contracts whose vendor implementations stub methods (`TODO()`, `throw UnsupportedOperationException`), so
a vendor implements what it doesn't need
*Why:* The user: a common core abstract enough that no vendor detail leaks into it and no vendor is forced to implement
what it doesn't need. R050: a multi-vendor export was sent whole to an application, a half-measure. *Rejected:* a cost
term now (the fix is a split, which no move generator makes yet: M1, M2)

## D099 — A missing library priced as a dependency to add (Q62) (2026-12-06)

`missingLibraryWeight` per library a group's atoms need directly that its classpath lacks in any version (compared by
group and name), on top of the size-based `libraryWeight`
*Why:* R048: a move into a module lacking four libraries paid 0.05 a class (+51) against a modularity gain of 736;
adding a dependency is a build change, like a missing annotation processor (`processorWeight`). *Rejected:* a heavier
`libraryWeight` (it prices size and would recalibrate every move)

## D098 — Tests' uses are no runtime dependency (2026-12-06)

An external use carries `test`; tests' uses count for module dependencies and reruns, but not for what an application
drags or reaches. The report also breaks down the vendor's module alternative term by term
*Why:* R048: a library's test using one class made every application depending on that library "drag" a vendor module
(+16 272), so the vendor module lost to a new one. *Rejected:* dropping tests' uses (they are a real build dependency
and rerun cost)

## D097 — Conventions pinned by annotation (Q31) (2026-12-06)

`pinAnnotations`: classes carrying one of the listed annotations stay put, in any repository
*Why:* R043, R044: entity classes moved out of their domain module by modularity alone, in both repositories; a
convention the cost can't see. *Rejected:* per-repository settings first (the same convention holds in both)

## D096 — A framework used through annotations (Q30) (2026-12-06)

The read indexes the jars of annotation classes too, and a class's needed libraries include its annotations' jars (read
cache version 11)
*Why:* R044: command-line subcommands, using their framework through annotations, moved into a library without it while
the library term went down. *Rejected:* a per-framework rule (annotations are how most frameworks are used)

## D095 — Public, but only its module uses it (K3) (2026-12-06)

A report section: atoms some code references, none from another module's code or tests, not entry points, beans or
frozen, declared public in their source (Kotlin without `internal`/`private`, Java `public`): candidates for `internal`,
per module
*Why:* A smaller surface between modules; the bytecode can't tell (an `internal` Kotlin class is public in it), so the
source decides. *Rejected:* members (the references show members, but visibility per member needs a Kotlin parser)

## D094 — Hand-edited generated code (Q24) (2026-12-06)

In the survey: per module with generated files (an `openapi` or `generated` package, or a generated mark), commits
touching more than 20 of them count as regenerations, smaller ones as hand edits (with the files edited most), and the
project's own packages (its root package and below, outside generated packages) imported into generated files are
listed: code woven in, each regeneration a manual merge; the section suggests an extension point
*Why:* The user: vendor clients carry audit logic in heavily modified generated classes; the private finding measured by
hand found 65 small commits editing 181 generated files and 27 classes importing the audit loggers. In the survey
(sources and git only): it needs no build. *Rejected:* a cost term (regenerability isn't a structure cost; the moves
can't fix it)

## D093 — Copy ties priced per copy (Q29) (2026-12-06)

An identical copy another repository keeps is a tie (repository, original): `copyTieWeight` per tie while the original
sits in an existing module that repository doesn't import; the copy leaving its repository pays no
`repositoryMoveWeight` (a deletion); the consumer move generator offers tied originals the imported modules. Supersedes
the copy-as-use of D087
*Why:* R043's assessment: as a use, a copy dragged the original's whole module closure onto each of the repository's
applications, −98 847 of a −166 788 run from two moves, the direction right and the size fictitious. *Rejected:*
bounding the use's reach (still per application, still a closure) Amended (R044): the copy is free only joining its
original in a module its repository imports, and the generator offers that move once the original is published (copy and
original had ended in two different published modules).

## D092 — A survey before the first run (Q25) (2026-12-06)

`gda analyze survey`: from `settings.gradle(.kts)`, the build files and git only (the build doesn't run): committers
with one person's addresses merged (same address, same name, a no-reply login equal to a name); teams by grouping
authors with five commits or more on the cosine of their module vectors (0.5); layers from `project(...)` dependencies
and applications from plugins; vendor candidates (a non-generic word of a module's name that starts a package segment in
other modules); generated files (an `openapi` or `generated` package, or a generated mark in the head); a draft
configuration
*Why:* The user: a preliminary run to collect committers, propose teams, the hierarchy and vendor packages; the setup's
questions then confirm proposals. *Rejected:* reading the build (it runs build scripts before the owner has said which
repositories are trusted) Amended (S009): teams from package vectors weighted by rarity (TF-IDF), average-linkage
merging at 0.3 (module vectors gave one team of everybody); multi-line `include(...)` and Groovy includes, not
`includeGroupByRegex`; applications by plugin or `application { }` block only.

## D091 — Adopted packages (Q23) (2026-12-06)

Each module has its own package: `package.<module>`, else the deepest prefix (three segments or more) 90% of its classes
share; frozen (generated) modules aside (R043: at 60% a module's largest layer was taken for its package). A package a
module holds outside it is adopted: the report lists each with the module its name points to and a rename under the
holder's package (one pull request each); a move landing a package outside the target's own says so; metrics
`adoptedPackages`, `adoptedClasses`. A report and a metric, not a cost term
*Why:* The user's direction: moves kept their packages to keep pull requests small, so modules hold packages naming
other modules; a rename is acceptable as a pull request of its own. *Rejected:* a cost term (a rename is free to the
structure and would bias moves toward package-preserving targets); requiring a package per module (optional, inferred)
Amended (R043, the user): a package names a module when a segment, or consecutive segments, spell its name; a module's
own package is the one named after it (however deep: a vendor module's is the fourth level), else the prefix 90% of its
classes share at `packageDepth` (the project's convention, 3 for the target; 0: the deepest), unless several modules
share it or it names another module (then a package `<root>.<name>` is proposed); a vendor's package is never adopted
(the user: vendor code in its vendor's package is the convention); other repositories and frozen modules aside.

## D090 — A package named after a vendor (2026-12-06)

A package segment starting with a vendor keyword (`acmeactivity`) labels its classes, as a segment equal to it did
*Why:* R040: two data classes in such a package counted as core and moved out of the vendor's module. *Rejected:* an
override per class (the package says it already); a keyword too short may over-match, which `vendor.class.<class>`
corrects

## D089 — Runtime ties the bytecode hides (Q17, Q18) (2026-12-06)

A Kotlin file facade folds into its file's class even when none shares the file's name (the first one). A module whose
class uses an interface whose only implementation is a bean uses that implementation (an external use, not an edge: a
runtime tie may run against the compile order, and as an edge it made the starting layout cyclic, R038); only an
implementation in a module the user's module depends on (one in an application implementing a library's interface is
inversion of control, and as a use it put applications in every consumer's reach, R038); an interface with several
implementations ties none
*Why:* R035, R036: a facade moved alone split a file; a bean moved to an application and another module's tests lost it
at runtime. *Rejected:* pinning every sole implementation (hides what moving it costs) Amended (Q22, R041): a source
file moves whole: its classes are one atom, the class named like the file or else its first class; members keep their
class's name (`Result.kind`).

## D088 — The research cycle as a skill (K1) (2026-12-06)

`.claude/skills/gda/SKILL.md`: setup (an empty run, people, repositories, a first assessment, numbered questions → the
configuration), the cycle, implementation of Agree-only findings by one agent per finding in the modified repository's
context and a detached worktree, measured before and after (structure `--metrics`, tests with `gda analyze test-times`),
and an anonymized contribution to gda behind a privacy scan and the owner's yes. Its *Safety* section: no web tools
while a target is open, no pushes or `gh` on a target, local builds, read-only assessors
*Why:* The user's direction: anyone can run the cycle, and what it learns returns anonymized; the code must not leak.
One agent per finding keeps this conversation's analysis out of the implementer's context. Tests are measured by a gda
command so before and after count the same way. *Rejected:* the CI step's shell script for test times (one build only,
nothing to compare)

## D087 — Repositories as a level (L1) (2026-12-06)

`repository.<name> = <dir>`: another repository of the team, read as a build of its own and merged into one problem. Its
projects are named `<name>:<path>`, its source files `<name>:<path>`. The target's modules it imports (an artifact named
like a target project, of `repository.<name>.group`) are published to it. Its applications are consumers: they may reach
their own repository's modules and the published ones (`consumerOutsideWeight` otherwise, `consumerApplicationWeight`
for a target application, `repository.<name>.forbid` → `consumerForbiddenWeight` for the target's classes it can't
load). A class in another repository's module costs `repositoryMoveWeight`; a module a move creates takes the repository
of its first class. An identical copy (same path, Copies) ties the original to the module holding the copy; a reference
resolves to the referring repository's own copy first; inlined constants are read across both (Q58)
*Why:* Q53, Q54: the sibling is the team's own, trusted, and its real references replace a hand-kept consumer list.
Moves may cross repositories, priced, never banned. *Rejected:* a level between modules and the root, which every
module-level term (labels, applications, new modules) would have to skip; reading the sibling's sources only, without
bytecode Amended (R042's start): a constant's user named in two repositories is the copy that sees the holder at compile
time; imports are read from a cached read's jar ids too. Amended (R043): another repository's copy is resolved only
through the referring project's dependencies, else its own repository's copy; vendor labels are the target's, so another
repository's classes and modules carry none. Amended (R043's breakdown): the `-api` contract-module default covers the
target's modules only; another repository's `-api` modules are its applications (734 000 of a 1 070 000 start cost came
from them). Amended (R043's assessment): no copy tie to an original the other repository can't take (pinned, or
forbidden to it); the consumer move generator offers each copy-tied original, and all of one repository's together, the
modules that repository imports; a pin by class name pins every copy of a class named in two projects. Amended (R044):
the whole merged read reaches the problem (dependencies, libraries, test uses), not only projects and bytecode; an
inlined constant's user folded into its file's main class finds its projects from the bytecode; the report lists each
other repository's application's reach outside what it may take, with the dependency behind it.

## D086 — A vendor's class in another vendor's module (2026-12-06)

`foreignVendorWeight` per vendor class sitting in a module labelled with other vendors only, on top of `misplacedWeight`
*Why:* R031: misplacement was all-or-nothing, so a chain put core code and four vendors' classes into a fifth vendor's
module at the price of leaving them in core. *Why* on top: core is a vendor class's waiting room, another vendor's
module is a wrong home. Weighing misplacement by class size waits for a size signal.

## D085 — Beans dragged onto an application (2026-12-06)

`draggedBeanWeight` per bean (a singleton, controller, repository or factory, by annotation) an application gets from a
module it depends on, on top of `draggedWeight`
*Why:* R021: folding a library of 25 repositories into a widely used module cost 3 per class like any other, though each
bean joins every application's context (scanned, initialised, possibly clashing). *Why* on top: a bean is still a class
on the classpath. Only beans the application's own code never reaches count (Q9): R032 charged beans moved from an
application into a library it depends on, which stay in its context, and held back agreed moves. Use is class-level
reach from the application's entry points, computed once (references and entry points don't move).

## D084 — Tables and the modules reaching them (2026-12-06)

From the sources: mapped entities (`@MappedEntity`, `@Entity`, `@Table`; an unnamed table is the class name in snake
case), repositories (`…Repository<Entity, …>`) and the tables `@Query` strings name. The report lists each table with
its entity's module and the modules with a repository or a query on it
*Why:* The plan (S1): a table several modules reach is coupling the references don't show, and the first question of an
extraction with data (the sibling service's shared schema). *Why* the sources: the bytecode drops annotation values; the
migrations name columns, not owners. A report section first; a weight once it is assessed.

## D083 — Declared and used project dependencies (2026-12-06)

Declarations read from the build files (`implementation`, `api`, `compileOnly`, `runtimeOnly` of `project(...)`, Kotlin
and Groovy); uses from the main bytecode. The report lists dependencies declared but unused (runtime-only ones aside)
and used but not declared (arriving through another module's `api`)
*Why:* The plan (B1, the original `recommend` requirement): findings that need no move, and R016's re-export gap (a
module reaching another only through a removed module's `api`). *Why* the build files, not the Tooling API's resolved
graph: the declaration says the configuration, and the cache needs no new version. Rejected for now: `api` that could be
`implementation` (needs telling signature types from body types).

## D082 — Cohesion inside a class (LCOM4) (2026-12-06)

From the raw references (which keep a class's references to itself): a class's methods, joined when one calls another or
both touch one of its fields; more than one group of two or more methods makes it a split candidate, reported with each
group's outside classes. Getters, setters, constructors and generated helpers are left out
*Why:* The plan (K1): god classes block extractions (R018), and splitting one (M1) needs to know where it splits. *Why*
LCOM4: groups that share nothing are the cheapest split.

## D081 — The net result of a run (2026-12-06)

The report tables where classes end against where they started, by (from module, to module), chains of moves collapsed
*Why:* R029: the greedy path took vendor parsers through a temporary module into their vendor's module; a finding states
the end, not each step. *Why* by module pair: that is a pull request's scope.

## D080 — Package cycles inside modules (2026-12-06)

The report lists, per module, the packages that reference each other in a loop (strongly connected components of the
package graph within the module)
*Why:* The plan (K4): such packages move out together or not at all; a reader planning an extraction needs them first.
*Why* a report section: the optimizer's cluster moves already handle connected classes; the section explains why a
package move didn't happen.

## D079 — Runtime lookups as a risk (2026-12-06)

Classes calling `Class.forName`, a class or service loader, or a dependency-injection context's bean lookups are flagged
on every move carrying them
*Why:* The plan (K5): what they find doesn't show in the references, so a move can break at runtime. *Why* a flag: a
lookup by type usually survives a move; one by name may not, and only a reader can tell.

## D078 — A new module's own cost (2026-12-06)

`newModuleWeight` per non-empty module (a group one level under the root) that moves created
*Why:* R016: three moves created single-user modules where an existing vendor module fit; a new build module costs a
build file, CI and publishing that no term priced. *Why* count only non-empty ones: a move creates its target before
moving anything in, so an empty one would sit on both sides of the delta. Rejected: a rule against creating modules (a
ban).

## D077 — Report: copies inside the build, constructor dependencies (2026-12-06)

Two report sections: source files at the same path in several modules (copies, with the differing lines of the closest
two), and the classes whose constructors take the most other classes of the build (split candidates)
*Why:* The plan (K6, K2): cheap reads of what is loaded already; both rank work rather than move classes.

## D076 — Knowledge per module (2026-12-06)

`Authors` counts each file's commits by author email; the report tables, per module, its file-commits, authors, the top
author's share and its bus factor (the fewest people who made more than half of its commits)
*Why:* The plan (G3): modules one person knows are a team risk next to team ownership. *Why* a report section, not a
weight: knowledge doesn't say where code belongs.

## D075 — Inlined constants from the sources (2026-12-06)

`InlinedConstants` reads the target's sources: files declaring `const val` or `static final … =`, and the files using
them (an import of the holder or the constant, or `Holder.NAME` in the holder's package). Each use is an edge from the
user's classes to the holder; a constants-only class with known users is no longer pinned (D060 then pins only those
with none)
*Why:* R016 and R021: moves left inlined constants behind and didn't compile; the bytecode can't show an inlined use.
*Why* sources, not a pin: a pin keeps the class from moving with its users (Q2), and misses holders that also hold code
(Q6). Rejected: a cache field per constant in the bytecode read (a cache version bump for what the sources say
directly). R031's assessment: an enum entry's `.name` (and `.ordinal`) folds to a constant too, and a file's use is
credited to its main class (named after the file) rather than every class in it. Amended (Q16): a companion object's
constant is its class's, imported (`a.Holder.Companion.CONST`) or named (`Holder.Companion.CONST`).

## D074 — Fix density (2026-12-06)

Commits whose subject matches `fixPattern` (fix, bug, hotfix, revert) are counted per file; each move in the report
shows the fix commits on the classes it moves, as a risk
*Why:* The plan (G2): fragile code deserves a closer look before it moves. *Why* a report line, not a weight: fixes say
where care is needed, not where code belongs.

## D073 — Feature scatter (2026-12-06)

Task ids in commit subjects (`taskPattern`, default `[A-Z][A-Z0-9]+-\d+`) group the files each task changed;
`featureScatterWeight` per module a task's classes sit in beyond the first; metric `taskModules`
*Why:* The plan (G1): most commits on the real target carry a task id (82 %), and module bounds that cut features make
every task touch several modules. *Why* per task rather than per commit: a feature is often several commits, each
touching one module. Rejected: reading an issue tracker (another service, another credential) when the ids are in the
log already.

## D072 — The triage file (2026-12-06)

Each move in a report gets a key (its classes, where from, where to; a created module is just "new") and its classes'
sources hash. `runs/assessments.tsv` keeps every verdict an agent gave (key, sources, run, verdict, finding, reason); a
report reuses a verdict on the same key and sources (`cached from R0NN`), shows it as *re-check* when the sources
changed, and lists the moves still to assess; `gda analyze assessments <report>` records the agent's new verdicts
*Why:* The user: agents reread the same recommendations run after run; a file of judged moves, linked to their findings,
skips them. *Why* key by classes and ends rather than by move number: numbers shift between runs, the move doesn't.
*Why* the sources hash: a verdict is about code that may change. Rejected: caching by report text (deltas and terms
change with every weight). The report also counts the judged moves a run keeps and drops (Agree kept, Disagree dropped)
and lists the dropped ones: the user, a recommendation that disappears is a signal too; a dropped Agree points at a term
fighting a move judged right. Each entry also keeps the move's spec (A3), so a report replays a dropped judged move on
its final layout: still wanted (past the move budget), fought by a term (positive delta), or gone; R028 showed half the
drops at 20 moves were the budget.

## D071 — Change coupling (2026-12-06)

`CoChange` counts, per pair of main source files, the commits touching both (commits touching more than
`coChangeMaxFiles`, default 20, skipped: renames and reformats; pairs under `coChangeMin`, default 2, dropped as noise).
`coChangeWeight` per such commit whose two classes sit in different modules; metric `coChangeSplitShare`
*Why:* The user's plan: signals by simplicity × value; this one reuses the history already read and finds coupling the
references don't show. *Why* per pair rather than per commit: a pair's count is stable under moves of unrelated classes
and keeps the term incremental. Rejected: weighting by lines changed (churn is skewed by regenerated code, H001). A file
pair's commits are shared among its class pairs (R021's assessment: counting them once per class pair multiplied files
holding several classes).

## D070 — Plain metrics to compare pull requests (2026-12-06)

`Metrics` counts, with no weights: modules, module dependencies, the longest dependency chain, test suites an average
change reruns, classes and entry points applications drag in, dependencies on applications, vendor misplacements and
crossings, misplaced contracts, the share of commits by a module's non-main team, and per planned consumer the classes
it reaches, outside its published modules, and can't load. `optimize --metrics` writes them for the build as it is
(`<run>.metrics.properties`) and compares with `--baseline`; every report tables them before and after its moves
*Why:* The user: simple metrics, easy to count and compare, to judge a pull request. *Why* unweighted: the weights are
guesses still being tuned (A-series assumptions); a count anyone can check by hand stays comparable across runs and
weight changes. Rejected: the total cost (it moves with every weight).

## D069 — What a consumer can't load (2026-12-06)

`consumer.<name>.forbid` lists prefixes of library coordinates or annotation names (`io.micronaut`,
`jakarta.inject.Singleton`); a class referring to such a library or annotated so can't load in that consumer:
`consumerForbiddenWeight` per such class it reaches
*Why:* Q48: the sibling service runs a newer major version of the framework, whose generated bean code differs; a shared
library must be framework-free, or the target upgrades first. *Why* measure first: the reach table shows how many such
classes a library would carry, which answers whether a framework-free library is feasible.

## D068 — A consumer's published modules, and its copies (2026-12-06)

`consumer.<name>.modules` lists the modules it takes (the published ones): `consumerOutsideWeight` per class it reaches
in any other existing module; a module a move creates may be published, so it is free. `consumer.<name>.copies` points
at its source tree: files at the same path under a source root are compared, comments and blank lines aside (`Copies`,
sources only, so its build never runs); an identical copy is a class it takes from the target, and the report lists
every copy as delete, publish then delete, or a clash
*Why:* The user: a sibling service copies classes the target doesn't publish, and the optimizer should recommend merging
them. *Why* through the consumer: an identical copy outside the published modules then pulls its class into one, which
is the merge's first half (the second, deleting the copy, is the other project's change). Rejected: comparing bytecode
(the other build would have to run). `ConsumerMoves` moves all of a consumer's classes outside its published modules
together into each published one: one at a time they gain little while another keeps the module in reach (R020).

## D067 — An application on a consumer's classpath (2026-12-06)

`consumerApplicationWeight` per application a planned consumer reaches, however indirectly: that service would get
another product's model and services
*Why:* The user: an application in the sibling service must be prohibitive (R017: dragged classes at 3 each were too
weak). *Why* transitive: a library depending on an application drags it in just the same. A penalty, not a ban (D047).

## D066 — Authors outside the teams (2026-12-06)

Commits by anyone in no team don't count for team ownership: a manager touching every module, a bot, a non-programmer
*Why:* adding such a person to every team charges each module they touched once per other team; their own team makes
them foreign everywhere; leaving them out is neutral. A person with several identities lists all their names and emails
in the team.

## D065 — Planned consumers (2026-12-06)

`consumer.<name> = classes` (`a.B`, `a.b.*`) models a planned extraction: another service will take these classes as a
library. It becomes a frozen module with no classes that uses them (an external use, D058) and counts as an application,
so `draggedWeight` and `foreignEntryWeight` price every class and entry point the library would carry; the search then
extracts the classes with what they truly need. The report's *Planned consumers* section shows what it reaches before
and after
*Why:* The user: modules are to be extracted for a sibling service as libraries, not entry points, and the database code
may follow. *Why* reuse applications: what a library drags onto a consumer's classpath is exactly an application's
dragged closure, so no new term. Rejected: pinning the classes into a new module by hand (it hides what follows them).
Not yet: a dependency on an application from a consumer isn't priced as an application arc (its closure already is), and
the consumer's own libraries aren't free.

## D064 — Team boundaries (Conway's law) (2026-12-06)

A third history weighter beside commits and churn: `TeamOwnership` reads each commit's author and counts, per source
file, the commits of each team; teams are `team.<name> = author names or emails` in a run (private runs only: names
never committed). `teamWeight` × Σ over modules of the commits by teams other than the module's main one (the team with
the most), so a module one team owns costs nothing and a class moving to its team's module pays
*Why:* The user: module structure should follow team structure. *Why* the main team's share is free rather than an
entropy over teams: one integer counter per (module, team) keeps it incremental, and the cost reads as foreign commits.
Rejected: owners from CODEOWNERS (the target has none) and a ban on shared modules (penalties, not bans, D047). A file's
team commits are shared among its classes (R021's assessment: each class got its file's full counts).

## D063 — A pluggable change metric (2026-12-06)

`ChangeMetric` turns the git history into file weights; `historyMetric` picks `commits` (commits touching a file),
`churn` (lines added and removed) or `none`; `historyDays` sets the window
*Why:* The user: the history analysis itself is a pluggable metric, and every weight and setting configurable and tested
(a run configuration round-trip test covers them all).

## D062 — Rebuild cost (2026-12-06)

`rebuildWeight` × Σ over modules of their classes' change frequency × the test suites a change reruns (the module's own
and every module depending on it, transitively, that has tests). Change frequency comes from `git log` over
`historyDays` (90 by default), matched to classes by their `SourceFile` and package
*Why:* Realizes D044. The target's own measurements (a foundation module's change reruns 14 of its test modules) show
why: moving often-changed code towards the leaves cuts the average build. *Rejected:* counting dependents without tests,
which rerun nothing.

## D061 — Contracts in api modules (2026-12-06)

API modules (path ending `-api`, or listed) hold contracts only: `contractWeight` per class in one that isn't
contract-shaped (interface, enum, Kotlin data class, declarative client or DTO annotation), and per contract that
started in one and left it
*Why:* Q43: unfrozen api modules were hollowed into other libraries (R011–R014), a move that lowers every other term, so
raising existing weights can't stop it; it needs its own signal. The user: anything but interfaces and DTOs in an api
module costs.

## D060 — Pinning what bytecode can't place (2026-12-06)

`pinUnplaceable` (on by default): classes holding only constants (their uses are inlined) and beans nothing refers to
directly (wired by interface) stay put
*Why:* The R014 assessment: both were moved into modules where no user would find them, breaking compilation or
injection. *Rejected for now:* modeling interface injection as edges, which would add module cycles between an interface
and its implementations.

## D059 — Vendor arcs per vendor (2026-12-06)

`crossingArcWeight` counts one bad dependency per (group, vendor), however many of the vendor's groups it reaches
*Why:* The R014 assessment: dropping one of three arcs to the same vendor earned a full arc price while nothing was
decoupled. Refines D048.

## D058 — Tests as external uses (2026-12-06)

Test bytecode is read; a test's use of a class makes its module depend on wherever the class goes; such modules are
never removed; a class's own unit test (`XTest`, `XSpec`, `XIT`, `XTests`) moves with it and holds nothing
*Why:* The R006 assessment: a move broke tests in two other modules, which the optimizer could not see. *Rejected:* test
classes as atoms, which would distort modularity.

## D057 — Parallel search (2026-12-06)

Each step's candidates split across threads, each with its own layout copy; the chosen move matches a single thread's,
ties included
*Why:* Q40. A step went from 10–15 s to 5–7 s on 16 cores; candidate generation and the closure term stay sequential.

## D056 — Wrapping applications (2026-12-06)

`wraps = A>B`: application A packages B (the same service in another runtime); A depends on B without cost, B's entry
points are A's own, and A's closure always includes B
*Why:* Q41: a packaging module refers to the wrapped service through one class, yet runs all of it.

## D055 — Dragged classes (2026-12-06)

Each class an application drags onto its classpath through its module dependencies, transitively, costs `draggedWeight`
*Why:* R012: folding a shared library into a bigger one, or emptying a module, looked free under the per-arc price.

## D054 — Foreign entry points (2026-12-06)

Each entry point an application drags in from another module, transitively, costs `foreignEntryWeight`
*Why:* The user: a dependency on a module with a controller or a scheduler scans it into the application's context.

## D053 — Entry points and applications (2026-12-06)

Entry points (Micronaut annotations, Lambda handlers, `main`, pinned classes) stay in their modules; applications are
the projects Gradle ships (application or war plugin, Grails), unless listed; each dependency on an application costs
`applicationArcWeight`
*Why:* The user: applications are the idea above entry points, and nothing should depend on one. R010 took modules
holding a controller for applications, so libraries became leaves: the build's declaration beats the code's hint.

## D052 — Libraries priced only when missing (2026-12-06)

A module pays for the libraries its classes need that its own classpath lacks; a new module inherits its classes' former
classpath
*Why:* R007: pricing everything a module needs made merging modules look cheap (two modules needing the framework paid
twice). Refines D046.

## D051 — Units of a move (2026-12-06)

A package within a module is one candidate; a Kotlin file facade (`FooKt`) folds into its class
*Why:* The R006 assessment: single classes were lifted out of cohesive packages, and a facade moved without its class.

## D050 — Renames become swaps (2026-12-06)

When > 80 % of a module would move to a new one, the rest moves out instead
*Why:* The user: most should stay; once most moved, swap.

## D049 — Module dependencies cost (2026-12-06)

`dependencyWeight` per distinct arc between two groups at a level
*Why:* R001: moves made three more modules depend on a target for free. Known bias: emptying a module removes its arcs
(see D055).

## D048 — Vendor bounds as prices (2026-12-06)

`misplacedWeight` per class where its labels don't belong, `crossingWeight` per unit of core → vendor or vendor → vendor
weight, `crossingArcWeight` per such module dependency; new groups take their classes' shared labels
*Why:* The user: big weights, no bans (Q36). The per-arc price came from R006, where tiny vendor modules core depended
on came out cheaper than leaving the classes. *Rejected:* a ban (built first by mistake).

## D047 — Scope of a real run (2026-12-06)

The whole build is read; projects outside `include` are frozen but their uses count; classes frozen code refers to are
pinned; a class name defined in two projects is two atoms (`name@:project`)
*Why:* The R001 assessment: moves broke users outside the analyzed closure, and a frozen module was made to depend on a
moved class. *Rejected:* reading only the include's closure.

## D046 — Weighing external libraries (2026-12-06)

A module pays for the size (classes in the jars) of the transitive closure of the libraries its classes reference; a
class needing an annotation processor the module lacks costs `processorWeight` per missing processor (new modules lack
nothing). Libraries come from each project's resolved `compileClasspath` jars, processors from its declared `kapt` /
`annotationProcessor` dependencies
*Why:* The user's design (Q39): moving a class is moving the constellation of libraries it needs; a small dependency and
half of Spring cost very differently. Realizes D040 (dragged dependencies) and the build capabilities found missing in
the R001 assessment. *Rejected:* counting libraries, which treats a 20-class utility and Spring alike.

## D045 — Duplicating a class (2026-12-06)

A `Duplicate(atom, into)` move: the copy takes the edges of the users in `into`, the original keeps the rest; it pays a
node and a maintenance cost
*Why:* The user's choice (Q31): some dependencies are incidental and situational, and copying a class (as DTOs keep
database infrastructure out of a client) beats depending on it. *Not yet built.*

## D044 — Rebuild cost (2026-12-06)

A separate history analyzer reads the git log and writes per-class weights (how often each class changes, with what);
the cost multiplies a class's change frequency by the modules depending on it, transitively
*Why:* The user's choice (Q30): volatile code in a widely used module recompiles most of the project, as clients next to
`:lib-rules`'s shared DSL. A separate analyzer keeps git out of the optimizer and lets the weights be cached and
inspected. *Not yet built.*

## D043 — Default cost (2026-12-06)

Modularity with γ = `2 × 0.25^(level − 1)` (2 at level 1, 0.5 at level 2), interface term λ 0.1, node weight 1; the
level-and-size edge term off (`edgeWeight = 0`); `ExponentialCost` renamed `StructureCost`
*Why:* Experiments E006, E007: the only cost tried without a degenerate optimum either way, and the only one recovering
planted packages and modules both (modules in all 40 runs). The edge term merged packages on every shape but one (E003).
*Rejected:* the D042 edge cost as default; one resolution for all levels, which lays the same partition at every level.
Supersedes D042's role as the default.

## D042 — Default cost parameters (*superseded by D043*) (2026-12-06)

`levelBase = 2`, `sizeBase = 1.05`
*Why:* Experiments E001, E002: the guessed 10 and 1.02 never kept the planted packages, 2 with 1.05–1.1 always did, on
synthetic data. *Rejected:* keeping the guesses until a real project is measured.

## D041 — Splitting an interface (2026-12-06)

A `SplitInterface(I)` move, by what each client uses
*Why:* The user's choice: the interface segregation principle proper, next to D035's extract and inline.

## D040 — Dragged dependencies (2026-12-06)

A cost term for what is on a module's compile classpath beyond its direct use
*Why:* The user's choice: an interface that drags unneeded modules onto its clients should lose to a direct dependency
on the class (the interface segregation principle); direct edges alone can't see this.

## D039 — External modules (2026-12-06)

Pinned groups of pinned atoms; only declarations of them change; each declaration costs something
*Why:* The user's choice: libraries are fixed, but where they are declared, and whether at all, is not.

## D038 — Rules for declared dependencies (2026-12-06)

Used directly → declared; declared but unused directly → removed, left to arrive transitively; exposed in the public API
→ `api`, else `implementation`
*Why:* The user's rule: what only the brought-in classes need stays transitive, what is used directly is declared
explicitly.

## D037 — Optimization depth (2026-12-06)

A run setting: modules first, deeper levels on request; the adapter collapses the levels below
*Why:* The user's choice: a quick look at modules first, since deeper analysis costs more. *Rejected:* depth as part of
the code or the problem definition.

## D036 — Price of an atom (2026-12-06)

The group cost of D031 applies at level 0: an atom costs 1
*Why:* The user's choice: without it a new interface would be free.

## D035 — Interface moves (2026-12-06)

`ExtractInterface(impls, target)` and `InlineInterface(I)`
*Why:* The user's choice: one creates an abstraction where it pays, the other removes one that doesn't.

## D034 — Abstraction bonus (2026-12-06)

None: an edge to an abstract atom costs as any other
*Why:* The user's choice, to be checked by experiments: the worked example already rewards a useful interface through
the edge, interface and node terms, while a bonus would also reward an interface for every class. *Rejected for now:* a
multiplier `α < 1`.

## D033 — Edge kinds (2026-12-06)

`CALL`, `INHERIT`, `INSTANTIATE`, `DYNAMIC`, each with a weight multiplier; `DYNAMIC` is 0 by default
*Why:* The user's choice: late binding behind a dynamic lookup hides the implementations and must be cheaper than
explicit wiring. *Rejected:* one kind of edge, which can't tell `new A()` from a lookup.

## D032 — Cluster candidates (2026-12-06)

Connected components of a group's inside edges
*Why:* The user's choice: simple and predictable to start with. *Deferred:* community detection (Leiden).

## D031 — Price of a group (2026-12-06)

Every non-empty group pays `groupCost(level)`, by default `levelBase^level`
*Why:* The user's choice: creating groups must cost something, or the optimizer splits without limit; an emptied group
saves it, so creating and removing are symmetric. *Rejected:* free groups.

## D030 — Optimizer moves (2026-12-06)

`Relocate(nodes, target)`: any number of nodes of one level, under an existing or a new parent; supersedes D028
*Why:* The user's choice: a knit cluster used only from another module should move whole, and single-atom moves get
stuck on it, since each one alone costs more. *Rejected:* single-atom moves only.

## D029 — Test scenarios (2026-12-06)

A Kotlin DSL in tests, plus a seeded planted-partition generator
*Why:* The user's choice: no format to design up front. *Deferred:* a text scenario format and a CLI command, until
experiments need them.

## D028 — Optimizer moves (2026-12-06)

One atom at a time, into another level-1 group
*Why:* *Superseded by D030.* The user's choice: the simplest move with a local delta. *Deferred:* moving whole groups.

## D027 — Interface term in the cost (2026-12-06)

`λ × levelBase^level × exposed(g)`, exposure counted from the graph; the unit counted is set per level (members for a
class, atoms above)
*Why:* The user's idea: fewer elements visible from outside is better, which rewards facades; the edge term alone can't
tell ten calls to one class from calls to ten. Linear in `exposed`. *Rejected:* exponential in `exposed`; declared
modifiers, which say what is marked public, not what is needed.

## D026 — Hierarchy depth (2026-12-06)

Any number of levels, named in the `Problem`
*Why:* The user's choice: module / package / class is one case; models try other depths. *Rejected:* three fixed levels.

## D025 — Where the optimizer lives (2026-12-06)

`me.blzr.gda.optimize`, pure Kotlin with no Gradle, ASM or `model` types; an adapter builds its `Problem`
*Why:* The user's choice: easy to test and to experiment on hand-built and generated problems. *Rejected:* optimizing
`BuildModel` directly, which ties every test to a Gradle fixture.

## D024 — Configuring the cost function (2026-12-06)

Two parameters, `levelBase` and `sizeBase`
*Why:* Covers every model discussed (level-only is `sizeBase = 1`), with no parser and always monotonic. *Rejected for
now:* a free-form formula, which needs a hand-written parser or a new dependency; revisit when a formula doesn't fit the
family. Extended by D027 (`λ`).

## D023 — Structure cost function ([20-STRUCTURE-COST](../20-technical/20-STRUCTURE-COST.md)) (2026-12-06)

`w × levelBase^level(LCA) × sizeBase^size(LCA)`, 0 inside a class
*Why:* The user's choice: exponential in both level and size. The size factor removes the trivial optimum of one giant
group. *Rejected:* level weights alone (1 / 10 / 100), which need external capacity limits; Dasgupta's size-only cost,
which ignores module and package boundaries.

## D021 — Repeats and cycles in the tree (2026-12-05)

`(*)` on a component whose subtree this project's tree already printed (leaves repeat unmarked); `(cycle)` on one
already on the current path, including the project itself
*Why:* Gradle's own convention, so the output reads familiarly, and the tree stays finite.

## D020 — Tree layout (2026-12-05)

One tree per project, merged across configurations; each node tagged with the configurations holding that parent → child
edge (`compileClasspath` shown as `compile`)
*Why:* The user's choice: one compact tree instead of one per configuration. Tags are per edge, not per component, so
they stay exact where configurations differ (`:lib` → gamma only at runtime). *Rejected:* one tree per configuration, as
`gradle dependencies` prints, which repeats most of the tree for each.

## D019 — Tool versions (2026-12-05)

Gradle 9.9.2, Kotlin 2.5.0, Tooling API 9.9.2, `clikt-core` 5.2.1, JUnit 6.1.3
*Why:* Greenfield: the newest at least two weeks old; Kotlin 2.5.0 as an approved exception. Analyses in
[ALLOWLIST.md](../../ALLOWLIST.md).

## D018 — Fixture metadata (2026-12-05)

Gradle Module Metadata (`.module`) files only, no jars
*Why:* The user's choice: Gradle's own format. Resolution needs metadata only, so the fixtures hold no binaries.

## D017 — Configuration filter (2026-12-05)

Applied in the daemon, passed as `-Pgda.configurations`
*Why:* Unrequested configurations are never resolved. *Rejected:* filtering after the fact, which resolves everything
first.

## D016 — Init script location (2026-12-05)

A Groovy resource file, copied to a temp file per run
*Why:* Readable and highlighted as Groovy. *Rejected:* a Kotlin string constant.

## D015 — No SLF4J provider (2026-12-05)

The Tooling API's logs are dropped; SLF4J's warning is silenced in `main`
*Why:* *Rejected:* `slf4j-simple`, a dependency only to print the daemon's internal logs.

## D014 — Distribution (2026-12-05)

The `application` plugin's `installDist`
*Why:* *Rejected:* a Shadow fat jar, a plugin with a large transitive graph, for a jar the start scripts already cover.

## D013 — Clikt artifact (2026-12-05)

`clikt-core`
*Why:* The full `clikt` adds Mordant and with it JNA native code, only for colored help. Colors for the tree (R006) can
be plain ANSI codes.

## D012 — Gradle version used against a target (2026-12-05)

The target's own wrapper
*Why:* It's what the target builds with. *Rejected:* `useGradleVersion` in production code, which runs every target on
one fixed version.

## D011 — Model shape (2026-12-05)

A graph per configuration: `direct` plus `edges`
*Why:* *Rejected:* a flat list with an `isDirect` flag. It lost depth beyond one level, the chains, and project edges,
all needed for S03 and S04.

## D010 — Getting per-configuration resolution results (2026-12-05)

Inject an init script that registers a `ToolingModelBuilder`; the `BuildAction` asks it per project
*Why:* The built-in models don't expose per-configuration results; only code in the daemon reaches
`configuration.incoming.resolutionResult`. The init script is passed with `--init-script`, so no target file changes.

## D006 — Output formats (2026-12-05)

Terminal tree, JSON, Graphviz DOT, all from the same `BuildModel`
*Why:* One source of truth keeps the formats from diverging.

## D005 — Test strategy (2026-12-05)

Small, hermetic fixture builds run through the Tooling API ([30-testing](../30-testing/10-FIXTURES.md))
*Why:* Deterministic proof against real Gradle. *Rejected:* mocking Gradle internals.

## D004 — How to detect unused dependencies (S05) (2026-12-05)

ASM bytecode analysis of compiled classes
*Why:* The approach the Dependency Analysis Gradle Plugin proved. Known limit: reflection-only use is invisible.

## D003 — How to extract dependency data (2026-12-05)

Gradle Tooling API with a custom `BuildAction`
*Why:* Programmatic, uses the target's own Gradle, changes no target file. *Rejected:* parsing `gradle dependencies`
output. Refined by D010.

## D002 — Graph library (2026-12-05)

JGraphT, when S03/S05 need cycle detection or topological order
*Why:* Mature; a hand-rolled algorithm would need replacing. Not added until a slice needs it: the model's `edges` map
is enough so far.

## D001 — CLI framework (2026-12-05)

Clikt
*Why:* Kotlin-native, idiomatic subcommands (`analyze tree / recommend / export`).
