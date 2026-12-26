# gda

A command-line analyzer for Gradle multi-module projects. It reads a build through the Gradle Tooling API, without
changing any of its files, and does two things:

- **Dependency graph:** each project's resolved dependencies, declared and transitive, per configuration.
- **Structure optimizer:** reads every class's bytecode and recommends moving classes and packages between modules,
  so the module graph gets simpler, builds rerun fewer tests, and boundaries (vendors, teams, applications, the
  libraries another service takes) hold. Every recommendation comes with the evidence behind it.

> **gda runs the analyzed project's build scripts** in a Gradle daemon, as any Gradle build does, and compiles its
> projects. Only analyze projects you trust.

**gda is meant to run with agents reviewing its findings.** A report is a ranked list of candidate moves scored by a
cost model, not a list of decisions: the model sees bytecode, the build files and git history, and misses what only
the sources and the team know (an inlined constant, a test fixture, a convention, a package that is a feature). After
each run an agent with the target's context judges every new move *Agree*, *Partly* or *Disagree* from the sources,
and only agreed moves become pull requests. Over this repository's runs, the agents' verdicts are what turned a
model the experts disagreed with on 13 of its first 20 moves into one that no longer proposes 30 of the 31 moves they
ever rejected (journal R001 → R082).

**Please report your disagreements back.** Each *Disagree*, and each *Partly* whose reason is something the model
lacked, is a piece of knowledge gda doesn't have yet. Ask the assessing agent to end with a summary of them by kind
(what the move did, what the model missed, which cost term drove it), and send that summary, anonymized, as an issue
or a pull request to gda ([the skill's phase 4](.claude/skills/gda/SKILL.md) writes it for you). That is how the
model improves: this repository's [disagreements log](.claude/specs/60-research/20-DISAGREEMENTS.md) and
[plan](.claude/specs/10-product/20-PLAN.md) come from exactly such summaries.

## Quick start

You need **JDK 21** and **git**. The project to analyze must be a git checkout whose Gradle build works on your
machine: gda runs that build (through its own Gradle wrapper) to compile it and read its bytecode.

**Python projects** work too: a project with a `pyproject.toml` (or `setup.py`, `setup.cfg`) and no Gradle build
is parsed by the system Python instead of built, so nothing of it runs. Its top-level subpackages are the modules,
its files the units that move, its imports the references (D147).

**Download** `gda-<version>.zip` from the [latest release](https://github.com/theaspect/gda/releases/latest) and
unzip it anywhere. The command is `gda-<version>/bin/gda` (`gda.bat` on Windows): add that `bin` folder to your
`PATH`, or call it by its path. Check it with `gda --version`.

**Or build it from source** (to contribute, or for unreleased changes):

```bash
git clone https://github.com/theaspect/gda.git
cd gda
./gradlew installDist            # PowerShell: .\gradlew installDist; the command: build/install/gda/bin/gda
```

Below, the command is `gda`, and `../my-build` stands for your project.

1. **The dependency tree** of every project, each edge tagged with its configurations:

   ```bash
   gda analyze -p ../my-build tree
   ```

2. **A survey** before the first run. It reads only the sources and git history, and builds nothing. It proposes
   committers and teams, applications, vendor and generated-code candidates, and a draft configuration:

   ```bash
   gda analyze -p ../my-build survey --out my-build.survey.md
   ```

3. **A first run.** Write `my-build.properties` (`project` is relative to this file):

   ```properties
   project = ../my-build
   maxMoves = 10
   ```

   then run:

   ```bash
   gda analyze optimize --config my-build.properties
   ```

   It compiles the build (minutes on a large one, cached afterwards), reads the bytecode and the git history,
   searches for moves, and writes `my-build.report.md` next to the configuration. Add `--metrics` for the plain
   counts alone.

4. **Read the report**, then refine the configuration from the survey's draft (what must not move, applications,
   vendors, teams, weights): [docs/RUN-CONFIGURATION](docs/RUN-CONFIGURATION.md) explains every key. Each run's
   moves are candidates to judge, not decisions: the next section lets an agent do the judging.

Keep the configurations and reports of a private project out of public repositories.

## Run it from your agent

In your project's repository, tell your coding agent:

> Read https://github.com/theaspect/gda/blob/master/docs/AGENT.md and analyze this repository.

[docs/AGENT.md](docs/AGENT.md) tells the agent what to do and why: confirm what it may run, clone and build gda,
follow the [gda skill](.claude/skills/gda/SKILL.md) (run, judge every move Agree / Partly / Disagree from your
sources, write the agreed ones as findings), and send its disagreements back with a reproducible test where one is
possible, after the [privacy scan](.claude/skills/privacy-scan/SKILL.md) checks that nothing of your project goes
with them.

## How the work goes

The optimizer's cost model is a hypothesis, tuned against expert judgment run by run. The
[gda skill](.claude/skills/gda/SKILL.md) runs the whole of it in Claude Code: setup questions that write the run
configuration, the cycle below, the agreed findings implemented and measured in worktrees, and an anonymized pull
request back to gda. It reads source code, so it keeps the code on the machine (its *Safety* section). One cycle:

1. **Take the target's sources.** A local checkout of a trusted repository; gda only reads it (and its git history).
2. **Write a run configuration.** A `.properties` file: what may move, what the build means beyond its bytecode, and
   what each kind of damage costs. In detail:
   - which projects to freeze (generated or vendor code), and which classes other projects use;
   - vendors, applications, API modules;
   - the history window and the teams;
   - planned consumers, and the team's other repositories importing this build's modules;
   - the cost weights.

   Start from the previous run, change one thing, and mark each guessed weight as a guess.
   **[How to write one, setting by setting](docs/RUN-CONFIGURATION.md).** Keep runs about a private project out of
   a public repository (here: `.claude/specs/60-research/runs/`, git-ignored).
3. **Run the analysis.** `gda analyze optimize --config run.properties` compiles the projects, reads their bytecode
   and git history, and searches moves greedily, verifying each step. It writes `run.report.md`:
   - every move with its delta, the cost terms it changes, the classes it carries, and the module dependencies it
     adds or removes;
   - plain metrics before and after (below);
   - for each planned consumer, what it would take and from where;
   - copies of the target's classes another project keeps;
   - vendor-boundary violations and dead-code candidates.
4. **Assess the results with an agent.**
   - An agent with the target's context reads the report and the sources, and judges each move *Agree*, *Partly*
     or *Disagree*, with reasons. Its verdicts go into the report.
   - Moves judged in an earlier run on unchanged sources carry their verdict already. The report's *Triage* line
     lists only the rest, so the agent assesses only those.
   - `gda analyze assessments <report>` then records the new verdicts in the triage file.
5. **Tune the configuration.** Sort each disagreement. Most come from calibration, not from a missing idea:
   - one term decides every move (see each move's *Terms* line): lower its weight, or raise the others;
   - a class another project uses moved: `pin` it, or model that project as a consumer;
   - generated or vendored code moved: `freeze` it;
   - an `-api` module that isn't a contract module was treated as one: list `apiModules`;
   - a packaging application was charged for depending on what it packages: `wraps`;
   - a vendor keyword caught the wrong classes: `vendor.class.<class>`.

   Change one thing, save it as the next run, and rerun. The triage file carries the verdicts that still apply.
6. **Prepare findings.** Each move the agent confirms becomes one self-contained pull request in a private findings
   folder, one file per finding:
   - a short summary;
   - the team to implement it, by who changed its files most (Conway's law);
   - the evidence, the change, what follows from it, and how to check it.

   Blockers are recorded there too.
7. **Learn from what no setting fixes.** A disagreement no configuration change can answer means the model lacks
   knowledge. Add it as a new cost term or input (tests, applications, contracts, change history, teams…), record
   the decision, and rerun. Each run gets an anonymized entry in the
   [research journal](.claude/specs/60-research/10-JOURNAL.md) with its setup, facts and conclusions.
8. **Verify and measure a finding.** With the user's consent, apply the finding in a detached `git worktree` of
   the target (no branch, no commit). Build and test it there. Then run `--metrics` on the worktree against main's
   metrics (`--baseline`): the build passes, and the repository improved by this much. Compare with the
   optimizer's prediction, then remove the worktree. **[Step by step](docs/VERIFYING-A-FINDING.md).** The same
   `--metrics --baseline` measures any pull request's branch; `gda analyze test-times` compares the tests' counts,
   failures and seconds per module before and after.

## What the cost model knows

- **Structure:** modularity per level, interface exposure, and the cost of each module dependency.
- **Libraries:** the third-party libraries and annotation processors a module would have to add.
- **Applications:** deployables nothing should depend on, the classes, beans and entry points they drag in, and
  runtimes packaging another application. A new module has a price of its own.
- **Fixed users:** tests as users that never move (a class's own unit test moves with it), and classes other
  projects use (pinned). Uses of inlined constants, which the bytecode can't show, are read from the sources.
- **Vendor boundaries:** core code depends on no vendor, and one vendor on no other. Penalties, not bans.
- **API modules:** they hold contracts only.
- **Change history:** how often each class changes, times the test suites a change reruns. The metric is
  pluggable: commits or line churn.
- **Team ownership:** commits to a module by teams other than its main one.
- **Change coupling:** classes that change together in commits but sit in different modules.
- **Feature scatter:** modules one task touches, by the task ids in commit messages.
- **Planned consumers:** another service taking some classes as a library. The cost counts:
  - what that library would carry;
  - applications on the consumer's classpath;
  - classes outside the modules it is allowed to take;
  - classes it can't load (a framework version it lacks);
  - its copies of the target's classes.

Every weight is a run setting. The full model and the reasons behind it are in
[20-STRUCTURE-COST](.claude/specs/20-technical/20-STRUCTURE-COST.md) and the
[decisions](.claude/specs/50-decisions/10-DECISIONS.md).

## Metrics

Plain counts with no weights, so anyone can check them by hand and compare them across runs:

| Metric | Counts |
| --- | --- |
| `modules`, `moduleArcs`, `maxDepth` | modules, their dependencies, and the longest chain |
| `packages`, `packageArcs`, `packageCycleArcs` | at package depth: packages, their dependencies, those on a cycle |
| `upwardReferences` | references going up the `layers` order |
| `suitesPerChange` | test suites an average change reruns, by the change history |
| `appDragged`, `appForeignEntries`, `appArcs` | classes and entry points applications drag in; dependencies on applications |
| `vendorMisplaced`, `vendorCrossings` | classes outside their vendor's modules; references crossing a vendor bound |
| `contractsMisplaced` | non-contracts in API modules (or packages), contracts outside them |
| `forbiddenImports` | files in a module or package forbidding one of their imports (`forbid.*`) |
| `effectCrossingReads`, `effectCrossingWrites` | classes reading, writing, a table from outside its entity's module (ED1) |
| `teamForeignShare` | % of commits to a module by a team other than its main one |
| `coChangeSplitShare` | % of classes' joint commits that span two modules (hidden coupling) |
| `taskModules` | modules an average task touches |
| `consumer.<name>.*` | what a planned consumer reaches, outside its allowed modules, can't load |

## What a report shows besides the moves

- **Triage:** which moves earlier assessments judged already, how many judged moves the run keeps or drops, and why
  each dropped one went: past the move budget, a term fighting it, or gone.
- **Net result:** where classes end against where they started, chains of moves collapsed.
- **Risks on each move:** fix commits on the moved classes, and classes that look others up at runtime.
- **Declared and used project dependencies:** declared but unused, used but not declared.
- **Tables:** each mapped table, its entity's module, and the modules with a repository or query on it.
- **Copies:** inside the build, and in a sibling project.
- **Classes to split:** the most constructor dependencies, and method groups that share nothing (LCOM4).
- **Package cycles** inside modules.
- **Knowledge per module:** authors, the top author's share, and the bus factor.
- **Vendor boundaries** and **dead-code candidates**.
- **Fowler's catalogue**, each linked to refactoring.com: repeated switches and their drift, middle men, classes to
  inline, data clumps, message chains, duplicated methods, abstractions with one implementation.
- **Types:** what string ids hold (value flow along call chains), type aliases (raw uses, new candidates, value-class
  pairs, duplicates across repositories), alike classes and role interfaces.
- **External libraries per application:** extracted MB on each application's runtime classpath, the libraries its
  code doesn't need with proposals, and slimming candidates for large ones.
- **Configuration keys:** settings defined and never read, keys read with no definition.
- **Methods to move:** methods one other class calls, envious of it or in another module.
- **Constants:** duplicated, conflicting and same-valued constants across files.
- **Thin module dependencies:** declared dependencies held by one or two members of one class, cheap to cut.
- **Classpath clashes:** classes two jars of an application's runtime classpath hold, differing copies first.
- **DSL candidates:** libraries driven by hand (idioms, wrappers) and mirrored export/import stacks; **repeated test
  setup**; **vendor module trees**.

## Commands

| Command | Status |
| --- | --- |
| `gda analyze tree` | Each project's dependencies as one tree, every edge tagged with the configurations that hold it. |
| `gda analyze optimize` | The structure optimizer: recommended moves, a report, and `--metrics`. |
| `gda analyze assessments <report>` | Records an assessed report's verdicts in the triage file. |
| `gda analyze survey` | Before a first run: committers (aliases merged), proposed teams, module layers and applications, vendor candidates, generated code, a draft configuration. Reads sources and git only. |
| `gda analyze jar <jar>` | Proposes splitting a generated library jar into a core and per-family jars, classes kept in their packages, sized in extracted bytes; `--uses` sizes what one user needs, `--by-resource` splits finer, `--lists <dir>` writes each jar's classes, `--keep-list <file>` the classes a user keeps when slimming the jar in its build (level A). Reads bytecode only. |
| `gda mcp --allow <dir>` | Serves runs and reports as MCP tools over stdio ([docs/MCP.md](docs/MCP.md)). |
| `gda analyze test-times` | Tests, failures and seconds per module from the JUnit reports; `--out`, `--baseline` compare a change. |
| `gda analyze export` | Planned: JSON and Graphviz DOT. |
| `gda analyze recommend` | Planned: unused and undeclared dependencies. |

```
gda analyze [--project <dir>] [--configurations <a,b,...>] <tree|optimize|export|recommend>
gda analyze optimize --config <run.properties> [--max-moves N] [--report <file>] [--resume] [--refresh] [--try <move>]
                     [--expect <fingerprint>] [--apply <n,…> [--module-name new-1=:name]] [--metrics [--baseline <file>]]
```

- `--project`, `-p`: the root directory of the Gradle build (default: the current directory, or the run's `project`).
- `optimize --config`: a saved run; the other options override it. The bytecode read is cached in `~/.gda/cache`
  (`--refresh` reads again); checkpoints in `~/.gda/checkpoints` let `--resume` continue a long run. `--try` prices a
  move given as a report's move key (`0|a.B#2|=:core`) at the start: its delta and terms, or what forbids it;
  `--try generator:<Name>[:<text>]` prices every move one generator offers. Each run writes `<run>.fingerprint` (the
  start and end cost and every move's key); `--expect <file>` compares a rerun with it, so a shared study can be
  repeated and checked (`target.repository`, `target.commit` and `historyUntil` in the configuration pin the input).
  `--apply 1` applies move 1 to the checkout, which must be a clean git worktree: the files move, a created module gets
  its folder, `include` and build file, the build files get the dependencies; `<run>.apply.md` lists what is left
  (code edits, `module-info.java`, the build's conventions). Nothing is committed.
- `tree --color auto|always|never`: color the tree.

```
:app
+--- com.example:alpha:1.0  [compile, runtime, testCompile, testRuntime]
|    \--- com.example:beta:1.0  [compile, runtime, testCompile, testRuntime]
\--- project :lib  [compile, runtime, testCompile, testRuntime]
```

### A run configuration

```properties
project = ../path/to/build
freeze = :generated-client,:vendor-sdk
pin = com.example.shared.UsedElsewhere
depth = module
maxMoves = 20
vendor.acme = acme
team.platform = Ann Example,ann@example.com
team.payments = bob@example.com
consumer.other = com.example.jobs.*,com.example.Tool
consumer.other.modules = :shared,:util
consumer.other.forbid = io.micronaut,jakarta.inject.Singleton
consumer.other.copies = ../path/to/other-service
repository.sibling = ../path/to/sibling-repository
cost.dependencyWeight = 100
cost.teamWeight = 20
```

Every key, its default, what it does and how to choose a value: [docs/RUN-CONFIGURATION](docs/RUN-CONFIGURATION.md);
an unknown key is an error.

## Build

JDK 21. The build downloads Gradle 9.9.4 through the wrapper, checked against its pinned SHA-256.

```bash
./gradlew test           # tests, against real fixture builds in src/test/resources/fixtures
./gradlew installDist    # the runnable distribution in build/install/gda
./gradlew experiment     # synthetic experiments on the cost model; results go to the journal
```

## Documentation

Requirements, architecture, decisions, questions and the research journal: [.claude/specs](.claude/specs/CONTENTS.md).
The rules for working on gda itself (what a change brings along, what must never happen): [.claude/CLAUDE.md](.claude/CLAUDE.md).

## License

[Apache License 2.0](LICENSE).
