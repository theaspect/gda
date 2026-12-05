# Decisions

Append-only. To reverse a decision, add a new one that supersedes it and mark the old one *superseded by Dxxx*.

| # | Decision | Choice | Why (and the rejected alternative) |
| --- | --- | --- | --- |
| D001 | CLI framework | Clikt | Kotlin-native, idiomatic subcommands (`analyze tree / recommend / export`). |
| D002 | Graph library | JGraphT, when S03/S05 need cycle detection or topological order | Mature; a hand-rolled algorithm would need replacing. Not added until a slice needs it: the model's `edges` map is enough so far. |
| D003 | How to extract dependency data | Gradle Tooling API with a custom `BuildAction` | Programmatic, uses the target's own Gradle, changes no target file. *Rejected:* parsing `gradle dependencies` output. Refined by D010. |
| D004 | How to detect unused dependencies (S05) | ASM bytecode analysis of compiled classes | The approach the Dependency Analysis Gradle Plugin proved. Known limit: reflection-only use is invisible. |
| D005 | Test strategy | Small, hermetic fixture builds run through the Tooling API ([30-testing](../30-testing/10-FIXTURES.md)) | Deterministic proof against real Gradle. *Rejected:* mocking Gradle internals. |
| D006 | Output formats | Terminal tree, JSON, Graphviz DOT, all from the same `BuildModel` | One source of truth keeps the formats from diverging. |
| D010 | Getting per-configuration resolution results | Inject an init script that registers a `ToolingModelBuilder`; the `BuildAction` asks it per project | The built-in models don't expose per-configuration results; only code in the daemon reaches `configuration.incoming.resolutionResult`. The init script is passed with `--init-script`, so no target file changes. |
| D011 | Model shape | A graph per configuration: `direct` plus `edges` | *Rejected:* a flat list with an `isDirect` flag. It lost depth beyond one level, the chains, and project edges, all needed for S03 and S04. |
| D012 | Gradle version used against a target | The target's own wrapper | It's what the target builds with. *Rejected:* `useGradleVersion` in production code, which runs every target on one fixed version. |
| D013 | Clikt artifact | `clikt-core` | The full `clikt` adds Mordant and with it JNA native code, only for colored help. Colors for the tree (R006) can be plain ANSI codes. |
| D014 | Distribution | The `application` plugin's `installDist` | *Rejected:* a Shadow fat jar, a plugin with a large transitive graph, for a jar the start scripts already cover. |
| D015 | No SLF4J provider | The Tooling API's logs are dropped; SLF4J's warning is silenced in `main` | *Rejected:* `slf4j-simple`, a dependency only to print the daemon's internal logs. |
| D016 | Init script location | A Groovy resource file, copied to a temp file per run | Readable and highlighted as Groovy. *Rejected:* a Kotlin string constant. |
| D017 | Configuration filter | Applied in the daemon, passed as `-Pgda.configurations` | Unrequested configurations are never resolved. *Rejected:* filtering after the fact, which resolves everything first. |
| D018 | Fixture metadata | Gradle Module Metadata (`.module`) files only, no jars | The user's choice: Gradle's own format. Resolution needs metadata only, so the fixtures hold no binaries. |
| D019 | Tool versions | Gradle 9.9.2, Kotlin 2.5.0, Tooling API 9.9.2, `clikt-core` 5.2.1, JUnit 6.1.3 | Greenfield: the newest at least two weeks old; Kotlin 2.5.0 as an approved exception. Analyses in [ALLOWLIST.md](../../ALLOWLIST.md). |

| D020 | Tree layout | One tree per project, merged across configurations; each node tagged with the configurations holding that parent → child edge (`compileClasspath` shown as `compile`) | The user's choice: one compact tree instead of one per configuration. Tags are per edge, not per component, so they stay exact where configurations differ (`:lib` → gamma only at runtime). *Rejected:* one tree per configuration, as `gradle dependencies` prints, which repeats most of the tree for each. |
| D021 | Repeats and cycles in the tree | `(*)` on a component whose subtree this project's tree already printed (leaves repeat unmarked); `(cycle)` on one already on the current path, including the project itself | Gradle's own convention, so the output reads familiarly, and the tree stays finite. |
| D023 | Structure cost function ([20-STRUCTURE-COST](../20-technical/20-STRUCTURE-COST.md)) | `w × levelBase^level(LCA) × sizeBase^size(LCA)`, 0 inside a class | The user's choice: exponential in both level and size. The size factor removes the trivial optimum of one giant group. *Rejected:* level weights alone (1 / 10 / 100), which need external capacity limits; Dasgupta's size-only cost, which ignores module and package boundaries. |
| D024 | Configuring the cost function | Two parameters, `levelBase` and `sizeBase` | Covers every model discussed (level-only is `sizeBase = 1`), with no parser and always monotonic. *Rejected for now:* a free-form formula, which needs a hand-written parser or a new dependency; revisit when a formula doesn't fit the family. Extended by D027 (`λ`). |
| D025 | Where the optimizer lives | `me.blzr.gda.optimize`, pure Kotlin with no Gradle, ASM or `model` types; an adapter builds its `Problem` | The user's choice: easy to test and to experiment on hand-built and generated problems. *Rejected:* optimizing `BuildModel` directly, which ties every test to a Gradle fixture. |
| D026 | Hierarchy depth | Any number of levels, named in the `Problem` | The user's choice: module / package / class is one case; models try other depths. *Rejected:* three fixed levels. |
| D027 | Interface term in the cost | `λ × levelBase^level × exposed(g)`, exposure counted from the graph; the unit counted is set per level (members for a class, atoms above) | The user's idea: fewer elements visible from outside is better, which rewards facades; the edge term alone can't tell ten calls to one class from calls to ten. Linear in `exposed`. *Rejected:* exponential in `exposed`; declared modifiers, which say what is marked public, not what is needed. |
| D028 | Optimizer moves | One atom at a time, into another level-1 group | The user's choice: the simplest move with a local delta. *Deferred:* moving whole groups. |
| D029 | Test scenarios | A Kotlin DSL in tests, plus a seeded planted-partition generator | The user's choice: no format to design up front. *Deferred:* a text scenario format and a CLI command, until experiments need them. |
| D022 | Colors | Plain ANSI codes; `--color auto` colors when `System.console()` exists and `NO_COLOR` is unset | No styling library (D013). On a JDK newer than 21, `System.console()` exists even when output is redirected: use `--color never` there. |

D007–D009 were historical notes (a Kotlin upgrade forced by Clikt's metadata, two requirement validations) and are
covered by D019 and the requirements' status.
