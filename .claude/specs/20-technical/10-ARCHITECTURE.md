# Architecture

## Packages

| Package | Holds |
| --- | --- |
| `me.blzr.gda.cli` | Clikt commands: `GdaCommand` (root, `--version`), `AnalyzeCommand` (`--project`, `--configurations`) and its subcommands `tree`, `recommend`, `export` |
| `me.blzr.gda.model` | The data model, plain data classes with no Gradle types |
| `me.blzr.gda.extractor` | `DependencyExtractor` and its init script `gda-init.gradle` (a resource) |
| `me.blzr.gda.render` | `TreeRenderer`: `BuildModel` → text, a pure function tested without Gradle; `Style` for ANSI colors |
| `me.blzr.gda.optimize` | The structure optimizer (R020), a general model with no Gradle types: `Problem`, `StructureCost`, `Layout`, `GreedyOptimizer`, `PackageCycles` (strongly connected components) ([20-STRUCTURE-COST](20-STRUCTURE-COST.md)). No adapter from a real project yet |
| `me.blzr.gda.structure` | The adapter from a real build to the optimizer (R014): `BytecodeReader` (ASM; nested classes fold into their outer class, references of `$`-generated classes marked), `StructureAdapter` (projects → `Problem` at a `Depth`, frozen projects), `StructureCache` (the read, under `~/.gda/cache`) |
| `me.blzr.gda.report` | The optimizer's report: `MoveReport` (each move's terms, ties, chains, the net result) and `Assessments` (the triage file of verdicts, the move codec), above the adapter; the commands and the MCP server use it (R133: the self-run's agreed split of `structure`) |

## Data model

```
BuildModel(rootName, projects)
└── ProjectInfo(path, configurations, failures)          path ":", ":app", ...
    └── ConfigurationGraph(name, direct, edges)           name "compileClasspath", ...
        ├── direct: List<Component>                      declared dependencies
        └── edges:  Map<Component, List<Component>>      every resolved component -> what it depends on
Component = External(group, name, version) | Project(path)
```

- **A graph, not a flat list:** `edges` keeps the full transitive depth, the chain to each component, cycles and
  project → project edges. "Is direct" is `component in direct`; "everything" is `ConfigurationGraph.all`.
- **Configuration names stay as Gradle names them.** Mapping them to a scope enum lost the information: every
  resolvable configuration (`compileClasspath`, `runtimeClasspath`, ...) fell into "other".
- **One graph per configuration:** the same component shows up in several configurations. Deduplicating is the
  renderer's job, not the model's.
- **`failures`:** configurations that failed to resolve, with the error. Reported, never dropped silently.

## Extraction through the Tooling API

The Tooling API's built-in models (`GradleProject`, `EclipseProject`, `IdeaProject`) don't expose per-configuration
resolution results: `EclipseProject.classpath` is one merged list that can't tell declared from transitive. So code has
to run inside the Gradle daemon:

```mermaid
sequenceDiagram
    participant C as DependencyExtractor (client)
    participant D as Gradle daemon (target build)
    C->>C: write gda-init.gradle to a temp file
    C->>D: connect (target's own wrapper), run ExtractionAction<br/>--init-script <file> -Pgda.configurations=...
    D->>D: init script registers GdaModelBuilder in every project
    D->>D: ExtractionAction: getModel(project, Map) for each project
    D->>D: builder walks configuration.incoming.resolutionResult
    D-->>C: maps and lists of strings (JDK types only)
    C->>C: parse into BuildModel, delete the temp file
```

1. **`gda-init.gradle`** (Groovy) applies a plugin to every project that registers `GdaModelBuilder` in the
   `ToolingModelBuilderRegistry`. For each resolvable configuration (filtered by `gda.configurations`), the builder
   walks `incoming.resolutionResult.root` breadth-first with a visited set and returns
   `{configurations: {name: {direct, edges}}, failures: {name: message}}`. Ids are `module:<g>:<a>:<v>` or
   `project:<path>`. The file's header documents this shape; `DependencyExtractor.kt` parses it. Change both together.
2. **`ExtractionAction`** (a `BuildAction`) runs in the daemon, iterates `controller.buildModel.projects` and calls
   `controller.getModel(project, Map::class.java)`. It returns the root project's name and the map per project path.
3. **`DependencyExtractor`** writes the script to a temp file, runs the action with `--init-script`, parses the result
   into `BuildModel` and deletes the file in `finally`.

### Pitfalls

| Pitfall | What happens | Do instead |
| --- | --- | --- |
| Init script written as `.gradle.kts` | A Kotlin DSL init script can't declare the plugin and builder classes inline | Groovy, written to a temp file with the `.gradle` extension |
| `canBuild` checks a custom model name | `getModel(project, Map::class.java)` asks for `"java.util.Map"`; any other name returns nothing | `canBuild` matches `"java.util.Map"`. Safe while no other builder in the target claims `Map` |
| Builder returns Gradle types (`ResolvedComponentResult`, ...) | They can't cross the daemon → client boundary | Only `HashMap`, `ArrayList`, `String` |
| `BuildAction` not `Serializable` | The Tooling API serializes it to the daemon | `BuildAction<T>, Serializable`; no lambdas in fields |
| Resolving a non-resolvable configuration (`implementation`) | `incoming.resolutionResult` throws | Filter on `canBeResolved` first |
| `resolvedConfiguration.files` | Downloads artifacts and may run tasks | `incoming.resolutionResult`: metadata only |
| `root.dependencies` mixes resolved and unresolved results | `.selected` fails on an `UnresolvedDependencyResult` | Keep only `ResolvedDependencyResult` |
| Groovy GString used as a map key | `"module:$x"` hashes differently from the equal `String`; lookups miss | `.toString()` before using it as a key |
| Builder registered in `subprojects` only | The root project's `getModel` fails | Register in every project (`gradle.allprojects`) |
| A `ProjectConnection` left open | Leaks daemon connections and file handles | `.use { }` |
| `useGradleVersion(...)` in production code | Ignores the target's own Gradle version | Let the connector use the target's wrapper; a fixture pins its version in its own `gradle-wrapper.properties` |

## CLI (Clikt 5, `clikt-core`)

- `clikt-core` has the command and option API without Mordant's terminal styling; the base class is
  `CoreCliktCommand`.
- `main`, `subcommands` and `versionOption` are extension functions: import them explicitly
  (`com.github.ajalt.clikt.core.main`, ...).
- Help text: override `fun help(context: Context)`; it's no longer a constructor parameter.
- **Parent options reach subcommands through the context object:** `AnalyzeCommand.run()` stores `AnalyzeOptions`
  with `currentContext.findOrSetObject { }`; each subcommand reads it with `by requireObject<AnalyzeOptions>()`.
  `Context` has no `obj` property in Clikt 5. *Why not* `currentContext.parent!!.command as AnalyzeCommand`: a cast
  and a `!!` per subcommand, and it breaks as soon as the command tree changes.
- The Tooling API logs through SLF4J and gda ships no provider; `main` sets `slf4j.internal.verbosity=ERROR` to silence
  SLF4J's "no providers" warning.
