# Requirements

The capability contract. Status: **done** (implemented and covered by tests), **active** (planned in a milestone),
**deferred** (a later milestone), **out of scope**.

## M001: Foundation and external JAR analysis

| ID | Requirement | Slice | Status |
| --- | --- | --- | --- |
| R001 | **CLI with subcommands.** `gda analyze tree / recommend / export`; `--help` and `--version` work. | S01 | done |
| R002 | **Tooling API connection.** Connects to the target with `GradleConnector`, using the target's own Gradle wrapper, and changes no file of the target. Per-configuration resolution comes from an injected init script ([D010](../50-decisions/10-DECISIONS.md)). | S02 | done |
| R003 | **Multi-module model.** Discovers every project of the build (`:`, `:app`, ...) and the dependencies of each, Groovy and Kotlin DSL builds alike (the `dep-tree` fixture mixes both). | S02 | done |
| R004 | **Configuration scope.** All resolvable configurations by default; `--configurations a,b` limits extraction to the named ones, filtered inside the daemon so the others are never resolved. | S02 | done |
| R005 | **Dependency tree per project.** One tree per project, merged across its configurations ([D020](../50-decisions/10-DECISIONS.md)): declared dependencies at the top, transitive below, so the chain that brings each one in (A → B → C) reads top-down. Each node is tagged with the configurations holding that edge. | S03 | done |
| R006 | **Terminal output.** The tree drawn in ASCII (`+---`, `\---`, `\|`), colored when the terminal is interactive (`--color auto\|always\|never`). A subtree already printed is marked `(*)`, a cycle `(cycle)`. | S03 | done |
| R007 | **JSON export.** The full graph as JSON: projects, configurations, direct dependencies, edges, coordinates. | S04 | active |
| R008 | **Graphviz DOT export.** The inter-project graph (project → project edges) as DOT. | S04 | active |
| R009 | **Unused declared dependencies.** A dependency a project declares but its compiled bytecode never references. Bytecode analysis with ASM; reflection-only use can't be seen. | S05 | active |
| R010 | **Used but only transitive.** A dependency the bytecode references but that arrives only transitively: it should be declared. | S05 | active |
| R011 | **Recommendations as JSON.** Project path, recommendation type, coordinates, rationale, confidence. | S05 | active |
| R012 | **Recommendations in plain English.** "`:api` declares jackson-databind but its bytecode never uses it: consider removing it." | S05 | active |
| R013 | **Fixture-based tests.** Each analysis scenario has a small bundled Gradle build with a known graph; tests run the Tooling API against it, with no network beyond the Gradle distribution. | S01–S05 | done for S02 |

### Roadmap

| Slice | Content | Risk | Depends on | Status |
| --- | --- | --- | --- | --- |
| S01 | Project scaffold, CLI, test infrastructure | low | — | done |
| S02 | Tooling API integration, dependency extraction | high | S01 | done |
| S03 | Dependency tree renderer | medium | S02 | done |
| S04 | JSON and DOT export | low | S02 | next |
| S05 | Bytecode analysis, recommendation engine | high | S02, S04 | — |

**M001 is complete when:** the CLI runs against a real (non-fixture) multi-module project and prints a valid tree and
recommendations; a fixture test proves an unused dependency is found and recommended for removal; the JSON export
round-trips into the same model.

### Open for S04

- **How to write JSON (R007, R011):** kotlinx.serialization (a compiler plugin plus a runtime library) or Jackson, both
  new dependencies that need a trust analysis and the user's yes, or a small hand-written writer for the model's few
  types. Decide before starting S04.

### Risks

- **Bytecode analysis accuracy** (S05): reflection, source-only annotations and inlined constants give false
  positives and negatives. Fixtures must encode these cases so the limits are documented.
- **Bytecode needs compiled classes**: the target must be compiled first, by the user or through the Tooling API.
- **Large builds** (100+ projects): model loading may be slow. Not optimized in M001, but it must not crash.

## Deferred

| ID | Requirement | Milestone |
| --- | --- | --- |
| R014 | **Cross-module source and bytecode analysis.** Which classes of one project actually reference another project's types, beyond the declared dependency. | M002 |
| R015 | **Merge and extract recommendations.** Merge projects whose dependency sets overlap heavily; move code used by only one project into it. | M002 |
| R016 | **Method-level call graph** across project boundaries. | M003 |
| R017 | **Fine-grained extract and inline recommendations** from the call graph. | M003 |
| R021 | **Split a library into jars.** Run the optimizer on one large library (AWS SageMaker SDK, Apache POI) and split it into several jars, so a user takes only the part they need and its dependencies, as the JDK's modules let an application leave out `java.desktop`. Only class moves between new modules, packages kept as they are, no interface changes; the output is a script that splits the jar. | later |
| R020 | **Structure cost and moves.** Score how classes are grouped into packages and modules with a configurable cost function (edges across boundaries, interface width), and recommend class moves that lower it. The optimizer is a general model, independent of Gradle ([20-STRUCTURE-COST](../20-technical/20-STRUCTURE-COST.md)). | M002 |

## Out of scope

| ID | What | Why |
| --- | --- | --- |
| R018 | Changing the target's build files automatically | Recommendations stay advisory; an automatic edit of someone's build is dangerous. |
| R019 | Grails- or Spring-specific layout conventions (in M001) | Every project is treated as a standard JVM project; those builds still work through the Tooling API. |
