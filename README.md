# gda

A command-line analyzer for Gradle multi-module projects. It reads a build through the Gradle Tooling API, without
changing any of its files, and does two things:

- **Dependency graph:** each project's resolved dependencies, declared and transitive, per configuration.
- **Structure optimizer:** reads every class's bytecode and recommends moving classes and packages between modules,
  so the module graph gets simpler, builds rerun fewer tests, and boundaries (vendors, teams, applications, the
  libraries another service takes) hold. Every recommendation comes with the evidence behind it.

> **gda runs the analyzed project's build scripts** in a Gradle daemon, as any Gradle build does, and compiles its
> projects. Only analyze projects you trust.

## How the work goes

The optimizer's cost model is a hypothesis, tuned against expert judgment run by run. One cycle:

1. **Take the target's sources.** A local checkout of a trusted repository; gda only reads it (and its git history).
2. **Write a run configuration.** A `.properties` file: which projects to freeze (generated or vendor code), which
   classes other projects use, vendors, applications, teams, planned consumers, and the cost weights. Keep runs
   about a private project out of a public repository (here: `.claude/specs/60-research/runs/`, git-ignored).
3. **Run the analysis.** `gda analyze optimize --config run.properties` compiles the projects, reads their bytecode
   and git history, and searches moves greedily, verifying each step. It writes `run.report.md`:
   - every move with its delta, the cost terms it changes, the classes it carries, and the module dependencies it
     adds or removes;
   - plain metrics before and after (below);
   - for each planned consumer, what it would take and from where;
   - copies of the target's classes another project keeps;
   - vendor-boundary violations and dead-code candidates.
4. **Assess the results with an agent.** An agent with the target's context reads the report and the sources, and
   judges every move *Agree*, *Partly* or *Disagree*, with reasons. Its verdicts go into the report.
5. **Prepare findings.** Each move the agent confirms becomes one self-contained pull request in a private findings
   folder, one file per finding:
   - a short summary;
   - the team to implement it, by who changed its files most (Conway's law);
   - the evidence, the change, what follows from it, and how to check it.

   Blockers are recorded there too.
6. **Learn from the disagreements.** Where the agent disagrees, the model is missing knowledge. Add it as a new cost
   term or input (tests, applications, contracts, change history, teams…), record the decision, and rerun. Each
   run gets an anonymized entry in the [research journal](.claude/specs/60-research/10-JOURNAL.md) with its setup,
   facts and conclusions.
7. **Measure a pull request.** Run `gda analyze optimize --config run.properties --metrics` on the main branch, then
   again with `--refresh --baseline <main's metrics file>` on the pull request's branch. It prints the change.

## What the cost model knows

- **Structure:** modularity per level, interface exposure, and the cost of each module dependency.
- **Libraries:** the third-party libraries and annotation processors a module would have to add.
- **Applications:** deployables nothing should depend on, the classes and entry points they drag in, and runtimes
  packaging another application.
- **Fixed users:** tests as users that never move (a class's own unit test moves with it), and classes other
  projects use (pinned).
- **Vendor boundaries:** core code depends on no vendor, and one vendor on no other. Penalties, not bans.
- **API modules:** they hold contracts only.
- **Change history:** how often each class changes, times the test suites a change reruns. The metric is
  pluggable: commits or line churn.
- **Team ownership:** commits to a module by teams other than its main one.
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
| `suitesPerChange` | test suites an average change reruns, by the change history |
| `appDragged`, `appForeignEntries`, `appArcs` | classes and entry points applications drag in; dependencies on applications |
| `vendorMisplaced`, `vendorCrossings` | classes outside their vendor's modules; references crossing a vendor bound |
| `contractsMisplaced` | non-contracts in API modules, contracts outside them |
| `teamForeignShare` | % of commits to a module by a team other than its main one |
| `consumer.<name>.*` | what a planned consumer reaches, outside its allowed modules, can't load |

## Commands

| Command | Status |
| --- | --- |
| `gda analyze tree` | Each project's dependencies as one tree, every edge tagged with the configurations that hold it. |
| `gda analyze optimize` | The structure optimizer: recommended moves, a report, and `--metrics`. |
| `gda analyze export` | Planned: JSON and Graphviz DOT. |
| `gda analyze recommend` | Planned: unused and undeclared dependencies. |

```
gda analyze [--project <dir>] [--configurations <a,b,...>] <tree|optimize|export|recommend>
gda analyze optimize --config <run.properties> [--max-moves N] [--report <file>] [--resume] [--refresh]
                     [--metrics [--baseline <file>]]
```

- `--project`, `-p`: the root directory of the Gradle build (default: the current directory, or the run's `project`).
- `optimize --config`: a saved run; the other options override it. The bytecode read is cached in `~/.gda/cache`
  (`--refresh` reads again); checkpoints in `~/.gda/checkpoints` let `--resume` continue a long run.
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
cost.dependencyWeight = 100
cost.teamWeight = 20
```

Every key and its default: [RunConfig](src/main/kotlin/me/blzr/gda/cli/RunConfig.kt); an unknown key is an error.

## Build

JDK 21. The build downloads Gradle 9.9.2 through the wrapper, checked against its pinned SHA-256.

```bash
./gradlew test           # tests, against real fixture builds in src/test/resources/fixtures
./gradlew installDist    # the runnable distribution in build/install/gda
./gradlew experiment     # synthetic experiments on the cost model; results go to the journal
```

## Documentation

Requirements, architecture, decisions, questions and the research journal: [.claude/specs](.claude/specs/CONTENTS.md).
